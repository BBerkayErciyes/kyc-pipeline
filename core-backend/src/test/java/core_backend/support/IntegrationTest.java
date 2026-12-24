package core_backend.support;

import core_backend.decision.DecisionService;
import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.messaging.DocumentOcrCompleted;
import core_backend.messaging.Topology;
import core_backend.outbox.OutboxEventRepository;
import core_backend.repository.KycDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Runs the application against real PostgreSQL and RabbitMQ containers. All subclasses share
 * the containers and one application context, so tests must only look at their own documents.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.outbox.poll-interval=100ms",
        "app.messaging.retry-delays=100ms, 200ms",
        "resilience4j.circuitbreaker.instances.rabbitmqBreaker.waitDurationInOpenState=1s"})
public abstract class IntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    protected static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");
    /** Stands in for the worker's queue. */
    protected static final String REQUESTS = "test.DocumentOcrRequested";
    protected static final Path STORAGE_ROOT = createStorageRoot();
    private static final String JWT_SECRET = randomKey();

    static {
        Startables.deepStart(POSTGRES, RABBIT).join();
    }

    @LocalServerPort
    private int port;
    @Autowired
    protected KycDocumentRepository documents;
    @Autowired
    protected OutboxEventRepository outbox;
    @Autowired
    protected RabbitTemplate rabbit;
    @Autowired
    private RabbitAdmin rabbitAdmin;
    /** Declared here so that all test classes share one application context. */
    @MockitoSpyBean
    protected DecisionService decisionService;

    protected ApiClient api;
    protected String token;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("JWT_SECRET", () -> JWT_SECRET);
        registry.add("DB_PASSWORD", () -> "unused");
        registry.add("app.storage.root", STORAGE_ROOT::toString);
        registry.add("RABBITMQ_URL", () -> "amqp://%s:%s@%s:%d".formatted(RABBIT.getAdminUsername(),
                RABBIT.getAdminPassword(), RABBIT.getHost(), RABBIT.getAmqpPort()));
    }

    @BeforeEach
    void setUp() {
        Queue requests = new Queue(REQUESTS);
        rabbitAdmin.declareQueue(requests);
        rabbitAdmin.declareBinding(BindingBuilder.bind(requests).to(new TopicExchange(Topology.EXCHANGE))
                .with(Topology.routingKey("DocumentOcrRequested")));
        api = new ApiClient(port);
        token = api.registerUser();
    }

    protected UUID uploadDocument() {
        var response = api.upload(token, "id.png", TestImages.png());
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return UUID.fromString((String) response.getBody().get("documentId"));
    }

    /** Uploads a document and waits until its OCR request reached the broker. */
    protected UUID uploadAndAwaitProcessing() {
        UUID id = uploadDocument();
        awaitStatus(id, DocumentStatus.PROCESSING);
        return id;
    }

    protected KycDocument awaitStatus(UUID id, DocumentStatus status) {
        return await().atMost(Duration.ofSeconds(15))
                .until(() -> documents.findById(id).orElseThrow(), document -> document.getStatus() == status);
    }

    /** Returns the OCR request for the document, as the worker would receive it. */
    protected JsonNode awaitRequest(UUID documentId) {
        return await().atMost(Duration.ofSeconds(15)).until(() -> {
            Message message = rabbit.receive(REQUESTS, 1000);
            if (message == null) {
                return null;
            }
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            return body.contains(documentId.toString()) ? JsonMapper.shared().readTree(body) : null;
        }, event -> event != null);
    }

    /** Publishes an event the way the worker does, after checking it against the contract. */
    protected void publishAsWorker(UUID eventId, String type, UUID documentId, String payload) {
        String event = """
                {"eventId": "%s", "eventType": "%s", "eventVersion": 1, "occurredAt": "%s",
                 "correlationId": "%s", "caseId": "%s", "payload": %s}
                """.formatted(eventId, type, Instant.now(), UUID.randomUUID(), documentId, payload);
        EventContract.assertValid(event);
        rabbit.convertAndSend(Topology.EXCHANGE, Topology.routingKey(type), event);
    }

    protected static String ocrResult(UUID documentId, String number, String expiryDate, double confidence) {
        return JsonMapper.shared().writeValueAsString(Map.of(
                "documentId", documentId,
                "fields", new DocumentOcrCompleted.Fields(number, null,
                        expiryDate == null ? null : LocalDate.parse(expiryDate)),
                "confidence", confidence,
                "textBlockCount", 4));
    }

    protected static long storedFileCount() {
        try (Stream<Path> files = Files.list(STORAGE_ROOT)) {
            return files.count();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path createStorageRoot() {
        try {
            return Files.createTempDirectory("kyc-storage");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}

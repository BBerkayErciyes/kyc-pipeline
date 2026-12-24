package core_backend.support;

import core_backend.outbox.OutboxEventRepository;
import core_backend.repository.KycDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.stream.Stream;

/**
 * Runs the application against real PostgreSQL and RabbitMQ containers. All subclasses share
 * the containers and one application context, so tests must only look at their own documents.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.outbox.poll-interval=100ms",
        "resilience4j.circuitbreaker.instances.rabbitmqBreaker.waitDurationInOpenState=1s"})
public abstract class IntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    protected static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");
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
    void createUser() {
        api = new ApiClient(port);
        token = api.registerUser();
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

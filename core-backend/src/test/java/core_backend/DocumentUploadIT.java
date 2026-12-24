package core_backend;

import core_backend.config.RabbitMQConfig;
import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.repository.KycDocumentRepository;
import core_backend.support.ApiClient;
import core_backend.support.PostgresTest;
import core_backend.support.TestImages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DocumentUploadIT extends PostgresTest {

    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");

    static {
        RABBIT.start();
    }

    @DynamicPropertySource
    static void rabbitProperties(DynamicPropertyRegistry registry) {
        registry.add("RABBITMQ_URL", () -> "amqp://%s:%s@%s:%d".formatted(RABBIT.getAdminUsername(),
                RABBIT.getAdminPassword(), RABBIT.getHost(), RABBIT.getAmqpPort()));
    }

    @LocalServerPort
    int port;
    @Autowired
    KycDocumentRepository documents;
    @Autowired
    RabbitTemplate rabbit;
    @Autowired
    RabbitAdmin rabbitAdmin;

    private ApiClient api;
    private String token;

    @BeforeEach
    void setUp() {
        api = new ApiClient(port);
        token = api.registerUser();
        documents.deleteAll();
        rabbitAdmin.purgeQueue(RabbitMQConfig.REQUEST_QUEUE);
    }

    @Test
    void storesAndQueuesValidImage() throws Exception {
        byte[] image = TestImages.png();

        ResponseEntity<Map<String, Object>> response = api.upload(token, "../../evil name.exe", image);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).containsEntry("status", "PENDING");
        KycDocument saved = documents.findById(UUID.fromString((String) response.getBody().get("documentId"))).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(DocumentStatus.PENDING);

        Path stored = Path.of(saved.getFilePath());
        assertThat(stored.getParent()).isEqualTo(STORAGE_ROOT);
        assertThat(stored.getFileName().toString()).matches("[0-9a-f-]{36}\\.png");
        assertThat(Files.readAllBytes(stored)).isEqualTo(image);

        Message message = rabbit.receive(RabbitMQConfig.REQUEST_QUEUE, 5000);
        assertThat(message).isNotNull();
        Map<?, ?> payload = JsonMapper.shared()
                .readValue(new String(message.getBody(), StandardCharsets.UTF_8), Map.class);
        assertThat(payload).isEqualTo(Map.of(
                "documentId", saved.getId().toString(),
                "filePath", saved.getFilePath()));
    }

    @Test
    void rejectsInvalidTypeEvenWithImageExtension() {
        ResponseEntity<Map<String, Object>> response =
                api.upload(token, "id.png", "not an image".getBytes(StandardCharsets.UTF_8));

        assertThat(response.getStatusCode().value()).isEqualTo(415);
        assertNothingSavedOrQueued();
    }

    @Test
    void rejectsTooLargeFile() {
        ResponseEntity<Map<String, Object>> response = api.upload(token, "id.png", new byte[10 * 1024 * 1024 + 1]);

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertNothingSavedOrQueued();
    }

    private void assertNothingSavedOrQueued() {
        assertThat(documents.count()).isZero();
        assertThat(rabbit.receive(RabbitMQConfig.REQUEST_QUEUE)).isNull();
    }
}

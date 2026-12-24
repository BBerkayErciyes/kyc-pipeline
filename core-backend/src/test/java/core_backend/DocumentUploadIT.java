package core_backend;

import core_backend.config.RabbitMQConfig;
import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.support.IntegrationTest;
import core_backend.support.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentUploadIT extends IntegrationTest {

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
        assertRejected(415, "not an image".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void rejectsTooLargeFile() {
        assertRejected(413, new byte[10 * 1024 * 1024 + 1]);
    }

    private void assertRejected(int status, byte[] content) {
        long rows = documents.count();
        long events = outbox.count();
        long files = storedFileCount();

        assertThat(api.upload(token, "id.png", content).getStatusCode().value()).isEqualTo(status);

        assertThat(documents.count()).isEqualTo(rows);
        assertThat(outbox.count()).isEqualTo(events);
        assertThat(storedFileCount()).isEqualTo(files);
    }
}

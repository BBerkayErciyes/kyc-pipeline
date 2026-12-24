package core_backend;

import core_backend.entity.DocumentStatus;
import core_backend.support.EventContract;
import core_backend.support.IntegrationTest;
import core_backend.support.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
        UUID id = UUID.fromString((String) response.getBody().get("documentId"));

        JsonNode event = awaitRequest(id);
        EventContract.assertValid(event.toString());
        assertThat(event.get("eventType").asString()).isEqualTo("DocumentOcrRequested");

        String storageKey = event.get("payload").get("storageKey").asString();
        assertThat(documents.findById(id).orElseThrow().getStorageKey()).isEqualTo(storageKey);
        assertThat(storageKey).matches("[0-9a-f-]{36}\\.png");
        assertThat(Files.readAllBytes(STORAGE_ROOT.resolve(storageKey))).isEqualTo(image);
        awaitStatus(id, DocumentStatus.PROCESSING);

        // Timestamps carry a zone, so browsers in any zone show the right time.
        assertThat(api.get(token, "/kyc/my-documents", String.class).getBody())
                .containsPattern("\"createdAt\":\"[0-9T:.-]+Z\"");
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

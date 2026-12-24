package core_backend;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.entity.Role;
import core_backend.entity.User;
import core_backend.repository.UserRepository;
import core_backend.review.ReviewService;
import core_backend.support.IntegrationTest;
import core_backend.support.TestImages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ManualReviewIT extends IntegrationTest {

    @Autowired
    UserRepository users;
    @Autowired
    ReviewService reviewService;
    @Autowired
    JdbcClient jdbc;

    private String adminToken;
    private User admin;

    @BeforeEach
    void createAdmin() {
        String email = "admin-" + UUID.randomUUID() + "@example.com";
        adminToken = api.registerUser(email);
        admin = users.findByEmail(email).orElseThrow();
        admin.setRole(Role.ADMIN);
        admin = users.save(admin);
    }

    @Test
    void adminResolvesReview() {
        UUID id = documentInReview(token);

        assertThat(api.get(adminToken, "/reviews", String.class).getBody()).contains(id.toString(), "LOW_CONFIDENCE");
        assertThat(api.get(adminToken, "/reviews/" + id, String.class).getBody()).contains("LOW_CONFIDENCE", "0.2");
        assertThat(api.get(adminToken, "/reviews/" + id + "/image", byte[].class).getBody()).isEqualTo(TestImages.png());
        assertThat(resolve(adminToken, id, "VERIFIED", "Readable to a person")).isEqualTo(204);

        KycDocument document = documents.findById(id).orElseThrow();
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.VERIFIED);
        assertThat(document.getReviewedBy()).isEqualTo(admin.getId());
        assertThat(document.getReviewNote()).isEqualTo("Readable to a person");

        // A decision is final.
        assertThat(resolve(adminToken, id, "REJECTED", "Changed my mind")).isEqualTo(409);
        assertThat(api.get(adminToken, "/reviews/" + id, String.class).getStatusCode().value()).isEqualTo(409);
        assertThat(api.get(adminToken, "/reviews/" + id + "/image", String.class).getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void rejectsInvalidResolutions() {
        UUID id = documentInReview(token);

        assertThat(resolve(adminToken, id, "PENDING", "x")).isEqualTo(400);
        assertThat(resolve(adminToken, id, "VERIFIED", " ")).isEqualTo(400);
        assertThat(resolve(adminToken, UUID.randomUUID(), "VERIFIED", "x")).isEqualTo(404);
    }

    @Test
    void reviewersCannotDecideOnTheirOwnDocument() {
        UUID id = documentInReview(adminToken);
        assertThat(resolve(adminToken, id, "VERIFIED", "It is me")).isEqualTo(409);
    }

    @Test
    void usersCannotReview() {
        UUID id = documentInReview(token);

        assertThat(api.get(token, "/reviews", String.class).getStatusCode().value()).isEqualTo(403);
        assertThat(resolve(token, id, "VERIFIED", "x")).isEqualTo(403);
        // The applicant sees the state, but no internal details.
        assertThat(api.get(token, "/kyc/my-documents", String.class).getBody())
                .contains("MANUAL_REVIEW").doesNotContain("storageKey", "reviewNote");
    }

    @Test
    void stuckDocumentIsEscalated() {
        UUID stuck = uploadAndAwaitProcessing();
        UUID fresh = uploadAndAwaitProcessing();
        jdbc.sql("UPDATE kyc_documents SET updated_at = ? WHERE id = ?")
                .params(Timestamp.from(Instant.now().minusSeconds(31 * 60)), stuck).update();

        reviewService.escalateStuckDocuments();

        KycDocument escalated = documents.findById(stuck).orElseThrow();
        assertThat(escalated.getStatus()).isEqualTo(DocumentStatus.MANUAL_REVIEW);
        assertThat(escalated.getRejectionReason()).isEqualTo("PROCESSING_TIMEOUT");
        assertThat(documents.findById(fresh).orElseThrow().getStatus()).isEqualTo(DocumentStatus.PROCESSING);
    }

    @Test
    void adminReadsBacklogMetrics() {
        for (String metric : new String[]{"kyc.outbox.unsent", "kyc.documents.open"}) {
            assertThat(api.getAbsolute(adminToken, "/actuator/metrics/" + metric, String.class).getStatusCode().value())
                    .as(metric).isEqualTo(200);
        }
    }

    private UUID documentInReview(String ownerToken) {
        token = ownerToken;
        UUID id = uploadAndAwaitProcessing();
        publishAsWorker(UUID.randomUUID(), "DocumentOcrCompleted", id, ocrResult(id, null, null, 0.2));
        awaitStatus(id, DocumentStatus.MANUAL_REVIEW);
        return id;
    }

    private int resolve(String reviewerToken, UUID id, String outcome, String note) {
        return api.post(reviewerToken, "/reviews/" + id + "/resolution", Map.of("outcome", outcome, "note", note))
                .getStatusCode().value();
    }
}

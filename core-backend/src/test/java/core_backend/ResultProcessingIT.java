package core_backend;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.messaging.Topology;
import core_backend.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class ResultProcessingIT extends IntegrationTest {

    /** A widely used dummy number that satisfies the checksum. */
    private static final String SYNTHETIC_ID = "10000000146";

    @Autowired
    JdbcClient jdbc;

    @Test
    void goodResultVerifiesDocument() {
        UUID id = uploadAndAwaitProcessing();

        publishAsWorker(UUID.randomUUID(), "DocumentOcrCompleted", id, ocrResult(id, SYNTHETIC_ID, "2099-01-31", 0.95));

        KycDocument document = awaitStatus(id, DocumentStatus.VERIFIED);
        assertThat(document.getExtractedData()).containsEntry("documentNumber", SYNTHETIC_ID)
                .containsEntry("expiryDate", "2099-01-31");
        assertThat(document.getRejectionReason()).isNull();
    }

    @Test
    void duplicateEventIsHandledOnce() {
        UUID id = uploadAndAwaitProcessing();
        UUID eventId = UUID.randomUUID();
        String payload = ocrResult(id, SYNTHETIC_ID, "2099-01-31", 0.95);

        publishAsWorker(eventId, "DocumentOcrCompleted", id, payload);
        publishAsWorker(eventId, "DocumentOcrCompleted", id, payload);
        // The queue has one consumer, so the duplicate was handled once this later event is done.
        UUID last = uploadAndAwaitProcessing();
        publishAsWorker(UUID.randomUUID(), "DocumentOcrCompleted", last, ocrResult(last, SYNTHETIC_ID, "2099-01-31", 0.95));
        awaitStatus(last, DocumentStatus.VERIFIED);

        verify(decisionService, times(1)).decide(argThat(r -> r != null && r.documentId().equals(id)), any());
    }

    @Test
    void lateResultDoesNotChangeFinalDecision() {
        UUID id = uploadAndAwaitProcessing();
        publishAsWorker(UUID.randomUUID(), "DocumentOcrCompleted", id, ocrResult(id, SYNTHETIC_ID, "2001-01-31", 0.95));
        awaitStatus(id, DocumentStatus.REJECTED);

        UUID lateEvent = UUID.randomUUID();
        publishAsWorker(lateEvent, "DocumentOcrCompleted", id, ocrResult(id, SYNTHETIC_ID, "2099-01-31", 0.95));
        await().atMost(Duration.ofSeconds(10)).until(() -> isProcessed(lateEvent));

        assertThat(documents.findById(id).orElseThrow().getStatus()).isEqualTo(DocumentStatus.REJECTED);
    }

    @Test
    void processingFailureLeadsToManualReview() {
        UUID id = uploadAndAwaitProcessing();

        publishAsWorker(UUID.randomUUID(), "ProcessingFailed", id, """
                {"documentId": "%s", "step": "OCR", "reason": "RETRIES_EXHAUSTED", "attempts": 5}""".formatted(id));

        assertThat(awaitStatus(id, DocumentStatus.MANUAL_REVIEW).getRejectionReason()).isEqualTo("RETRIES_EXHAUSTED");
    }

    @Test
    void temporaryErrorIsRetried() {
        UUID id = uploadAndAwaitProcessing();
        doThrow(new IllegalStateException("temporary")).doThrow(new IllegalStateException("temporary")).doCallRealMethod()
                .when(decisionService).decide(argThat(r -> r != null && r.documentId().equals(id)), any());

        publishAsWorker(UUID.randomUUID(), "DocumentOcrCompleted", id, ocrResult(id, SYNTHETIC_ID, "2099-01-31", 0.95));

        awaitStatus(id, DocumentStatus.VERIFIED);
    }

    @Test
    void messageIsDeadLetteredAfterLastRetryAndLeavesNoTrace() {
        UUID id = uploadAndAwaitProcessing();
        UUID eventId = UUID.randomUUID();
        doThrow(new IllegalStateException("always")).when(decisionService)
                .decide(argThat(r -> r != null && r.documentId().equals(id)), any());

        publishAsWorker(eventId, "DocumentOcrCompleted", id, ocrResult(id, SYNTHETIC_ID, "2099-01-31", 0.95));

        assertThat(awaitDeadLetter()).contains(eventId.toString());
        assertThat(documents.findById(id).orElseThrow().getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        // The failed transactions were rolled back, so the message could be replayed.
        assertThat(isProcessed(eventId)).isFalse();
    }

    @Test
    void malformedMessageIsDeadLetteredWithoutRetry() {
        rabbit.convertAndSend(Topology.EXCHANGE, Topology.routingKey("DocumentOcrCompleted"), "{\"eventId\": 1}");
        assertThat(awaitDeadLetter()).isEqualTo("{\"eventId\": 1}");
    }

    private String awaitDeadLetter() {
        Message message = rabbit.receive(Topology.deadLetterQueue(Topology.OCR_COMPLETED_QUEUE), 10_000);
        assertThat(message).isNotNull();
        return new String(message.getBody(), StandardCharsets.UTF_8);
    }

    private boolean isProcessed(UUID eventId) {
        return jdbc.sql("SELECT count(*) FROM processed_events WHERE event_id = ?").param(eventId)
                .query(Long.class).single() == 1;
    }
}

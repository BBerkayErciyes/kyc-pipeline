package core_backend.service;

import core_backend.decision.Decision;
import core_backend.decision.DecisionService;
import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.messaging.DocumentOcrCompleted;
import core_backend.messaging.DocumentOcrRequested;
import core_backend.messaging.EventConsumer;
import core_backend.messaging.PermanentEventException;
import core_backend.messaging.ProcessingFailed;
import core_backend.messaging.Topology;
import core_backend.outbox.OutboxEventSent;
import core_backend.repository.KycDocumentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/** Applies processing events to documents. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentEventHandler {

    private final EventConsumer consumer;
    private final KycDocumentRepository documents;
    private final DecisionService decisionService;
    private final JsonMapper jsonMapper;
    private final MeterRegistry metrics;

    @EventListener
    public void onEventSent(OutboxEventSent event) {
        if (event.type().equals(DocumentOcrRequested.class.getSimpleName())) {
            documents.markProcessing(event.aggregateId(), LocalDateTime.now());
        }
    }

    @RabbitListener(queues = Topology.OCR_COMPLETED_QUEUE)
    public void onOcrCompleted(Message message) {
        consumer.consume(message, DocumentOcrCompleted.class, this::applyResult);
    }

    @RabbitListener(queues = Topology.PROCESSING_FAILED_QUEUE)
    public void onProcessingFailed(Message message) {
        consumer.consume(message, ProcessingFailed.class, event -> {
            KycDocument document = findForUpdate(event.documentId());
            decide(document, new Decision(DocumentStatus.MANUAL_REVIEW, event.reason()));
        });
    }

    private void applyResult(DocumentOcrCompleted result) {
        KycDocument document = findForUpdate(result.documentId());
        Decision decision = decisionService.decide(result, LocalDate.now());
        if (decide(document, decision)) {
            Map<String, Object> data = jsonMapper.convertValue(result.fields(), new TypeReference<>() {
            });
            data.put("confidence", result.confidence());
            document.setExtractedData(data);
        }
    }

    /** Returns false if the document was already decided or escalated, for example by the timeout. */
    private boolean decide(KycDocument document, Decision decision) {
        if (!document.getStatus().isAwaitingResult()) {
            log.warn("Ignoring late event for document {} in state {}", document.getId(), document.getStatus());
            return false;
        }
        document.moveTo(decision.outcome(), decision.reason());
        metrics.timer("kyc.document.processing", "outcome", decision.outcome().name())
                .record(Duration.between(document.getCreatedAt(), LocalDateTime.now()));
        log.info("Document {} is now {} ({})", document.getId(), decision.outcome(), decision.reason());
        return true;
    }

    private KycDocument findForUpdate(UUID id) {
        return documents.findForUpdate(id)
                .orElseThrow(() -> new PermanentEventException("unknown document " + id));
    }
}

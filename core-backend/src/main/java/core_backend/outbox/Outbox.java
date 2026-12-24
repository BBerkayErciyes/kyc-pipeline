package core_backend.outbox;

import core_backend.messaging.EventEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Entry point for publishing events. The relay delivers them later. */
@Component
@RequiredArgsConstructor
public class Outbox {

    private final OutboxEventRepository events;
    private final JsonMapper jsonMapper;

    /** Adds an event to the caller's transaction. The event type is the payload's class name. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(UUID caseId, UUID correlationId, Object payload) {
        String type = payload.getClass().getSimpleName();
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(), type, EventEnvelope.VERSION,
                Instant.now().truncatedTo(ChronoUnit.MILLIS), correlationId, caseId, jsonMapper.valueToTree(payload));
        events.save(new OutboxEvent(envelope.eventId(), caseId, type, jsonMapper.writeValueAsString(envelope)));
    }
}

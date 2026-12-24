package core_backend.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

/**
 * Runs an event handler exactly once per eventId, with delayed retries and a dead-letter queue.
 *
 * <p>The listener container acks the message when {@link #consume} returns. If moving a failed
 * message to its next queue also fails, the exception propagates and the broker redelivers.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventConsumer {

    private final JsonMapper jsonMapper;
    private final TransactionTemplate transaction;
    private final ProcessedEvents processedEvents;
    private final ConfirmingPublisher publisher;
    private final MessagingProperties properties;

    public <T> void consume(Message message, Class<T> payloadType, Consumer<T> handler) {
        String queue = message.getMessageProperties().getConsumerQueue();
        Integer header = message.getMessageProperties().getHeader(ConfirmingPublisher.ATTEMPT_HEADER);
        int attempt = header == null ? 1 : header;
        try {
            EventEnvelope event = parseEnvelope(message.getBody(), payloadType.getSimpleName());
            MDC.put("correlationId", event.correlationId().toString());
            handleOnce(event, parsePayload(event, payloadType), handler);
        } catch (PermanentEventException e) {
            log.error("Dead-lettering message from {}: {}", queue, e.getMessage());
            deadLetter(queue, message, attempt);
        } catch (RuntimeException e) {
            retryOrDeadLetter(queue, message, attempt, e);
        } finally {
            MDC.remove("correlationId");
        }
    }

    private <T> void handleOnce(EventEnvelope event, T payload, Consumer<T> handler) {
        transaction.executeWithoutResult(status -> {
            if (processedEvents.markProcessed(event.eventId())) {
                handler.accept(payload);
            } else {
                log.info("Skipping duplicate event {}", event.eventId());
            }
        });
    }

    private EventEnvelope parseEnvelope(byte[] body, String expectedType) {
        EventEnvelope event;
        try {
            event = jsonMapper.readValue(body, EventEnvelope.class);
        } catch (JacksonException e) {
            throw new PermanentEventException("malformed event", e);
        }
        if (event == null || event.eventVersion() != EventEnvelope.VERSION || !expectedType.equals(event.eventType())) {
            throw new PermanentEventException("unexpected event type or version");
        }
        return event;
    }

    private <T> T parsePayload(EventEnvelope event, Class<T> type) {
        try {
            return jsonMapper.treeToValue(event.payload(), type);
        } catch (JacksonException e) {
            throw new PermanentEventException("malformed payload in event " + event.eventId(), e);
        }
    }

    private void retryOrDeadLetter(String queue, Message message, int attempt, RuntimeException cause) {
        List<Duration> delays = properties.retryDelays();
        if (attempt > delays.size()) {
            log.error("Giving up on message from {} after {} attempts", queue, attempt, cause);
            deadLetter(queue, message, attempt);
            return;
        }
        Duration delay = delays.get(attempt - 1);
        log.warn("Attempt {} on message from {} failed, retrying in {}", attempt, queue, delay, cause);
        publisher.send("", Topology.retryQueue(queue, delay), message.getBody(), attempt + 1);
    }

    private void deadLetter(String queue, Message message, int attempt) {
        publisher.send("", Topology.deadLetterQueue(queue), message.getBody(), attempt);
    }
}

package core_backend.outbox;

import core_backend.messaging.UnroutableMessageException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Moves events from the outbox to the broker, at least once: if the application stops
 * between the confirm and the commit, the event is published again.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private static final int BATCH_SIZE = 50;

    private final OutboxEventRepository events;
    private final OutboxPublisher publisher;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher applicationEvents;

    @Value("${app.outbox.retention}")
    private Duration retention;

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval}")
    public void publishPending() {
        boolean more = true;
        while (more) {
            more = Boolean.TRUE.equals(transaction.execute(status -> publishBatch()));
        }
    }

    @Scheduled(cron = "${app.cleanup-cron}")
    public void deleteOldEvents() {
        Integer deleted = transaction.execute(status -> events.deleteSentBefore(LocalDateTime.now().minus(retention)));
        log.info("Deleted {} sent outbox events", deleted);
    }

    /** Returns true if a full batch was sent, so there may be more to do right away. */
    private boolean publishBatch() {
        List<OutboxEvent> batch = events.lockUnsent(BATCH_SIZE);
        boolean allSent = true;
        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event);
                event.markSent();
                applicationEvents.publishEvent(new OutboxEventSent(event.getType(), event.getAggregateId()));
            } catch (UnroutableMessageException e) {
                log.warn("Event {} not published: {}", event.getId(), e.getMessage());
                event.markFailed();
                allSent = false;
            } catch (CallNotPermittedException e) {
                return false;
            } catch (AmqpException e) {
                // The broker is in trouble, so the rest of the batch would fail too.
                log.warn("Event {} not published: {}", event.getId(), e.toString());
                event.markFailed();
                return false;
            }
        }
        return allSent && batch.size() == BATCH_SIZE;
    }
}

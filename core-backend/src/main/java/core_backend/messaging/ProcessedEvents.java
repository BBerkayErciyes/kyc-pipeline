package core_backend.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/** Remembers handled events, so that a redelivered event has no second effect. */
@Component
@RequiredArgsConstructor
public class ProcessedEvents {

    private final JdbcClient jdbc;

    @Value("${app.messaging.processed-events-retention}")
    private Duration retention;

    /**
     * Records the event in the caller's transaction. A concurrent duplicate waits here until
     * the first transaction ends.
     *
     * @return false if the event was handled before
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markProcessed(UUID eventId) {
        return jdbc.sql("""
                        INSERT INTO processed_events (event_id, processed_at) VALUES (:id, :now)
                        ON CONFLICT DO NOTHING
                        """)
                .param("id", eventId).param("now", LocalDateTime.now())
                .update() == 1;
    }

    @Scheduled(cron = "${app.cleanup-cron}")
    @Transactional
    public void deleteOld() {
        jdbc.sql("DELETE FROM processed_events WHERE processed_at < :cutoff")
                .param("cutoff", LocalDateTime.now().minus(retention))
                .update();
    }
}

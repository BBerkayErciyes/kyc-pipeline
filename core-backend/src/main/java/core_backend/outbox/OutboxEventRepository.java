package core_backend.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Locks the next unsent events. SKIP LOCKED lets several application instances relay
     * at the same time. Rows that failed before come last, so they cannot block the others.
     */
    @Query(nativeQuery = true, value = """
            SELECT * FROM outbox_events
            WHERE sent_at IS NULL
            ORDER BY attempts, created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """)
    List<OutboxEvent> lockUnsent(int limit);

    long countBySentAtIsNull();

    @Modifying
    @Query("delete from OutboxEvent e where e.sentAt < :cutoff")
    int deleteSentBefore(LocalDateTime cutoff);
}

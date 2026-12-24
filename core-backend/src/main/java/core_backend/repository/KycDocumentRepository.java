package core_backend.repository;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface KycDocumentRepository extends JpaRepository<KycDocument, UUID> {

    List<KycDocument> findByUserId(UUID userId);

    List<KycDocument> findTop50ByStatusOrderByCreatedAt(DocumentStatus status);

    long countByStatus(DocumentStatus status);

    /** Locks the row, so that concurrent state changes of one document run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from KycDocument d where d.id = :id")
    Optional<KycDocument> findForUpdate(UUID id);

    @Modifying
    @Query("""
            update KycDocument d set d.status = PROCESSING, d.updatedAt = :now
            where d.id = :id and d.status = PENDING
            """)
    int markProcessing(UUID id, LocalDateTime now);

    @Modifying
    @Query("""
            update KycDocument d set d.status = MANUAL_REVIEW, d.rejectionReason = :reason, d.updatedAt = :now
            where d.status in (PENDING, PROCESSING) and coalesce(d.updatedAt, d.createdAt) < :cutoff
            """)
    int escalateStuck(LocalDateTime cutoff, String reason, LocalDateTime now);
}

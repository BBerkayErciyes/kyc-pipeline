package core_backend.repository;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface KycDocumentRepository extends JpaRepository<KycDocument, UUID> {
    
    List<KycDocument> findByUserId(UUID userId);
    
    List<KycDocument> findByStatus(DocumentStatus status);
}
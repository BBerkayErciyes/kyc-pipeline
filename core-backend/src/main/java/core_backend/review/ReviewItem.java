package core_backend.review;

import core_backend.entity.KycDocument;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

public record ReviewItem(UUID documentId, String reason, Map<String, Object> extractedData, LocalDateTime createdAt) {

    static ReviewItem of(KycDocument document) {
        return new ReviewItem(document.getId(), document.getRejectionReason(),
                document.getExtractedData(), document.getCreatedAt());
    }
}

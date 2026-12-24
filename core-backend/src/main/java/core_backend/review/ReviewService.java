package core_backend.review;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.entity.User;
import core_backend.exception.ConflictException;
import core_backend.exception.ResourceNotFoundException;
import core_backend.repository.KycDocumentRepository;
import core_backend.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewService {

    private final KycDocumentRepository documents;
    private final StorageService storageService;

    @Value("${app.review.stuck-timeout}")
    private Duration stuckTimeout;

    public List<ReviewItem> openReviews() {
        return documents.findTop50ByStatusOrderByCreatedAt(DocumentStatus.MANUAL_REVIEW).stream()
                .map(ReviewItem::of)
                .toList();
    }

    public ReviewItem openReview(UUID documentId) {
        return ReviewItem.of(findOpenReview(documentId));
    }

    public byte[] image(UUID documentId) {
        return storageService.load(findOpenReview(documentId).getStorageKey());
    }

    @Transactional
    public void resolve(UUID documentId, ResolutionRequest request, User reviewer) {
        KycDocument document = documents.findForUpdate(documentId).orElseThrow(ReviewService::notFound);
        requireOpenReview(document);
        if (document.getUser().getId().equals(reviewer.getId())) {
            throw new ConflictException("Reviewers cannot decide on their own documents");
        }
        // Keep the automatic reason for a rejection, so the history stays visible.
        document.moveTo(request.outcome().toStatus(),
                request.outcome() == ReviewOutcome.REJECTED ? document.getRejectionReason() : null);
        document.setReviewedBy(reviewer.getId());
        document.setReviewedAt(Instant.now());
        document.setReviewNote(request.note());
        log.info("Document {} resolved as {} by reviewer {}", documentId, request.outcome(), reviewer.getId());
    }

    /** Safety net for documents whose events were lost or dead-lettered. */
    @Scheduled(fixedDelayString = "${app.review.stuck-check-interval}")
    @Transactional
    public void escalateStuckDocuments() {
        Instant now = Instant.now();
        int escalated = documents.escalateStuck(now.minus(stuckTimeout), "PROCESSING_TIMEOUT", now);
        if (escalated > 0) {
            log.warn("Moved {} stuck documents to manual review", escalated);
        }
    }

    private KycDocument findOpenReview(UUID documentId) {
        KycDocument document = documents.findById(documentId).orElseThrow(ReviewService::notFound);
        requireOpenReview(document);
        return document;
    }

    private static void requireOpenReview(KycDocument document) {
        if (document.getStatus() != DocumentStatus.MANUAL_REVIEW) {
            throw new ConflictException("Document is not in manual review");
        }
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Document not found");
    }
}

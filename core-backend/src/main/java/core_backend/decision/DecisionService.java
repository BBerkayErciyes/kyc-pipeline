package core_backend.decision;

import core_backend.entity.DocumentStatus;
import core_backend.messaging.DocumentOcrCompleted;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * Turns an OCR result into a decision. A document is only verified or rejected automatically
 * if the text was read reliably. Everything unclear goes to a reviewer.
 */
@Service
public class DecisionService {

    private final double minConfidence;

    public DecisionService(@Value("${app.decision.min-confidence}") double minConfidence) {
        this.minConfidence = minConfidence;
    }

    public Decision decide(DocumentOcrCompleted result, LocalDate today) {
        DocumentOcrCompleted.Fields fields = result.fields();
        if (result.confidence() < minConfidence) {
            return new Decision(DocumentStatus.MANUAL_REVIEW, "LOW_CONFIDENCE");
        }
        if (fields.documentNumber() == null) {
            return new Decision(DocumentStatus.REJECTED, "NO_DOCUMENT_NUMBER");
        }
        if (fields.expiryDate() != null && fields.expiryDate().isBefore(today)) {
            return new Decision(DocumentStatus.REJECTED, "DOCUMENT_EXPIRED");
        }
        if (!NationalId.isValid(fields.documentNumber())) {
            // More likely a misread digit than a forged card, so a person decides.
            return new Decision(DocumentStatus.MANUAL_REVIEW, "INVALID_CHECKSUM");
        }
        if (fields.expiryDate() == null) {
            return new Decision(DocumentStatus.MANUAL_REVIEW, "EXPIRY_DATE_NOT_FOUND");
        }
        return new Decision(DocumentStatus.VERIFIED, null);
    }
}

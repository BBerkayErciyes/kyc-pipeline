package core_backend.entity;

import java.util.Set;

/** Document states and the transitions between them. VERIFIED and REJECTED are final. */
public enum DocumentStatus {
    PENDING, PROCESSING, MANUAL_REVIEW, VERIFIED, REJECTED;

    public boolean canMoveTo(DocumentStatus next) {
        return switch (this) {
            // A result may overtake the relay's own PROCESSING update, so PENDING can also be decided.
            case PENDING -> next != PENDING;
            case PROCESSING -> Set.of(MANUAL_REVIEW, VERIFIED, REJECTED).contains(next);
            case MANUAL_REVIEW -> Set.of(VERIFIED, REJECTED).contains(next);
            case VERIFIED, REJECTED -> false;
        };
    }

    public boolean isAwaitingResult() {
        return this == PENDING || this == PROCESSING;
    }
}

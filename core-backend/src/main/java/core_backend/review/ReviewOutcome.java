package core_backend.review;

import core_backend.entity.DocumentStatus;

/** The two states a reviewer can choose. */
public enum ReviewOutcome {
    VERIFIED, REJECTED;

    DocumentStatus toStatus() {
        return DocumentStatus.valueOf(name());
    }
}

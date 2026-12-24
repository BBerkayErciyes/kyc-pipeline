package core_backend.messaging;

import java.util.Objects;
import java.util.UUID;

public record ProcessingFailed(UUID documentId, String step, String reason, int attempts) {

    public ProcessingFailed {
        Objects.requireNonNull(documentId, "documentId");
        Objects.requireNonNull(reason, "reason");
    }
}

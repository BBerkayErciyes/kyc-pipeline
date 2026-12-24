package core_backend.messaging;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public record DocumentOcrCompleted(UUID documentId, Fields fields, double confidence, int textBlockCount) {

    public DocumentOcrCompleted {
        Objects.requireNonNull(documentId, "documentId");
        Objects.requireNonNull(fields, "fields");
    }

    /** Each field is null if the worker could not find it. */
    public record Fields(String documentNumber, LocalDate dateOfBirth, LocalDate expiryDate) {
    }
}

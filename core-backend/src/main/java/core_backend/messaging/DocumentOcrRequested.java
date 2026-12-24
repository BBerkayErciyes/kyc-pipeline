package core_backend.messaging;

import java.util.UUID;

public record DocumentOcrRequested(UUID documentId, String storageKey, String documentType) {

    public static final String ID_CARD = "ID_CARD";
}

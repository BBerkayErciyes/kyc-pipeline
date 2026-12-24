package core_backend.decision;

import core_backend.entity.DocumentStatus;

/** The reason is null for a verified document. */
public record Decision(DocumentStatus outcome, String reason) {
}

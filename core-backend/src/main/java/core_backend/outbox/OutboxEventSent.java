package core_backend.outbox;

import java.util.UUID;

/** Raised inside the relay's transaction after the broker confirmed an event. */
public record OutboxEventSent(String type, UUID aggregateId) {
}

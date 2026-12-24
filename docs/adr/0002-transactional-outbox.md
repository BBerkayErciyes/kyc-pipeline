# ADR 0002: Transactional outbox for publishing events

> **TARGET DESIGN, NOT YET IMPLEMENTED.** This describes where the system is heading. For what the code does today, see [architecture.md](../architecture.md).

- Status: Target design, not implemented.
- Date: 2026-12-24

## Context

A state change in PostgreSQL and a message to RabbitMQ cannot be committed atomically. Writing to the database and then publishing can lose the event if the process crashes in between. Publishing first can announce a change that then rolls back.

## Today

`KycDocumentService.uploadDocument` saves the row and then publishes directly, guarded by a circuit breaker. If the publish fails after the commit, the document stays `PENDING` forever (weakness 1 in [architecture.md](../architecture.md)).

## Decision

Write each outgoing event to an `outbox_events` table in the same database transaction as the state change. A relay process reads unpublished rows, publishes them to RabbitMQ with publisher confirms, and marks them published.

Consumers are idempotent. Each consumer records processed `eventId`s in a `processed_events` table, in the same transaction as its own side effects, and skips duplicates.

## Consequences

- Delivery is at-least-once. Duplicates are expected and handled by idempotent consumers, not avoided.
- No event is lost if the app crashes after commit, and no event exists for a rolled-back change.
- Adds latency (relay polling interval) and one more component to operate.
- The outbox table needs cleanup of old published rows.
- The Python worker follows the same rule for its own outputs: it deduplicates inputs by `eventId` and uses a deterministic result `eventId` derived from the request, so a re-run produces an identical, deduplicable event.

# ADR 0002: Transactional outbox for publishing events

- Status: Implemented
- Date: 2026-12-24

## Context

A state change in PostgreSQL and a message to RabbitMQ cannot be committed atomically. Writing to the database and then publishing can lose the event if the process crashes in between. Publishing first can announce a change that then rolls back.

## Decision

Write each outgoing event to an `outbox_events` table in the same database transaction as the state change. A relay process reads unpublished rows, publishes them to RabbitMQ with publisher confirms, and marks them published.

Details of the relay (`OutboxRelay`):

- It polls every second. Change data capture (Debezium) would cut the latency but needs Kafka Connect or a similar service to operate.
- `FOR UPDATE SKIP LOCKED` lets several application instances relay at the same time.
- Messages are published as mandatory. If no queue is bound, the broker returns the message and the row stays in the outbox.
- Rows that failed before are tried last, so one bad row cannot block the rest.
- The circuit breaker now wraps the relay's publish call. It stops the relay from waiting for a timeout on every poll during an outage. Unroutable messages do not count as failures, because the broker is healthy.

Consumers are idempotent. Each consumer records processed `eventId`s in a `processed_events` table, in the same transaction as its own side effects, and skips duplicates.

## Consequences

- Delivery is at-least-once. Duplicates are expected and handled by idempotent consumers, not avoided.
- No event is lost if the app crashes after commit, and no event exists for a rolled-back change.
- Adds latency (relay polling interval) and one more component to operate.
- The row locks and one database connection are held while a batch waits for its confirms. Batches are limited to 50 events and a confirm to 5 seconds.
- Old published rows are deleted every night after 7 days.
- The Python worker has no database. It gives each result an `eventId` derived from the request's `eventId`, so a re-run produces a duplicate that the backend recognises. It also remembers recent requests in memory, which only saves OCR work and is lost on restart.
- `processed_events` rows are kept for 30 days. A duplicate that arrives later is still stopped by the document's state, because decisions are final.

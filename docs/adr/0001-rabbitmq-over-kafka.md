# ADR 0001: RabbitMQ instead of Kafka

> **TARGET DESIGN, NOT YET IMPLEMENTED.** This describes where the system is heading. For what the code does today, see [architecture.md](../architecture.md).

- Status: Target design. RabbitMQ itself is in use today; the exchange, retry and DLQ topology below is not implemented.
- Date: 2026-12-24

## Context

The pipeline hands work to a Python worker (OCR today; face match is a possible later step) and receives results back. Work items are discrete tasks that need per-message acknowledgement, retry with delay, and a dead-letter destination. Volume is low and there is no requirement to replay history or run multiple independent stream processors.

## Today

A durable `kyc-document-request-queue` and `kyc-document-result-queue` on the default exchange. No retry queue, no DLQ, and the worker acks on every failure (see weaknesses in [architecture.md](../architecture.md)).

## Decision

Use RabbitMQ with a topic exchange, one queue per consuming module or worker, per-queue retry queues (TTL plus dead-letter back to the main queue) and a DLQ.

## Consequences

- Retry with delay and dead-lettering are built-in broker features, so they need little custom code.
- Task-queue semantics (ack/nack, per-message redelivery) fit the workload better than a partitioned log.
- Operationally light: one broker, easy to run in Docker Compose.
- No built-in long-term event log or replay. The audit trail lives in PostgreSQL (case state and the outbox table), not in the broker.
- Ordering is only guaranteed per queue with a single consumer. Consumers must therefore be idempotent and tolerate reordering (see `docs/events.md`).
- If the system ever needs high-throughput streaming or replay, this decision can be revisited. The outbox keeps producers independent of the broker.

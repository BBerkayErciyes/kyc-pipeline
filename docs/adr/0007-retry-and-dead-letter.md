# ADR 0007: Delayed retries through one queue per delay

- Status: Implemented
- Date: 2026-12-24

## Context

A failed message used to be acked and lost. Requeueing it at once would create a busy loop. RabbitMQ has no built-in delayed redelivery without a plugin.

## Decision

For each consumer queue `<consumer>.<eventType>`:

- One retry queue per delay, named `<queue>.retry.<milliseconds>`. A message waits there until its TTL expires and is then dead-lettered back to the main queue. The delays are 5 s, 30 s, 2 min and 10 min.
- One dead-letter queue, `<queue>.dlq`.
- The consumer moves a failed message itself: it publishes the message to the next queue, waits for the confirm, and then acks the original. The attempt number travels in the `x-attempt` header.
- Errors that cannot be fixed by waiting (invalid event, missing file, unreadable image) skip the retries.
- The main queue is a quorum queue with a delivery limit of 5. This covers messages that kill the process before it can react.
- Each service declares the queues it reads from. The publisher only knows the exchange.

The backend and the worker implement the same rules.

## Consequences

- A single retry queue with per-message TTLs was rejected. RabbitMQ only expires messages at the head of a queue, so a 10-minute message would block a 5-second one.
- `nack` without requeue was rejected for retries, because a queue has only one dead-letter target and could not choose between delays.
- If the consumer stops between publishing and acking, the message exists twice. Idempotent consumers handle that.
- Retried messages are overtaken by newer ones, so consumers must not rely on order.
- Changing a delay creates a new queue instead of a declaration conflict. The old, empty queue must be deleted by hand.
- Dead letters are kept until someone looks at them. There is no replay tool yet.

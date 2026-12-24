# ADR 0011: Integration tests against real infrastructure

- Status: Implemented
- Date: 2026-12-24

## Context

The risky parts of this system are transactions, locks, confirms, TTLs and dead-lettering. Mocks or an in-memory database would only confirm our own assumptions about them.

## Decision

- Testcontainers starts PostgreSQL and RabbitMQ for the integration tests of both services, in the versions used by `docker-compose.yml`.
- The outage test freezes the broker container, so connections hang as in a real network failure.
- Pure logic (decision rules, state transitions, extraction, upload validation) has fast unit tests.
- The worker's tests replace the OCR model with a function.
- GitHub Actions runs all of this on every push, and starts the Compose file once.

## Consequences

- Tests need Docker and take about a minute instead of seconds.
- All integration tests share one application context and one set of containers. That keeps them fast, but each test must only look at its own documents.
- EasyOCR itself is not covered by CI, because it needs PyTorch and model downloads. It was checked by hand with synthetic images.

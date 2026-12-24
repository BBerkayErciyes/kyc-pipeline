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
- The web application's tests render whole pages and answer their requests at the network level (MSW), so they cover routing, the API client and error handling together.
- One Playwright test runs against the complete Compose system with real OCR. It covers the main path: upload, automatic decision, manual review.
- GitHub Actions runs all of this on every push.

## Consequences

- Tests need Docker and take about a minute instead of seconds.
- All integration tests share one application context and one set of containers. That keeps them fast, but each test must only look at its own documents.
- The end-to-end job builds the worker image with PyTorch and is by far the slowest. There is only one such test on purpose. Details belong in the faster suites.
- OCR results depend on fonts and versions. The end-to-end test draws large, plain text so that small differences do not matter.

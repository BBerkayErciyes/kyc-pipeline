# ADR 0006: Fail the upload when the broker is unavailable

- Status: Implemented, to be superseded by [ADR 0002](0002-transactional-outbox.md)
- Date: 2026-12-24

## Context

The circuit breaker wrapped the whole upload, so a full disk or a database error also counted as a broker failure. Its fallback stored a placeholder row and returned 200. The breaker settings were indented under `spring.jpa` and were never applied.

## Decision

The circuit breaker covers only the publish call, in its own bean (`KycDocumentPublisher`). If publishing fails, the new row and file are deleted and the client gets 503.

## Consequences

- The client learns the truth and can retry safely. No document is stuck in `PENDING` because of an outage.
- Uploads are unavailable while the broker is down. The outbox removes this coupling.
- The cleanup is best effort. A crash between saving and publishing still leaves a `PENDING` row, which is the gap the outbox closes.

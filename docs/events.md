# Events

> **TARGET DESIGN, NOT YET IMPLEMENTED.** This describes where the system is heading. For what the code does today, see [architecture.md](architecture.md).

This is the planned event contract. Nothing here is implemented yet. Payloads are illustrative JSON and will be formalised (JSON Schema) in Phase 3.

## Relation to the current code

Today there is no "case" and no event envelope. The aggregate is a single `KycDocument` with status `PENDING`, `VERIFIED` or `REJECTED`, and the queues carry bare JSON (`documentId`, `filePath`). In this document a *case* is the future aggregate that groups a document and, later, a selfie. Until cases exist, read "case" as "document". State names match [architecture.md](architecture.md): `PENDING`, `PROCESSING`, `VERIFIED`, `REJECTED`, `MANUAL_REVIEW`. Face match and liveness are possible later steps, not part of the first implementation.

## Envelope

Every event shares one envelope. Delivery is at-least-once, so consumers must deduplicate on `eventId`.

```json
{
  "eventId": "6f1c2e0e-5b1d-4a0e-9a53-0d6a1f2b7c11",
  "eventType": "DocumentOcrRequested",
  "eventVersion": 1,
  "occurredAt": "2026-01-01T12:00:00Z",
  "correlationId": "c0a8012e-0000-4000-8000-000000000001",
  "caseId": "3b9a5c6e-2f0a-4d57-8f3c-9b1f0a7d1e42",
  "payload": {}
}
```

| Field | Notes |
| --- | --- |
| `eventId` | UUID, unique per event. Idempotency key. |
| `eventType` | Name from the catalogue below. Also the RabbitMQ routing key, prefixed `kyc.` (e.g. `kyc.DocumentOcrRequested`). |
| `eventVersion` | Integer, increased on breaking payload changes. |
| `occurredAt` | UTC, ISO 8601. |
| `correlationId` | Same for every event in one case's processing. |
| `caseId` | UUID of the KYC case. |

Documents are never embedded in events. Events carry a `storageKey` resolved through `StorageService` (a target abstraction; today the queue message carries a local `filePath`).

## Event catalogue

### CaseSubmitted
Emitted by `cases` when a case with its documents is accepted.

```json
{
  "applicantRef": "synthetic-0001",
  "documents": [
    { "documentId": "…", "kind": "ID_FRONT", "storageKey": "cases/…/id_front.jpg" },
    { "documentId": "…", "kind": "SELFIE",   "storageKey": "cases/…/selfie.jpg" }
  ]
}
```

### DocumentOcrRequested
Emitted by `cases`, consumed by the Python worker.

```json
{ "documentId": "…", "storageKey": "cases/…/id_front.jpg", "documentType": "ID_CARD" }
```

### DocumentOcrCompleted
Emitted by the worker.

```json
{
  "documentId": "…",
  "fields": { "fullName": "…", "dateOfBirth": "1990-01-31", "documentNumber": "…", "expiryDate": "2030-01-31" },
  "confidence": 0.93
}
```

### FaceMatchRequested
Emitted by `cases`, consumed by the worker.

```json
{ "idDocumentStorageKey": "cases/…/id_front.jpg", "selfieStorageKey": "cases/…/selfie.jpg" }
```

### FaceMatchCompleted
Emitted by the worker.

```json
{ "score": 0.88, "livenessPassed": true }
```

### ProcessingFailed
Emitted when a worker step exhausts its retries and lands in the DLQ, so the case does not stall.

```json
{ "step": "OCR", "reason": "RETRIES_EXHAUSTED", "attempts": 5 }
```

### CaseDecided
Emitted by `decision` once all required results are in, or a failure forces a fallback.

```json
{ "outcome": "VERIFIED", "reasons": ["OCR_CONFIDENCE_OK", "FACE_MATCH_OK"] }
```

`outcome` is one of `VERIFIED`, `REJECTED`, `MANUAL_REVIEW`.

### ManualReviewResolved
Emitted by `review` when a reviewer finishes a `MANUAL_REVIEW` case.

```json
{ "outcome": "REJECTED", "reviewerRef": "synthetic-reviewer-1", "note": "…" }
```

`outcome` is `VERIFIED` or `REJECTED` only.

## Case state transitions

```mermaid
stateDiagram-v2
    [*] --> PENDING: CaseSubmitted
    PENDING --> PROCESSING: OCR / face-match requested
    PENDING --> MANUAL_REVIEW: stuck beyond timeout
    PROCESSING --> PROCESSING: partial result received
    PROCESSING --> VERIFIED: CaseDecided(VERIFIED)
    PROCESSING --> REJECTED: CaseDecided(REJECTED)
    PROCESSING --> MANUAL_REVIEW: CaseDecided(MANUAL_REVIEW) or ProcessingFailed
    MANUAL_REVIEW --> VERIFIED: ManualReviewResolved(VERIFIED)
    MANUAL_REVIEW --> REJECTED: ManualReviewResolved(REJECTED)
    VERIFIED --> [*]
    REJECTED --> [*]
```

`VERIFIED` and `REJECTED` are terminal. A late or duplicate event arriving in a terminal state is ignored and logged. A `ProcessingFailed` event moves the case to `MANUAL_REVIEW` rather than failing it silently.

## Decision rules (initial, to be tuned)

Planned inputs: OCR confidence, document expiry, face-match score, liveness.

| Condition | Outcome |
| --- | --- |
| Document expired, or liveness failed | `REJECTED` |
| Face score and OCR confidence both above their thresholds | `VERIFIED` |
| Anything in between, or a processing failure | `MANUAL_REVIEW` |

Thresholds are configuration, not code constants.

## Delivery and reliability

- **Publishing:** transactional outbox, see [ADR 0002](adr/0002-transactional-outbox.md).
- **Consuming:** idempotent. Each consumer stores handled `eventId`s with its side effects in one transaction.
- **Retry:** failed messages go to a per-queue retry queue with TTL and return to the main queue. Planned backoff: 5 s, 30 s, 2 min, 10 min.
- **DLQ:** after the final attempt the message is dead-lettered and a `ProcessingFailed` event is emitted.
- **Ordering:** not assumed. State transitions are checked against the current state and out-of-order or duplicate events are ignored.
- **Routing:** topic exchange `kyc.events`. Queue names follow `<consumer>.<eventType>`, retry queues add `.retry`, dead-letter queues add `.dlq`.

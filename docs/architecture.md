# Architecture

This document describes the system **as it is today**, its known weaknesses, and the **target design**. The target design is not implemented yet.

## 1. Current flow

Components: `core-backend` (Spring Boot, PostgreSQL, JWT), RabbitMQ (CloudAMQP), `ai-service` (Python, EasyOCR).

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant API as core-backend (KycDocumentService)
    participant FS as Local disk (uploads/)
    participant DB as PostgreSQL
    participant MQ as RabbitMQ
    participant AI as ai-service (EasyOCR)
    participant L as RabbitMQResultListener

    C->>API: POST /api/v1/kyc/upload (JWT, multipart)
    API->>API: validate content (JPEG/PNG, max 10 MB)
    API->>FS: write <uuid>.<ext> through StorageService
    API->>DB: one transaction: INSERT kyc_documents (PENDING) + outbox_events
    API-->>C: 200 {documentId, status}
    API->>DB: relay locks unsent outbox_events
    API->>MQ: publish {documentId, filePath} to kyc-document-request-queue, wait for confirm
    API->>DB: mark event sent
    MQ->>AI: deliver (prefetch=1)
    AI->>FS: open filePath
    AI->>AI: OCR + regex (11-digit ID, dates)
    AI->>MQ: publish {documentId, status, extractedData} to kyc-document-result-queue
    AI->>MQ: ack request
    MQ->>L: deliver result
    L->>DB: UPDATE status (VERIFIED / REJECTED) + extractedData
```

If the broker is down, uploads still succeed. Their events wait in `outbox_events`, and a Resilience4j circuit breaker (`rabbitmqBreaker`) around the relay's publish call keeps it from waiting for a timeout on every poll.

State model today: `PENDING -> VERIFIED | REJECTED`.

## 2. Known weaknesses

| # | Area | Problem |
|---|------|---------|
| 1 | Poison messages | `ai-service` acks on every exception and on "file not found", so a failed message is silently dropped and the document stays `PENDING` forever. There is no retry, no dead-letter queue, no failure signal back to the backend. |
| 2 | Result listener | `RabbitMQResultListener` catches all exceptions and only logs. Result messages that fail to process are lost (auto-ack), and unknown document IDs are ignored silently. |
| 3 | No idempotency | Redelivered request messages re-run OCR and re-publish results. Redelivered results re-apply state with no version or dedupe check, so a late duplicate can overwrite a newer state. |
| 4 | Wrong semantic for failures | Low-confidence OCR is hard-rejected with no human in the loop. Verification only checks for any 11-digit number (no checksum, no confidence threshold). |
| 5 | Shared filesystem | The worker reads `filePath` from the message, so backend and worker must share a local disk path. `StorageService` hides this inside the backend, but the message still carries a path. |
| 6 | Observability | `System.out` logging only, no correlation ID between upload, request and result, no metrics on queue depth or stuck `PENDING` documents. |

## 3. Target design

Not implemented unless stated otherwise. This is the plan. Decisions are recorded in [docs/adr](adr/), and the planned event contract is in [events.md](events.md).

### 3.1 Transactional outbox

Implemented, see [ADR 0002](adr/0002-transactional-outbox.md).

### 3.2 Retry and dead-letter queue (fixes #1, #2)

```mermaid
flowchart LR
    Q[request queue] --> W[worker]
    W -->|success| RS[result queue]
    W -->|transient error: nack, requeue=false| RQ[retry queue with TTL / backoff]
    RQ -->|TTL expires, dead-letter back| Q
    W -->|attempts exceeded or permanent error| DLQ[dead-letter queue]
    DLQ --> MR[document -> MANUAL_REVIEW]
```

- The worker never acks on failure. It distinguishes transient errors (retry with backoff, attempt count in a header) from permanent ones (corrupt image, file missing) which go straight to the DLQ.
- Same retry/DLQ treatment for the result queue on the backend side, with manual acks.
- A consumer on the DLQ moves the document to `MANUAL_REVIEW`.

### 3.3 Idempotent consumers (fixes #3)

- Every message carries `eventId` (outbox row ID) and `documentId`.
- Backend: a `processed_events(event_id PRIMARY KEY)` table, inserted in the same transaction as the state change. A duplicate hits the unique constraint and is acked and skipped.
- Backend state transitions are guarded: only allowed from the expected prior state (see 3.4), and results carry a version or attempt number so stale results are ignored.
- Worker: skip documents already in a terminal state, or dedupe on `eventId`.

### 3.4 MANUAL_REVIEW state (fixes #4)

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> PROCESSING: worker picks up
    PROCESSING --> VERIFIED: confidence >= threshold and ID valid
    PROCESSING --> REJECTED: clearly not a valid document
    PROCESSING --> MANUAL_REVIEW: low confidence, ambiguous, or retries exhausted (DLQ)
    PENDING --> MANUAL_REVIEW: stuck beyond timeout
    MANUAL_REVIEW --> VERIFIED: reviewer approves
    MANUAL_REVIEW --> REJECTED: reviewer rejects
```

- `REJECTED` is reserved for a decision about the document. System failures go to `MANUAL_REVIEW` (or are retried), never to `REJECTED`.
- A reason field (`rejectionReason` already exists) records why a document landed in `MANUAL_REVIEW`.
- A scheduled job flags documents stuck in `PENDING`/`PROCESSING` beyond a timeout.

### 3.5 Supporting changes

- Replace the shared-path contract with a storage key that each side resolves itself.
- Structured logging with a correlation ID; metrics for queue depth, DLQ size, and time spent in each state.

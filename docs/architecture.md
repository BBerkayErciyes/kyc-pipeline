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
    API->>FS: write file
    API->>DB: INSERT kyc_documents (PENDING)
    API->>MQ: publish {documentId, filePath} to kyc-document-request-queue
    API-->>C: 200 {documentId, status}
    MQ->>AI: deliver (prefetch=1)
    AI->>FS: open filePath
    AI->>AI: OCR + regex (11-digit ID, dates)
    AI->>MQ: publish {documentId, status, extractedData} to kyc-document-result-queue
    AI->>MQ: ack request
    MQ->>L: deliver result
    L->>DB: UPDATE status (VERIFIED / REJECTED) + extractedData
```

Circuit breaker path (Resilience4j `rabbitmqBreaker`):

```mermaid
flowchart TD
    A[uploadDocument] -->|exception, e.g. broker down| B{breaker}
    B -->|fallbackUploadDocument| C[save row with filePath=SYSTEM_ERROR_COULD_NOT_SAVE_FILE, status REJECTED]
    C --> D[return 200 to client]
```

State model today: `PENDING -> VERIFIED | REJECTED`.

## 2. Known weaknesses

| # | Area | Problem |
|---|------|---------|
| 1 | Dual write | The DB insert and the broker publish are not atomic. If the publish fails after the commit (or the process dies in between), a `PENDING` row exists with no message and nothing ever retries it. The reverse (message sent, DB rolled back) is also possible. |
| 2 | Poison messages | `ai-service` acks on every exception and on "file not found", so a failed message is silently dropped and the document stays `PENDING` forever. There is no retry, no dead-letter queue, no failure signal back to the backend. |
| 3 | Result listener | `RabbitMQResultListener` catches all exceptions and only logs. Result messages that fail to process are lost (auto-ack), and unknown document IDs are ignored silently. |
| 4 | No idempotency | Redelivered request messages re-run OCR and re-publish results. Redelivered results re-apply state with no version or dedupe check, so a late duplicate can overwrite a newer state. |
| 5 | Fallback is wrong | The fallback saves a row with status `REJECTED`, but `KycDocument.onCreate()` (`@PrePersist`) forces `PENDING`, so the row is stored as `PENDING` with a bogus `filePath`. A broker outage is also reported to the user as a document rejection, and the uploaded file is not kept. |
| 6 | Wrong semantic for failures | `REJECTED` means both "not a valid ID" and "system could not process". Low-confidence OCR is also hard-rejected with no human in the loop. Verification only checks for any 11-digit number (no checksum, no confidence threshold). |
| 7 | Shared filesystem | The worker reads `filePath` from the message, so backend and worker must share a local disk path. This breaks with separate hosts or containers. |
| 8 | Upload handling | The original filename is used in the stored path without sanitising, and the file is fully read into memory. No size or content-type validation is visible. |
| 9 | Observability | `System.out` logging only, no correlation ID between upload, request and result, no metrics on queue depth or stuck `PENDING` documents. |
| 10 | Credentials in history | A broker credential was committed in `ai-service/app.py` in commit `0e15441`. It must be treated as compromised and rotated. |
| 11 | Breaker config | In `application.yml` the `resilience4j.circuitbreaker` block is indented under `spring.jpa`, so the `rabbitmqBreaker` settings are most likely not applied and library defaults are used. |

## 3. Target design

Not implemented. This is the plan. Decisions are recorded in [docs/adr](adr/), and the planned event contract is in [events.md](events.md).

### 3.1 Transactional outbox (fixes #1)

The upload transaction writes the document row and an `outbox_events` row together. A relay publishes unsent rows and marks them sent.

```mermaid
flowchart LR
    U[upload] --> T{{one DB transaction}}
    T --> D[(kyc_documents)]
    T --> O[(outbox_events)]
    O --> R[outbox relay: poll or CDC]
    R -->|publish with publisher confirms| MQ[(request queue)]
    R -->|mark sent_at| O
```

- `outbox_events(id, aggregate_id, type, payload, created_at, sent_at, attempts)`.
- Relay is at-least-once; combined with idempotent consumers this gives effectively-once processing.
- The circuit breaker fallback is removed from the upload path: a broker outage no longer fails the upload, it only delays delivery.

### 3.2 Retry and dead-letter queue (fixes #2, #3)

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

### 3.3 Idempotent consumers (fixes #4)

- Every message carries `eventId` (outbox row ID) and `documentId`.
- Backend: a `processed_events(event_id PRIMARY KEY)` table, inserted in the same transaction as the state change. A duplicate hits the unique constraint and is acked and skipped.
- Backend state transitions are guarded: only allowed from the expected prior state (see 3.4), and results carry a version or attempt number so stale results are ignored.
- Worker: skip documents already in a terminal state, or dedupe on `eventId`.

### 3.4 MANUAL_REVIEW state (fixes #5, #6)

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
- `@PrePersist` stops overriding the status. The initial state is set explicitly.
- A reason field (`rejectionReason` already exists) records why a document landed in `MANUAL_REVIEW`.
- A scheduled job flags documents stuck in `PENDING`/`PROCESSING` beyond a timeout.

### 3.5 Supporting changes

- Replace the shared-path contract with object storage (or a shared volume) and pass an object key.
- Validate and sanitise uploads; stream to storage.
- Structured logging with a correlation ID; metrics for queue depth, DLQ size, and time spent in each state.
- Rotate the leaked broker credential and keep secrets only in environment/secret stores.

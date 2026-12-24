# Architecture

This document describes the system as it is. The reasons behind it are in the [ADRs](adr/), and the message format is in [events.md](events.md). Section 5 lists what is known to be missing.

## 1. Components

```mermaid
flowchart LR
    C([Applicant]) --> WEB[web, React behind nginx]
    A([Reviewer]) --> WEB
    WEB -->|HTTP + JWT| API
    subgraph B[core-backend, Spring Boot]
        API[REST API]
        R[Outbox relay]
        H[Event handlers]
        S[Scheduled jobs]
    end
    API --> DB[(PostgreSQL)]
    API --> FS[(Storage directory)]
    DB --> R
    R --> MQ{{RabbitMQ}}
    MQ --> W[ai-service, Python + EasyOCR]
    FS --> W
    W --> MQ
    MQ --> H
    H --> DB
    S --> DB
```

The web application is described in [ADR 0012](adr/0012-web-dashboard.md), and the containers in [ADR 0013](adr/0013-container-setup.md).

| Backend package | Responsibility |
| --- | --- |
| `controller`, `service` | Authentication, upload, applying events to documents |
| `storage` | `StorageService` and its local-disk implementation |
| `outbox` | Outbox table, relay |
| `messaging` | Event envelope, RabbitMQ topology, idempotent consumer with retry |
| `decision` | Rules that turn an OCR result into a decision |
| `review` | Manual review API and the timeout job |

## 2. Main flow

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant API as core-backend
    participant DB as PostgreSQL
    participant MQ as RabbitMQ
    participant W as ai-service

    C->>API: POST /api/v1/kyc/upload
    API->>API: validate content (JPEG/PNG, max 10 MB)
    API->>API: store file under a UUID key
    API->>DB: one transaction: document (PENDING) + outbox event
    API-->>C: 200 {documentId, status}
    API->>DB: relay locks unsent events
    API->>MQ: DocumentOcrRequested, wait for confirm
    API->>DB: mark event sent, document PROCESSING
    MQ->>W: DocumentOcrRequested
    W->>W: load image by key, OCR, extract fields
    W->>MQ: DocumentOcrCompleted, wait for confirm
    W->>MQ: ack request
    MQ->>API: DocumentOcrCompleted
    API->>DB: one transaction: processed_events + decision
    API->>MQ: ack result
```

The worker only extracts data. The backend decides ([ADR 0008](adr/0008-backend-decides.md)).

## 3. Document states

```mermaid
stateDiagram-v2
    [*] --> PENDING: upload
    PENDING --> PROCESSING: request confirmed by broker
    PROCESSING --> VERIFIED: clear and valid
    PROCESSING --> REJECTED: clear and not acceptable
    PROCESSING --> MANUAL_REVIEW: unclear, failed, or timed out
    PENDING --> MANUAL_REVIEW: timed out
    MANUAL_REVIEW --> VERIFIED: reviewer
    MANUAL_REVIEW --> REJECTED: reviewer
    VERIFIED --> [*]
    REJECTED --> [*]
```

`PENDING` can also move straight to a decision, because a fast result may arrive before the relay's transaction commits. `DocumentStatus.canMoveTo` holds these rules, and the row is locked while they are checked.

## 4. Failure handling

| What fails | What happens |
| --- | --- |
| Broker is down | Uploads still succeed. Events wait in the outbox. A circuit breaker keeps the relay from running into a timeout on every poll. |
| Backend stops after saving | The outbox row is already committed and is sent after the restart. |
| Backend stops between confirm and commit | The event is sent twice. The worker's reply has the same `eventId` both times, so the second one is dropped. |
| Worker's queue does not exist yet | The broker returns the message and the event stays in the outbox. |
| OCR fails temporarily | Retry after 5 s, 30 s, 2 min and 10 min, then dead-letter queue and `ProcessingFailed`, which leads to `MANUAL_REVIEW`. |
| File missing or unreadable | No retry. Dead-letter queue and `ProcessingFailed`. |
| Message crashes the worker | The quorum queue dead-letters it after 5 redeliveries. The timeout job moves the document to `MANUAL_REVIEW`. |
| Handling a result fails | Same retry delays in the backend, then dead-letter queue. The timeout job catches the document. |
| Event is lost for any other reason | After 30 minutes without progress the document moves to `MANUAL_REVIEW`. |

Details: [ADR 0002](adr/0002-transactional-outbox.md) (outbox and idempotency), [ADR 0007](adr/0007-retry-and-dead-letter.md) (retry), [ADR 0009](adr/0009-manual-review.md) (manual review).

### Observability

- Log lines for upload, OCR and result handling carry the same `correlationId` in both services.
- Every container has a health check (`docker compose ps`).
- `GET /actuator/health` is public. `GET /actuator/metrics` needs an admin token.
- Metrics: `kyc.outbox.unsent`, `kyc.documents.open` (by status) and `kyc.document.processing` (time from upload to decision, by outcome).
- Queue and dead-letter depth are visible in the RabbitMQ management UI.

### Load check

One local run on a developer laptop, with the worker stopped: 500 uploads of a 23 KB image from 8 parallel clients took 3.1 s (about 160 per second, p95 68 ms). The outbox was empty 5.0 s after the start. With EasyOCR on the CPU, one image took one to two seconds, so the worker is the bottleneck. More worker processes can read from the same queue. This is a rough indication, not a benchmark.

## 5. Known limitations

| # | Area | Limitation |
| --- | --- | --- |
| 1 | Storage | The backend and the worker must see the same directory. `StorageService` allows object storage, but only the local version exists. |
| 2 | Verification | OCR plus a checksum shows that a number is well-formed, not that the document is genuine or belongs to the user. |
| 3 | Extraction | Fields are found with regular expressions that expect Turkish ID card labels. Real cards will go to manual review more often than the synthetic test images. |
| 4 | Dead letters | There is no replay tool. Messages must be moved by hand in the RabbitMQ UI. |
| 5 | Personal data | Images and extracted data are stored unencrypted and never deleted. Only synthetic data may be used. |
| 6 | Accounts | There is no way to create an admin through the API, no token revocation and no rate limit. |
| 7 | Orphaned files | If the backend stops between storing the file and committing, the file stays on disk without a row. |
| 8 | Health | The overall health turns `DOWN` while RabbitMQ is unavailable, although uploads work. Use `/actuator/health/readiness` for routing. |

Not planned here: face match and the module split of [ADR 0003](adr/0003-modular-monolith.md).

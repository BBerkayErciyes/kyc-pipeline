# Events

The authoritative definition is [`contracts/events.v1.schema.json`](../contracts/events.v1.schema.json). The tests of both services validate against it ([ADR 0010](adr/0010-shared-event-schema.md)).

| Event | Status |
| --- | --- |
| `DocumentOcrRequested`, `DocumentOcrCompleted`, `ProcessingFailed` | Implemented |
| `CaseSubmitted`, `CaseDecided`, `ManualReviewResolved`, `FaceMatchRequested`, `FaceMatchCompleted` | Planned, see [below](#planned-events) |

A *case* is the future aggregate that groups a document and, later, a selfie. Until cases exist, a document is its own case and `caseId` equals `documentId`.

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
| `eventId` | UUID, unique per event. Idempotency key. The worker derives it from the request's `eventId`, so repeating a request repeats the `eventId`. |
| `eventType` | Name from the catalogue below. Also the RabbitMQ routing key, prefixed `kyc.` (e.g. `kyc.DocumentOcrRequested`). |
| `eventVersion` | Integer, increased on breaking payload changes. |
| `occurredAt` | UTC, ISO 8601. |
| `correlationId` | Same for every event in one case's processing. |
| `caseId` | UUID of the KYC case. |

Images are never embedded in events. Events carry a `storageKey`, which each service resolves in its own configured storage directory.

## Implemented events

### DocumentOcrRequested
Sent by the backend when a document is uploaded, consumed by the worker.

```json
{
  "documentId": "3b9a5c6e-2f0a-4d57-8f3c-9b1f0a7d1e42",
  "storageKey": "0d5f4a52-7c0e-4f57-9d3c-6a4b8f1e2c11.jpg",
  "documentType": "ID_CARD"
}
```

### DocumentOcrCompleted
Sent by the worker. A field is `null` if it was not found. `confidence` is the mean confidence of all text blocks.

```json
{
  "documentId": "3b9a5c6e-2f0a-4d57-8f3c-9b1f0a7d1e42",
  "fields": { "documentNumber": "10000000146", "dateOfBirth": "1990-01-31", "expiryDate": "2030-01-31" },
  "confidence": 0.93,
  "textBlockCount": 14
}
```

### ProcessingFailed
Sent by the worker when it gives up on a document, so the document does not stall. `reason` is `RETRIES_EXHAUSTED`, `FILE_NOT_FOUND` or `UNREADABLE_IMAGE`.

```json
{ "documentId": "3b9a5c6e-2f0a-4d57-8f3c-9b1f0a7d1e42", "step": "OCR", "reason": "RETRIES_EXHAUSTED", "attempts": 5 }
```

## Delivery and reliability

- **Routing:** topic exchange `kyc.events`, routing key `kyc.<eventType>`. Queues are named `<consumer>.<eventType>`, with `.retry.<milliseconds>` and `.dlq` queues next to them.
- **Publishing:** persistent, mandatory and confirmed. The backend publishes through the [transactional outbox](adr/0002-transactional-outbox.md).
- **Consuming:** at least once. The backend stores handled `eventId`s in the same transaction as their effects.
- **Retry:** 5 s, 30 s, 2 min, 10 min, then dead-letter queue ([ADR 0007](adr/0007-retry-and-dead-letter.md)).
- **Ordering:** not assumed. State transitions are checked against the current state, and late events are ignored and logged.
- **Invalid events:** unknown versions and malformed messages go to the dead-letter queue without a retry.

The document states are described in [architecture.md](architecture.md#3-document-states), and the decision rules in [ADR 0008](adr/0008-backend-decides.md).

## Planned events

**Not implemented.** They will be added to the schema when something consumes them.

| Event | Purpose |
| --- | --- |
| `CaseSubmitted` | A case with all its documents was accepted. |
| `CaseDecided` | A case reached `VERIFIED`, `REJECTED` or `MANUAL_REVIEW`. |
| `ManualReviewResolved` | A reviewer decided a case as `VERIFIED` or `REJECTED`. |
| `FaceMatchRequested`, `FaceMatchCompleted` | Compare the card photo with a selfie, including a liveness check. |

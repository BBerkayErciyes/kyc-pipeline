# KYC Document Pipeline

A learning project that processes identity-document uploads asynchronously. A Spring Boot API accepts a file, stores it, and queues an OCR job on RabbitMQ. A Python worker reads the image with EasyOCR and sends the result back, and the API updates the document's status.

It works end to end for the happy path, but it is a prototype. It has known reliability gaps, listed in [docs/architecture.md](docs/architecture.md), and the design that closes them is documented but not built yet.

## How it works today

```mermaid
sequenceDiagram
    participant C as Client
    participant API as core-backend (Spring Boot)
    participant DB as PostgreSQL
    participant MQ as RabbitMQ
    participant AI as ai-service (Python, EasyOCR)

    C->>API: POST /api/v1/kyc/upload (JWT)
    API->>DB: save document (PENDING)
    API->>MQ: kyc-document-request-queue
    API-->>C: documentId
    MQ->>AI: job
    AI->>MQ: kyc-document-result-queue
    MQ->>API: result
    API->>DB: status VERIFIED / REJECTED + extracted data
```

- **core-backend**: Java, Spring Boot, Spring Security with JWT, Spring Data JPA, PostgreSQL. Publishes jobs and consumes results. Publishing is wrapped in a Resilience4j circuit breaker.
- **ai-service**: a single Python script (`app.py`) using EasyOCR and Pika. It looks for an 11-digit number in the OCR text. If it finds one, the document is `VERIFIED`, otherwise `REJECTED`. This is a simple heuristic, not real identity verification.
- **Broker**: RabbitMQ (CloudAMQP in development).
- The worker reads the uploaded file from the path in the message, so both services currently need access to the same filesystem.

Details and known weaknesses: [docs/architecture.md](docs/architecture.md).

## Getting started

Prerequisites: Java 17+, Python 3.10+, Docker with Compose.

### 1. Clone

```bash
git clone https://github.com/BBerkayErciyes/kyc-system-workspace.git
cd kyc-system-workspace
```

### 2. Configuration

Copy the three templates and fill in your own values. The copies are ignored by Git.

| Template | Copy to | Used by |
| --- | --- | --- |
| `.env.example` | `.env` | Docker Compose |
| `core-backend/env.properties.example` | `core-backend/env.properties` | backend |
| `ai-service/.env.example` | `ai-service/.env` | worker |

### 3. Start PostgreSQL and RabbitMQ

```bash
docker compose up -d --wait
```

PostgreSQL is published on port **5433**, so it does not clash with a local installation on 5432. RabbitMQ uses 5672, and its management UI is on http://localhost:15672. All ports are bound to localhost.

### 4. Run the backend

```bash
cd core-backend
./mvnw spring-boot:run
```

The API listens on port `8081`. Flyway creates the schema on first start.

A database created before Flyway was introduced has no migration history, so startup fails. Either use the empty Compose database, or baseline the old one once by adding `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true` to the environment for the first start.

### 5. Run the worker

```bash
cd ai-service
pip install -r requirements.txt
python app.py
```

The worker exits at startup if `RABBITMQ_URL` is missing.

### Tests

```bash
cd core-backend
./mvnw verify
```

The integration tests start PostgreSQL and RabbitMQ with Testcontainers, so Docker must be running. They do not read your local configuration.

## API

Base path `/api/v1`.

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/auth/register` | none | Register a user (`email`, `password`). |
| POST | `/auth/authenticate` | none | Log in and receive a JWT. |
| POST | `/kyc/upload` | Bearer JWT | Upload an ID image (`multipart/form-data`, key `file`; JPEG or PNG, up to 10 MB). Returns `documentId` and `status`. |
| GET | `/kyc/my-documents` | Bearer JWT | List the caller's documents with status and extracted data. |

Upload errors: 400 (empty or invalid), 413 (too large), 415 (not a JPEG or PNG), 503 (broker unavailable, safe to retry).

Document statuses today: `PENDING`, `VERIFIED`, `REJECTED`.

## Known limitations

- The database write and the message publish are not atomic, so a document can stay `PENDING` forever.
- Failed jobs are acknowledged and dropped. There is no retry and no dead-letter queue.
- Messages are not deduplicated, so a redelivery repeats the work.
- Uploads fail with 503 while RabbitMQ is unavailable.
- Uploads are stored on local disk, and the worker needs access to the same path.

The full list is in [docs/architecture.md](docs/architecture.md).

## Roadmap

Planned, not implemented. Order is a suggestion.

1. **Reliable publishing**: transactional outbox ([ADR 0002](docs/adr/0002-transactional-outbox.md)).
2. **Retry and dead-letter queues** for both the request and result queues ([ADR 0001](docs/adr/0001-rabbitmq-over-kafka.md)).
3. **Idempotent consumers** keyed on `eventId`.
4. **`MANUAL_REVIEW` state** for low-confidence results and exhausted retries, with a reviewer step.
5. **Storage abstraction** so the worker no longer depends on a shared local path.
6. **Event contract** with an envelope and versioned payloads ([docs/events.md](docs/events.md)).
7. **Module boundaries** inside the backend ([ADR 0003](docs/adr/0003-modular-monolith.md)).
8. Tests, structured logging, and metrics.

## Documentation

- [docs/architecture.md](docs/architecture.md): current flow, weaknesses, target design.
- [docs/events.md](docs/events.md): planned event contract (target).
- [docs/adr/](docs/adr/): architecture decision records (target).

The ADRs and the event contract describe the target design and are marked as such. Treat anything in them as a plan until the roadmap item is done.

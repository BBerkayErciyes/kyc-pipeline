# KYC Document Pipeline

Processes identity-document uploads asynchronously and does not lose work when a part of it fails. Applicants upload a photo in a React application. A Spring Boot API queues it on RabbitMQ, and a Python worker reads it with EasyOCR. The API then verifies the document, rejects it, or sends it to a reviewer.

![An applicant uploads two specimen documents. One is verified automatically, the other is approved by a reviewer.](docs/demo.gif)

> Use synthetic data only. Images and extracted data are stored unencrypted, and the checks do not prove that a document is genuine.

[![CI](https://github.com/BBerkayErciyes/kyc-system-workspace/actions/workflows/ci.yml/badge.svg)](https://github.com/BBerkayErciyes/kyc-system-workspace/actions/workflows/ci.yml)

## How it works

```mermaid
sequenceDiagram
    participant C as Browser (React)
    participant API as core-backend (Spring Boot)
    participant DB as PostgreSQL
    participant MQ as RabbitMQ
    participant W as ai-service (Python, EasyOCR)

    C->>API: POST /api/v1/kyc/upload (JWT)
    API->>DB: document + outbox event, one transaction
    API-->>C: documentId
    API->>MQ: relay: DocumentOcrRequested
    MQ->>W: job
    W->>MQ: DocumentOcrCompleted or ProcessingFailed
    MQ->>API: result
    API->>DB: VERIFIED, REJECTED or MANUAL_REVIEW
```

- **Transactional outbox:** uploads succeed while the broker is down, and no event is lost.
- **Idempotent consumers:** a message that is delivered twice has one effect.
- **Delayed retries and dead-letter queues** in both services.
- **Manual review:** unclear results, failures and timeouts go to a reviewer instead of being rejected.
- **Upload checks:** JPEG and PNG only, recognised by content, stored under generated names.
- **One event schema** that the tests of both services check against.

[docs/architecture.md](docs/architecture.md) has the details, the failure handling and the known limitations.

## Getting started

You only need Docker with Compose.

```bash
git clone https://github.com/BBerkayErciyes/kyc-system-workspace.git
cd kyc-system-workspace
cp .env.example .env    # then choose the two passwords in .env
docker compose up -d --build --wait
```

Open http://localhost:8080 and create an account. The first build downloads PyTorch and the OCR models and takes several minutes.

To see the review queue, make your account an admin and reload the page:

```bash
docker compose exec postgres psql -U postgres -d kyc_db -c "UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com'"
```

Reviewers cannot decide on their own documents, so use a second account to upload.

`docker compose stop` stops everything and keeps the data. The RabbitMQ management UI is on http://localhost:15672. If Docker runs inside WSL, keep a WSL terminal open, because WSL stops its containers when it shuts down.

## Development

To work on a service, run it outside Docker. You need Java 17+, Python 3.10+ and Node 22+.

### 1. Configuration

Copy these templates as well and fill in your own values. The copies are ignored by Git.

| Template | Copy to | Used by |
| --- | --- | --- |
| `core-backend/env.properties.example` | `core-backend/env.properties` | backend |
| `ai-service/.env.example` | `ai-service/.env` | worker |

### 2. Start everything on Windows

```powershell
.\scripts\run-local.ps1
```

It starts the database and the broker in Docker, builds the backend, installs the worker's requirements into `ai-service/venv`, and runs both services in the background. It uses Docker from Windows if it is installed, otherwise Docker inside the default WSL distribution. If PowerShell blocks the script, run `powershell -ExecutionPolicy Bypass -File .\scripts\run-local.ps1`.

Logs are in `.run/`. `.\scripts\run-local.ps1 -Stop` stops everything and keeps the data. Steps 3 to 5 do the same by hand.

This setup shares the database with the Docker setup, but not the uploaded files. Documents uploaded in one cannot be opened in the other.

### 3. Start PostgreSQL and RabbitMQ

```bash
docker compose stop web worker backend
docker compose up -d --wait postgres rabbitmq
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

The worker exits at startup if `RABBITMQ_URL` is missing. It reads images from `core-backend/uploads`. If you change `STORAGE_ROOT` for the backend, set the same directory for the worker.

Until the worker has created its queue for the first time, the backend logs that requests cannot be routed and keeps them in the outbox.

### 6. Run the web application

```bash
cd web
npm ci
npm run dev
```

Vite serves it on http://localhost:5173 and forwards `/api` to the backend on port 8081.

### Tests

```bash
cd core-backend
./mvnw verify
```

```bash
cd ai-service
pip install -r requirements-dev.txt
pytest
```

```bash
cd web
npm run lint
npm test
```

The backend and worker tests start their infrastructure with Testcontainers, so Docker must be running. They do not read your local configuration, and the worker's tests do not need EasyOCR.

The end-to-end test uses the running Docker setup and creates its own users and specimen images:

```bash
cd web
npx playwright install chromium
npm run e2e
```

On Windows with Docker inside WSL, set `$env:E2E_DOCKER = 'wsl --exec docker'` first.

## API

Base path `/api/v1`.

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/auth/register` | none | Register a user (`email`, `password`). |
| POST | `/auth/authenticate` | none | Log in and receive a JWT. |
| GET | `/auth/me` | Bearer JWT | The signed-in user's `email` and `role`. |
| POST | `/kyc/upload` | Bearer JWT | Upload an ID image (`multipart/form-data`, key `file`; JPEG or PNG, up to 10 MB). Returns `documentId` and `status`. |
| GET | `/kyc/my-documents` | Bearer JWT | List the caller's documents with status and extracted data. |

Upload errors: 400 (empty or invalid), 413 (too large), 415 (not a JPEG or PNG).

Requests without a valid token get 401. Requests without the required role get 403.

Document statuses: `PENDING`, `PROCESSING`, `MANUAL_REVIEW`, `VERIFIED`, `REJECTED`.

### Manual review (admins only)

| Method | Path | Description |
| --- | --- | --- |
| GET | `/reviews` | The 50 oldest open reviews. |
| GET | `/reviews/{documentId}` | One open review. |
| GET | `/reviews/{documentId}/image` | The uploaded image. |
| POST | `/reviews/{documentId}/resolution` | Decide: `{"outcome": "VERIFIED" or "REJECTED", "note": "..."}`. Returns 409 if the document is not in review or belongs to the reviewer. |

## Roadmap

Done:

1. Transactional outbox ([ADR 0002](docs/adr/0002-transactional-outbox.md))
2. Retry and dead-letter queues ([ADR 0007](docs/adr/0007-retry-and-dead-letter.md))
3. Idempotent consumers ([ADR 0002](docs/adr/0002-transactional-outbox.md))
4. `MANUAL_REVIEW` state and review API ([ADR 0009](docs/adr/0009-manual-review.md))
5. Storage abstraction with a local implementation ([ADR 0005](docs/adr/0005-upload-validation-and-storage.md))
6. Versioned event contract ([ADR 0010](docs/adr/0010-shared-event-schema.md))
7. Web application ([ADR 0012](docs/adr/0012-web-dashboard.md))
8. Complete Docker setup ([ADR 0013](docs/adr/0013-container-setup.md))

Open:

9. Module boundaries enforced by tests ([ADR 0003](docs/adr/0003-modular-monolith.md))
10. Object storage, so the services no longer share a directory
11. Replay tool for dead letters
12. Encryption and retention rules for personal data

## Documentation

- [docs/architecture.md](docs/architecture.md): components, flow, failure handling, limitations
- [docs/events.md](docs/events.md): event contract
- [docs/adr/](docs/adr/): decisions and their trade-offs

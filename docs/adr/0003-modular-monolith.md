# ADR 0003: Modular monolith

> **TARGET DESIGN, ONLY PARTLY IMPLEMENTED.** For what the code does today, see [architecture.md](../architecture.md).

- Status: Partly implemented. The backend is one deployable, and `storage`, `outbox`, `messaging`, `decision` and `review` are separate packages. There is no `cases` module, packages still share the document entity, and no test enforces the boundaries.
- Date: 2026-12-24

## Context

The domain has clear parts (cases, documents, decisioning, manual review) but one team, one database, and no independent scaling needs. Microservices would add network boundaries, deployment overhead and distributed-transaction problems without matching benefit. The only component with a different runtime profile is OCR and face match, which also needs a different language ecosystem.

## Decision

Build one Spring Boot application with explicit modules (`cases`, `documents`, `decision`, `review`, `messaging`). Modules talk through public interfaces and domain events, never through each other's tables or internal classes. Module boundaries are enforced with tests (for example Spring Modulith or ArchUnit).

The Python OCR and face-match worker is the one separate deployable. It talks to the monolith only through RabbitMQ events and a shared document location. Events carry a storage key, which the backend's `StorageService` and the worker each resolve in their own configured directory.

## Consequences

- Single deployment and local transactions inside the monolith. Simple to run and debug.
- Boundaries stay clean enough to extract a module later if a real need appears.
- Modules share one PostgreSQL instance. Each module owns its own tables and must not query another's.
- Discipline is needed because the compiler does not enforce boundaries. Architecture tests cover that.
- The shared volume couples the worker to the storage layout until `StorageService` gets a remote implementation.

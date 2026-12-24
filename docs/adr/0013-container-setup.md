# ADR 0013: The complete system in containers

- Status: Implemented
- Date: 2026-12-24

## Context

Running the system needed Java, Python, a 2 GB OCR installation and three configuration files. Someone who only wants to try it should need Docker and one file.

## Decision

- Every service has a multi-stage Dockerfile, a health check and a non-root user. `docker compose up -d --build` starts everything, in the order given by the health checks. Only the web application, the database and the broker are published, and only on localhost.
- **Worker image:** PyTorch is installed from the CPU package index, and the OCR models are downloaded during the build.
- **Worker health:** the worker has no HTTP server. It touches a file every 10 seconds from its broker connection's event loop, and the health check looks at the file's age.
- **Uploads:** the backend and the worker share a volume. Both images use the uid 10001, and the worker mounts the volume read-only.
- **Signing key:** if `JWT_SECRET` is empty, the backend container creates a random key on its first start and keeps it in its own volume.
- Broker credentials are passed as separate values, not as a URL, so passwords may contain any character.
- Development outside containers still works. `scripts/run-local.ps1` starts only the database and the broker from the same Compose file, and stops the other containers first so that two workers never compete for one queue.

## Consequences

- The worker image is large and slow to build the first time, because of PyTorch. In return it starts quickly and works without internet access, and every start uses the same models.
- A generated key is convenient for one instance. Several backend instances, or a real deployment, must set `JWT_SECRET` themselves.
- The two ways of running share the database but not the upload directory. A document uploaded in one of them cannot be opened in the other.
- An OCR run blocks the worker's heartbeat. The health check therefore tolerates 3 minutes, so it also needs that long to notice a worker that hangs.
- Tests are not part of the image build. CI runs them separately.

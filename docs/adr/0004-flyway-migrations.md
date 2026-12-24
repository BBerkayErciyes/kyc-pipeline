# ADR 0004: Flyway migrations instead of ddl-auto: update

- Status: Implemented
- Date: 2026-12-24

## Context

Hibernate's `ddl-auto: update` changed the schema at startup. It never removes or renames anything, leaves no history, and gives each developer a slightly different database.

## Decision

Flyway owns the schema (`src/main/resources/db/migration`). Hibernate runs with `ddl-auto: validate`, so the application refuses to start if entities and tables disagree. `V1__init.sql` reproduces the schema Hibernate had generated.

`baseline-on-migrate` stays off. A database created before Flyway must be baselined once, on purpose (see the README).

## Consequences

- Schema changes are reviewed, ordered and repeatable, and tests run the same migrations.
- Every entity change now needs a hand-written migration.
- An old database fails at startup until it is baselined. That is one extra step, but the alternative would silently accept any non-empty schema.

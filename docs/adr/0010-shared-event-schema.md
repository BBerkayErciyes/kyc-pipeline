# ADR 0010: One JSON Schema for both services

- Status: Implemented
- Date: 2026-12-24

## Context

The backend is written in Java and the worker in Python. Nothing would notice if one side renamed a field.

## Decision

`contracts/events.v1.schema.json` defines all events. The tests of both services validate the events they produce, and the sample events they consume, against this file. At runtime the services do not validate against the schema. They check the event type, the version and the fields they need.

## Consequences

- A contract break fails the build of the service that caused it.
- No code generation and no schema registry to run. The price is that the Java records and Python classes are written by hand.
- Unknown fields are ignored at runtime but refused by the schema, so an additive change still has to be written into the contract first.
- A breaking change needs a new `eventVersion` and a period in which consumers accept both. Events with an unknown version go to the dead-letter queue.

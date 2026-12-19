# ADR-004: Kafka topic provisioning — auto-create in dev, job in production

## Status

Accepted (2026-12-19)

## Context

The platform publishes domain events (user-events, content-events,
submission-events, progress-events, notification-events, analytics-events)
through a transactional outbox. Topics must exist before producers publish.

## Decision

- **Dev:** the embedded KRaft broker runs with
  `KAFKA_CFG_AUTO_CREATE_TOPICS_ENABLE=true`; topics materialize on first
  publish. This keeps the single-command startup intact.
- **Production:** auto-creation is disabled; a provisioning job (Kafka
  Job/CLI init container or an ops pipeline step) creates the six topics with
  agreed partitions and retention before workloads roll out.
- Producers use the outbox table (`V2__outbox_events.sql` in identity,
  learning, progress) so publishing is at-least-once and idempotent consumers
  deduplicate by `eventId`.

## Consequences

Phase 1 services do not yet include Spring Cloud Stream bindings; the outbox
schema and topic constants are in place so wiring is additive. The execution
service publishes directly (no database) and is the documented exception.
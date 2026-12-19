# ADR-005: Restructure scope — skeletons with verified migrations, no context tests without Docker

## Status

Accepted (2026-12-19)

## Context

The restructure replaces the modular monolith with ten runnable service
modules. Two decisions constrain what "done" means for this phase:

1. The development machine currently has no Docker daemon available, so
   Testcontainers-based `@SpringBootTest` context tests (which need Postgres)
   cannot run here, and `ddl-auto: validate` against real schemas cannot be
   verified locally.
2. Domain logic porting (identity JWT issuance, RBAC, catalog queries) is the
   next phase's work; mixing it into the restructure would make the diff
   unreviewable.

## Decision

- Each service ships as a startup-ready skeleton: application class,
  `application.yml` (Vault + Config Server imports, fail-fast), health
  endpoints, and a **verified** Flyway baseline for its own database
  (identity/user-rbac/learning baselines copied from the monolith with
  rewritten schema names; new baselines written for visualization, progress,
  notification, analytics; outbox migrations added where events will flow).
- Unit tests live in `common/` (security converter, correlation filter) and
  run without Docker. Service context tests are deferred until a Docker
  daemon is available; they are part of the next phase's checklist.
- The execution service has no database by design (sandboxed subprocesses,
  stateless API); its Compose deployment splits into `execution` (API) and
  `execution-worker` (`--spring.profiles.active=worker`,
  `spring.main.web-application-type=none`).

## Consequences

Phase 1 acceptance ("compose up, gateway routes, health green, helm renders,
CI green, no plaintext secrets") is verifiable except for runtime checks that
require Docker, which are blocked on the environment, not on the code. When
Docker becomes available, run `docker compose --profile full up -d --build`
and the Testcontainers suite to close the gap.
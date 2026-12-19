# ADR-001: Compose profiles are additive; no "minimal" profile

## Status

Accepted (2026-12-19)

## Context

The plan describes a "minimal" compose profile that starts only the
infrastructure (Postgres, Redis, Kafka, Vault, Config Server) and a "full"
profile that additionally starts the nine application services. Docker Compose
profiles are purely additive: a service with `profiles: ["full"]` starts only
when `--profile full` is passed, and there is no way to express "everything
except X" without listing every other service explicitly.

## Decision

- Core infrastructure and the gateway carry **no** profile (always start).
- The nine application services and `execution-worker` use
  `profiles: ["full"]`.
- Documented commands:
  - full stack: `docker compose --profile full up -d --build`
  - infrastructure only: `docker compose up -d --build`

## Consequences

The plan's `--profile minimal` flag is replaced by the default (no profile)
invocation. Everything else in the plan's operator story is unchanged.
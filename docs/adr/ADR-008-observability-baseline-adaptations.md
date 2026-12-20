# ADR-008: Observability baseline adaptations (Boot 4 OTel properties, Tempo host port, async relay trace boundary)

## Status

Accepted (2026-12-20)

## Context

Brief P2.5 (observability baseline) was written against Boot 4.2.1 property
names and a monitoring-stack sketch that collide with reality in four places.
Each was resolved inside the brief's scope; this ADR records the binding
decisions so the gate and later phases (8: SLO/alerting) build on them.

## Decision

### 1. Boot 4.2.1 OTLP/tracing property names (brief D2)

The brief names `management.otlp.tracing.endpoint`. That property does not
exist in Boot 4.2.1. Verified against the Boot 4.2.1 sources:

- OTLP export endpoint: `management.opentelemetry.tracing.export.otlp.endpoint`.
  Signal-specific endpoints are used **verbatim** (no path appending); Boot
  only appends `/v1/traces` etc. to the *common*
  `management.opentelemetry.otlp.endpoint`. The config therefore sets
  `http://otel-collector:4318/v1/traces` explicitly.
- Sampler: `management.opentelemetry.tracing.sampler:
  PARENT_BASED_TRACE_ID_RATIO` (the Boot 4 enum for D2's
  `parentbased_traceidratio`), with `management.tracing.sampling.probability:
  1.0` (dev sampling at 1.0 per D2).

`config-repo/application.yaml` carries the corrected keys; services inherit
them via Config Server.

### 2. Tempo gets a host port (brief D4 vs the brief's own verification commands)

D4 says Tempo runs with "no host port" (collector exports to `tempo:4317`
internally). The brief's AC3/AC5 verification commands, however, query
`http://localhost:3200/search` and `http://localhost:3200/api/traces/<id>`
**from the host**. The commands are authoritative for the gate, so Tempo
maps `3200:3200` on the dev host. The internal export path is unchanged.

### 3. Async relay publishes in its own trace (brief D6)

D6 asks that "the whole round trip shares one trace", i.e. the relay's
producer span joins the registering request's trace. The relay polls
asynchronously on a scheduler thread after the request transaction has
committed; the request's trace context is not available there. Persisting it
would require either a new column on the existing `outbox_event` schema
(V2 migration; ADR-004 declares the schema in place and wiring additive —
schema changes are out of this brief's scope) or a `traceparent` field inside
the public event payload (a contract change for Phase 6 consumers).

Decision: the producer span starts its **own** trace, and the trace
continuity story is correlation-based:

- the relay reads `correlationId` from the payload and sets it as the
  `correlation.id` span attribute on the producer span (D6's inheritance
  requirement),
- the injected W3C `traceparent` header carries the producer span's trace
  (AC4 asserts header trace == producer span trace),
- the Grafana *Correlation lookup* dashboard links logs (by
  `correlationId`) to traces (by `traceId`), bridging the two traces.

AC3 (one Tempo trace containing gateway **and** identity spans — the HTTP leg
propagates context normally) and AC5 (`correlation.id` attribute equal to the
sent `X-Correlation-Id`) are fully satisfied; only D6's literal single-trace
goal for the async Kafka leg is relaxed.

### 4. Scrape-target exclusions (brief D4)

D4 says the Prometheus scrape config covers "every service's actuator port
plus gateway". Two compose members cannot be scraped and are excluded:

- `config-server` does not depend on common-web (it exposes
  `/actuator/health` only — no `/actuator/prometheus`);
- `execution-worker` runs with `web-application-type=none` (no HTTP server).

The other eight application services plus the gateway are scraped (9
targets). The k8s Prometheus ConfigMap mirrors the same list.

## Consequences

- Phase 8 (SLO dashboards, alerting) builds on `correlation.id` + the
  logs→traces dashboard link rather than a single end-to-end trace id. If a
  single-trace round trip is ever required, the outbox schema needs a
  `trace_parent` column (new migration, own brief).
- The Tempo host port is dev-only; the k8s manifests keep Tempo
  cluster-internal (Grafana reaches it via Service DNS).
- Operators: see `docs/RUNBOOK.md` § Monitoring stack for the profile
  commands, ports, and query recipes.
# Delivery checklist

Every feature/phase must tick these boxes before it counts as done.

## Code

- [x] Constructor injection only (no field injection) — no `@Autowired` anywhere
- [x] No TODOs, stubs, or placeholders in critical paths — grep clean
- [x] `X-Correlation-Id` propagated on every inbound request and outbound call —
      `CorrelationIdFilter` (common-web) generates/echoes the header + MDC; all
      domain events carry `correlationId`; outbound HTTP clients (identity →
      user-rbac, identity → Vault) attach it via
      `CorrelationIdClientHttpRequestInterceptor` (common-web)
- [x] Cross-service references stored as remote IDs only (no cross-DB FKs)

## Tests

> Status (2026-12-20, Phase 2): unit + Testcontainers suites landed with
> identity/user-rbac and the shared libs. `mvn -B -ntp test` runs the unit
> suite; `mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"` runs
> the `integration`-tagged suite (Docker required; root pom drives surefire
> via the `excludedGroups` property). Gateway 401/404 behavior was verified
> live on minikube in Phase 1 but still has no routing contract tests.

- [x] Unit tests for new logic — 74 green (common 7, gateway 1, identity 54,
      user-rbac 12)
- [x] Testcontainers integration tests for persistence (tagged `integration`) —
      23 green (identity 11, user-rbac 12; Postgres 17 + Redis 7 containers)
- [x] Security negative tests (unauthenticated 401, wrong-role 403) —
      `/internal/v1` + `/api/v1/admin/rbac/**` 401/403 covered on both sides
- [ ] Contract tests for gateway routing where applicable

## Configuration & secrets

- [x] No plaintext credentials in the repository (Vault only) — secret scan clean
- [x] New config keys added to `config-repo/` (non-secret) or Vault seeding —
      10 config-repo YAMLs; `vault-init` seeds `secret/<service>` for all 9
      services (identity/user-rbac also get `leetcode150.service.token`,
      identity the bootstrap-admin keys); the JWT signing key pair lives
      under the separate `secret/identity-jwt` path, auto-bootstrapped by
      identity in dev (ADR-007)
- [x] `application.yml` defaults work with `docker compose up` — full stack
      verified healthy (15 containers)

## Delivery

- [x] `mvn -B -ntp test` green on the full reactor — local + CI (16 modules)
- [x] Docker images build via `deploy/docker/Dockerfile.service` — compose +
      CI build all 10 modules
- [x] Helm chart renders (`helm template`) and values per environment exist —
      `values-dev/staging/prod.yaml` for all 9 services
- [x] CI workflows pass — CI + Release runs green on `master`; images pushed to
      `docker.io/gallantsuri1/<module>` (tags `latest` + `sha-<commit>`)
- [x] `docs/RUNBOOK.md` updated if operator-facing behavior changed — minikube
      deploy steps + Docker Hub CI/CD sections added
- [x] Deviations from the plan recorded as an ADR in `docs/adr/` — ADR-001..007
      (ADR-006: Docker Hub registry switch)

## Phase Gate Checklist (Supervisor runs per phase)

Per `docs/WORKFLOW.md` step 4, together with the phase-specific gate in
`.kilo/plans/1797716570334-supervisor-implementer-workflow.md`. Verdict:
**PASS** / **PASS-WITH-FINDINGS** / **FAIL**, each with evidence (command +
output excerpt, or `file:line`). FAIL produces a findings list and a new or
revised brief — not negotiation.

- **Code:** constructor injection; no TODOs/stubs in critical paths;
  `X-Correlation-Id` propagated on inbound and outbound calls; no plaintext
  secrets; no cross-DB foreign keys.
- **Tests:** unit tests for new logic; Testcontainers integration tests
  (tagged `integration`) for persistence; security negative tests (401
  unauthenticated / 403 wrong-role) for every new endpoint; contract tests
  for new inter-service payloads; full reactor green.
- **Observability:** new endpoints traced; metrics exported; correlation ID
  in logs/traces. Standing baseline from Phase 2.5 onward — Phase 2 is
  graded on its phase-specific gate instead.
- **Delivery:** compose + `helm template` healthy; CI green; CHECKLIST and
  RUNBOOK updated in the same commit as the work; deviations ADR'd.

## Delegation briefs

Briefs live in `docs/briefs/<TASK-ID>-<slug>.md`; the Implementer's reply is
appended to the same file under `## Reply`. Lifecycle:
`issued → in-progress → replied → gate-PASS | gate-FAIL`.

| Brief | Phase | Status | File |
|-------|-------|--------|------|
| P2 | 2 — Identity & RBAC | gate-PASS (PASS-WITH-FINDINGS) 2026-12-20 — verdict + findings F1–F6 in the brief's "Gate verdict" section | `docs/briefs/P2-identity-rbac.md` |
| P2.5 | 2.5 — Observability | in-progress 2026-12-20 — uncommitted WIP in working tree; see § Current resume point | `docs/briefs/P2.5-observability.md` |

## Phase status

Phase order, gates, and sequencing dependencies:
`.kilo/plans/1797716570334-supervisor-implementer-workflow.md`.

- [x] Phase 1 — Restructure: monolith replaced by microservices skeleton
      (10 modules, compose stack, Helm library chart, CI/CD workflows, docs);
      verified on minikube (all workloads healthy, gateway routes + 401s
      confirmed) and Docker Hub images published by CI
- [x] Phase 2 — Identity & RBAC: register/login/refresh rotation/JWKS/
      email verify/lockout (identity); roles/permissions/assignment/audit
      (user-rbac); gateway switches from blanket-401 to real JWT validation
      (RS256 via cached JWKS, claim → authorities in common-security);
      JWT key pair under `secret/identity-jwt` per ADR-007.
      **Gate 2026-12-20: PASS-WITH-FINDINGS** (verdict + findings F1–F6 in
      `docs/briefs/P2-identity-rbac.md` § Gate verdict)
- [ ] Phase 2.5 — Observability: OTel tracing/metrics in common libs
      (all services inherit); traceparent through Kafka; monitoring stack
      (OTel collector, Prometheus, Grafana, Loki, Tempo) in compose + k8s.
      **In progress — paused 2026-12-20 mid-implementation; all code/config
      written but uncommitted; see § Current resume point**
- [ ] Phase 3 — Learning + Visualization: problem/category/detail APIs
      serving the seeded 150 catalog; Two Sum rich content (sections A–I)
      as versioned JSON; visualization step-schema + API
- [ ] Phase 4 — Execution + Progress: execution API + sandbox worker;
      submission persistence; outbox → `submission-events`; progress/
      streaks/bookmarks/notes
- [ ] Phase 5 — Frontend: Vite + React + TS + MUI + Tailwind + Monaco +
      TanStack Query; landing/auth/roadmap/learning/workspace/dashboard;
      Playwright E2E of the full Two Sum journey
- [ ] Phase 6 — Notification + Analytics: Kafka consumers end-to-end
      (`notification-events`, `analytics-events`); email via Mailhog;
      in-app notifications; analytics ingestion + rollups
- [ ] Phase 7 — Admin & content ops: content CRUD/publish workflow, RBAC
      admin, audit viewer, rate-limit config
- [ ] Phase 8 — Hardening / production readiness: HPA/PDB/NetworkPolicy
      verification, k6 load tests, Trivy + dependency scanning, SLO
      dashboards, rollback drill (`helm rollback`), RUNBOOK finalization;
      Supervisor production-readiness sign-off

## Current resume point (2026-12-20, stopped mid-Phase 2.5 at user request)

Committed on `master` (local only — nothing pushed):

- `5e3632a` Phase 2 implementation · `faf59ae` Phase 2 gate verdict
  (PASS-WITH-FINDINGS) · `83e6d3f` workflow-asset tracking · `a2cbbac` P2.5
  brief issued.

**Uncommitted WIP (~34 files, `git status`):** Phase 2.5 implementation by
Implementer subagent session `ses_d6b73bb92ffejYq56mADDLXMRQ`; compile was
green at last check:

- `common/common-events`: transactional outbox relay — `OutboxEventWriter`,
  `OutboxRelay` (SmartLifecycle, `FOR UPDATE SKIP LOCKED` batch claims,
  per-row CLIENT producer span with W3C `traceparent` injection, PUBLISHED/
  FAILED marking, Micrometer counters), `OutboxRelayProperties`,
  configurations + unit and Testcontainers (Postgres + Kafka) tests.
- `common/common-web`: `CorrelationSpanProcessor`, `TracingMdcFilter`
  (traceId/spanId → MDC), actuator metrics paths permitted in security
  config, OTel test SDK + tests.
- `services/identity`: outbox wiring — `AuthService.register()` writes
  `UserRegisteredEvent` with the MDC correlation id; `AuthServiceTest` +
  integration-test updates.
- `services/gateway`: `GatewayCorrelationSpanProcessor` +
  `GatewayObservabilityConfiguration` + test.
- `deploy/monitoring/**` (otel-collector, prometheus, grafana dashboards +
  provisioning — `platform-overview`, `correlation-lookup`, loki, promtail,
  tempo), `deploy/k8s/monitoring/`, compose `monitoring` profile,
  `.env.example`, `config-repo/application.yaml` + `identity.yaml` (ECS
  logging, sampling 1.0, OTLP endpoint, relay enablement/topic),
  `deploy/k8s/networkpolicy.yaml`.
- Monitoring images pinned & pulled: otel-collector-contrib 0.167.0,
  prometheus v3.17.0, grafana 13.4.0, loki/promtail 3.6.11, tempo 3.1.2.

**Remaining steps to close P2.5** (per `docs/briefs/P2.5-observability.md`):

1. Full verification: `mvn -B -ntp test`; integration suite; compose up with
   `full` + `monitoring` profiles and every brief probe (gateway→identity→
   Kafka round-trip trace in Tempo, Prometheus targets up, Grafana dashboards
   render, correlation/trace IDs in logs/traces); `helm template` touched
   charts. Fix anything red before replying.
2. File `docs/adr/ADR-008` only for a real deviation from brief/plan;
   otherwise record binding decisions in the reply.
3. Update `docs/RUNBOOK.md` (monitoring profile, ports, operator flows) +
   this CHECKLIST; append raw output to the brief's `## Reply`;
   Status → `replied`.
4. Commit locally (never push); leave the stack up and healthy with both
   profiles. Then the Supervisor re-runs the P2.5 gate independently.

**How to resume:** prefer resuming Implementer subagent session
`ses_d6b73bb92ffejYq56mADDLXMRQ` via the Task tool (its context is preserved).
Three resume attempts on 2026-12-20 each returned "Tool execution aborted" —
if it fails again, start a fresh `implementer` task whose prompt is the brief
plus this section, instructing it to verify the existing tree compiles and
tests pass first instead of redoing written work. Do not rewrite the WIP.

**Environment at pause:** Docker Desktop running; compose `full` stack up
(15 containers healthy; `monitoring` profile not yet started); Vault seeded
(dev-root-token); MailHog :8025; gateway :8080; identity host-internal.
The phases 2.5–8 orchestration goal was reported blocked at this pause;
resume orchestration from this section (P2.5 close-out first).

## Follow-ups (non-blocking, carried from phase gates)

From the Phase 2 gate (details + evidence in `docs/briefs/P2-identity-rbac.md`
§ Gate verdict):

- **F1** — test-only `@Autowired` field injection
  (`RbacIntegrationTest.java:110`); fix or amend the "no `@Autowired` anywhere"
  wording to "production code".
- **F2** — lockout-recovery coverage lives in the unit suite
  (`AuthServiceTest.java:247`), not the integration suite as the P2 Reply
  claimed; no integration-level recovery test.
- **F3** — dev-only literal secret defaults in repo (`init-secrets.sh`
  bootstrap-admin password, `.env.example` postgres); Phase 8 must rotate/remove
  for production.
- **F4a** — `execution-worker` container exits 0 immediately; revisit with the
  Phase 4 worker loop.
- **F4b** — `learning`, `visualization`, `notification`, `progress`,
  `analytics` poms declare `flyway-core` without `spring-boot-flyway` (Boot 4
  split autoconfiguration): Flyway will never run for them. Small follow-up
  brief required **before Phase 3** (learning needs its migrations).
- **F5** — gateway routing still has no contract tests (standing since Phase 1).
- **F6** — commit `5e3632a` is local-only (push withheld); verify CI green on
  push.
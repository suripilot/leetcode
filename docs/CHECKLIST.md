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
- [x] Observability config added (P2.5, all non-secret): `config-repo/application.yaml`
      (ECS structured logs, actuator exposure `health,info,prometheus,metrics`,
      dev sampling 1.0, OTLP endpoint under the Boot 4 property names — ADR-008 §1)
      and `config-repo/identity.yaml` (outbox relay enablement + `user-events`
      topic, Kafka producer bootstrap/serializers). No new Vault keys; Grafana
      dev admin creds are env-only (`.env.example`, RUNBOOK precedent)
- [x] `application.yml` defaults work with `docker compose up` — full stack
      verified healthy (15 containers; +6 more with the `monitoring` profile)

## Delivery

- [x] `mvn -B -ntp test` green on the full reactor — local + CI (16 modules)
- [x] Docker images build via `deploy/docker/Dockerfile.service` — compose +
      CI build all 10 modules
- [x] Helm chart renders (`helm template`) and values per environment exist —
      `values-dev/staging/prod.yaml` for all 9 services
- [x] CI workflows pass — CI + Release runs green on `master`; images pushed to
      `docker.io/gallantsuri1/<module>` (tags `latest` + `sha-<commit>`)
- [x] `docs/RUNBOOK.md` updated if operator-facing behavior changed — minikube
      deploy steps + Docker Hub CI/CD sections + P2.5 monitoring stack section
      (profile commands, ports, query recipes, k8s parity)
- [x] Deviations from the plan recorded as an ADR in `docs/adr/` — ADR-001..008
      (ADR-006: Docker Hub registry switch; ADR-008: observability baseline
      adaptations — Boot 4 OTel properties, Tempo host port, async relay trace
      boundary, scrape exclusions)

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
| P2.5 | 2.5 — Observability | in-progress (parked 2026-12-20) — implementation complete, unit suite green at park; verification reply + gate pending; see § Current resume point | `docs/briefs/P2.5-observability.md` |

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
      (all services inherit); transactional outbox relay with explicit W3C
      `traceparent` injection through Kafka; monitoring stack (OTel collector,
      Prometheus, Grafana, Loki, Promtail, Tempo) under the additive compose
      `monitoring` profile + k8s parity manifests; deviations in ADR-008.
      **Parked 2026-12-20: implementation complete and committed in a
      compilable, unit-green state; verification reply + gate pending —
      see § Current resume point**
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

## Current resume point (2026-12-20, parked mid-P2.5 at user request)

Phase 2.5 (observability) implementation is **complete but parked**. Parked
state verified at park time: `mvn -B -ntp test-compile` BUILD SUCCESS and the
full unit suite green (89 tests, `mvn -B -ntp test`); compose stack up and
healthy with `full` + `monitoring` profiles (15 + 6 containers). The park
commit on `master` (local only, nothing pushed) contains this CHECKLIST
update, the P2.5 brief status fix, ADR-008, the RUNBOOK monitoring section,
all implementation code/tests, `deploy/monitoring/**`, `deploy/k8s/monitoring/`,
the compose `monitoring` profile, `.env.example`, and config-repo changes.

**What is NOT done (next run picks these up, in order):**

1. Verification evidence — run and record: integration suite
   (`mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"`), the
   brief's live probes (gateway→identity→Kafka round-trip trace in Tempo,
   Prometheus targets up, Grafana dashboards incl. correlation-lookup,
   `X-Correlation-Id`/traceId in logs), `helm template` touched charts.
2. Append the raw output to `docs/briefs/P2.5-observability.md` § Reply
   (currently an empty placeholder) and set its Status → `replied`.
3. Supervisor re-runs the P2.5 gate independently, then Phase 3 — with the
   F4b `spring-boot-flyway` follow-up brief **first** (learning needs its
   migrations).

**How to resume:** the old Implementer subagent session
`ses_d6b73bb92ffejYq56mADDLXMRQ` is NOT reliably resumable (four Task-tool
resume attempts on 2026-12-20 each returned "Tool execution aborted").
Start a fresh `implementer` task whose prompt is the brief plus this section,
instructing it: the implementation is complete and committed — do NOT redo
it; only run verification (fix anything red), write the Reply, fix the brief
status, and commit.

**Environment at park:** Docker Desktop running; compose stack up and healthy
with `--profile full --profile monitoring`; Vault seeded (dev-root-token);
MailHog :8025; gateway :8080; Prometheus :9090; Grafana :3000 (dev admin
`admin`/`admin`, anonymous Viewer enabled); Loki :3100; Tempo :3200;
identity host-internal. The phases 2.5–8 orchestration goal was stopped at
the user's park request; resume orchestration from this section.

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
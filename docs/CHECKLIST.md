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
- **Migrations:** any phase whose services own Flyway migrations: replay
  every migration file against a throwaway Postgres (fresh schemas,
  `ON_ERROR_STOP=1`) before the verdict — standing since P3-0 / ADR-009
  (follow-up F12).

## Delegation briefs

Briefs live in `docs/briefs/<TASK-ID>-<slug>.md`; the Implementer's reply is
appended to the same file under `## Reply`. Lifecycle:
`issued → in-progress → replied → gate-PASS | gate-FAIL`.

| Brief | Phase | Status | File |
|-------|-------|--------|------|
| P2 | 2 — Identity & RBAC | gate-PASS (PASS-WITH-FINDINGS) 2026-12-20 — verdict + findings F1–F6 in the brief's "Gate verdict" section | `docs/briefs/P2-identity-rbac.md` |
| P2.5 | 2.5 — Observability | gate-PASS (PASS-WITH-FINDINGS) 2026-12-20 — verdict + findings F7–F11 in the brief's "Gate verdict" section | `docs/briefs/P2.5-observability.md` |
| P3-0 | 3 prerequisite — Flyway autoconfig (closes F4b) | gate-PASS (**PASS**, no findings) 2026-12-20 — verdict in the brief's "Gate verdict" section; F4b closed; gate re-ran the sweep (11/11), both suites (89 unit + 32/32 integration), and the live Flyway proof | `docs/briefs/P3-0-flyway-autoconfig.md` |
| P3 | 3 — Learning + Visualization | replied 2026-12-20 — evidence in the brief's "Reply" section; work committed locally (not pushed) | `docs/briefs/P3-learning-visualization.md` |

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
- [x] Phase 2.5 — Observability: OTel tracing/metrics in common libs
      (all services inherit); transactional outbox relay with explicit W3C
      `traceparent` injection through Kafka; monitoring stack (OTel collector,
      Prometheus, Grafana, Loki, Promtail, Tempo) under the additive compose
      `monitoring` profile + k8s parity manifests; deviations in ADR-008.
      **Gate 2026-12-20: PASS-WITH-FINDINGS** (verdict + findings F7–F11 in
      `docs/briefs/P2.5-observability.md` § Gate verdict)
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

## Current resume point (2026-12-20, P3-0 gate PASSED — P3 REPLIED, gate pending)

P3-0 (Flyway autoconfig, F4b): **gate-PASS 2026-12-20, no findings — F4b
CLOSED.** The gate independently re-verified every Revision 1 claim at
commit `d63c3a8`: SQL scope = exactly the two authorized one-token edits;
F12 sweep on the committed files = 11/11 CLEAN on a fresh
`postgres:17-alpine` (learning 23|150|2|2; visualization padded UUID);
both Maven suites re-run (89 unit + 32/32 integration, BUILD SUCCESS);
live Flyway proof re-confirmed on all five services (every history
`success = true`; monitoring untouched); hygiene greps clean; CHECKLIST +
RUNBOOK inside the same commit; no phase box ticked and no verdict written
by the Implementer. Full evidence in
`docs/briefs/P3-0-flyway-autoconfig.md` § Gate verdict.

**Phase 3 (Learning + Visualization): REPLIED 2026-12-20** —
`docs/briefs/P3-learning-visualization.md` § Reply; Status `replied`.
Single pass per the brief, binding decisions D1–D8 honoured, **no ADR
needed** (next free number remains **ADR-010**). Landed: learning catalog
+ detail APIs over the seeded 150/23 catalog with hidden-test-case
stripping; Two Sum rich content `V4__two_sum_content.sql` (sections A–I,
all-original prose/code, one PUBLISHED v1); visualization step-schema
(JSON Schema draft 2020-12) + two-layer validator + seeded Two Sum
walkthrough `V2__visualization_content.sql` (plain UUID problem reference,
no cross-DB FK). In-service `PROBLEM_VIEW` method security (no gateway/
security-config changes). Evidence: full reactor unit suite green
(111 tests), full reactor integration pass green (51 tests — learning 12,
visualization 9, real Testcontainers coverage for both), F12 replay clean twice on a
throwaway `postgres:17-alpine` (learning V1–V4 + visualization V1–V2,
`ON_ERROR_STOP=1`, second run immediately pre-reply), live gateway probes
for AC1–AC6 incl. `correlation.id`-stamped traces and request-scoped ECS
log lines, `helm template` 10/10 charts render, hygiene greps clean.
CHECKLIST + RUNBOOK updated in the same commit. **Not pushed** (Supervisor
handles push/CI at gate). Phase 3 box deliberately NOT ticked — gate-graded.

**What is NOT done (next run picks these up, in order):**

1. **P3 gate** (Supervisor): independent re-verification incl. the standing
   Migrations replay (F12) over learning V1–V4 + visualization V1–V2;
   verdict in the brief; push + CI/Release check follow.
2. **Phase 4** (Execution + Progress) after the gate.

**Environment at resume time:** Docker Desktop running; compose stack up and
healthy with `--profile full --profile monitoring` (21 containers); learning
+ visualization rebuilt from the P3 work commit and healthy (Flyway applied
V4 / V2 on their live schemas); Vault seeded (dev-root-token); gateway
:8080; Prometheus :9090 (learning :8083 + visualization :8084 targets up);
Grafana :3000 (dev admin `admin`/`admin`, anonymous Viewer enabled);
Loki :3100; Tempo :3200; MailHog :8025; identity host-internal. Minikube is
NOT running (the cluster-free AC8 precedent holds).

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
  **Update (P3-0, 2026-12-20):** root cause confirmed; `spring-boot-flyway`
  added to all five poms (committed `60ce8dc`). F4b stays **open**: the
  fresh-DB migration sweep found two broken migrations (learning V2,
  visualization V1), so the catalog seed still does not apply. ADR-009
  **accepted** 2026-12-20 (Revision 1 approves the two one-token fixes);
  F4b closes when the P3-0 gate verifies the live proof.
  **Update (P3-0 Revision 1, 2026-12-20):** both fixes landed and verified
  — full-repo 11-file sweep on the fixed files **11/11 clean**; live proof
  on the rebuilt stack: Flyway applied all five schemas (learning v1–v3
  incl. the catalog seed — 150 problems / 23 categories; every history row
  `success = true`). F4b annotated **fix-landed / AC3-proven**; formal
  closure at the P3-0 gate verdict.
  **Resolved 2026-12-20 (P3-0 gate PASS):** gate re-verification
  confirmed — independent 11/11 sweep on the committed files, 89 unit +
  32/32 integration green, live Flyway proof on all five services
  (every history `success = true`). **Closed.**
- **F5** — gateway routing still has no contract tests (standing since Phase 1).
- **F6** — commit `5e3632a` is local-only (push withheld); verify CI green on
  push. Resolved 2026-12-20: pushed; CI + Release green on `master`.

From the Phase 2.5 gate (details + evidence in
`docs/briefs/P2.5-observability.md` § Gate verdict):

- **F7** — gateway spans lack the `correlation.id` attribute (reactive MDC
  best-effort; identity spans carry it; the round trip is one trace via W3C).
  Follow-up: reactive-context-based gateway span processor. **P3 update
  (2026-12-20):** re-confirmed live — learning/visualization spans carry the
  client-sent `X-Correlation-Id` as `correlation.id` end-to-end; only the
  gateway's own spans lack it.
- **F8** — pre-existing gateway `UnsupportedOperationException` logged on
  committed responses (`ReadOnlyHttpHeaders.set` in the reactive correlation
  path; response still 201). Filter predates P2.5 (`e1b3cee`). **P3 update
  (2026-12-20):** re-confirmed live on every P3 gateway probe — fires on
  committed 200 responses too (ERROR-level noise + connection churn;
  responses deliver correctly). Still a follow-up candidate; gateway is out
  of P3 scope.
- **F9** — identity→user-rbac trace discontinuity: the outbound RestClient
  is not instrumented, so the hop starts its own trace.
- **F10** — `bcprov-jdk18on:1.82` literal pin in `services/identity/pom.xml`
  (Boot BOM does not manage bouncycastle; pre-existing since Phase 2).
  Dependency-hygiene follow-up.
- **F11** — `deploy/k8s/` has no `kustomization.yaml` (plain manifests);
  structural checks need a synthesized kustomization. Minor ops follow-up.
- **F12** — process (from ADR-009 § Consequences, accepted 2026-12-20):
  both P3-0 migration defects were invisible because no phase ever
  replayed the files against a fresh DB. Standing rule instituted the
  same day (Phase Gate Checklist "Migrations" bullet); closed at
  registration — carried here for visibility only.
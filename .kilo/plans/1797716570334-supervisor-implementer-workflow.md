# Supervisor / Implementer Agent Workflow + Remaining Build-Out Plan

## Status (2026-12-27, verified)

- Deliverable 1 COMPLETE and unchanged since issuance: `.kilo/agent/supervisor.md`,
  `.kilo/agent/implementer.md`, `docs/WORKFLOW.md`, CHECKLIST gate/checklist
  extension, ADR-006 registry correction.
- Loop position: **step 5 (Advance)** — phases 1, 2, 2.5, 3, 4 and 5 are
  all gated. Live ledger: `docs/CHECKLIST.md` (phase status + findings
  F1–F21); latest verdict: Phase 5 Frontend **PASS** (umbrella
  `docs/briefs/P5-frontend.md` § Phase 5 acceptance verdict, 2026-12-27).
  Next brief: Phase 6 — Notification + Analytics (audit-first).
- Readiness snapshots (WORKFLOW step 5, every 3 phases): delivered for
  Phase 3 (`docs/readiness-snapshot-2026-12-20.md`); next due at the
  Phase 6 gate.
- Open findings (all Phase 8 hardening lane): F15, F19, F20, F21. Next
  free ADR: **ADR-011**.
- Remaining phases (each = brief → implement → gate): 6 → 7 → 8.

## Context

Architecture plan (authoritative): `C:\Users\Home\.local\share\kilo\plans\1797716570334-leetcode150-academy-plan.md` (v2: 9 microservices + config-server on Kubernetes, Config Server + Vault, Kafka day one, Docker Hub CI/CD — ADR-006 supersedes the plan's original GHCR assumption, corrected 2026-12-20 — Helm direct deploy).

**Verified repo state (2026-12-20, this session):**
- 4 commits; skeleton complete (~20%): 10 service modules + `common/` libs, reactor green, CI/CD publishing `docker.io/gallantsuri1/*`, compose (15 containers) + minikube healthy, Postgres 7 Flyway-baselined DBs, Redis, Vault seeded, Kafka, Config Server, Mailhog.
- Catalog data seeded in learning DB (150 problems / 23 categories) — **no code serves it**.
- Gateway: routing, rate limiting, JWT enforcement configured; **no issuer exists → everything 401s**.
- **Zero controllers in any service.** No frontend. 2 unit tests total. Outbox/Kafka not wired.
- **OpenTelemetry: NOT covered.** Grep across repo: zero hits for opentelemetry/otel/tracing/micrometer/prometheus/jaeger/loki/grafana. Only observability today: actuator health probes + `CorrelationIdFilter` in `common-web`.
- Existing docs: `docs/CHECKLIST.md`, `docs/RUNBOOK.md`, ADR-001..006. `.kilo/` contains only `plans/`.

**Resolved decisions (this session):**
1. Workflow materialization: **agent definitions in `.kilo/agent/` + `docs/WORKFLOW.md` protocol doc**. Supervisor session orchestrates; where write-capable subagents exist it delegates via Task tool, otherwise it writes delegation briefs for the implementation session.
2. Observability: **early explicit phase** (right after Identity) — OTel wiring in common libs so all 9 services inherit tracing/metrics, plus monitoring stack in compose + k8s.

## Deliverable 1: Workflow assets

### 1.1 `.kilo/agent/supervisor.md` (role definition)

Sections to include:
- **Identity:** Principal Architect & Delivery Supervisor. Does NOT write feature code. Owns: plan conformance, gate verification, delegation, readiness sign-off.
- **Inputs it reads first:** architecture plan (path above), `docs/CHECKLIST.md`, `docs/WORKFLOW.md`, `docs/RUNBOOK.md`, latest ADRs, `git log`.
- **Audit procedure (per task/phase):** (1) verify claims against code — grep/read, never trust reports; (2) run verification commands (`mvn -B -ntp test`, `helm template`, compose health, curl probes); (3) score against the Phase Gate Checklist (§2); (4) verdict: PASS / PASS-WITH-FINDINGS / FAIL with evidence.
- **Delegation brief template:** Task ID, phase, scope boundaries (files/modules in scope), industry-standard requirements, acceptance criteria (testable), verification commands the Implementer must run and paste output of, definition of done, constraints (no scope creep, ADR for deviations).
- **Production-readiness sign-off criteria:** all phases PASS, SLO dashboards live, security suite green, rollback tested, RUNBOOK current.

### 1.2 `.kilo/agent/implementer.md` (role definition)

Sections:
- **Identity:** Senior developer executing one delegation brief at a time. No architecture changes without Supervisor brief or ADR.
- **Non-negotiables (industry standards):** constructor injection only; no TODO/stub/placeholder in critical paths; secrets only via Vault/Config Server (never plaintext, never in repo); `X-Correlation-Id` propagated on every inbound/outbound call; OTel tracing + metrics inherited from common libs (never re-invented per service); cross-service refs as remote IDs only (no cross-DB FKs); constructor-injected Feign/RestClient with timeouts + circuit breakers; validation on all inputs; structured JSON logs.
- **Definition of done per task:** unit tests for new logic; Testcontainers integration tests (tagged `integration`) for persistence; security negative tests (401 unauthenticated / 403 wrong-role) for every new endpoint; `mvn -B -ntp test` green full reactor; CHECKLIST.md updated; RUNBOOK updated if operator-facing; ADR filed for any deviation.
- **Escalation:** when a brief conflicts with reality or the architecture plan, STOP and report to Supervisor via board/brief reply — do not improvise.

### 1.3 `docs/WORKFLOW.md` (protocol)

The loop, written as an ordered procedure:
1. **Audit** (Supervisor): verify current state vs CHECKLIST phase status + plan; record findings with evidence.
2. **Brief** (Supervisor): emit next delegation brief using the template; one phase (or phase-slice) per brief; mark briefs in CHECKLIST.
3. **Implement** (Implementer session/worker): execute brief; run required verification commands; paste outputs into the brief reply; update CHECKLIST.
4. **Verify gate** (Supervisor): re-run audits independently; run Phase Gate Checklist (§2); verdict PASS/FAIL. FAIL → findings list → new brief (not negotiation).
5. **Advance:** next brief or phase sign-off. Every 3 phases: Supervisor produces a readiness snapshot (what works E2E, what's missing, risks).
- **Cross-session mechanics:** briefs/replies live in the brief reply thread (and board when both sessions share one); Supervisor never edits feature code directly; Implementer never edits plan/ADR without Supervisor approval.

## Deliverable 2: Phase plan with Supervisor gates

Order (each = one brief → implement → gate):

- **Phase 2 — Identity & RBAC:** register/login/refresh rotation/JWKS endpoint/email verify/lockout in `identity`; roles/permissions/assignment/audit in `user-rbac`; gateway switches from blanket-401 to real JWT validation. *Gate:* auth E2E happy path + lockout + rotation as tests; negative security tests; secrets from Vault only.
- **Phase 2.5 — Observability (NEW, explicit):** add `micrometer-tracing-bridge-otel` + OTLP exporter + `micrometer-registry-prometheus` to `common-web`/`common-events` (all services inherit); tracing context propagated through Kafka events (W3C traceparent in event headers); compose + k8s monitoring stack: OTel collector, Prometheus, Grafana (provisioned dashboards incl. correlation-ID lookup), Loki, Tempo; scrape configs + ServiceMonitors; `X-Correlation-Id` visible in traces and logs. *Gate:* trace of a gateway→service→Kafka round trip visible in Tempo; metrics endpoint scraped; dashboards render in Grafana.
- **Phase 3 — Learning + Visualization:** problem/category/detail APIs serving the seeded 150 catalog; Two Sum rich content (sections A–I: beginner explanation, hints, brute-force + optimized Java 25 solutions, complexity, test cases visible+hidden, knowledge checks) as versioned JSON; `visualization` service JSON step-schema + API; React renderer framework (array primitive) — renderer lands with Phase 5 frontend but schema/content in Phase 3. *Gate:* catalog count = 150 + category counts match official plan; Two Sum content versioned; step-schema validation tests.
- **Phase 4 — Execution + Progress:** execution API + worker; sandbox image (Java 25, non-root, `--network=none`, CPU/mem/pids/time limits); compile → visible tests → hidden tests; submission persistence; outbox → `submission-events`; progress tracking/streaks/bookmarks/notes consumers. *Gate:* correct/wrong/TLE/compile-error cases; sandbox security suite (no network, memory bomb, file write, fork bomb); hidden tests never leak; progress updates on solve.
- **Phase 5 — Frontend (NEW explicit item):** Vite + React + TS + MUI + Tailwind + Monaco + TanStack Query; landing, auth, roadmap, Two Sum learning page (all §6 sections), workspace, submission results, dashboard; Playwright E2E of the full Two Sum journey (learn → visualize → code → submit → progress). *Gate:* E2E green against compose/minikube; a11y contrast pass.
- **Phase 6 — Notification + Analytics:** Kafka consumers end-to-end (`notification-events`, `analytics-events`); email via Mailhog (dev); reminders; in-app notifications; analytics ingestion + rollups. *Gate:* solve → progress → streak → notification → analytics rollup verified E2E; idempotent-consumer replay tests.
- **Phase 7 — Admin & content ops:** content CRUD/publish workflow, RBAC admin, audit viewer, rate-limit config. *Gate:* publish/unpublish flips visibility; audit events recorded; permission negatives tested.
- **Phase 8 — Hardening / production readiness:** HPA/PDB/NetworkPolicy verification, k6 load tests, Trivy + dependency scanning, SLO dashboards, rollback drill (`helm rollback`), security review of gateway/sandbox, RUNBOOK finalization. *Gate:* Supervisor production-readiness sign-off (§1.1).

### Phase Gate Checklist (Supervisor runs per phase; extends `docs/CHECKLIST.md`)

- Code: constructor injection; no TODOs/stubs; correlation IDs; no plaintext secrets; no cross-DB FKs.
- Tests: unit + Testcontainers integration + security negatives (+ contract tests for new inter-service payloads); full reactor green.
- Observability: new endpoints traced; metrics exported; correlation ID in logs/traces.
- Delivery: compose + `helm template` healthy; CI green; CHECKLIST/RUNBOOK updated; deviations ADR'd.

## Risks

- This session's Task tool is read-only (`explore`) — Supervisor delegates across sessions via briefs, not in-session workers; WORKFLOW.md must make that the default path.
- Windows dev machine: monitoring stack (Tempo/Loki/collector) adds ~4 containers; provide a `--profile minimal` exclusion like ADR-001 profiles.
- Sandbox hardening differs Windows (Docker Desktop) vs Linux (cluster) — document delta, enforce identical limits in both.
- Boot 4.2.1 is recent: verify micrometer-tracing/OTel artifact versions against the Boot 4.2.1 BOM before Phase 2.5; ADR any fallback.

## Validation

1. Workflow assets exist and are internally consistent (agent files reference WORKFLOW.md; CHECKLIST references gates).
2. First Supervisor audit run reproduces the verified state above (zero controllers, no OTel) — proves the audit procedure works.
3. Phase 2 brief is emitted using the template; acceptance criteria are testable commands.
4. After Phase 2.5: `curl` Prometheus targets + one Tempo trace spanning gateway→identity proves the gate.
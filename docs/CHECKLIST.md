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
| P3 | 3 — Learning + Visualization | gate-PASS (**PASS-WITH-FINDINGS**) 2026-12-20 — verdict in the brief's "Gate verdict" section; F13 registered; gate re-ran the sweep (6/6), both suites (111 unit + 51 integration), and the live AC1–AC6 probes | `docs/briefs/P3-learning-visualization.md` |
| P4 | 4 — Execution + Progress | **split into P4a/P4b** 2026-12-20 (Supervisor revision 1 — the first Implementer session hit the harness 131k-token context ceiling after landing only the execution API skeleton; phase-slice briefs per the plan). **Phase verdict recorded: PASS-WITH-FINDINGS (2026-12-27)** - umbrella brief § Phase 4 acceptance verdict; F15 carried (non-blocking) | `docs/briefs/P4-execution-progress.md` (shared registry) |
| P4a | 4a - Execution core (API/worker/sandbox/judging content) | **gate PASS-WITH-FINDINGS (2026-12-20)** - gate final verdict on `15d8442`: unit **155** green (`unit-final.log`), full-reactor integration **79** green (`integration-final.log`), F12 replay V1–V2 clean, helm 9/9, hygiene/scope clean; F14/F16 fixed rev 3/4 (worker Running), F17/F18 fixed rev 5 (LEARNING_URI + gateway beforeCommit; gateway errors 0); fail-fast demo bad image → exit 1 explicit preflight cause, restored Running; live probes five verdicts ACCEPTED/WA/CE/TLE/RE (curlExit 0), hidden-leak 0 + fixed message, RUN mode 3 visible/0 leak, 401/404/400/400/422, pagination envelope, gateway internal 401/404 + direct 401/200; outbox 8 PUBLISHED + 8 Kafka `submission.completed` events incl. gate correlationIds + `traceparent`; F4a closed; non-blocking follow-ups F15, F9 note, preflight message polish | `docs/briefs/P4a-execution-core.md` |
| P4b | 4b — Progress (consumer/streaks/bookmarks/notes) | **gate-PASS; units 1–3 complete (2026-12-27); Phase 4 closed** — re-sliced into 3 units (user-directed); unit 1 landed `abe4d96` (consumer + dedupe + streaks + V3 + read API summary/per-problem): Supervisor re-ran unit **160/160**, module IT **13/13** (+common-events 2/2), F12 V1–V3 clean, helm 10/10, hygiene clean, independent fresh-user live probe (0→1 solved/streak; DB dedup 1→2; Kafka lag 0; traceparent header). Unit 2 landed `e9d4e93` (bookmark/note CRUD + validation + route-collision): Supervisor re-ran unit **164/164**, module IT **24/24** (+common-events 2/2), full-reactor IT **102/102**, F12 n/a (no migration delta), hygiene clean, independent live probe (CRUD/idempotency/400/404/401 + boundary 4000/4001 live, dedupe replay `Skipped duplicate` with state unchanged, Tempo trace with 2 consume spans, lag 0). Unit 3 slice-gate polish (Supervisor-run, verification-only): helm 10/10, F12 5/5-file replay clean, hygiene 0/0, full live probe matrix green (five verdicts w/ submissionIds, hidden-leak 0, RUN 202+poll, 401/400x3/404/422, gateway-internal 401, AC5/AC7/AC4 parity 21/21) - verdicts in the slice briefs + umbrella § Phase 4 acceptance verdict | `docs/briefs/P4b-progress.md` |
| P5 | 5 — Frontend | **Phase verdict recorded: PASS (2026-12-27)** — sliced into 4 units (user direction: smallest unit first): u1 scaffold+auth, u2 catalog+learning+viz, u3 workspace+dashboard (re-sliced 3a/3b), u4 delivery+E2E+a11y; ALL units gate-PASS; verdict + F19–F21 in umbrella § Phase 5 acceptance verdict; full-reactor re-run unit 164 + integration 102 green; zero backend files across Phase 5 | `docs/briefs/P5-frontend.md` (shared registry) |
| P5-u1 | 5 unit 1 — scaffold + API client + auth flow | **gate PASS (2026-12-27)** on `6e7ece1` — Supervisor independent re-runs: lint/tsc/test/build exit 0, vitest 39/39 (7 files), OWN fresh-user probe through :5173 all green (unauth 401 -> register 201 -> MailHog 43-char token -> verify 204 -> login 200 -> categories 200, count sum 150), correlation echo exact, refresh family rotation + 401-on-reuse proven, hygiene sweeps clean (TODO hit = UUID template false positive); verdict in the brief § Gate verdict | `docs/briefs/P5-u1-scaffold-auth.md` |
| P5-u2 | 5 unit 2 — catalog (roadmap) + learning page + visualization renderer | **gate PASS (2026-12-27)** on `267aef7` — Supervisor independent re-runs: lint/tsc/build/prettier exit 0, vitest **108/108** (14 files, 69 new), OWN fresh-user probe through :5173 all green (categories 23/150, filtered 5/9/2, two-sum 8 content keys v1, steps 5 actions scan,lookup,record,scan,lookup, 3sum null, ghost slug 404, bad difficulty 400), correlation echo exact x2, lazy chunks, hygiene clean (0 Monaco imports/TODO/any/secrets/execution-calls); mode table verbatim; verdict in the brief § Gate verdict | `docs/briefs/P5-u2-catalog-learning.md` |
| P5-u3 | 5 unit 3 — Monaco workspace (section F) + progress/notes + dashboard | **re-sliced 3a/3b (2026-12-27)** — first implementer session exhausted its 128k context mid-run (groundwork uncommitted: `api/execution.ts`, `api/progress.ts`, queries/types/modes deltas; no commit, scope clean). **3a = workspace + execution — IMPLEMENTED + REPLIED 2026-12-27** (continuation session: checkpoint `fade742` protected the recovered green state; then lint/tsc/prettier/build exit 0, vitest 134/134, live AC3 journey through :5173 — register 201 → MailHog 43-char token → verify 204 → login 200 → exec 202 → COMPLETED WRONG_ANSWER w/ 3 visible rows → submit 202 → ACCEPTED → python 400 → unknown id 404, correlation echo exact; AC4 zero CDN in src/ + dist/ — MonacoEditor rewritten to a direct `monaco-editor` import because the @monaco-editor/react loader bundles an unreachable jsdelivr default; AC5 hygiene clean; monaco own chunk 3,303.70 kB + editor.worker 231.35 kB + java lang chunk 3.08 kB local, LearnProblemPage 42.86 kB = baseline 36.60 + 6.26 kB; evidence in the brief § Reply; **GATE PASS (2026-12-27)** — Supervisor independent re-runs on `2136a40`: lint/tsc/test/prettier/build exit 0, vitest 134/134, OWN probe **18/18** through :5173 (RUN COMPLETED WRONG_ANSWER 3 rows → SUBMIT COMPLETED ACCEPTED 3/3 → python 400 → unknown 404 → correlation echo exact), CDN/TODO/any sweeps 0, deviation 1 (direct monaco import, no loader layer) ACCEPTED, F19 candidate noted (identity validation-400 shape); verdict in the brief § Gate verdict), **3b = progress/notes + dashboard — IMPLEMENTED + REPLIED 2026-12-27** (ProgressNotesPanel on the learning page for ALL problems incl. content-null + DashboardPage replacement + unused `@monaco-editor/react`/`loader` deps dropped; lint/tsc/test/prettier/build exit 0, vitest 157/157 (23 new over 134), live AC3 probe ALL GREEN through :5173, DashboardPage chunk 7.17 kB lazy w/ 0 monaco, LearnProblemPage 41.69 kB = baseline −1.17 kB; evidence in the 3b brief § Reply; awaiting independent gate → **GATE PASS (2026-12-27)** — Supervisor independent re-runs on `8e4f31a`: toolchain exit 0, vitest 157/157 (17 files), OWN probe **35/35** through :5173 first-run clean (summary zeros → status null → bookmark 200/204 → notes 201/200/4001→400/204/unknown→404 → SUBMIT ACCEPTED → SOLVED + solvedCount 1 → history SUBMIT/ACCEPTED → corr echo exact), sweeps 0 (TODO/CDN/any/lockfile-entries; UUID hits = test fixtures only, runtime resolves by slug), DashboardPage 7.17 kB lazy 0 monaco, LearnProblemPage 41.69 kB (−1.17 vs baseline), all 3 deviations accepted, npm-audit observation → Phase 8 lane; verdict in the brief § Gate verdict); original u3 brief remains the shared fact source; P4b precedent | `docs/briefs/P5-u3a-workspace.md` |
| P5-u4 | 5 unit 4 — delivery (Dockerfile/nginx/compose web/helm web/CI) + E2E + a11y + RUNBOOK | **IMPLEMENTED + REPLIED 2026-12-27** — Dockerfile.web (node:24-alpine → pinned nginx:alpine) + nginx vhost (SPA fallback, `/api/` proxy, Origin strip: register 403→201 proven), compose `web` (`full` profile, `${WEB_PORT:-3000}:80`, wget healthcheck), standalone helm web chart (library chart hardcodes Java actuator probes; dev/staging/prod overlays render exit 0), additive CI `frontend` job (js-yaml parse exit 0), Playwright E2E vs :3000 **2/2 passed 18.1s** (full Two Sum journey incl. MailHog token fetch; axe **0 serious/critical** on all 6 pages, 4 moderate logged), RUNBOOK `## Phase 5 — Frontend` section, full-reactor `mvn test` BUILD SUCCESS **164** unit tests, frontend toolchain exit 0 + vitest **157/157**; evidence in the brief § Reply; **GATE PASS (2026-12-27)** — Supervisor independent re-runs on `b070560`: toolchain exit 0 + vitest 157/157, OWN E2E **2/2 passed 22.1s** vs :3000 (axe 0 serious/critical x6 pages), AC2 probes green (web healthy ~3s, SPA fallback 200, /api proxy 401, gateway :8080 unchanged, asset cache immutable; Grafana stopped/restore per the RUNBOOK collision note; 22 containers restored), helm web + 3 overlays exit 0 + gateway spot-render, ci.yml parse + compose config validate, scope 34 files in-set + ZERO backend files across Phase 5, all 7 deviations accepted (standalone chart, Origin strip, port collision, security contexts, ingress off, .monaco-editor exclusion, a11y src touches); verdict in the brief § Gate verdict; release.yml web image + npm audit triage remain registered follow-ups (Phase 8 lane) | `docs/briefs/P5-u4-delivery-e2e.md` |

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
- [x] Phase 3 — Learning + Visualization: problem/category/detail APIs
      serving the seeded 150 catalog; Two Sum rich content (sections A–I)
      as versioned JSON; visualization step-schema + API
      **Gate 2026-12-20: PASS-WITH-FINDINGS** (verdict + findings F13 in
      `docs/briefs/P3-learning-visualization.md` § Gate verdict; F7/F8
      carried). Box checked at P4 issuance — ledger correction; the
      verdict itself was recorded in commit `8ce3b0d`.
- [x] Phase 4 — Execution + Progress: execution API + sandbox worker;
      submission persistence; outbox → `submission-events`; progress/
      streaks/bookmarks/notes
      **Gate 2026-12-27: PASS-WITH-FINDINGS** (delivered as P4a + P4b
      units 1–3; verdict + F15 carry in
      `docs/briefs/P4-execution-progress.md` § Phase 4 acceptance verdict)
- [x] Phase 5 — Frontend: Vite + React + TS + MUI + Tailwind + Monaco +
      TanStack Query; landing/auth/roadmap/learning/workspace/dashboard;
      Playwright E2E of the full Two Sum journey
      **Gate 2026-12-27: PASS** (units u1–u4 all gate-PASS; verdict in
      `docs/briefs/P5-frontend.md` § Phase 5 acceptance verdict; F19–F21
      registered, Phase 8 lane; full-reactor re-run unit 164 +
      integration 102 green; zero backend files across Phase 5)
- [ ] Phase 6 — Notification + Analytics: Kafka consumers end-to-end
      (`notification-events`, `analytics-events`); email via Mailhog;
      in-app notifications; analytics ingestion + rollups
- [ ] Phase 7 — Admin & content ops: content CRUD/publish workflow, RBAC
      admin, audit viewer, rate-limit config
- [ ] Phase 8 — Hardening / production readiness: HPA/PDB/NetworkPolicy
      verification, k6 load tests, Trivy + dependency scanning, SLO
      dashboards, rollback drill (`helm rollback`), RUNBOOK finalization;
      Supervisor production-readiness sign-off

## Current resume point (2026-12-27 - Phase 5 CLOSED (PASS); Phase 6 brief next)

**UPDATE (post-P4a gate, 2026-12-20):** P4a final gate verdict
**PASS-WITH-FINDINGS** on `15d8442` (verdict in
`docs/briefs/P4a-execution-core.md` section Gate verdict - P4a final).
Revisions 3-5 fixed F14 (socket group_add), F16 (non-daemon poll thread),
F17 (`LEARNING_URI` wiring), F8/F18 (gateway `beforeCommit` correlation
header); gate re-ran full-reactor unit **155** green + integration **79**
green, F12 replay clean, helm 9/9, hygiene/scope clean, fail-fast demo exit
1 on absent image, five-verdict live probes + hidden-leak 0 + RUN mode +
negatives/pagination + gateway/internal containment + outbox 8 PUBLISHED /
8 Kafka `submission.completed` events with `traceparent`. **Next action:**
launch the P4b Implementer session on `docs/briefs/P4b-progress.md`
(facts: 155 unit total, execution/gateway patterns; stack is up, 21
containers, worker Running, `ldb_execution` present, Vault seeded).

**UPDATE (post-P4b unit 1 gate, 2026-12-27):** P4b re-sliced by user
direction into **3 units** (step-by-step) after two full-slice Implementer
dispatches were cancelled; the inherited uncommitted WIP was audited and
kept. **Unit 1 gate PASS** on `abe4d96` (verdict in the brief's "Unit 1
gate verdict" section): submission consumer + dedupe + streaks + V3 + read
API (`summary`/per-problem). Supervisor re-ran everything independently:
unit **160/160**, module IT **13/13** (+ common-events 2/2; needs `-am`),
F12 V1–V3 clean, hygiene/scope clean, own fresh-user live probe (delta
0→1 solved/streak, DB dedup 1→2, Kafka lag 0, live `traceparent` header).
**Next action:** unit 2 Implementer — AC7 bookmark/note CRUD REST
(entities/repos/DTOs/`NoteRequest` validation already committed),
route-collision extension (`notes` literal), live dedupe + Tempo probes,
full-reactor integration re-run; then unit 3 slice-gate polish (helm 10/10,
full probe matrix, Phase 4 verdict in the umbrella brief).

**UPDATE (post-P4b unit 2 gate, 2026-12-27):** **Unit 2 gate PASS** on
`e9d4e93` (verdict in the brief's "Unit 2 gate verdict" section): AC7
bookmark/note CRUD REST + validation + route-collision extension.
Supervisor re-ran independently: full-reactor unit **164/164**, module IT
progress **24/24** (+ common-events 2/2), full-reactor integration
**102/102**, F12 n/a (no migration delta), hygiene/scope clean, own live
probe (CRUD/idempotency/400/404/401 + boundary 4000/4001 live, dedupe
replay -> `Skipped duplicate` with dedup/state/streak unchanged, Tempo
trace = execution publish + 2x progress consume, lag 0). `e9d4e93` was
local-only at gate time; pushed together with the verdict-docs commit.
**Next action:** unit 3 slice-gate polish - COMPLETE (2026-12-27,
Supervisor-run, verification-only). helm 10/10, F12 5/5-file replay clean
(execution V1-V2 + progress V1-V3), hygiene 0/0, execution-worker Running,
full live probe matrix green on a fresh user (five verdicts with
submissionIds, hidden-leak 0 + fixed message, RUN 202+poll, 401/400x3/
404/422, gateway-internal 401, pagination envelope, AC7 compact re-run,
AC5 delta, outbox parity 21/21 + traceparent tail). Evidence:
`C:\Users\Home\AppData\Local\Temp\opencode\p4-u3-gate\`. Phase 4
acceptance verdict **PASS-WITH-FINDINGS** recorded in the umbrella brief
§ Phase 4 acceptance verdict; CHECKLIST Phase 4 box ticked. No new
findings; F15 carries into Phase 8.

**Next action:** Phase 5 (Frontend) brief issuance per
`docs/WORKFLOW.md` order. Demo-ready note: 150 problems browsable, but
only Two Sum has published content/test cases for end-to-end execution
(content authoring for the rest lands in Phase 7).

**UPDATE (P5 issuance, 2026-12-27):** Phase 5 briefs issued - umbrella
`docs/briefs/P5-frontend.md` (audit + decisions D1–D9 + 4-unit slice) and
`docs/briefs/P5-u1-scaffold-auth.md` (scaffold + API client + auth flow,
AC1–AC7). Next: dispatch the unit-1 Implementer (fresh subagent), then
independent gate. Plan-wording note: minikube stays down (standing rule);
E2E runs against compose only.

**UPDATE (P5-u1 replied, 2026-12-27):** Implementer delivered unit 1
(scaffold + API client + auth flow) as `frontend/` + this docs update in one
commit (hash in `git log`; NOT pushed — Supervisor pushes at the gate):
lint/tsc/build/prettier exit 0, lockfile committed, vitest **39/39** across 7
files (api client 8, auth store 11, pages 15, shell 5), live proxy journey
through :5173 (unauth 401 -> register 201 -> MailHog 43-char token -> verify
204 -> login 200 -> authenticated categories 200) + `X-Correlation-Id` echo
round trip via `curl -D`; hygiene greps clean (0 TODO/FIXME/stub under
`frontend/src`). Reply with per-AC evidence in
`docs/briefs/P5-u1-scaffold-auth.md`; evidence logs + reusable probe script
under `C:\Users\Home\AppData\Local\Temp\opencode\p5-u1\`. **Next action:**
Supervisor gate on the unit-1 commit (independent re-runs of lint/tsc/test/
build + fresh-user live probe), then dispatch unit 2 (catalog + learning +
visualization) per the umbrella.

**UPDATE (P5-u2 issued, 2026-12-27):** unit-2 brief issued
(`docs/briefs/P5-u2-catalog-learning.md`) with every API shape probed live
first (categories/problems/detail/content keys/steps data shapes/testCases/
executionTrace/complexityComparison/knowledgeChecks). Supervisor
clarification S1 recorded in the umbrella: section F (Monaco workspace) is
unit-3 scope; unit 2 delivers sections A–E, G (read-only), H, I + six-mode
switcher + content-null degradation. **Next action:** dispatch the unit-2
Implementer (fresh subagent), then independent gate.

**UPDATE (P5-u1 gate PASS, 2026-12-27):** Supervisor independently re-ran
everything on `6e7ece1` (scope verified: `frontend/**` + 2 doc files only):
lint/tsc/test/build all exit 0, **39/39 vitest** (matches claim); OWN
fresh-user probe through the Vite proxy - unauth 401, register 201, MailHog
43-char token, verify 204, login 200 (FREE_USER/Bearer/900s), categories 200
(23 categories, problem-count sum 150), correlation-id echo exact match,
refresh rotation with old-token reuse -> 401 and new token -> 200. Hygiene:
0 real credentials under `frontend/`; the lone TODO-regex hit is the UUID-v4
template `xxxx-...` (false positive); `localhost:808` confined to
`vite.config.ts` + README; 0 `any` in the API client. **Verdict: PASS**
(recorded in the brief § Gate verdict, after the Reply). Observations (not
findings): byte-identical access tokens on same-second reissue (deterministic
RS256 claims); implementer's first probe used GET on the POST-only verify
endpoint (probe-side artifact). **Next action:** issue unit-2 brief
(`docs/briefs/P5-u2-catalog-learning.md` - catalog browse + Two Sum learning
page + visualization renderer, D6/D7/D8 bindings), dispatch Implementer.

**UPDATE (P5-u2 replied, 2026-12-27):** Implementer delivered unit 2
(catalog + learning + visualization) in one commit (hash in `git log`;
NOT pushed): `frontend/` roadmap page `/problems` (category chips + counts,
difficulty filter, envelope pagination), learning page `/learn/:slug`
(sections A/B/C-D/E/G/H/I + six-mode D6 switcher + array-hashmap player +
D7 content-null state; section F/Monaco = unit 3, zero placeholders), typed
API surface + query hooks; REAL Two Sum content/steps fixtures committed
under `frontend/src/test/fixtures/`. lint/tsc/build exit 0, vitest
**108/108** (14 files, 69 new over the unit-1 39), live proxy journey green
(register 201 -> verify 204 -> login 200 -> categories 200 count 23 sum 150
-> filtered problems 200 total 9 -> two-sum content v1 -> steps 5 -> 3sum
content null -> ghost slug **404** -> invalid difficulty **400**) +
correlation echo live; lazy chunks confirmed for both routes; hygiene
sweeps clean. Reply with per-AC evidence in
`docs/briefs/P5-u2-catalog-learning.md`; evidence logs + reusable probe
under `C:\Users\Home\AppData\Local\Temp\opencode\p5-u2\`. **Next
action:** Supervisor gate on the unit-2 commit (independent re-runs of
lint/tsc/test/build + fresh-user live probe), then dispatch unit 3
(workspace + Monaco) per the umbrella.

**UPDATE (P5-u2 gate PASS, 2026-12-27):** Supervisor independently re-ran
everything on `267aef7` (scope verified: `frontend/**` + 2 doc files only):
lint/tsc/build/prettier exit 0, **108/108 vitest** (14 files); OWN
fresh-user probe through the Vite proxy - register 201 -> verify 204 ->
login 200 -> categories 200 (23/150) -> filtered 200 (5/9/2) -> two-sum 200
(8 content keys, v1) -> steps 200 (5, scan,lookup,record,scan,lookup) ->
3sum content null -> ghost slug **404** -> invalid difficulty **400**;
correlation echo exact on two endpoints; lazy chunks (ProblemsPage 3.42 kB,
LearnProblemPage 36.60 kB, no Monaco); hygiene sweeps clean; MODE_MAPPINGS
verbatim per the brief. **Verdict: PASS** (recorded in the brief § Gate
verdict; brief Status line corrected to "gate PASS" - implementer had left
it at "issued"). Probe-side artifact: first gate probe passed `-Headers`
(PS alias syntax) to `curl.exe` - fixed to explicit `-H`, re-run green.
**Next action:** issue unit-3 brief (`docs/briefs/P5-u3-workspace-dashboard.md`
- Monaco workspace/section F + run/submit/poll + submission history +
dashboard with bookmarks/notes CRUD), dispatch Implementer.

**UPDATE (P5-u3 issued, 2026-12-27):** unit-3 brief issued after a full
audit of the execution + progress APIs (SubmissionRequest 202 shapes with
`submissionId` on BOTH endpoints, QUEUED/RUNNING/COMPLETED/FAILED + five
verdicts, null-while-pending result fields, mode-unfiltered history list,
ProgressStatus ATTEMPTED/SOLVED/null, bookmark idempotency, notes
`noteId` + 1–4000 bound, RUNBOOK judging contract `class Solution` +
camelCase slug method, known-good demo payloads). Clarifications recorded:
S2 bookmarks/notes on the learning page (no cross-problem list endpoint;
backend frozen), S3 Monaco npm-bundled/no CDN/own chunk, S4 starter code
TODO-word-free. **Next action:** dispatch the unit-3 Implementer (fresh
subagent), then independent gate.

**UPDATE (unit-3 re-slice, 2026-12-27):** the unit-3 Implementer session
exhausted its 128k context mid-run (prompt + max tokens > 131072 — the
harness never truncates). It had landed NO commit but left uncommitted,
scope-clean groundwork: `frontend/src/api/execution.ts` (new ~73 lines) +
`frontend/src/api/progress.ts` (new ~65 lines), queries.ts +221, types.ts
+101, modes.ts +17. Unit 3 re-sliced on the P4b precedent: **3a = Monaco
workspace (section F) + execution wiring** (`docs/briefs/P5-u3a-workspace.md`,
issued; picks up and reviews the groundwork), **3b = progress/notes panel +
dashboard** (brief to be issued after 3a's gate). The original
`P5-u3-workspace-dashboard.md` remains the shared fact source (API facts,
S2–S4). 3a brief adds a **context-frugality protocol** (read-list capped,
no >200-line reads, heavy output to
`C:\Users\Home\AppData\Local\Temp\opencode\p5-u3a\`, surgical edits).
**Next action:** dispatch the 3a Implementer (fresh subagent, frugal prompt),
then independent gate; then 3b brief + dispatch.

**UPDATE (3a session-2 death + continuation, 2026-12-27):** the 3a
Implementer ALSO hit the 128k ceiling — but AFTER driving the
implementation green: recovered evidence (`Temp\opencode\p5-u3a\`) shows
**134/134 tests** (15 files), tsc/lint/prettier clean (21:46) and a
successful build (21:47) with monaco in its own 3,318 kB async chunk and
LearnProblemPage at 42.86 kB (inside AC6). It died before the AC3 live
probe; the debug `polling-probe.test.tsx` it used was already deleted.
Context killer identified: `test-2.log` (226 KB failure dump). Unit 3a
brief gained a **Continuation protocol**: continuation session commits a
`wip:` checkpoint FIRST (checkpoint commits allowed — deviation recorded),
re-verifies green, finishes AC3–AC6 + CHECKLIST + Reply. **Next action:**
dispatch the 3a continuation session, then independent gate; then 3b.

**UPDATE (3a continuation complete, 2026-12-27):** the continuation
implementer finished P5-u3a. Checkpoint `fade742` (wip) protected the
recovered green state; the final `feat: P5 unit 3a` commit (this tree)
carries the implementation + CHECKLIST + Reply. Re-verification:
lint/tsc/prettier/build exit 0, vitest **134/134** (15 files). AC3 live
journey through :5173 (fresh user): register 201 → MailHog 43-char token
→ verify 204 → login 200 → RUN exec 202 → poll → COMPLETED
**WRONG_ANSWER** w/ 3 visible rows (row 2 actual `0 1` vs expected
`1 2`) → SUBMIT 202 → poll → COMPLETED **ACCEPTED** (3/3 rows) → python
language 400 → unknown submission id 404 → correlation echo exact on the
submit POST (sent == echoed). AC4: zero CDN refs in src/ AND dist/ —
deviation: MonacoEditor.tsx rewritten from @monaco-editor/react
(`loader.config({ monaco })`) to a direct `monaco-editor` import because
the loader package ships an unreachable jsdelivr default that trips
AC4's dist grep; `?worker` + own-chunk isolation unchanged. AC5: 0
TODO/FIXME/XXX under frontend/src (two meta-mentions de-tokenized), 0
secrets, 0 `any` in exported types; pre-existing MailHog dev-note
localhost strings (pages/AppShell — P2/P3 files, untouched) are
informational UI text, not connection hosts. AC6: MonacoEditor own async
chunk 3,303.70 kB (gzip 848.73) + CSS 132.99 kB, editor.worker 231.35 kB
+ java lang chunk 3.08 kB local, LearnProblemPage 42.86 kB (baseline
36.60 + 6.26 kB < 10 kB). Dev server started + stopped around the probe.
**Next action:** independent 3a gate; then issue + dispatch 3b.

**UPDATE (3a GATE PASS, 2026-12-27):** independent gate on `2136a40`
(Supervisor, evidence `Temp\opencode\p5-u3a-gate\`): commit scope verified
(frontend/** + CHECKLIST + brief only); toolchain re-run ALL exit 0
(lint/tsc/test/prettier/build), vitest **134/134** (15 files); OWN live
probe through :5173 **18/18 PASS** — fresh user register 201 → MailHog
43-char token → verify 204 → login 200 → RUN 202 → COMPLETED
WRONG_ANSWER 3 visible rows → SUBMIT 202 → COMPLETED ACCEPTED 3/3 →
python 400 → unknown id 404 → correlation echo exact. AC6 re-measured on
Supervisor's build: monaco own chunk 3,303.70 kB, LearnProblemPage
42.86 kB (+6.26 < 10 kB envelope), worker 231.35 kB local. Sweeps: CDN 0
(src+dist), TODO/FIXME/XXX 0, `any` 0; hosts = pre-existing MailHog
dev-notes only (outside diff; u1/u2 rulings stand). Deviation 1
(direct `monaco-editor` import; `@monaco-editor/react` loader's unreachable
jsdelivr default) **ACCEPTED** after full read of MonacoEditor.tsx.
Probe-side (not implementation): two Supervisor probe bugs fixed
(missing `displayName` — RegisterRequest requires it @NotBlank 1–120;
token regex off-by-one vs escaped `\n`) — re-run green. **F19 candidate
(non-blocking):** identity bean-validation 400 returns Spring default
error attributes instead of platform problem+json; backend frozen in P5,
decide Phase 8. Unused `@monaco-editor/react`/`loader` deps → 3b hygiene.
**Next action:** issue 3b brief (progress/notes panel + dashboard),
dispatch Implementer; then unit 4 (delivery + E2E + a11y).

**UPDATE (3b issued, 2026-12-27):** `docs/briefs/P5-u3b-dashboard-notes.md`
issued — self-contained (server facts re-audited shapes, probe lessons from
the 3a gate baked in: `displayName` required on register; MailHog token via
JSON parse + `Raw.To` match + regex on `Content.Body`), checkpoint-commit-first
protocol carried over. Deliverables: ProgressNotesPanel on the learning page
(ALL problems incl. content-null; bookmark toggle + notes CRUD), DashboardPage
replacement (summary cards + Two Sum state + paginated history with catalog
mapping), drop unused `@monaco-editor/react`/`loader` deps, vitest coverage,
AC1-AC6. **Next action:** dispatch the 3b Implementer (fresh subagent, frugal
prompt), then independent gate; then unit 4.

**UPDATE (3b replied, 2026-12-27):** Implementer delivered 3b
(progress/notes panel + dashboard) in one commit (hash in `git log`; NOT
pushed): `ProgressNotesPanel` on `/learn/:slug` for ALL problems incl.
content-null (null-safe status badge, bookmark toggle w/ pending state,
notes CRUD w/ x/4000 counter + `noValidate` mirrored bound, 404 → list-
refresh UX), `DashboardPage` replacement (summary cards, catalog-slug-
resolved Two Sum card, paginated history w/ mode/verdict badges + catalog
mapping + relative time + empty state; placeholder gone), unused
`@monaco-editor/react`/`loader` deps dropped (lockfile 0 entries;
`monaco-editor` kept for 3a). lint/tsc/test/prettier/build exit 0, vitest
**157/157** (17 files, 23 new over 134). AC3 live probe through :5173
ALL GREEN on a fresh user (register 201 → MailHog 43-char token → verify
204 → login 200 → summary zeros + correlation echo exact → two-sum
resolved from catalog → status null → bookmark POST 200/DELETE 204 round
trip → notes 201/oldest-first/PUT 200/4001→400/DELETE 204/unknown→404 →
SUBMIT 202 → ACCEPTED → SOLVED + solvedCount 1 → history entry SUBMIT/
ACCEPTED). AC5: DashboardPage chunk 7.17 kB lazy, 0 monaco refs;
LearnProblemPage 41.69 kB (baseline 42.86, −1.17 kB). Deviation 1
(recorded): checkpoint commit skipped — tree already clean at session
start. Probe-side PS 5.1 `ConvertFrom-Json` array-wrapping bug fixed in
the probe (run 1 → run 2 green). Reply with per-AC evidence in
`docs/briefs/P5-u3b-dashboard-notes.md`; evidence logs + probe script
under `C:\Users\Home\AppData\Local\Temp\opencode\p5-u3b\`. **Next
action:** independent 3b gate; then unit 4 (delivery + E2E + a11y).

**UPDATE (3b GATE PASS, 2026-12-27):** independent gate on `8e4f31a`
(Supervisor, evidence `Temp\opencode\p5-u3b-gate\`): commit scope
verified (frontend/** + CHECKLIST + brief only, 11 files +1646/−83);
toolchain re-run ALL exit 0 (lint/tsc/test/prettier/build), vitest
**157/157** (17 files); OWN live probe through :5173 **35/35 PASS, first
run clean** — register/verify/login → catalog slug-resolve Two Sum →
summary zeros → per-problem status null → bookmark POST 200 + DELETE 204
round trip (corr echo exact) → notes 201/PUT 200/4001→400/list/DELETE
204/unknown→404 → SUBMIT 202 → COMPLETED ACCEPTED → per-problem SOLVED
attempts=1 accepted=1 solvedAt set → summary solvedCount 1 → history
entry mode SUBMIT verdict ACCEPTED. AC5 re-measured on Supervisor's
build: DashboardPage 7.17 kB lazy 0 monaco refs, time chunk 6.52 kB,
LearnProblemPage 41.69 kB (−1.17 vs 42.86 baseline — net-negative via
the time-chunk split). Sweeps: TODO/FIXME/XXX 0, CDN 0 (src+dist),
`any` 0, `@monaco-editor/react|loader` lockfile entries 0; hardcoded
Two Sum UUIDs = test fixtures only (runtime resolves by slug). All 3
implementer deviations accepted (clean-tree checkpoint skip; probe-side
ConvertFrom-Json bug; mock-only test extension). Observation
(non-blocking): `npm install` 5 pre-existing vulns → `npm audit` triage
in the Phase 8 dependency-hygiene pass. Dev server started + stopped
around the probe; port 5173 free. **Next action:** unit 4 brief
(delivery: Dockerfile/nginx/compose `web`/helm web chart/CI job +
Playwright E2E against compose + axe a11y + RUNBOOK frontend section +
full-reactor regression), dispatch Implementer; then Phase 5 verdict.

**UPDATE (u4 issued, 2026-12-27):** `docs/briefs/P5-u4-delivery-e2e.md`
issued — audit-first binding facts (compose structure incl. profiles +
`x-app-build` anchor, Dockerfile.service multi-stage pattern, helm chart
layout + library-chart templates + values conventions, ci.yml/release.yml
shapes, RUNBOOK heading anchors + insertion point before `## Stop /
reset`, frontend scripts). Binding unit decisions: compose `web` under
`full` profile on `3000:80` w/ wget healthcheck; Dockerfile.web +
nginx.conf at `deploy/docker/` (repo-root context, selective COPY,
.dockerignore hygiene); nginx sketch (SPA fallback + `/api/` proxy to
`gateway:8080`, no trailing slash); helm web chart = vendor
library-chart if templates are generic else standalone minimal (record
decision); CI = additive `frontend` job (node 24, npm ci, lint/
format:check/test/build; NO Playwright in CI); release.yml web image =
OUT of scope, registered follow-up. Deliverables 1-7 + AC1-AC7 (E2E full
Two Sum journey vs :3000 incl. MailHog token fetch from the test; axe
zero serious/critical on 6 pages; helm template render; ci YAML-valid;
RUNBOOK section; full-reactor UNIT regression - integration re-run is the
Supervisor's at the phase gate per D9). Frugality protocol: never read
docker-compose.yml/RUNBOOK/mvn logs whole; checkpoint-commit first;
compose web up/down ONLY (the other 22 containers untouched).
**Next action:** dispatch the u4 Implementer (fresh subagent, frugal
prompt); independent gate; then Phase 5 verdict.

**UPDATE (u4 GATE PASS, 2026-12-27):** independent gate on `b070560`
(checkpoint `2220a8f`; Supervisor, evidence `Temp\opencode\p5-u4-gate\`):
scope verified (34 files in-set; **zero backend files across all of
Phase 5** - the unit-gate regression proof; full unit+integration re-run
reserved for the phase verdict per D9); toolchain re-run ALL exit 0
(vitest 157/157, e2e/** not collected); OWN live AC2 re-verification
(Grafana temporarily stopped per the RUNBOOK WEB_PORT/GRAFANA_PORT
collision note, restored after; 22 containers): web healthy ~3s, root
200, deep link 200, /api proxy -> gateway 401, gateway :8080 unchanged,
asset Cache-Control immutable; OWN E2E re-run **2/2 passed 22.1s** - axe
0 serious/critical on all six pages (4 moderate logged, matching the
implementer exactly); helm web + dev/staging/prod overlays + gateway
spot-render all exit 0 (standalone-chart decision accepted - library
chart hardcodes /actuator/health); ci.yml js-yaml parse exit 0 + compose
config validates; RUNBOOK section placement + troubleshooting verified.
All 7 deviations ACCEPTED (standalone chart; empty security contexts -
nginx root-master posture; ingress off - gateway owns the host; Origin
strip at the proxy - sound CORS-allow-list workaround, proven; port
collision parameterized + documented; .monaco-editor exclusion; WCAG-
justified a11y src touches). Observation (non-blocking): WEB_PORT=3000
default collides with GRAFANA_PORT=3000 - Phase 8 lane. Dev server/compose
hygiene clean. **Next action:** Phase 5 verdict - full-reactor unit +
integration re-run, helm template 11/11 sweep, gate criteria 1-5, CHECKLIST
phase box, then the Phase 6 brief.

**UPDATE (u4 replied, 2026-12-27):** Implementer delivered unit 4
(delivery + E2E + a11y + RUNBOOK): wip checkpoint `2220a8f` + final
`feat:` commit (hash in `git log`; NOT pushed). Dockerfile.web
(node:24-alpine build → pinned nginx:alpine runtime, repo-root context,
selective COPY, .dockerignore hygiene) + nginx vhost (SPA fallback,
`/api/` proxy to `gateway:8080` no trailing slash, `Origin` strip —
browsers attach Origin even to same-origin POSTs and the gateway CORS
allow-list is the vite-dev default → bare 403 without it; register
403→201 proven with an explicit Origin header), compose `web` service
(`full` profile, `${WEB_PORT:-3000}:80`, busybox-wget healthcheck on
`http://127.0.0.1/` — busybox resolves localhost to ::1 first; vhost
listens `[::]:80`), standalone helm web chart (library chart hardcodes
Java actuator probes → own templates + `app.*` values conventions;
ingress off by default — gateway chart owns leetcode150.local;
dev/staging/prod overlays all render exit 0, image conventions match
gateway/identity), additive CI `frontend` job (node 24, npm ci,
lint/format:check/test/build; NO Playwright in CI; js-yaml parse exit
0). Playwright wiring: chromium, workers 1, retries 0; vitest excludes
`e2e/**`; tsc/ESLint/prettier cover the new files; `test-results/`
gitignored. E2E vs :3000 **2/2 passed 18.1s**: `a11y.spec.ts` (axe
**0 serious/critical** on landing/login/roadmap/learning/workspace/
dashboard; 4 moderate logged non-blocking) + `journey.spec.ts` (full
Two Sum journey: register → MailHog :8025 token fetched by the test →
verify → login → roadmap → learn → visualization step controls → RUN
wrong → SUBMIT ACCEPTED → dashboard solved delta; slug-resolved id,
never hardcoded; `exact: true` link match — Playwright's default
substring match also hits "Two Sum II - Input Array Is Sorted").
a11y source fixes (unit tests unaffected — they query accessible
names): warning `contrastText: '#000'` on `#ed6c02` (white ≈ 3.1:1
fails AA), secondary `#00695c` (outlined ≥ 4.5:1), viz highlight-cell
contrast, Monaco custom `leetcode150-dark` theme (comment `6a9c58` on
`#1e1e1e`), "Previous" step-button + "workspace hints" accessible
names, and the learning-page toolbar row gets opaque paper bg +
`position: relative; z-index: 1` — Monaco's absolutely-positioned
`.lines-content` (dark `#1e1e1e`, full code height) overflows the
editor's visible box and spatially covers the toolbar buttons; axe
resolves background SPATIALLY (pixel grid via getRectStack, not DOM
ancestry — verified by reading axe-core source + spatial probes), so
the transparent buttons resolved against `#1e1e1e` → false-positive
2.9:1 while really sitting on the white Paper. RUNBOOK `## Phase 5 —
Frontend` section inserted before `## Stop / reset` (dev mode :5173,
compose web + PS 5.1 probes, E2E + a11y recipes, troubleshooting:
nginx 502 / SPA-fallback 404 / MailHog token / Origin strip / port
collision). Full-reactor `mvn.cmd -B -ntp test`: BUILD SUCCESS,
**164** unit tests, 0 failures (16 modules; integration excluded by
default — D9). Frontend toolchain all exit 0 + vitest **157/157**
(17 files); hygiene sweeps 0 (TODO/FIXME/XXX, `any`, CDN); live AC2
re-probes on the final image (root 200, deep link 200, /api 401,
register-with-Origin 201). Deviations recorded in the brief § Reply:
standalone chart, empty security contexts (official nginx image binds
80 as root master), ingress off, Origin strip, `WEB_PORT` 3000
collides with Grafana `GRAFANA_PORT` default (grafana stopped during
verification, restored after; port follow-up proposed), a11y
workspace scan excludes `.monaco-editor` (third-party editor
internals). **Next action:** independent u4 gate; then Phase 5
verdict.

**UPDATE (Phase 5 verdict, 2026-12-27):** **Phase 5 CLOSED — PASS**
(Supervisor; umbrella § Phase 5 acceptance verdict; evidence
`Temp\opencode\p5-u4-gate\` + `Temp\opencode\p5-phase5-gate\`). All five
gate criteria independently verified: (1) OWN E2E re-run **2/2 passed
22.1s** vs compose :3000 (full Two Sum journey + a11y spec); (2) axe
**0 serious/critical x6 pages** (4 moderate logged, non-blocking); (3)
delivery - helm template **11/11** sweep (9 app charts + library-chart +
web), compose web healthy + SPA fallback/proxy probes green, gateway
routing unchanged, ci.yml frontend job YAML-valid + additive, compose
config validates; (4) no regression - full-reactor re-run: unit
**164/164** BUILD SUCCESS exit 0 + integration **102/102** BUILD SUCCESS
exit 0 (belt-and-braces over the zero-backend-files scope proof, per
D9); (5) hygiene - 0 TODO/FIXME/XXX, no plaintext creds, CHECKLIST +
RUNBOOK current, all 7 u4 deviations accepted, no ADR consumed (ADR-011
free). Findings registered (Phase 8 lane): **F19** identity
validation-400 shape, **F20** npm audit triage + release.yml web image,
**F21** WEB_PORT/GRAFANA_PORT default collision. Phase box ticked; P5
tracker row + resume point updated. **Next action:** Phase 6
(Notification + Analytics) audit-first brief per `docs/WORKFLOW.md`
order (readiness snapshot due at the Phase 6 gate per WORKFLOW step 5 —
last delivered `docs/readiness-snapshot-2026-12-20.md` for Phase 3).


**Phase 4 (Execution + Progress): brief ISSUED 2026-12-20.** Supervisor
audit complete; **ADR-010 accepted at issuance** (execution gets
`ldb_execution` + transactional outbox — supersedes ADR-004's no-DB
exception; worker model, sandbox hardening, verdict contract, and
hidden-test containment in ADR-010 § Decision + brief decisions D1–D8).
Next free ADR number: **ADR-011**.

**PARK STATE (2026-12-20, user-directed):** P4a is parked at commit
`3bf060d` (pushed): code complete (FIX 1–7 incl. base64-via-exec
sandbox transfer; WIP audit kept all inherited pieces), Reply appended
in the brief (lines 298–561), unit suite green full-reactor (153
tests), integration evidence module-level (exec4: containment 4/4 +
API 17/17; kafka-race-fix2: 2/2). The full-reactor integration run was
interrupted at park — partial logs preserved under
`C:\Users\Home\AppData\Local\Temp\opencode\p4a\`
(`integration-final.log`, `integration-final2.log`; trailing MVN_EXIT
markers there are post-kill artifacts, NOT completed-run verdicts).
Park incident: the park order was misrouted to the dead first session,
which executed it against the shared tree in parallel with the
revision-2 worker (duplicate Reply appended + removed; worker JVMs
killed; a stop order then ended the worker cleanly).

**Action for the next session:** run the **P4a interim gate** — stack
rebuild, `ldb_execution` creation + Vault re-seed, sandbox image
rebuild check, live probes (five verdicts, hidden-leak grep, RUN mode,
negatives, pagination, gateway internal probe, submission-events
evidence), preflight fail-fast demo (closes F4a), independent
full-suite re-runs (unit + full-reactor integration), F12 spot re-run,
scope review of FIX 1–7, docker-java literal-pin hygiene finding
(F10/F13 line) + F9-class trace note on the execution→learning hop,
verdict in the P4a brief § Gate verdict, push. Then start the P4b
session on `docs/briefs/P4b-progress.md` (fresh Implementer; update
facts from the P4a Reply: 153 unit total, patterns). The Implementer
replies in the brief, updates CHECKLIST + RUNBOOK in its commit, ticks
no phase box, writes no gate verdict, and does NOT push (Supervisor
pushes at the gate).

Ledger corrections made at issuance (Supervisor): Phase 3 box ticked
(gate verdict already recorded in `8ce3b0d`); P4 tracker row added; the
overdue readiness snapshot (plan step 5 — every 3 phases) produced as
`docs/readiness-snapshot-2026-12-20.md`. **Revision 1 (same day):** the
first Implementer session died on the harness context ceiling (124.6k +
8k > 131k) after `e6fc54a` (tracker row, local only) + uncommitted
execution-API WIP; P4 split into P4a/P4b slice briefs (umbrella =
shared registry, decisions D1–D8 unchanged); P4a inherits the WIP
(inventory + review items in the P4a brief). **Revision 2 (same day):**
the P4a session also died on the context ceiling (123.3k + 8k > 131k) —
far later, after completing the slice's code (uncommitted: execution
API + worker + tests, learning judging endpoint + tests, sandbox image
built locally, deploy/config changes; no Reply, no commit; AC2
live-containment tests missing). Remainder split: finish-and-verify
Implementer session, then Supervisor gate executes stack rebuild +
live probes + independent re-runs + verdict (P4a brief § revision 2).

**What is NOT done (next run picks these up, in order):**

1. **P4a interim gate** — per the PARK STATE above (stack rebuild,
   `ldb_execution` + Vault re-seed, live probes, preflight fail-fast,
   independent re-runs, F12 spot re-run, verdict, push).
2. **P4b implementation + gate** — fresh Implementer session on
   `docs/briefs/P4b-progress.md`; gate after the Reply; then record the
   Phase 4 verdict in the umbrella brief (`docs/briefs/P4-execution-progress.md`).
3. Carried follow-ups F1–F3, F5, F7–F13 — all non-blocking (see below).

**Environment at resume time:** Docker Desktop running; compose stack up and
healthy with `--profile full --profile monitoring` (21 containers); learning
+ visualization on the P3 images (Flyway applied V4/V2 on their live
schemas); Vault seeded (dev-root-token); gateway :8080; Prometheus :9090
(learning :8083 + visualization :8084 targets up); Grafana :3000 (dev admin
`admin`/`admin`, anonymous Viewer enabled); Loki :3100; Tempo :3200;
MailHog :8025; identity host-internal. Minikube is NOT running (the
cluster-free AC8 precedent holds).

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
  **Resolved 2026-12-20 (P4a gate, `15d8442`):** root causes F14 (socket
  permission) + F16 (daemon poll thread) fixed in revisions 3-4; worker
  container stays Running (preflight OK + poll loop); fail-fast demo
  verified (bad sandbox image -> exit 1 explicit cause). **Closed.**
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
  **Resolved 2026-12-20 (P4a revision 5, `15d8442`; tracked as F18 in
  the P4a gate re-run #2):** response header now set in `beforeCommit`;
  `CorrelationIdFilterTest` added; live probes show 0 `UnsupportedOperationException`
  / 0 `Error finishing response` / curl exit 0 on 4xx responses. **Closed.**
- **F9** — identity→user-rbac trace discontinuity: the outbound RestClient
  is not instrumented, so the hop starts its own trace.
  **P4a update (2026-12-20):** same static-builder pattern in
  execution->learning `LearningJudgingClient` (no `ObservationRegistry`);
  the trace restarts at the hop, `X-Correlation-Id` preserved; common-lib
  fix remains open with F9.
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
- **F13** — `com.networknt:json-schema-validator:1.5.6` literal pin in
  `services/visualization/pom.xml` (P3, registered at the P3 gate): the
  Boot BOM does not manage networknt; same dependency-hygiene class as
  F10 (`bcprov-jdk18on`). Upgrade-hygiene follow-up; not flagged in the
  P3 Reply — caught by the gate review.
- **F14** - (P4a, fixed rev 3 `66f7416`) worker image user 1001:1001 vs
  root:root 0660 Docker socket -> preflight BindException; fixed with compose
  `group_add: ["${DOCKER_GID:-0}"]` + RUNBOOK note. Verified preflight OK. **Closed.**
- **F15** - (P4a, non-blocking, **open**) `docker-java` `3.7.1` literal pin
  in `services/execution/pom.xml`; dependency-hygiene class F10/F13.
  Carried through the Phase 4 gate (2026-12-27); follow-up lands in
  Phase 8 (hardening / dependency scanning).
- **F16** - (P4a, fixed rev 4 `bfbf6f1`) daemon poll thread made the non-web
  worker exit 0 immediately; removed `setDaemon(true)` +
  `SubmissionWorkerLifecycleTest`. Verified worker Running. **Closed.**
- **F17** - (P4a, fixed rev 5 `15d8442`) `LEARNING_URI` missing on
  `execution` + `execution-worker` compose/helm -> localhost:8083 refused
  -> 422 fail-closed; added env wiring (compose + helm). Verified five
  verdicts live. **Closed.**
- **F18** - duplicate of F8 (gateway `CorrelationIdFilter` post-commit header);
  fixed at P4a rev 5; closed with F8.
- **F19** - (P5, non-blocking, **open**) identity bean-validation 400s
  return Spring default error attributes instead of the platform
  problem+json shape (noted at the 3a gate; backend frozen during P5).
  Standardize error responses in Phase 8 (hardening).
- **F20** - (P5, non-blocking, **open**) frontend delivery hygiene:
  `npm audit` triage (5 pre-existing dev-dependency vulns, noted at the
  3b gate) + `release.yml` web-image publishing (registered at u4
  issuance). Phase 8 dependency-hygiene / release lane.
- **F21** - (P5, non-blocking, **open**) default `WEB_PORT=3000`
  collides with `GRAFANA_PORT=3000` when both compose profiles are up;
  both parameterized and the RUNBOOK documents the override (exercised
  at the u4 gate). Consider non-colliding defaults in Phase 8.
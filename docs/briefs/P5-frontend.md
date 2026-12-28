# Brief P5: Frontend — SPA portal (landing/auth/roadmap/learning/workspace/dashboard) + E2E

- Phase: 5 — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: **PHASE CLOSED — verdict PASS 2026-12-27** (verdict in § Phase 5
  acceptance verdict; units u1/u2/u3a/u3b/u4 all gate-PASS; F19–F21
  registered, Phase 8 lane)

## Precondition — SATISFIED (2026-12-27)

Phase 4 closed: gate PASS-WITH-FINDINGS on `a689cc8` (umbrella P4 § Phase 4
acceptance verdict). Full-reactor unit 164/164, integration 102/102; stack
up (22 containers, worker Running). WORKFLOW.md: "Phase 3 seeds catalog
content, but Phase 5 is the first place it becomes user-visible."

## Verified current state (Supervisor audit, 2026-12-27 — trust these facts)

### Repo / host

- No `frontend/` directory yet. Repo root: `services/ common/ config-repo/
  deploy/ docs/ sandbox-image/ .github/ .kilo/`.
- Dev host has **Node v24.16.0 + npm 11.13.0** (verified). Windows
  PowerShell 5.1 rules apply (`curl.exe`, no `&&` chains, ASCII probe
  scripts).
- Architecture plan § Maven structure reserves `frontend/` = "Vite + React +
  TS + MUI + Tailwind + Monaco + TanStack Query". Plan § Architecture:
  "React+TS+Vite+MUI+Tailwind SPA (learning portal | admin portal |
  workspace) — static, served via Ingress/nginx pod".
- Plan § Phase 5 (workflow plan): "Vite + React + TS + MUI + Tailwind +
  Monaco + TanStack Query; landing, auth, roadmap, Two Sum learning page
  (all §6 sections), workspace, submission results, dashboard; Playwright
  E2E of the full Two Sum journey (learn → visualize → code → submit →
  progress). *Gate:* E2E green against compose/minikube; a11y contrast
  pass." **Standing rule: minikube stays down — E2E runs against compose
  only; the plan-wording deviation is recorded here, not an ADR item
  (environment constraint, already user-directed).**

### Gateway surface (verified: `services/gateway/src/main/resources/application.yml`)

All frontend traffic goes through the gateway (`:8080`):

| Path prefix | Service | Port |
| --- | --- | --- |
| `/api/v1/auth/**` | identity | 8081 |
| `/api/v1/admin/rbac/**` | user-rbac | 8082 |
| `/api/v1/problems/**`, `/api/v1/categories/**`, `/api/v1/content/**` | learning | 8083 |
| `/api/v1/visualizations/**` | visualization | 8084 |
| `/api/v1/executions/**`, `/api/v1/submissions/**` | execution | 8085 |
| `/api/v1/progress/**` | progress | 8086 |
| `/api/v1/notifications/**` | notification | 8087 |
| `/api/v1/analytics/**` | analytics | 8088 |

Global CORS: `allowed-origins: ${CORS_ORIGINS:http://localhost:5173}`
(compose env, gateway service). `CorrelationIdFilter` (common-web) honors an
inbound `X-Correlation-Id` and generates one only when absent — the frontend
may send its own per-request (decision D4).

### API shapes (verified from DTO records + RUNBOOK; the API client binds these)

**Auth** (`AuthController`, identity):

- `POST /api/v1/auth/register` → **201** `{userId, email}`. Body
  `RegisterRequest`: `email` ≤320, `displayName` 1–120, `password` 10–128.
- `POST /api/v1/auth/login` → **200** `AuthResponse {userId, email,
  displayName, accessToken, refreshToken, tokenType, expiresInSeconds,
  roles}`. Access 15m; refresh 30d opaque, rotates on every use; reuse of a
  rotated token revokes the whole family. 5 failed logins lock 15m.
- `POST /api/v1/auth/refresh` `{refreshToken}` → 200 `AuthResponse` (new pair).
- `POST /api/v1/auth/verify-email?token=...` → **204**.
- Errors: RFC 7807 `ProblemDetail` — 401 invalid credentials / refresh /
  verification token; **403 email-not-verified** (login before verify);
  **423 account locked**; 409 email taken; 503 service unavailable.
- Verification mail lands in MailHog (`:8025`, `GET /api/v2/messages`); the
  token is a 43-char `[A-Za-z0-9_-]` string in the mail body.

**Catalog** (learning):

- `GET /api/v1/categories` → `[{id, name, slug, position, problemCount}]`
  (23 categories; counts sum to 150).
- `GET /api/v1/problems?page&size&categorySlug&difficulty` → flat
  `PageResponse {content, page, size, totalElements, totalPages}`;
  difficulty EASY/MEDIUM/HARD; default size 50.
- `GET /api/v1/problems/{slug}` → `ProblemDetailResponse {id, title, slug,
  difficulty, categoryId, position, sourceUrl, topics[{name, slug}],
  content}` where `content` is `PublishedContent` **or null**.

**PublishedContent keys** (verified from the Two Sum v4 row in `ldb_learning`;
all values JSON, render components bind these exact keys):

- `explanation`: `{hints, paragraphs}` (section A)
- `approaches[]`: `{code, name, notes, language, description,
  timeComplexity, spaceComplexity}` (sections C/D)
- `executionTrace`: `{input, steps, result, approach}` (section E)
- `complexityComparison`: `{summary, optimized, bruteForce}` (section H)
- `testCases[]`: visible-only in API responses (hidden stripped; section G)
- `knowledgeChecks[]`: `{id, options, feedback, question, answerIndex}`
  (section I)
- `visualization`: `{problemId, primitiveId, primitiveName, stepsEndpoint}`
  (section B entry point)

**Only Two Sum has content** (`00000002-0000-4000-8000-00000000002c`); the
other 149 published problems return `content: null` — the UI must degrade
gracefully (decision D7).

**Visualization** (visualization service):

- `GET /api/v1/visualizations` → `[{problemId, primitive, version,
  stepCount}]` (summaries).
- `GET /api/v1/visualizations/{problemId}/steps` → `{problemId, primitive,
  version, steps: [Map]}`; Two Sum = 5 steps, scan/lookup/record vocabulary;
  404 when a problem has none.
- `GET /api/v1/visualizations/primitives` → primitive vocabulary
  (name + step spec: actions/targets). The array-primitive renderer binds
  the live step JSON — fetch it during development, do not guess.

**Execution** (execution service):

- `POST /api/v1/submissions` `{problemId, language: "java", code}` (code
  ≤ 65 536 chars) → **202** `{submissionId, status: "QUEUED"}`; full judging
  incl. hidden. `POST /api/v1/executions` — identical contract, RUN mode
  (visible-only dry run).
- `GET /api/v1/submissions/{id}` (and `/api/v1/executions/{id}`) → owner-
  scoped result: `{submissionId, problemId, language, mode, status, verdict,
  visibleTests: [{id, passed, actualOutput, expectedOutput}], message,
  executionTimeMs, createdAt, ...}`; result fields null while QUEUED/RUNNING.
- `GET /api/v1/submissions?problemId&page&size` → own submissions, newest
  first, flat envelope, size ≤ 100.
- Statuses: QUEUED / RUNNING / COMPLETED / FAILED. Verdicts: ACCEPTED /
  WRONG_ANSWER / TIME_LIMIT_EXCEEDED / COMPILE_ERROR / RUNTIME_ERROR.
- Timing: worker polls 1s; judging adds seconds — poll with backoff, not a
  tight loop.
- User-code contract (sandbox harness): `class Solution` in the default
  package; entry method = camelCase of the slug (`two-sum` → `twoSum`),
  public; params bound BY NAME from each test case's `input` object; return
  value JSON-compared to `expectedOutput`. Java only in P5.

**Progress** (progress service, authority `PROBLEM_VIEW`):

- `GET /api/v1/progress/summary` → `{solvedCount, attemptedCount,
  currentStreak, longestStreak, lastActiveDate}`; zeros for inactive users.
- `GET /api/v1/progress/{problemId}` → `{problemId, status, attempts,
  acceptedCount, solvedAt, lastSubmittedAt, bookmarked}`; never-attempted →
  200 with `status: null` (decision D7 of P4).
- `POST /api/v1/progress/{problemId}/bookmark` → 200
  `{problemId, bookmarked: true}` (idempotent); `DELETE` → 204 (idempotent).
- Notes: `GET/POST /api/v1/progress/{problemId}/notes` (POST body
  `{"body": "..."}`, blank or >4000 chars → 400), `PUT/DELETE
  /api/v1/progress/notes/{noteId}` → `NoteResponse {noteId, problemId,
  body, createdAt, updatedAt}`; foreign/unknown → 404.

**Errors everywhere**: RFC 7807 `application/problem+json`
(`type/title/status/detail/instance`); Bean Validation 400s carry Spring's
problem detail. The API client parses this shape (decision D4).

### Delivery surface (verified)

- Compose (`deploy/docker-compose.yml`): app services + `execution-worker`
  carry `profiles: ["full"]`; infra + gateway always start (ADR-001).
  Gateway env carries `CORS_ORIGINS`. Anchors: `*app-build`, `*app-env`,
  `*app-healthcheck`.
- Helm (`deploy/helm/`): 9 app charts + `library-chart`; no web chart yet.
- CI (`.github/workflows/`): `ci.yml` (build + unit test), `deploy.yml`,
  `release.yml`. Images: `docker.io/gallantsuri1/*` (ADR-006).
- Stack currently up: 22 containers; gateway `:8080`; MailHog `:8025`;
  Two Sum id `00000002-0000-4000-8000-00000000002c`; fresh FREE_USER gets
  PROBLEM_VIEW + SOLUTION_SUBMIT + SOLUTION_EXECUTE (verified at P4 gates).
  Dev bootstrap admin: `admin@leetcode150.dev` / `Dev-Bootstrap-Admin-2026!`
  (SUPER_ADMIN, dev only).

## Unit slicing (user direction: smallest working unit first)

Phase 5 is delivered and gated in 4 units; each unit is a separate brief
with its own Implementer dispatch and gate verdict. No unit may widen into
another's scope.

| Unit | Brief | Content | Demo at gate |
| --- | --- | --- | --- |
| 1 | `P5-u1-scaffold-auth.md` | Vite+React+TS scaffold; typed API client (correlation-id, problem+json, refresh rotation); auth store; app shell + routing + protected routes; landing/login/register/verify-email pages; vitest | register → verify (MailHog) → login through the Vite dev-server proxy against the live stack |
| 2 | `P5-u2-catalog-learning.md` | roadmap page (categories/filters/pagination); learning page rendering ALL content sections A–I; array-primitive visualization renderer (prev/next/speed/reset); learning-mode switcher; content-null graceful state; vitest + live probes | browse catalog → open Two Sum → every section renders → visualization steps animate |
| 3 | `P5-u3-workspace-dashboard.md` — **re-sliced 3a/3b (2026-12-27)** | 3a: Monaco workspace (run/submit/poll/results/hints/localStorage draft) + execution wiring; 3b: submission history; dashboard (summary/streak/per-problem/bookmarks/notes CRUD); vitest + live probes | 3a: solve Two Sum in the workspace — run → submit → ACCEPTED; 3b: dashboard delta + bookmark/note round trip |
| 4 | `P5-u4-delivery-e2e.md` | delivery: multi-stage Dockerfile + nginx (SPA fallback + `/api` proxy) + compose `web` service + helm `web` chart + CI job; Playwright E2E full Two Sum journey against compose; a11y axe contrast pass; RUNBOOK frontend section; full-reactor regression re-run; phase verdict | E2E green against compose-served frontend (`:3000`); helm 11/11; a11y zero serious/critical |

Slicing clarification (Supervisor, 2026-12-27, S1): the U2 row's "ALL
sections A–I" is the PHASE-level goal — section F (Monaco editor +
run/submit/draft-save + hints panel) is unit-3 scope per the U3 row and the
unit-1 gate note; unit 2 delivers sections A–E, G (read-only), H, I with
zero placeholder code. Recorded in `docs/briefs/P5-u2-catalog-learning.md`.

Unit-3 clarifications (Supervisor, 2026-12-27, recorded in
`docs/briefs/P5-u3-workspace-dashboard.md`): **S2** bookmarks/notes CRUD
render on the LEARNING page (the progress API has no cross-problem list
endpoint; backend frozen in Phase 5) — the dashboard carries summary +
streak + Two Sum state + submission history. **S3** Monaco must be
npm-bundled (no CDN loader) in its own async chunk. **S4** starter code
carries no TODO/FIXME/XXX words (hygiene sweep).

Unit-3 re-slice (Supervisor, 2026-12-27): the first unit-3 implementer
session exhausted its 128k context mid-run (API-layer groundwork left
uncommitted: `api/execution.ts`, `api/progress.ts`, queries/types/modes
deltas). Unit 3 re-sliced into **3a (workspace + execution)** and **3b
(progress/notes + dashboard)** on the P4b precedent; each slice gets a
fresh implementer with a context-frugality protocol. The original
`P5-u3-workspace-dashboard.md` stays as the shared fact source; the
groundwork is picked up by 3a.

## Binding design decisions

- **D1 — Location:** `frontend/` at the repo root (plan § Maven structure).
  An npm project, **not** a Maven module — the Java reactor is untouched by
  Phase 5. `node_modules/` + `dist/` gitignored.
- **D2 — Stack:** Vite + React + TypeScript + MUI + Tailwind + Monaco
  (`@monaco-editor/react`) + TanStack Query v5 + React Router. Pin exact
  versions in `package-lock.json` at scaffold time; commit the lockfile.
  Both styling systems must be genuinely used: MUI for components (buttons,
  inputs, app bar, dialogs), Tailwind for layout/utilities. Node 24.
- **D3 — Serving:** dev = Vite dev server `:5173` with
  `server.proxy: { "/api": "http://localhost:8080" }`; prod/compose/k8s =
  nginx serving the static build with SPA fallback + `/api/` reverse proxy
  to the gateway (lands in unit 4). Same-origin in every mode → the SPA
  never depends on CORS; the gateway CORS config stays as-is.
- **D4 — API client:** relative `/api/v1/**` base URL (overridable via
  `VITE_API_BASE_URL`, empty default = same-origin). `fetch`-based, typed.
  Every request carries a generated `X-Correlation-Id` (UUID v4) — the
  gateway honors inbound values (verified). Auth: access token in memory,
  refresh token in `localStorage`; on 401 a single-flight refresh runs
  (`POST /api/v1/auth/refresh`, rotation) and the original request retries
  once; refresh failure → clear session → redirect `/login`. Errors parsed
  from RFC 7807 problem+json into a typed `ApiError` (status, title,
  detail, type).
- **D5 — Auth UX:** register → "check your email" state (dev note: MailHog
  `:8025`); login surfaces 403 email-not-verified (link to the verify flow)
  and 423 locked distinctly from 401 bad credentials; `/verify-email?token=`
  calls verify, 204 → success state → link to login. Client validation
  mirrors server constraints exactly (email ≤320, displayName 1–120,
  password 10–128).
- **D6 — Learning modes:** view-layer mapping over the existing content, no
  backend change: Guided = all sections A→I; Practice = workspace + test
  cases; Revision = complexity comparison + knowledge checks; Interview =
  statement + approaches with hints hidden; Challenge = statement +
  workspace, content hidden; Visual = visualization only. Knowledge-check
  answers are tracked client-side (`localStorage`) in P5 — no server
  endpoint exists; server-side tracking is registered as a follow-up
  (Phase 7/8 candidate). This is a recorded interpretation of plan §6
  "tracked separately from submissions", not a blocker.
- **D7 — Content-null handling:** problems with `content: null` (the 149)
  render metadata (difficulty, category, topics, position) + a graceful
  "learning content not published yet" state. Never an error page.
- **D8 — Draft save:** Monaco drafts auto-save to `localStorage` per
  problem (plan §6 F mentions draft-save; no backend draft API exists —
  client-side only, recorded as the binding interpretation).
- **D9 — Testing:** Vitest + Testing Library for unit/component tests
  (mocked fetch for the API client); Playwright for E2E (unit 4); axe-core
  for a11y (unit 4, zero serious/critical violations on key pages); ESLint +
  Prettier clean; `tsc --noEmit` clean; `npm run build` clean. The Java
  reactor must stay green — no backend file may change in Phase 5 (regression
  re-run happens at the phase gate).

## Requirements (industry standard)

Applicable subset of the implementer non-negotiables (`.kilo/agent/implementer.md`):

- `X-Correlation-Id` on every outbound API request (D4) — the frontend leg
  of the correlation chain.
- No secrets in the repo: no tokens/credentials in code or committed files;
  `.env.example` may document only non-secret keys (`VITE_API_BASE_URL`).
- Validation on all external input: form validation mirroring server
  constraints; no trust in server error messages for control flow beyond
  status codes.
- No TODOs/stubs/placeholders in critical paths; lint clean.
- Accessibility: semantic HTML, keyboard navigation, visible focus, WCAG AA
  contrast (the phase gate runs an axe scan), `aria-*` where MUI/Tailwind
  defaults fall short.
- Structured error surfacing: API errors render as user-readable messages
  from problem+json `title`/`detail`, never raw stack/JSON dumps.
- Performance sanity: code-split routes (`React.lazy`), Monaco loaded only
  in the workspace route; no blocking bundles on landing.

## Phase gate criteria (Supervisor runs at the phase verdict, after unit 4)

1. **E2E green against compose** — the full Two Sum journey
   (register → verify → login → roadmap → learning → visualize → code →
   run → submit → ACCEPTED → dashboard solved delta) driven by Playwright
   against the compose-served frontend (`:3000`). Minikube stays down
   (standing rule; deviation recorded in the audit section).
2. **A11y contrast pass** — axe scan on landing/login/roadmap/learning/
   workspace/dashboard: zero serious/critical violations.
3. **Delivery** — `helm template` 11/11 (9 app charts + library-chart +
   new `web` chart); compose `web` service healthy; gateway routing
   unchanged; CI workflow updated (frontend job) and YAML-valid.
4. **No regression** — full-reactor `mvn -B -ntp test` unit + integration
   green (Phase 5 touches no backend file; the re-run proves it).
5. **Hygiene** — no TODO/stub markers in `frontend/` src; no plaintext
   credentials; `docs/CHECKLIST.md` + `docs/RUNBOOK.md` current; deviations
   ADR'd (next free: ADR-011).

## Definition of done (per unit)

Per `.kilo/agent/implementer.md`, adapted: unit tests for all new frontend
logic (vitest); the unit's verification commands pasted raw into the brief
reply; `docs/CHECKLIST.md` updated **in the same commit as the work**;
`docs/RUNBOOK.md` updated when operator-facing behavior changed (unit 4);
deviations recorded (ADR if architectural); brief reply appended. The
"Testcontainers/mvn reactor" items apply to backend changes only — Phase 5
has none; the phase gate re-runs them as regression proof.

## Constraints

No scope creep across units; deviations require an ADR (next number:
ADR-011); CHECKLIST updated in the same commit; escalate conflicts via the
brief reply instead of improvising; **no phase box ticked before the phase
verdict; no gate verdicts written by Implementers; no pushes — the
Supervisor pushes.**

## Delegation tracker

| Unit | Brief | Status |
| --- | --- | --- |
| 1 | `docs/briefs/P5-u1-scaffold-auth.md` | **gate PASS** (2026-12-27) on `6e7ece1` |
| 2 | `docs/briefs/P5-u2-catalog-learning.md` | **gate PASS** (2026-12-27) on `267aef7` |
| 3a | `docs/briefs/P5-u3a-workspace.md` | **gate PASS** (2026-12-27) on `2136a40` — two context deaths survived via checkpoint-commit recovery; Supervisor re-runs: toolchain exit 0, vitest 134/134, OWN probe 18/18 (RUN WRONG_ANSWER → SUBMIT ACCEPTED through :5173), monaco own chunk 3,303.70 kB, LearnProblemPage 42.86 kB, sweeps 0; deviation 1 accepted; verdict in the brief § Gate verdict |
| 3b | `docs/briefs/P5-u3b-dashboard-notes.md` | **GATE PASS (2026-12-27)** on `8e4f31a` — Supervisor re-runs: toolchain exit 0, vitest 157/157 (17 files), OWN probe **35/35** through :5173 (summary zeros → status null → bookmark 200/204 → notes 201/200/4001→400/204/unknown→404 → SUBMIT ACCEPTED → SOLVED + solvedCount 1 → history SUBMIT/ACCEPTED → corr echo exact), sweeps 0, DashboardPage 7.17 kB lazy 0 monaco, LearnProblemPage 41.69 kB (−1.17 vs baseline), dep hygiene verified (0 lockfile entries); verdict in the brief § Gate verdict |
| 4 | `docs/briefs/P5-u4-delivery-e2e.md` | **GATE PASS (2026-12-27)** on `b070560` — Supervisor re-runs: toolchain exit 0 + vitest 157/157, OWN E2E **2/2 passed 22.1s** vs :3000 (axe 0 serious/critical x6 pages), AC2 probes green (web healthy ~3s, SPA fallback 200, /api proxy 401, gateway unchanged, asset cache immutable), helm web + 3 overlays exit 0 + gateway spot-render, ci.yml parse + compose config validate, scope 34 files in-set + ZERO backend files in Phase 5; all 7 deviations accepted (standalone chart, Origin strip, port collision documented, …); verdict in the brief § Gate verdict; release.yml web image + npm audit triage remain registered follow-ups (Phase 8 lane) |

## Phase 5 acceptance verdict

**PASS (2026-12-27, Supervisor).** All five gate criteria independently
verified; evidence in `Temp\opencode\p5-u4-gate\` + `Temp\opencode\
p5-phase5-gate\`:

1. **E2E green against compose** — Supervisor's OWN Playwright re-run at
   the u4 gate: **2/2 passed (22.1 s)** against the compose-served
   frontend (`:3000`): full Two Sum journey (register → MailHog token →
   verify → login → roadmap → learning → viz step controls → RUN wrong →
   SUBMIT ACCEPTED → dashboard solved delta) + the a11y spec. Minikube
   stayed down (standing rule).
2. **A11y** — axe **zero serious/critical on all six pages**
   (landing/login/roadmap/learning/workspace/dashboard) in the
   Supervisor's re-run; 4 moderate logged (landing/learning/workspace/
   dashboard), non-blocking, Phase 8 lane.
3. **Delivery** — `helm template` **11/11** (9 app charts + library-chart
   + web; Supervisor sweep, all exit 0); compose `web` healthy (u4 gate:
   healthy ~3 s, root/deep-link 200, `/api` proxy → gateway 401, asset
   cache immutable; Grafana stopped/restored per the documented
   WEB_PORT/GRAFANA_PORT collision note, 22 containers restored); gateway
   routing unchanged (`:8080` probes); ci.yml `frontend` job present +
   js-yaml-valid + purely additive; `docker compose config` validates.
4. **No regression** — full-reactor re-run (Supervisor, this verdict):
   `mvn.cmd -B -ntp test` → **BUILD SUCCESS, unit 164/164,
   0 failures/errors/skipped** (exit 0); `mvn.cmd -B -ntp test
   "-DexcludedGroups=" "-Dgroups=integration"` → **BUILD SUCCESS,
   integration 102/102, 0/0/0** (exit 0). Belt-and-braces on top of the
   unit-gate scope proof: **zero backend files changed across all of
   Phase 5** (`7050c09..b070560` — frontend/docs + u4 delivery plumbing
   only); per D9 the re-run is the Supervisor's at the phase gate.
5. **Hygiene** — 0 TODO/FIXME/XXX in `frontend/src` + `e2e`; no plaintext
   credentials on the delivery files; CHECKLIST + RUNBOOK current
   (RUNBOOK `## Phase 5 — Frontend` section: dev mode, compose web,
   E2E recipe, troubleshooting incl. the Origin-strip do-not-remove
   warning); all 7 u4 deviations recorded in the u4 brief § Reply and
   ACCEPTED at the gate; no ADR-level deviations (ADR-011 not consumed).

**Findings registered at this verdict (all Phase 8 lane):**

- **F19** — identity bean-validation 400s return Spring default error
  attributes instead of the platform problem+json shape (noted at the 3a
  gate; backend frozen during P5).
- **F20** — frontend delivery hygiene: `npm audit` triage (5
  pre-existing dev-dependency vulns, noted at the 3b gate) +
  `release.yml` web-image publishing (registered at u4 issuance).
- **F21** — default `WEB_PORT=3000` collides with `GRAFANA_PORT=3000`
  when both compose profiles are up; both parameterized + RUNBOOK
  override documented; consider non-colliding defaults.

F15 (docker-java pin) remains open → Phase 8.

**Phase 5 CLOSED. Next: Phase 6 — Notification + Analytics (audit-first
brief per `docs/WORKFLOW.md` order).**

## Reply

(Append below: per-unit summaries, evidence per AC, deviations + ADR refs,
follow-ups.)



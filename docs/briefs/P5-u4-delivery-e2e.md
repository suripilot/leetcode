# Brief P5-u4: delivery (Dockerfile + nginx + compose web + helm chart + CI) + Playwright E2E + a11y + RUNBOOK

- Phase: 5 slice unit 4 (final unit of Phase 5) — Frontend delivery
- Issued: 2026-12-27 by Supervisor
- Status: **GATE PASS 2026-12-27** (verdict below)
- Read together with: `docs/briefs/P5-frontend.md` (umbrella — decisions
  D1–D9 + phase gate criteria) and the 3a/3b briefs' gate verdicts. This
  brief is otherwise SELF-CONTAINED.

## Mission (demo definition)

The frontend is delivered like every other service: a multi-stage
Dockerfile + nginx (SPA fallback + `/api` reverse proxy) served by a
compose `web` service on `:3000`, a helm `web` chart that renders, and a
CI frontend job. Proven by a Playwright E2E driving the FULL Two Sum
journey against the compose-served frontend, an axe a11y pass with zero
serious/critical violations, a RUNBOOK frontend section, and a
full-reactor regression re-run proving the Java reactor is untouched.
After this unit's gate, the Supervisor runs the Phase 5 verdict.

## Scope boundaries

In scope: `frontend/**` (e2e specs, playwright config, devDeps, scripts),
`deploy/docker-compose.yml` (add the `web` service ONLY),
`deploy/docker/Dockerfile.web` + `deploy/docker/nginx.conf` (new),
`deploy/helm/web/**` (new chart), `.github/workflows/ci.yml` (add the
frontend job ONLY), `docs/RUNBOOK.md` (new frontend section ONLY),
`docs/CHECKLIST.md` (status only), plus `.dockerignore` hygiene for the
web build context (root or frontend-local — implementer's call, record it).
Out of scope: any `services/**`, `common/**`, `config-repo/**`,
`deploy/k8s/**`, `deploy/monitoring/**`, `deploy/vault/**`, the other
workflows (`deploy.yml`, `release.yml`), other helm charts, ADRs (next
free: ADR-011 — deviations get recorded in the Reply; an ADR only if a
binding decision is genuinely overridden). **Minikube stays DOWN**
(standing rule). `release.yml` web-image publishing is NOT this unit —
registered follow-up (Phase 8 delivery-polish lane, same lane as the npm
audit triage). Do not rework 3a/3b UI code beyond trivial touches if a
selector/test needs one (record any such touch).

## Verified repo facts (audited from running code; binding, do not re-audit)

- **Compose** (`deploy/docker/docker-compose.yml`, ~450 lines — do NOT
  read it whole; the structure below is complete for this unit):
  - Anchor `x-app-build: &app-build { context: .., dockerfile:
    deploy/docker/Dockerfile.service }` (context = repo ROOT; COPY is
    selective inside the Dockerfile).
  - Core services (no profile): postgres, redis, kafka, vault,
    vault-init, config-server, gateway (`:8080`). App services +
    mailhog run under `profiles: ["full"]`; monitoring under
    `["monitoring"]`. Images follow `leetcode150/<name>:${IMAGE_TAG:-latest}`.
  - The stack is UP right now (22 containers). Canonical start commands:
    grep the RUNBOOK `## Start everything` section (lines 8–50) for the
    exact invocation pattern before composing your own commands.
- **Dockerfile.service pattern** (model for Dockerfile.web): multi-stage,
  `# syntax=docker/dockerfile:1`, pinned base images, non-root user in
  the runtime stage. Dockerfile.web shape: stage 1 `node:24-alpine`
  (match `frontend/package.json` `engines` if present), WORKDIR /build,
  COPY `frontend/package.json` + `frontend/package-lock.json`, `npm ci`,
  COPY `frontend/`, `npm run build`; stage 2 `nginx:<pinned>-alpine`,
  COPY `deploy/docker/nginx.conf` → `/etc/nginx/conf.d/default.conf`,
  COPY `--from=build /build/frontend/dist` → `/usr/share/nginx/html`,
  busybox `wget` HEALTHCHECK on `/`, EXPOSE 80. Context stays the repo
  root (selective COPY keeps node_modules out). Ensure the build context
  excludes `frontend/node_modules` + `frontend/dist` (.dockerignore).
- **nginx binding sketch** (adapt, keep semantics): `listen 80`,
  `root /usr/share/nginx/html`, `location /api/ { proxy_pass
  http://gateway:8080; }` — NO trailing slash on proxy_pass so the
  `/api/v1/**` URI passes through unchanged — plus Host/X-Forwarded-*
  headers; `location / { try_files $uri $uri/ /index.html; }` (SPA
  fallback). Same-origin in every mode (D3) — no CORS involvement.
- **Helm conventions**: 9 app charts (analytics, execution, gateway,
  identity, learning, notification, progress, user-rbac, visualization)
  + `library-chart` (vendored into each chart as
  `charts/library-chart-0.1.0.tgz`; templates: deployment, service,
  ingress, hpa, pdb, serviceaccount, `_helpers.tpl`). Per-chart layout:
  `.helmignore`, `Chart.yaml`, `Chart.lock`, `values.yaml`,
  `values-dev.yaml`, `values-staging.yaml`, `values-prod.yaml`.
  `values.yaml` shape (gateway example): `app.nameOverride`,
  `app.image.repository` (`gallantsuri1/<name>` — ADR-006) + `tag`,
  `app.service.port`, `app.env`, `app.secretEnv`, `app.ingress`
  (className nginx, host leetcode150.local).
  **web chart decision (implementer's call, record in Reply):** read
  `library-chart/templates/deployment.yaml` + `_helpers.tpl` FIRST. If
  the templates are genuinely generic (values-driven image/port/env/probes),
  vendor the tgz and configure `web` through them (port 80, no JVM env,
  ingress disabled or host-only per your judgment). If any template is
  Java-specific, build a standalone minimal chart (own templates:
  deployment + service + helpers) following the same values conventions.
  Gate bar: `helm template` renders the web chart cleanly; chart layout
  mirrors the repo conventions.
- **CI** (`.github/workflows/ci.yml`): single job `test` ("Build and
  unit-test", ubuntu-latest, checkout + setup-java). Add a SECOND job
  `frontend`: checkout, `actions/setup-node@v4` with node 24 + npm
  cache, `npm ci` (working-directory frontend), then `npm run lint`,
  `npm run format:check`, `npm run test`, `npm run build`. Do NOT run
  Playwright in CI (needs the live stack; E2E is a local/gate activity).
  `release.yml` stays untouched (web image publishing = follow-up).
- **RUNBOOK** (`docs/RUNBOOK.md`, ~490 lines — do NOT read it whole):
  headings you may anchor to: `## Phase 4 - Execution & judging` … then
  `## Stop / reset` (line ~405), `## Configuration flow`, `## Deploy to
  minikube`, `## CI/CD - Docker Hub images`. Insert the new
  `## Phase 5 - Frontend` section immediately BEFORE `## Stop / reset`
  so the phase sections stay contiguous.
- **Frontend scripts today**: `dev` (vite), `build` (`tsc --noEmit &&
  vite build`), `preview`, `lint`, `format`, `format:check`, `test`
  (vitest run), `test:watch`. 157 vitest tests (17 files) — they must
  stay green. Vitest must NOT pick up `e2e/**` (check the vitest
  include/exclude config; adapt if needed).
- **Probe lessons from the 3a/3b gates (apply verbatim)**: register body
  REQUIRES `displayName` (`@NotBlank` 1–120); MailHog token via JSON
  parse of `/api/v2/messages` (`Raw.To` match + regex
  `[A-Za-z0-9_-]{43}` on `Content.Body`); PS 5.1: `curl.exe` with
  explicit `-H "Authorization: Bearer ..."` (NEVER `-Headers` hashtable
  syntax), no `&&` chains, ASCII scripts, JSON bodies via temp-file
  `-d "@file"`; `mvn.cmd` on Windows; `Get-Content -Tail` on every log.
- Stack: gateway `:8080`; MailHog `:8025`; Two Sum slug `two-sum`
  (resolve its id from the catalog in tests, never hardcode the UUID);
  known-good SUBMIT payload (ACCEPTED): brute-force nested loops returning
  `new int[]{ i, j }`. Judging takes seconds — poll ~2–3 s, ~120 s ceiling.

## Deliverables

1. **Dockerfile + nginx** (`deploy/docker/Dockerfile.web` +
   `deploy/docker/nginx.conf` + .dockerignore hygiene): per the binding
   facts above. Build must succeed from the repo root context.
2. **Compose `web` service** (`deploy/docker/docker-compose.yml`, additive
   ONLY): `profiles: ["full"]` (consistent with the other app services —
   E2E runs with the stack already up under `--profile full`), image
   `leetcode150/web:${IMAGE_TAG:-latest}`, build via the repo-root
   context + `deploy/docker/Dockerfile.web`, ports `3000:80`, healthcheck
   via busybox wget on `/`, `depends_on: gateway`. Prove:
   `docker compose --profile full up -d --build web` → container healthy;
   `curl.exe http://localhost:3000/` → 200 index.html; deep link
   `/learn/two-sum` → 200 (SPA fallback); `/api/v1/...` proxied to the
   gateway (e.g. a 401/200 API response, NOT nginx 404/502); gateway
   routing on `:8080` unchanged (one quick auth probe).
3. **Helm `web` chart** (`deploy/helm/web/**`): per the chart decision
   above; `values.yaml` + `values-dev/staging/prod.yaml` + `Chart.yaml`
   (+ `.helmignore`); image `gallantsuri1/web`; port 80. Render proof:
   `helm template` clean for the web chart (and, if helm is available
   locally, spot-check one existing chart still renders — do not modify
   any existing chart).
4. **CI frontend job** (`.github/workflows/ci.yml`, additive): job
   `frontend` per the binding facts; YAML-valid (e.g. one-shot
   `npx --yes js-yaml .github/workflows/ci.yml > NUL`).
5. **Playwright E2E** (`frontend/e2e/**`, `playwright.config.ts`,
   devDeps `@playwright/test` + `@axe-core/playwright`, script
   `test:e2e`): ONE journey spec driving the full Two Sum path against
   `:3000`: register (unique email) → MailHog token (fetch `:8025` API
   from the test) → verify → login → roadmap renders (categories, 150) →
   open Two Sum → learning sections render → visualization step controls
   work → workspace: RUN a wrong answer → COMPLETED verdict visible →
   SUBMIT the known-good payload → poll to **ACCEPTED** (generous expect
   timeout) → dashboard shows the solved delta (summary card + history
   entry). Plus ONE a11y spec: axe scan of landing, login, roadmap,
   learning, workspace, dashboard (auth state via the journey's login or
   a storageState — your call, record it) → **zero serious/critical**.
   Config: baseURL `http://localhost:3000`, chromium, workers 1, retries
   0. `npx playwright install chromium` once locally (document the
   command in the RUNBOOK). Vitest must not collect `e2e/**`;
   `tsc --noEmit` and ESLint must cover the new files and stay green.
6. **RUNBOOK frontend section** (`docs/RUNBOOK.md`, inserted before
   `## Stop / reset`): dev mode (`npm run dev` → `:5173` proxy), compose
   web (`up -d --build web` → `:3000`, healthy check), E2E recipe
   (prereqs: stack + web up; `npx playwright install chromium`;
   `npm run test:e2e`), a11y recipe, troubleshooting (nginx 502 →
   gateway down; SPA fallback misroute → try_files; MailHog unreachable
   in E2E → `:8025` profile). Keep it terse and copy-pasteable (PS 5.1).
7. **Full-reactor regression** (`mvn.cmd -B -ntp test` at the repo root,
   redirect the output to a temp log — it is huge; read only the totals):
   unit suite green, proving Phase 5 touched no backend file. Integration
   re-run is the Supervisor's at the phase gate (D9) — NOT this unit.

## Acceptance criteria (testable)

- **AC1** Frontend toolchain green with the new files: `npm run lint`,
  `npx tsc --noEmit`, `npm run test` (**157/157** existing stay green),
  `npx prettier --check .`, `npm run build` — all exit 0; vitest does not
  collect `e2e/**`.
- **AC2** Delivery live: Dockerfile.web builds; compose `web` healthy on
  `:3000` (paste `docker compose ps web` + healthcheck status); SPA
  fallback deep-link 200; `/api` proxy reaches the gateway (paste one
  proxied API response code); gateway `:8080` probe unchanged.
- **AC3** E2E green: `npm run test:e2e` passes end-to-end against
  `:3000` (paste the spec/test list + Playwright summary line); the
  journey reaches SUBMIT → ACCEPTED and the dashboard solved delta.
- **AC4** A11y: axe scan results for all six pages pasted — zero
  serious/critical violations (moderate/minor counts reported, not
  blocking; if Monaco internals produce violations, scope the workspace
  scan around the editor and RECORD it as a deviation in the Reply).
- **AC5** `helm template` renders the web chart cleanly (paste the
  rendered Deployment+Service key fields); chart layout mirrors repo
  conventions; the library-chart-reuse-vs-standalone decision recorded.
- **AC6** ci.yml: frontend job present, YAML-valid (paste the parse
  proof); existing `test` job untouched (diff shows additive only).
- **AC7** RUNBOOK section present (paste its heading list); CHECKLIST
  updated in the same commit (tracker row P5-u4 → replied; resume point).
  **No phase box ticked, no gate verdict.** Full-reactor unit suite green
  (paste totals from the log tail).

## Context-frugality + resilience protocol (graded — two sessions died on context)

- Read ONLY this brief + targeted greps/reads of files you touch.
  Never read files >200 lines without offset/limit; NEVER read
  `docker-compose.yml` whole (~450 lines — the structure above is
  complete), `package-lock.json`, `node_modules`, RUNBOOK whole, or any
  mvn/npm log in full.
- Redirect EVERY heavy command (`npm run *`, builds, `docker compose
  build/up`, `helm template`, `mvn.cmd`, Playwright) to
  `C:\Users\Home\AppData\Local\Temp\opencode\p5-u4\*.log`; read ONLY
  tails (`Get-Content -Tail 40`) or targeted greps. The mvn full-reactor
  log is the biggest context killer in the repo — grep it for
  `BUILD SUCCESS|Tests run` only.
- **FIRST ACTION after reading the brief:** `git add -A` +
  `git commit -m "wip: P5 u4 checkpoint"` (checkpoint commits ALLOWED;
  final `feat:` commit follows; never rewrite history).
- Surgical edits only; no re-reads of regions you just edited.
- Start/stop hygiene: the compose stack is ALREADY up — bring up ONLY the
  `web` service; tear down ONLY `web` (`docker compose --profile full
  rm -sf web` or `down web`) when done. Never touch the other 22
  containers. No dev-server needed for E2E (:3000 is the target).

## Definition of done / constraints

Per `.kilo/agent/implementer.md` (adapted: no Testcontainers items — the
mvn re-run is unit-only regression). Commit: `feat: P5 unit 4 — <summary>`
(checkpoints allowed; includes CHECKLIST + RUNBOOK). **Do not push.**
No scope creep (release.yml, k8s, monitoring, minikube, other charts —
all out). Escalate conflicts via the Reply, not improvisation.

## Reply

(Append below: summary, evidence per AC1–AC7, the helm chart decision,
deviations, proposed follow-ups.)

### Reply (Implementer, 2026-12-27)

**Summary.** Unit 4 delivered: Dockerfile.web + nginx vhost, compose
`web` service, standalone helm web chart, additive CI `frontend` job,
Playwright E2E (journey + a11y) against :3000, RUNBOOK frontend
section, full-reactor unit regression. All seven ACs green. Commits per
protocol: `2220a8f` (wip checkpoint — all code, delivery files,
RUNBOOK) + the final `feat:` commit (CHECKLIST + this Reply); NOT
pushed. Scope verified by `git status`/diff: frontend/**,
deploy/docker/{Dockerfile.web,nginx.conf}, the compose `web` block
(additive), deploy/helm/web/**, the ci.yml `frontend` job (additive),
RUNBOOK section, CHECKLIST, .dockerignore, frontend/.gitignore —
nothing under services/**, common/**, config-repo/**, k8s/**,
monitoring/**, vault/**, existing charts, release.yml/deploy.yml.
Evidence logs under `C:\Users\Home\AppData\Local\Temp\opencode\p5-u4\`.

**AC1 — toolchain green with the new files.** All exit 0 after the
final source state: `npm run lint` (lint3.log), `npx tsc --noEmit`
(tsc5.log), `npx prettier --check .` (prettier4.log — first run
flagged only the stale `test-results/.last-run.json` from a failed
run; deleted + `test-results/`/`playwright-report/` added to
frontend/.gitignore), `npx vitest run` (vitest3.log: **157/157,
17 files** — `e2e/**` NOT collected; vite.config `test.exclude`),
`npm run build` (build5.log: `✓ built in 6.41s`; the chunk-size
warning is the known non-failure stderr note). The new files
(e2e/**, playwright.config.ts) are inside tsc/ESLint/prettier scope.

**AC2 — delivery live.** Dockerfile.web builds (compose-up8.log /
compose-up9.log, EXIT=0). `docker inspect leetcode150-web-1` →
`running health=healthy` (busybox wget on `http://127.0.0.1/`). Probes
on the final image: `GET /` → **200**; `GET /learn/two-sum` (deep
link) → **200** (SPA fallback); `GET /api/v1/problems` unauth →
**401** (the gateway answered through the vhost proxy);
`POST /api/v1/auth/register` WITH an explicit
`Origin: http://localhost:3000` header → **201** (proves the vhost's
Origin strip — without it the gateway globalcors allow-list, which is
the vite-dev default, returns 403; proven 403→201 earlier in the
session). Gateway `:8080` unchanged after teardown:
`{"groups":["liveness","readiness"],"status":"UP"}`. Teardown was
ONLY `docker compose --profile full rm -sf web`; grafana (stopped for
the :3000 collision) restored via `docker start leetcode150-grafana-1`
and Up; the other 22 containers untouched all session.

**AC3 — E2E green.** `npm run test:e2e` (chromium, workers 1, retries
0) against :3000 — **2 passed (18.1s)**, exit 0 (e2e-final.log):

```
ok 1 [chromium] › e2e\a11y.spec.ts:62:1 › a11y: zero serious/critical violations across the six pages (6.6s)
ok 2 [chromium] › e2e\journey.spec.ts:27:1 › full Two Sum journey: register → verify → login → roadmap → learn → RUN wrong → SUBMIT accepted → dashboard delta (10.8s)
```

Journey: register 201 → verification token fetched BY THE TEST from
the MailHog :8025 API (43-char `[A-Za-z0-9_-]`) → verify 204 → login
200 → roadmap → Two Sum opened from the catalog (id slug-resolved,
never hardcoded; `exact: true` on the link role — Playwright's default
substring match also hits "Two Sum II - Input Array Is Sorted", a
strict-mode violation) → visualization step controls → RUN a wrong
answer → COMPLETED WRONG_ANSWER → SUBMIT the known-good payload →
poll → **ACCEPTED** → dashboard solved delta +1.

**AC4 — a11y zero serious/critical.** axe scan results, all six pages
(final run, e2e-final.log):

```
axe [landing]:   0 serious/critical, 1 moderate, 0 minor (blocking ids: none)
axe [login]:     0 serious/critical, 0 moderate, 0 minor (blocking ids: none)
axe [roadmap]:   0 serious/critical, 0 moderate, 0 minor (blocking ids: none)
axe [learning]:  0 serious/critical, 1 moderate, 0 minor (blocking ids: none)
axe [workspace]: 0 serious/critical, 1 moderate, 0 minor (blocking ids: none)
axe [dashboard]: 0 serious/critical, 1 moderate, 0 minor (blocking ids: none)
```

Source fixes that got learning/workspace to zero (all frontend/src;
the 157 unit tests query accessible names — unaffected, still green):

- Theme (main.tsx): `warning.contrastText: '#000'` on `#ed6c02`
  (white ≈ 3.1:1 fails AA; TS requires `main` alongside);
  `secondary.main: '#00695c'` (replaces `#00897b`, ≈ 4.3:1 outlined).
- `ArrayHashmapPrimitive` highlight cells: main-bg + white text (was
  light-on-light); index-label opacity removed.
- Monaco: custom `leetcode150-dark` theme — comment `#6a9c58` on
  `#1e1e1e` (≥ 4.5:1).
- `VisualizationPlayer` 'Prev' → 'Previous' and `WorkspaceSection`
  'Hide/Show hints' → 'Hide/Show workspace hints'
  (button-content-name-mismatch / label-content-name-mismatch).
- **Learning toolbar row** (the last blocker): opaque paper background
  + `position: relative; z-index: 1`. Root cause proven by reading
  axe-core's source + spatial probes: axe resolves color-contrast
  backgrounds SPATIALLY — `getRectStack` over a pixel grid gathers
  every element whose rect contains the text center, sorted visually
  (`_visuallySort`; positioned elements first) — NOT by DOM ancestry.
  Monaco's absolutely-positioned `.lines-content` (dark `#1e1e1e`,
  full code height) overflows the editor's visible box and spatially
  covers the toolbar buttons below it; the transparent MUI buttons
  resolved against `#1e1e1e` → false-positive 2.9:1, while every DOM
  ancestor up to the white Paper is transparent/white (verified with
  computed-style ancestor walks + rect-containment scans: the buttons
  genuinely sit on white). Painting the row above Monaco's layer with
  an opaque bg makes axe (and the eye) resolve the true white
  backdrop, for any code length.

**AC5 — helm web chart.** `helm template web deploy/helm/web` exit 0
(helm-web.log) — rendered key fields: `PodDisruptionBudget`,
`ServiceAccount`, `Service` (`port: 80` → `targetPort: http`),
`Deployment` (`image: "gallantsuri1/web:latest"`, `containerPort: 80`,
liveness + readiness on `path: /`, `replicas: 2`), no Ingress by
default. Overlays all render exit 0 (helm-web-dev/staging/prod.log):
dev = `replicaCount: 1` + image `leetcode150/web:latest` (local),
staging = 2, prod = 3 (Hub image) — layout + image conventions mirror
gateway/identity (4 values files each). Gateway chart spot-check still
exit 0. **Decision: STANDALONE chart** — the library chart's templates
hardcode Java actuator probes (management-port `/actuator/health*`)
and Spring wiring; an nginx SPA needs plain HTTP probes on :80. The
standalone templates follow the `app.*` values conventions and the
repo's `_helpers.tpl` naming/label patterns.

**AC6 — CI additive.** `npx --yes js-yaml .github/workflows/ci.yml`
exit 0 (ci-yaml.log); the parsed document contains the `frontend` job
(node 24, npm cache on package-lock, `npm ci` → lint → format:check →
test → build, with a comment that Playwright is deliberately NOT in
CI — it needs the live compose stack). `git diff` proof of additive
scope: the existing `test` job is byte-identical — the diff's only
`-`/`+` pair is the same `run: mvn -B -ntp test` line re-emitted
because the file's no-trailing-newline situation moved to EOF.

**AC7 — RUNBOOK + CHECKLIST + full-reactor.** RUNBOOK `## Phase 5 —
Frontend` inserted before `## Stop / reset` (em dash — the existing
`## Phase 3 -` / `## Phase 4 -` headings are U+2014 in the file,
verified by codepoint; the brief text said hyphen). Heading list:
`### Dev mode (Vite, :5173)`, `### Compose web service (:3000)`,
`### E2E (Playwright, against :3000)`, `### Troubleshooting` (nginx
502 / SPA-fallback 404 / MailHog token / Origin strip / port
collision). CHECKLIST updated in the final `feat:` commit: P5-u4 row
→ IMPLEMENTED + REPLIED, resume-point header, UPDATE entry. No phase
box ticked, no gate verdict. Full-reactor `mvn.cmd -B -ntp test`
(mvn-test.log): **BUILD SUCCESS**, 16-module reactor all SUCCESS,
per-module `Tests run` totals 7+2+10+4+55+12+14+13+38+9 = **164
tests, 0 failures, 0 errors** (integration excluded by surefire
config per D9). Phase 5 touched no backend file.

**Deviations (recorded per the brief):**

1. **Standalone helm chart** instead of vendoring library-chart —
   library templates hardcode Java actuator probes (AC5).
2. **`podSecurityContext: {}` / `containerSecurityContext: {}`** in
   the web chart — the official nginx image needs the root master
   process to bind :80 (workers drop to the nginx user); hardening
   would break the container without a custom image / unprivileged
   port (Phase 8 candidate).
3. **Ingress disabled by default** (`ingress.enabled: false`) — the
   gateway chart already owns the `leetcode150.local` ingress; the web
   chart ships the template + values for opt-in.
4. **nginx strips `Origin` at the proxy boundary**
   (`proxy_set_header Origin ""`) — browsers attach `Origin` even to
   same-origin POSTs and the gateway CORS allow-list is the vite-dev
   default → bare 403; through the vhost the SPA is same-origin so
   CORS is moot. Proven register 403→201 (AC2); RUNBOOK documents it.
5. **`WEB_PORT` default 3000 collides with `GRAFANA_PORT`**
   (.env.example default). Grafana was stopped for verification and
   RESTORED after teardown (`docker start leetcode150-grafana-1`, Up).
   Port follow-up proposed below.
6. **a11y workspace scan excludes `.monaco-editor`** — third-party
   editor internals (textarea overlay, view lines) produce violations
   not fixable without forking Monaco's DOM; the brief pre-authorized
   scoping the workspace scan around the editor + recording.
7. Minor: `frontend/.gitignore` gained `test-results/` +
   `playwright-report/` (Playwright artifacts; frontend/** hygiene);
   checkpoint commit per protocol, final `feat:` carries CHECKLIST +
   this Reply.

**Proposed follow-ups (Phase 8 lane):** `release.yml` web image
(registered at issuance); `npm audit` triage (5 pre-existing vulns,
registered at the 3b gate); `WEB_PORT` vs `GRAFANA_PORT` default
collision — pick non-colliding defaults or document the override;
unprivileged-port nginx variant (8080) if a hardened securityContext
is ever required; the 4 moderate axe items (non-blocking) in an a11y
hardening sweep.

## Gate verdict — P5-u4: PASS (2026-12-27, Supervisor)

Independent re-runs on `b070560` (+ checkpoint `2220a8f`; tree clean):

- **Scope:** 34 files (`20f8a66..b070560`), all within the permitted set
  (frontend/**, compose web block, Dockerfile.web, nginx.conf, helm/web,
  ci.yml, RUNBOOK, CHECKLIST, .dockerignore, brief). **Zero backend
  files touched across ALL of Phase 5** (`7050c09..b070560`: only
  frontend/docs + u4 delivery plumbing) — the unit-gate regression
  proof; the full unit+integration re-run is reserved for the phase
  verdict (D9).
- **Toolchain (Supervisor re-run, `Temp\opencode\p5-u4-gate\`):**
  lint / tsc / test / prettier / build ALL exit 0; vitest **157/157**
  (17 files); `e2e/**` not collected by vitest.
- **AC2 (Supervisor's OWN live re-verification):** Grafana temporarily
  stopped per the RUNBOOK collision note; `web` healthy in ~3 s (image
  reuse); root **200**; deep link `/learn/two-sum` **200** (SPA
  fallback); `/api/v1/progress/summary` through the proxy → **401**
  (gateway leg proven); gateway `:8080` direct → **401** (unchanged);
  hashed asset **200** with `Cache-Control: max-age=31536000`. Teardown
  clean: web removed, **Grafana restored (200 on :3000), 22 containers**.
- **AC3/AC4 (Supervisor's OWN E2E run):** `npm run test:e2e` →
  **2 passed (22.1 s)** — journey + a11y specs; axe **0 serious/critical
  on all six pages** (1 moderate each on landing/learning/workspace/
  dashboard; login/roadmap fully clean) — exact match with the
  implementer's numbers.
- **AC5:** `helm template` web chart + values-dev/staging/prod ALL exit
  0; untouched gateway chart spot-render exit 0. **Standalone-chart
  decision ACCEPTED** (library-chart hardcodes `/actuator/health`
  probes — nginx has none; values shape mirrors the app charts).
- **AC6:** ci.yml parses (js-yaml exit 0, real output); `frontend` job
  additive (only EOF-newline artifact on the existing line); `docker
  compose config` validates with `web` present (anchors merge cleanly).
- **AC7:** RUNBOOK `## Phase 5 — Frontend` sits before `## Stop / reset`
  with the port-collision note, E2E recipe, and troubleshooting
  (incl. the Origin-strip do-not-remove warning); CHECKLIST row/header/
  UPDATE done by the implementer; no phase box ticked, no verdict
  written by the implementer.
- **Reactor:** implementer's `mvn test` BUILD SUCCESS (16 modules, 164
  unit tests) + the Supervisor's zero-backend-files scope proof above.
- **Deviations reviewed — ALL ACCEPTED:** (1) standalone helm chart;
  (2) empty pod/container security contexts (official nginx root-master
  + unprivileged workers posture, commented in values); (3) ingress off
  (gateway owns leetcode150.local; fronting decision deferred, recorded);
  (4) **Origin strip** at the proxy boundary — sound: browsers attach
  Origin even to same-origin POSTs and the gateway CORS allow-list would
  403 them; through the vhost the SPA is same-origin so CORS is moot;
  register-201 proof (implementer) + the Supervisor's 401-through-proxy
  probe agree; (5) `WEB_PORT`/`GRAFANA_PORT` default collision — both
  parameterized + RUNBOOK override documented; the Supervisor's re-run
  exercised exactly that workaround; (6) `.monaco-editor` scan exclusion
  (Monaco internals; the spatial-overflow contrast fix was applied
  first); (7) a11y src touches (MonacoEditor theme, WorkspaceSection
  stacking row + label, main.tsx palette, visualization cell/label
  contrast) — all WCAG-justified with ratios, reviewed in the diff.
- **Observation (non-blocking, Phase 8 lane):** default `WEB_PORT=3000`
  collides with `GRAFANA_PORT=3000` when both profiles are up — RUNBOOK
  documents the override; consider non-colliding defaults.

**Verdict: PASS.** Phase 5 verdict next: full-reactor unit + integration
re-run, `helm template` 11/11 sweep, gate criteria 1–5, then the Phase 6
brief.

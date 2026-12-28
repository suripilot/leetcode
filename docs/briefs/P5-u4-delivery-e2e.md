# Brief P5-u4: delivery (Dockerfile + nginx + compose web + helm chart + CI) + Playwright E2E + a11y + RUNBOOK

- Phase: 5 slice unit 4 (final unit of Phase 5) — Frontend delivery
- Issued: 2026-12-27 by Supervisor
- Status: issued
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

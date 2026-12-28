# Brief P5-u1: Frontend scaffold + API client + auth flow

- Phase: 5 slice unit 1 (of 4) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: issued
- Read together with: `docs/briefs/P5-frontend.md` (umbrella — verified
  state, decisions D1–D9, unit slicing). Its audit facts are binding; this
  brief repeats only what unit 1 needs.

## Mission (demo definition)

Scaffold the frontend and deliver the complete auth vertical: a user can
open the app, register, pick the verification token out of MailHog, verify,
log in, and land in an authenticated shell — against the LIVE stack,
through the Vite dev-server proxy. No catalog/learning/workspace pages yet
(units 2–3); no nginx/compose/helm/CI delivery yet (unit 4).

## Scope boundaries

In scope: **`frontend/` (new, at repo root)** and `docs/CHECKLIST.md`
(status only). Out of scope — do not touch: any `services/**`, `common/**`,
`config-repo/**`, `deploy/**` (compose/helm), `.github/**`, `docs/RUNBOOK.md`
(unit 4), ADRs (none expected), the Java reactor. If a unit-1 need appears
to require a backend/infra change, STOP and report it in the Reply.

## Binding decisions (from the umbrella; restated)

- **D1** `frontend/` is an npm project, NOT a Maven module; gitignore
  `node_modules/` + `dist/`.
- **D2** Vite + React + TypeScript + MUI + Tailwind +
  `@monaco-editor/react`/`monaco-editor` + `@tanstack/react-query` + React
  Router. Pin versions in a committed `package-lock.json`. Node 24 on host.
  MUI for components, Tailwind for layout — both genuinely used. Monaco is
  installed in unit 1 but first rendered in unit 3 (dependency present, no
  dead imports).
- **D3** Dev server `:5173` with `server.proxy { "/api":
  "http://localhost:8080" }`. The app calls relative `/api/v1/**` only —
  never hardcode `localhost:808x` service ports.
- **D4** API client: `fetch`-based, typed; base URL relative (env override
  `VITE_API_BASE_URL`, empty default); per-request `X-Correlation-Id`
  (UUID v4 — the gateway honors inbound); inject
  `Authorization: Bearer <accessToken>` when a session exists; parse RFC
  7807 `problem+json` (`type/title/status/detail/instance`) into a typed
  `ApiError`; on 401 run ONE single-flight refresh
  (`POST /api/v1/auth/refresh {refreshToken}` — returns a NEW pair, old
  refresh revoked) and retry the original request once; refresh failure →
  clear session → redirect `/login`. Access token in memory; refresh token
  in `localStorage`.
- **D5** Auth UX: register → "check your email" state; login distinguishes
  401 (bad credentials) / 403 (email not verified — offer the verify flow)
  / 423 (locked); `/verify-email?token=` → verify → 204 success → link to
  login. Client validation mirrors server: email ≤320, displayName 1–120,
  password 10–128.

## Verified facts you need (rest of the umbrella audit: do not re-audit)

- Stack is UP: gateway `:8080`; MailHog `:8025` (`GET /api/v2/messages`);
  identity issues RS256 access tokens (15m) + opaque refresh (30d, rotates).
- `POST /api/v1/auth/register` `{email, displayName, password}` → **201**
  `{userId, email}`; sends verification mail (token = 43-char
  `[A-Za-z0-9_-]` in the body).
- `POST /api/v1/auth/verify-email?token=...` → **204**.
- `POST /api/v1/auth/login` `{email, password}` → **200** `{userId, email,
  displayName, accessToken, refreshToken, tokenType, expiresInSeconds,
  roles}` (roles e.g. `["FREE_USER"]`).
- `POST /api/v1/auth/refresh` `{refreshToken}` → 200 same shape (rotation).
- Error statuses: 401 invalid credentials / bad refresh / bad verification
  token; 403 email-not-verified; 423 locked; 409 email taken; 503.
- Host: Windows PowerShell 5.1 — `curl.exe`, no `&&` chains, probe scripts
  pure ASCII. `npm`/`node` available (v24.16.0 / 11.13.0).

## Deliverables

1. **Scaffold** (`npm create vite` react-ts or manual): strict TS, ESLint +
   Prettier, Tailwind wired into the Vite build, MUI theme provider, React
   Router, TanStack Query provider, vite proxy config, `frontend/README.md`
   (setup, scripts, demo walkthrough, MailHog note).
2. **API client** (`src/api/`): typed endpoint functions for the four auth
   calls + `ApiError` parsing + correlation-id injection + the D4
   refresh-rotation interceptor. No `any` in exported signatures.
3. **Auth store** (`src/auth/`): session state (access token in memory,
   refresh in localStorage, user {userId, email, displayName, roles}),
   login/register/verify/logout/refresh actions, hydration on app load
   (restore session from stored refresh token via one refresh call).
4. **Shell + routing** (`src/app/`): app shell (MUI AppBar with
   auth-aware nav + footer), route table, `<ProtectedRoute>` wrapper
   (redirect to `/login` with `from` state), TanStack Query error boundary.
5. **Pages**: `/` landing (MUI + Tailwind, product framing, CTA),
   `/login`, `/register`, `/verify-email` (reads `?token=`, calls verify,
   success/error states), plus a minimal authenticated `/dashboard`
   placeholder ("Phase 5 units 2–3 land here") so protected routing is
   provable. Logout action clears session → `/login`.
6. **Tests** (vitest + Testing Library, mocked fetch): API client (correlation
   header present; problem+json parsing; 401→refresh→retry once; refresh
   failure→logout; no refresh storm on concurrent 401s), auth store
   (login/refresh-rotation/logout/hydration), page flows (register
   validation errors, login 403/423/401 states, verify success).

## Acceptance criteria (testable)

- **AC1** `npm run lint`, `npx tsc --noEmit`, `npm run build` all exit 0 in
  `frontend/`; lockfile committed; `node_modules/`+`dist/` ignored.
- **AC2** `npm run test` (vitest run) green; suite covers every bullet of
  deliverable 6 (paste the test list/totals).
- **AC3** Live proxy proof (stack up): start `npm run dev`;
  `curl.exe -s -o NUL -w '%{http_code}' "http://localhost:5173/api/v1/categories"`
  (no token) → **401** (proxy reaches the gateway through Vite). Then a
  full HTTP-level journey THROUGH the proxy: register a fresh user →
  pull the token from MailHog → verify → login → authenticated
  `GET /api/v1/categories` → **200**. Paste every status/body excerpt.
- **AC4** Auth-UI behavior proven by the vitest suite: register validation
  mirrors server bounds; login maps 401/403/423 to distinct UX; verify
  204 → success state; logout clears the session.
- **AC5** Correlation: every mocked-fetch assertion set shows
  `X-Correlation-Id` on each request; the live proxy journey includes one
  request whose response header `X-Correlation-Id` equals the sent value
  (curl `-D` dump).
- **AC6** Hygiene: zero TODO/FIXME/stub markers under `frontend/src`;
  zero secrets/tokens in committed files (grep); no `localhost:808x`
  hardcoded outside the vite proxy config + README.
- **AC7** `docs/CHECKLIST.md` updated in the same commit (tracker row for
  P5-u1 → replied; resume point updated). **No phase box ticked, no gate
  verdict written.**

## Verification commands (run all; paste raw output — summaries only, see
## context discipline below)

```powershell
cd frontend
npm install                      # first time; lockfile must be committed after
npm run lint
npx tsc --noEmit
npm run test                     # vitest run
npm run build
# live proxy proof (stack must be up; fresh ASCII probe script):
#   register/verify/login/curl journey per AC3, via http://localhost:5173
```

## Context discipline (graded)

Heavy output (`npm install`, vitest, build, docker/curl transcripts) goes to
`C:\Users\Home\AppData\Local\Temp\opencode\p5-u1\*.log` / `*.txt`. Paste
only summaries into the Reply (~40-line cap per command). The Reply must
still contain: command → exit code → key lines.

## Definition of done / constraints

Per the umbrella DoD + `.kilo/agent/implementer.md`. Commit convention:
`feat: P5 unit 1 — <summary>` (one commit; CHECKLIST inside it). **Do not
push** — the Supervisor pushes. No scope creep; escalate conflicts via the
Reply instead of improvising.

## Reply

(Append below: summary, evidence per AC, deviations + ADR refs, follow-ups.)

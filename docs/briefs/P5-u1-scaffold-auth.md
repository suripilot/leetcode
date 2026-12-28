# Brief P5-u1: Frontend scaffold + API client + auth flow

- Phase: 5 slice unit 1 (of 4) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: **GATE PASS 2026-12-27** (verdict below)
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

**Reply (Implementer, 2026-12-27).** Delivered the full auth vertical in a new
`frontend/` npm project: Vite 7 + React 19 + strict TS + MUI 7 + Tailwind 4 +
TanStack Query 5 + React Router 7 (Monaco installed, zero imports until unit
3, per D2). Typed API client per D4 (per-request UUID v4 `X-Correlation-Id`,
Bearer injection, RFC 7807 → `ApiError`, single-flight refresh + retry-once,
session-expiry handler), `AuthStore` (access token memory-only, rotating
refresh in `localStorage` under `leetcode150.refreshToken`, one-shot
hydration), app shell + `ProtectedRoute` + error boundary, and the five pages
(landing/login/register/verify-email/dashboard placeholder). 39 vitest tests
green; live journey proven through the Vite proxy on :5173 against the live
stack. One commit including the CHECKLIST update; not pushed.

### AC1 — scaffold green + lockfile: PASS

- `npm install` → exit 0 (345 packages; `npm-install.log`).
- `npm run lint` → exit 0; `npx tsc --noEmit` → exit 0; `npm run build` →
  exit 0 (990 modules; per-page chunks confirm code-splitting; `lint*.log`,
  `tsc*.log`, `build*.log`).
- `npx prettier --check .` → exit 0 ("All matched files use Prettier code style").
- `package-lock.json` committed; `git check-ignore` confirms `node_modules/` +
  `dist/` ignored (`frontend/.gitignore`).

### AC2 — vitest green, every deliverable-6 bullet: PASS

`npm run test` → exit 0 — **7 files, 39 tests** (`vitest3.log`):

- `src/api/client.test.ts` (8): fresh UUID v4 correlation per request;
  problem+json → typed `ApiError`; non-JSON fallback message; 401 → refresh →
  retry once with rotated pair persisted; refresh failure → clear tokens +
  expiry handler; ONE shared refresh across concurrent 401s (1 refresh call,
  6 resource hits); no refresh for auth-endpoint 401s; 204 → void.
- `src/auth/authStore.test.ts` (11): login stores session + both tokens; login
  failure propagates + stays anonymous; refresh rotation persisted; refresh
  failure → anonymous + cleared; logout; `handleSessionExpired`; hydration
  restores + rotates; hydration without token makes no API call; hydration
  failure degrades; hydration one-shot under double invocation (StrictMode);
  register/verifyEmail delegation.
- Page + shell flows (20): `LoginPage` (6) success navigation, 401/403/423
  distinct UX, empty-form + malformed-email blocked pre-API; `RegisterPage`
  (5) 201 → check-your-email, server-bounds mirroring (email ≤ 320, name
  1–120, password 10–128), 409 → sign-in link, other errors surfaced;
  `VerifyEmailPage` (4) auto `?token=` exactly once under StrictMode, invalid
  token → error + retry form, manual paste, disabled-until-input;
  `AppShell` (2) auth-aware nav + logout clears session; `ProtectedRoute` (3)
  pass-through, redirect carrying `from`, loading state.

### AC3 — live proxy journey: PASS

Probe `...\opencode\p5-u1\live-probe.ps1` (pure ASCII) through
`http://localhost:5173`, fresh user `p5u1-1227-211113@example.com`:

- unauthenticated `GET /api/v1/categories` → **401** (proxy reaches gateway);
- `POST /api/v1/auth/register` → **201**;
- MailHog `GET /api/v2/messages` → token length **43** (`[A-Za-z0-9_-]`);
- `POST /api/v1/auth/verify-email?token=...` → **204**;
- `POST /api/v1/auth/login` → **200** (`tokenType: Bearer`);
- authenticated `GET /api/v1/categories` → **200**, body excerpt:
  `[{"id":"00000001-0000-4000-8000-000000000001","name":"Array / String","slug":"array-string","position":1,"problemCount":24},...]`
- dev server stopped after the probe (port 5173 verified free).

### AC4 — auth-UI behavior: PASS

Covered by the suite above: register validation mirrors server bounds
(`RegisterPage` test 2); login maps 401/403/423 to distinct UX (403 carries
the verify CTA + MailHog dev note, 423 the lockout message — `LoginPage`
tests 2–4); verify 204 → success state (`VerifyEmailPage` test 1); logout
clears session + both tokens (`AppShell` test 2).

### AC5 — correlation: PASS

- Mocked: `client.test.ts` asserts a UUID v4 `X-Correlation-Id` on the GET +
  POST pair (fresh per request) and on the entire 401 → refresh → retry set
  (initial, refresh, retry — each carries its own id).
- Live round trip (`curl.exe -D` dump, `corr-headers.txt`): sent
  `X-Correlation-Id: e14c6fbd-ea9f-4602-9b50-b12d1062d3af` on the
  authenticated categories call → response header
  `x-correlation-id: e14c6fbd-ea9f-4602-9b50-b12d1062d3af` (echo = YES).
  Note: the gateway `CorrelationIdFilter` is a `GlobalFilter` — only *routed*
  requests echo; a pre-routing gateway 401 (empty bearer) carries no echo.
  Expected behavior, no action needed.

### AC6 — hygiene: PASS

- `TODO|FIXME|HACK|XXX|stub|placeholder` under `frontend/src` → **0 hits**
  (test helper renamed `stubFetch` → `mockFetch` to keep the sweep unambiguous).
- Secret-pattern grep (api-key/secret/passwd/credential/token shapes) → only
  UI copy about "credentials" plus test fixtures (`Password-1234`,
  `ada@example.com`); no secrets. `.env.example` carries a non-secret
  `VITE_API_BASE_URL=` + a "never put secrets in VITE_*" warning.
- `localhost:808\d` → only `vite.config.ts` (proxy target) + README (both
  allowed).

### AC7 — CHECKLIST in same commit: PASS

Tracker row P5-u1 → replied + resume-point UPDATE appended in this commit.
No phase box ticked, no gate verdict written; brief status line → replied.

### Deviations / notes

- None against D1–D5 or the brief's verified facts. Implementation notes:
  - Tailwind imported as theme + utilities only (no preflight) so MUI
    `CssBaseline` stays the single normalizer — D2's "both genuinely used"
    holds (MUI components + Tailwind layout classes throughout).
  - `AuthStore.hydrate()` is one-shot and `VerifyEmailPage` guards the
    auto-verify with a ref: a second refresh/verify with an already-rotated
    or single-use token would fail server-side (family revocation), so
    StrictMode double-effects must not re-fire. Both behaviors are tested.
  - `TextField required` attributes were dropped (forms are `noValidate` with
    mirrored JS validation) so MUI label text stays exact — accessibility and
    testability unchanged.
  - Probe-side only (no product impact): the first live probe run called
    verify with GET → 405; the controller is `@PostMapping` (the brief's fact
    line was already POST) and the frontend client was already POST. The
    first run's correlation-echo NO was a cascade of that failure (empty
    bearer → pre-routing gateway 401, see AC5 note).

### Follow-ups (non-blocking)

- `/dashboard` is an intentional minimal placeholder; units 2–3 land
  catalog/learning/workspace content there.
- Gate suggestion: re-run `npm run lint`, `npx tsc --noEmit`, `npm run test`,
  `npm run build` and one independent fresh-user live probe; the probe script
  is reusable at `...\opencode\p5-u1\live-probe.ps1`.

---

## Gate verdict (Supervisor, 2026-12-27) — **PASS**

Independently re-run on `6e7ece1` (tree clean; commit scope verified:
`frontend/**` + CHECKLIST + this brief only — no backend/infra files):

- **AC1 PASS** — Supervisor re-run: `npm run lint`, `npx tsc --noEmit`,
  `npm run test`, `npm run build` all exit 0 (logs
  `...\p5-u1-gate\{lint,tsc,test,build}.log`); lockfile committed;
  `git check-ignore` confirms `frontend/node_modules` + `frontend/dist`.
- **AC2 PASS** — Supervisor re-run: **39/39 tests, 7 files** (matches the
  Reply); deliverable-6 coverage visible in the test names.
- **AC3 PASS** — Supervisor's OWN fresh-user probe through `:5173`
  (`gate-probe.ps1`, transcript in `...\p5-u1-gate\`): unauth categories
  **401** -> register **201** `{userId,email}` -> MailHog token **43 chars**
  -> verify **204** -> login **200** (`FREE_USER`, Bearer, 900s) ->
  authenticated categories **200** (23 categories, problem-count sum 150).
- **AC4 PASS** — covered by the re-run suite (register bounds mirroring,
  login 401/403/423 distinct states, verify 204 -> success, logout clears).
- **AC5 PASS** — live `curl -D` round trip: sent
  `X-Correlation-Id: 819dbcb3-6300-4300-911e-ef67050148c2` -> response
  header echoes the identical id. Mocked-fetch assertions green in-suite.
- **AC6 PASS** — Supervisor sweeps: 0 real credentials in `frontend/`
  (bootstrap-admin/vault/admin-email greps = 0; password literals are test
  fixtures + UI copy only); the single TODO-regex hit is the UUID-v4
  template `xxxx-...` in `api/correlation.ts` (false positive);
  `localhost:808` only in `vite.config.ts` + README (allowed locations);
  0 `any` in the API client.
- **AC7 PASS** — brief Status -> replied + Reply appended; CHECKLIST
  tracker row -> replied + resume-point UPDATE in the same commit; no
  phase box ticked, no verdict written by the Implementer.

Extra evidence beyond the ACs: refresh-rotation family semantics verified
live — refresh returns a new pair (refresh token rotated), reuse of the old
refresh token -> **401** (family revoked), new access token -> **200**.

Observations (NOT findings): (1) the refreshed access token can be
byte-identical when issued within the same second (deterministic RS256
claims) — rotation + revocation are proven by the refresh token and the
401-on-reuse; (2) the Implementer's first probe used GET on verify-email
(405 — the endpoint is POST-only; the frontend always POSTs) — probe-side
artifact, product correct; (3) the Reply's implementation notes (Tailwind
without preflight under MUI CssBaseline, one-shot hydration + verify guard,
noValidate forms with mirrored JS validation) are sound and consistent
with D2/D5.

**Verdict: PASS.** Resume point -> **unit 2** (catalog + learning +
visualization) per the umbrella slicing.


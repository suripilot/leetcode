# LeetCode 150 Academy — Frontend

React + TypeScript single-page app for the LeetCode 150 Academy platform:
problem workspace with Monaco editor, visualizations, and an auth flow backed
by the Spring Cloud gateway.

## Stack

| Concern | Choice                                           |
| ------- | ------------------------------------------------ |
| Build   | Vite 7 + TypeScript (strict)                     |
| UI      | MUI 7 + Tailwind CSS 4 (theme + utilities)       |
| Data    | TanStack Query 5                                 |
| Routing | React Router 7 (code-split per page)             |
| Editor  | Monaco (`@monaco-editor/react`, wired in unit 3) |
| Tests   | Vitest + Testing Library (jsdom)                 |

## Prerequisites

- Node.js 20+ and npm
- The backend stack running (gateway on `http://localhost:8080`, MailHog on
  `http://localhost:8025`). See `docs/RUNBOOK.md` for how to bring it up.

## Setup

```bash
npm install
npm run dev
```

The dev server listens on `http://localhost:5173` and proxies every `/api/**`
request to `http://localhost:8080` (see `vite.config.ts`). No CORS setup is
needed in dev; for production builds set `VITE_API_BASE_URL` (see
`.env.example`) or serve the bundle behind the same origin as the gateway.

## Scripts

| Script               | What it does                                |
| -------------------- | ------------------------------------------- |
| `npm run dev`        | Vite dev server with the `/api` proxy       |
| `npm run build`      | Type-check + production bundle into `dist/` |
| `npm run preview`    | Serve the production build locally          |
| `npm run lint`       | ESLint (flat config)                        |
| `npm run format`     | Prettier write                              |
| `npm run test`       | Vitest run (once)                           |
| `npm run test:watch` | Vitest watch mode                           |

## Demo walkthrough (auth vertical)

1. `npm run dev`, then open `http://localhost:5173`.
2. **Create account** — fill email / display name / password (client
   validation mirrors the server: email ≤ 320, display name 1–120, password
   10–128). Submitting shows the _Check your email_ state.
3. Open **MailHog** at `http://localhost:8025`, open the verification message,
   and copy the 43-character token from the body. (The backend email contains
   the bare token plus API instructions — no deep link.)
4. On the **Verify email** page paste the token (or append `?token=…` to the
   URL — it auto-verifies exactly once). Success state offers a link to log in.
5. **Log in** — distinct UX per failure mode: 401 invalid credentials, 403
   email-not-verified (with a verify CTA), 423 account locked.
6. You land on the **dashboard** (protected route). Signing out from the app
   bar clears the session and returns to `/login`.

## Architecture notes

- **API client** (`src/api/`): fetch-based, relative `/api/v1/**` base. Every
  request carries a fresh UUID v4 `X-Correlation-Id`; errors are parsed from
  RFC 7807 `problem+json` into a typed `ApiError`. On 401 the client performs
  a single-flight refresh and retries the request once; a failed refresh
  clears the session and routes to `/login`. Auth endpoints never trigger a
  refresh (their 401s are domain errors).
- **Auth store** (`src/auth/`): the access token lives in memory only; the
  rotating refresh token is persisted under the `leetcode150.refreshToken`
  localStorage key. Session hydration on app load is one-shot (StrictMode
  safety — a second refresh with a rotated token would revoke the family).
- **Styling**: MUI CssBaseline is the single normalizer; Tailwind is imported
  as theme + utilities only (no preflight).

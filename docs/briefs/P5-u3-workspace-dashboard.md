# Brief P5-u3: Monaco workspace (section F) + progress/notes + dashboard

- Phase: 5 slice unit 3 (of 4) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: **re-sliced 2026-12-27** — unit 3 split into 3a
  (`P5-u3a-workspace.md`: workspace + execution) and 3b
  (`P5-u3b-dashboard-notes.md`: progress/notes + dashboard) after the
  first implementer session exhausted its context window; this file
  remains the shared fact source (API facts, S2–S4 clarifications).
  Both slices gate-PASS (2026-12-27: `2136a40`, `8e4f31a`) — this
  brief's delivery role is complete.
- Read together with: `docs/briefs/P5-frontend.md` (umbrella — decisions
  D1–D9, S1). Units 1–2 are gate-PASS (`6e7ece1`, `267aef7`): scaffold +
  auth, catalog + learning sections A–E/G/H/I + viz player + mode switcher.
  Build ON that code; do not restructure.

## Mission (demo definition)

A logged-in user opens Two Sum, writes Java in the Monaco workspace
(section F), **runs** it against the visible tests, **submits** it, sees
the judging verdict, and the dashboard reflects the delta (solved count,
streak, per-problem state, submission history). Bookmarks and notes CRUD
per problem. All data through the Vite dev-server proxy to the live stack.
This unit completes the learning experience: after it, sections A–I all
exist (S1 closed) and the full Two Sum journey is demo-able end to end.

## Scope boundaries

In scope: **`frontend/**`** and `docs/CHECKLIST.md` (status only). Out of
scope — do not touch: any `services/**`, `common/**`, `config-repo/**`,
`deploy/**`, `.github/**`, `docs/RUNBOOK.md` (unit 4), ADRs, the Java
reactor. **No new backend endpoints** — every fact below was audited from
the running code; if a UI need appears to require a backend change: STOP
and report it in the Reply.

## Supervisor clarifications

- **S2 — bookmarks/notes placement:** the umbrella's U3 row says
  "dashboard (summary/streak/per-problem/bookmarks/notes CRUD)". The
  progress API has NO list-bookmarks / list-notes-across-problems endpoint
  (CRUD is per problemId), and Phase 5 freezes the backend. Therefore
  **bookmarks + notes CRUD render on the learning page** (per problem —
  the surface the API supports, including for content-null problems, since
  progress is content-independent), while the **dashboard** carries
  summary + streak + Two Sum state + submission history.
- **S3 — Monaco must be bundled locally, never CDN:** `@monaco-editor/react`
  defaults to fetching monaco from jsdelivr. Configure the loader to use
  the installed npm `monaco-editor` (e.g. `loader.config({ monaco })` with
  the npm import) and wire workers via Vite `?worker` imports. Zero CDN
  references in `src/` or the built bundle (AC4). Monaco loads via
  `React.lazy`/dynamic import so it lands in its OWN async chunk — the
  learning-route initial chunk must not carry monaco (AC6).
- **S4 — starter code hygiene:** the workspace starter template is product
  code under `frontend/src` — it must NOT contain the words TODO/FIXME/XXX
  (the hygiene sweep greps them). Use plain comments like
  "// Write your solution here."

## Verified API facts (audited from running code + live stack 2026-12-27 — do not re-audit)

All via gateway `:8080` (routes proven in P4 live probes); the Vite proxy
forwards `/api`. FREE_USER carries SOLUTION_SUBMIT + SOLUTION_EXECUTE +
PROBLEM_VIEW.

### Execution (`services/execution`, brief P4 decisions)

- `POST /api/v1/submissions` body `{problemId: UUID, language: "java"
  (case-insensitive; anything else → 400), code: 1–65536 chars}` → **202**
  `{"submissionId": "<uuid>", "status": "QUEUED"}` (SOLUTION_SUBMIT).
- `POST /api/v1/executions` same body → **202** same shape — the field is
  `submissionId` on BOTH endpoints (RUNBOOK-documented; RUN returns
  `submissionId`, NOT `executionId`) (SOLUTION_EXECUTE).
- `GET /api/v1/submissions/{id}` (SOLUTION_SUBMIT) and
  `GET /api/v1/executions/{id}` (SOLUTION_EXECUTE) → result envelope:
  `{submissionId, problemId, language, mode ("SUBMIT"|"RUN"), status,
  verdict, visibleTests, message, executionTimeMs, createdAt, completedAt}`.
  - `status`: `QUEUED | RUNNING | COMPLETED | FAILED`. While
    QUEUED/RUNNING the result fields (verdict, visibleTests, message,
    executionTimeMs, completedAt) are **null** — poll until
    COMPLETED/FAILED.
  - `verdict` (set iff status COMPLETED): `ACCEPTED | WRONG_ANSWER |
    COMPILE_ERROR | TIME_LIMIT_EXCEEDED | RUNTIME_ERROR`. FAILED =
    infrastructure failure: no verdict, `message` set.
  - `visibleTests`: array of `{id, passed, actualOutput, expectedOutput}`
    (ids like `tc-visible-1`), or null while pending. Hidden cases NEVER
    appear.
  - `executionTimeMs`: derived at read time; null until completed.
- `GET /api/v1/submissions?problemId=<uuid optional>&page=0&size=20`
  (size 1–100) → stable envelope `{content, page, size, totalElements,
  totalPages}` of the result envelopes above, **newest first** — and it is
  NOT mode-filtered: RUN executions and SUBMITs both appear (distinguish
  via the `mode` field).
- Judging contract (RUNBOOK § demos): the code must define
  `class Solution` in the default package with a public method named after
  the camelCase problem slug — for Two Sum: `public int[] twoSum(int[]
  nums, int target)`. Known-good demo payloads:
  - RUN quick check: `class Solution { public int[] twoSum(int[] nums,
    int target) { return new int[] { 0, 1 }; } }` (fails visible cases →
    WRONG_ANSWER — fine for showing the failure path).
  - SUBMIT brute force (ACCEPTED): nested-loops pair search returning
    `new int[] { i, j }` (RUNBOOK line ~348 has the exact body).
- Two Sum problemId: `00000002-0000-4000-8000-00000000002c`.

### Progress (`services/progress`, brief P4b decision D7)

- `GET /api/v1/progress/summary` → `{solvedCount, attemptedCount,
  currentStreak, longestStreak, lastActiveDate}` (lastActiveDate a LocalDate
  or null; no-activity user → zeros + null).
- `GET /api/v1/progress/{problemId}` → `{problemId, status, attempts,
  acceptedCount, solvedAt, lastSubmittedAt, bookmarked}`. `status`:
  `ATTEMPTED | SOLVED` or **null** when never attempted (200, NOT 404 —
  unknown problem ids are indistinguishable from never-attempted).
  SOLVED is sticky.
- `POST /api/v1/progress/{problemId}/bookmark` → **200**
  `{problemId, bookmarked: true}` — idempotent upsert.
- `DELETE /api/v1/progress/{problemId}/bookmark` → **204** — idempotent
  (whether or not bookmarked).
- `GET /api/v1/progress/{problemId}/notes` → array of `{noteId, problemId,
  body, createdAt, updatedAt}`, oldest first.
- `POST /api/v1/progress/{problemId}/notes` body `{body}` (1–4000 chars;
  violation → **400** problem+json) → **201** note object.
- `PUT /api/v1/progress/notes/{noteId}` body `{body}` → **200** note
  object; foreign/unknown noteId → **404**.
- `DELETE /api/v1/progress/notes/{noteId}` → **204**; foreign/unknown →
  **404**. Note the field is `noteId` (NOT `id`).
- All progress endpoints require PROBLEM_VIEW; owner-scoped throughout.

### Environment notes

- Judging runs in a Docker sandbox — a run/submit takes seconds. Poll every
  ~2–3 s with a generous timeout (~120 s); the gateway rate limiter may
  answer 429 problem+json under fast polling — surface it via `ApiError`,
  back off rather than hammer.
- Windows PowerShell 5.1: `curl.exe`, no `&&` chains, probe scripts pure
  ASCII, JSON bodies via temp-file `-d "@file"`, quoted `-D` args, and
  Bearer via explicit `-H "Authorization: Bearer …"` (NEVER the
  `-Headers` hashtable syntax — it fails silently against real curl.exe;
  both unit gates hit this).

## Deliverables

1. **API layer** (`src/api/` + hooks): typed functions for executions
   (submit, execute, poll result by mode, submission history with optional
   problemId filter) and progress (summary, per-problem, bookmark
   POST/DELETE, notes list/create/update/delete). TanStack Query hooks with
   sane invalidation: a submission reaching COMPLETED/ACCEPTED invalidates
   the progress summary + per-problem queries; bookmark/notes mutations
   invalidate the per-problem query. No `any`; everything through the
   unit-1 client (correlation + refresh rotation for free).
2. **Workspace section F on the learning page** (inserted between E and G
   per S1; only for problems with content — Two Sum today):
   - Monaco editor (Java) per **S3** (npm-bundled, own async chunk, workers
     via `?worker`). Starter template per problem slug: for `two-sum`, a
     `class Solution` skeleton with the `twoSum(int[] nums, int target)`
     signature and a plain comment (S4 — no TODO/FIXME/XXX words). Other
     slugs with content (none today): derive the entry method from the
     camelCase slug; if a signature is unknown, show the generic class
     skeleton + a note — do not invent signatures.
   - **Drafts (D8):** editor content autosaved to `localStorage` under
     `leetcode150.draft:<slug>` (debounced ~500 ms), restored on mount,
     "reset to starter" action (confirm + clear key). Draft survives
     reload; per-problem isolation.
   - **Run:** POST `/api/v1/executions` → 202 `submissionId` → poll
     `GET /api/v1/executions/{id}` → render: verdict badge (ACCEPTED green
     / WRONG_ANSWER amber / COMPILE_ERROR, TIME_LIMIT_EXCEEDED,
     RUNTIME_ERROR red; FAILED = infrastructure error state with
     `message`), visible-test rows (pass/fail, actual vs expected),
     execution time. Pending state (QUEUED/RUNNING) = progress indicator.
   - **Submit:** POST `/api/v1/submissions` → same polling/render path via
     `/api/v1/submissions/{id}`. On ACCEPTED: success state + invalidate
     progress queries so the per-problem panel updates live.
   - **Hints panel** (F's hints): collapsible, content =
     `content.explanation.hints`, visibility governed by the mode mapping
     (interview/challenge hide — see 5 below).
   - Editor + run/submit buttons disabled while a request is in flight;
     400 (validation) and 429 surfaced as `ApiError` messages; code >
     65536 chars blocked client-side with a count indicator.
3. **Progress + notes panel on the learning page** (S2): renders for ALL
   problems (content-null included — progress is content-independent):
   - Status badge (Never attempted / ATTEMPTED / SOLVED), attempts,
     acceptedCount, solvedAt (formatted), lastSubmittedAt.
   - **Bookmark toggle:** state from the per-problem query's `bookmarked`;
     POST to add (200), DELETE to remove (204) — idempotent both ways;
     optimistic UI allowed but must reconcile with the refetch.
   - **Notes CRUD:** list oldest-first; add (body 1–4000 — client mirror of
     the server bound, counter shown); edit in place (PUT by `noteId`);
     delete (204; 404 handled gracefully — refresh the list). Timestamps
     rendered (createdAt/updatedAt).
4. **Dashboard** (`/dashboard` — REPLACES the unit-1 placeholder):
   - Summary cards: solvedCount / attemptedCount (progress summary),
     current + longest streak, lastActiveDate.
   - Two Sum state card: per-problem progress for the Two Sum id (status
     badge, attempts, acceptedCount, solvedAt) + link to `/learn/two-sum`.
   - Submission history panel: `GET /api/v1/submissions` paginated (page
     controls via the envelope), newest first; rows: mode badge (RUN/
     SUBMIT), status, verdict badge, problem title + difficulty (mapped
     from a one-shot full-catalog fetch `size=150` id→title/slug map),
     relative time, link to `/learn/:slug`. Empty state: "No submissions
     yet" + CTA. Loading/error states throughout.
   - Keep it protected (ProtectedRoute) and code-split as it is today.
5. **Mode mapping extension:** add a `workspace` section to `SectionId` +
   `MODE_MAPPINGS` (pure data, `src/learning/modes.ts`) inserted between
   trace and testCases in the order. Per-mode state (extend the existing
   table verbatim-style): Guided visible; Practice visible; Revision
   collapsed; Interview visible (hints panel hidden per its
   hintsVisible=false); Challenge collapsed (checks-first preserved);
   Visual collapsed. Update `modes.test.ts` expectations accordingly.

## Acceptance criteria (testable)

- **AC1** `npm run lint`, `npx tsc --noEmit`, `npm run build`,
  `npx prettier --check .` exit 0; the unit-1+2 suite (108 tests) stays
  green alongside the new tests.
- **AC2** `npm run test` green; covers: execution API/hooks (payloads,
  poll loop with fake timers, history params, invalidation on ACCEPTED),
  progress API/hooks (summary/per-problem/bookmark/notes incl. 400-bound +
  404 paths), workspace component (Monaco mocked — jsdom cannot run it;
  draft save/restore/reset, run→poll→verdict rendering for ACCEPTED and
  WRONG_ANSWER/COMPILE_ERROR/FAILED, submit→ACCEPTED→progress refetch,
  in-flight disabling, 400/429 surfacing), notes/bookmark panel flows
  (toggle both ways, CRUD, validation bounds), dashboard (summary cards,
  Two Sum state, history rows + catalog mapping + empty state), mode
  mapping incl. the new workspace entry per mode.
- **AC3** Live journey THROUGH the Vite proxy (`:5173`), fresh registered
  user: login 200 → progress summary 200 (zeros) → per-problem 200
  (`status: null`) → POST execution (known-good RUN payload) 202 →
  poll → COMPLETED with verdict + 3 visible-test rows → POST submission
  (brute-force payload) 202 → poll → **ACCEPTED** → per-problem now
  `status: SOLVED`, `attempts ≥ 1`, `acceptedCount ≥ 1`, `solvedAt` set →
  summary `solvedCount: 1` → bookmark POST 200 + DELETE 204 → note POST
  201 → GET list 200 → PUT 200 → DELETE 204 → note body 4001 chars → 400
  → unknown submission id → 404. Paste every status/body excerpt (poll
  transcripts may be elided to first/last poll).
- **AC4** Monaco local bundling (S3): zero CDN references (`jsdelivr`,
  `cdn.`) in `src/` and in the built `dist/` assets; the loader is
  configured against the npm package; workers resolve through Vite.
- **AC5** Hygiene: zero TODO/FIXME/XXX under `frontend/src` (starter
  template included — S4); zero secrets; no hardcoded hosts outside
  `vite.config.ts` + README; 0 `any` in exported types.
- **AC6** Perf: build output shows monaco in its OWN async chunk (paste
  the chunk list with sizes); the LearnProblemPage initial chunk stays
  within ~10 kB of its unit-2 baseline (36.60 kB) — the workspace shell
  (buttons/panel) may ride along, monaco may not.
- **AC7** `docs/CHECKLIST.md` updated in the same commit (tracker row
  P5-u3 → replied; resume point). **No phase box ticked, no gate verdict.**

## Verification commands (run all; paste raw output — summaries only)

```powershell
cd frontend
npm run lint
npx tsc --noEmit
npm run test
npm run build
# live journey per AC3 through http://localhost:5173 (npm run dev in the
# background; STOP it afterwards; fresh ASCII probe script; poll loops with
# Start-Sleep 2-3 and a ~120 s ceiling)
```

## Context discipline (graded)

Heavy output (`npm` scripts, build, probe transcripts) →
`C:\Users\Home\AppData\Local\Temp\opencode\p5-u3\*.log|*.txt`. Paste only
summaries into the Reply (~40-line cap per command): command → exit code →
key lines.

## Definition of done / constraints

Per the umbrella DoD + `.kilo/agent/implementer.md`. Commit convention:
`feat: P5 unit 3 — <summary>` (one commit; CHECKLIST inside it). **Do not
push** — the Supervisor pushes. No scope creep (no backend changes, no
nginx/compose/helm/CI, no Playwright — unit 4); escalate conflicts via the
Reply instead of improvising.

## Reply

(Append below: summary, evidence per AC, deviations + ADR refs, proposed
follow-ups.)

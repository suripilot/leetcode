# Brief P5-u3b: progress/notes panel (learning page) + dashboard

- Phase: 5 slice unit 3b (second half of the re-sliced unit 3) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: **GATE PASS 2026-12-27** (verdict below)
- Read together with: `docs/briefs/P5-u3a-workspace.md` (gate PASS — its
  Reply + Gate verdict carry implementation notes) and
  `docs/briefs/P5-u3-workspace-dashboard.md` (shared fact source, S2–S4
  clarifications). This brief is otherwise SELF-CONTAINED.

## Mission (demo definition)

A logged-in user opens ANY problem (including a content-null one like
3Sum), sees their progress panel (status badge, attempts, accepted count,
solved/last-submitted timestamps), toggles the bookmark, and does full
notes CRUD. The dashboard (`/dashboard`) replaces the unit-1 placeholder
with summary cards (solved/attempted/streaks), a Two Sum state card, and
the paginated submission history (mode + verdict badges, problem titles).
Proven live through the Vite dev-server proxy against the live stack.

## Scope boundaries

In scope: **`frontend/**`** and `docs/CHECKLIST.md` (status only). Out of
scope: any `services/**`, `common/**`, `config-repo/**`, `deploy/**`,
`.github/**`, `docs/RUNBOOK.md`, ADRs, the Java reactor. No backend
changes; no nginx/compose/helm/CI/Playwright (unit 4). Do not rework 3a's
workspace code (`MonacoEditor.tsx`, `WorkspaceSection.tsx`) beyond
trivial import touches if unavoidable. If a conflict appears: STOP, report
in the Reply.

## What is ALREADY DONE (3a + the recovered groundwork — build ON it)

The API layer for this unit is complete and gated (do not rebuild):

- `src/api/progress.ts`: `fetchProgressSummary`, `fetchProblemProgress`,
  `addBookmark`, `removeBookmark`, `fetchNotes`, `createNote`,
  `updateNote`, `deleteNote`, `NOTE_MAX_LENGTH = 4000`.
- `src/api/execution.ts`: `fetchSubmissionHistory` +
  `SubmissionHistoryFilters` (problemId?, page, size).
- `src/api/queries.ts`: `useProgressSummary`, `useProblemProgress`,
  `useNotes`, `useBookmarkMutation`, `useCreateNoteMutation`,
  `useUpdateNoteMutation` (404 → list refresh), `useDeleteNoteMutation`
  (404 → list refresh), `useSubmissionHistory` (normalized pagination
  query keys), `progressQueryKeys`, and the poll hook's ACCEPTED →
  `invalidateQueries(['progress'])` (once per submissionId).
- `src/api/types.ts`: `ProgressSummary`, `ProblemProgress`,
  `BookmarkResponse`, `Note`, `PageResponse<T>` — read them for field
  names; they mirror the server shapes below.

3b is UI components + tests + live probes + dependency hygiene.

## Verified server facts (audited from running code; binding, do not re-audit)

All via gateway `:8080`; the Vite proxy forwards `/api`. FREE_USER carries
PROBLEM_VIEW + SOLUTION_SUBMIT.

- `GET /api/v1/progress/summary` → `{solvedCount, attemptedCount,
  currentStreak, longestStreak, lastActiveDate}` (LocalDate or null;
  fresh user → zeros + null).
- `GET /api/v1/progress/{problemId}` → `{problemId, status, attempts,
  acceptedCount, solvedAt, lastSubmittedAt, bookmarked}`. `status`:
  `ATTEMPTED | SOLVED` or **null when never attempted** (200, NOT 404).
  SOLVED is sticky.
- `POST /api/v1/progress/{problemId}/bookmark` → **200**
  `{problemId, bookmarked: true}` (idempotent upsert).
  `DELETE .../bookmark` → **204** always (idempotent).
- `GET /api/v1/progress/{problemId}/notes` → array of
  `{noteId, problemId, body, createdAt, updatedAt}`, OLDEST FIRST.
- `POST /api/v1/progress/{problemId}/notes` body `{body}` (1–4000 chars;
  violation → **400** problem+json) → **201** note object.
- `PUT /api/v1/progress/notes/{noteId}` body `{body}` → **200** note;
  foreign/unknown noteId → **404**. `DELETE .../notes/{noteId}` →
  **204**; foreign/unknown → **404**. The field is `noteId` (NOT `id`).
- `GET /api/v1/submissions?problemId=<optional>&page=0&size=20` →
  `{content, page, size, totalElements, totalPages}` (size 1–100, default
  20), entries newest first, **NOT mode-filtered** — distinguish RUN vs
  SUBMIT via the entry's `mode` field. Entry: `{submissionId, problemId,
  language, mode, status, verdict, visibleTests, message, executionTimeMs,
  createdAt, completedAt}` (result fields null while QUEUED/RUNNING).
- Two Sum problemId `00000002-0000-4000-8000-00000000002c`; resolve it in
  the UI from the catalog (slug match) — do NOT hardcode the UUID. The
  known-good SUBMIT payload (ACCEPTED):
  `class Solution { public int[] twoSum(int[] nums, int target) { for
  (int i = 0; i < nums.length; i++) { for (int j = i + 1; j <
  nums.length; j++) { if (nums[i] + nums[j] == target) { return new
  int[] { i, j }; } } } return new int[0]; } }`
- Catalog list endpoint (u2): supports `size` up to 150 — one fetch gives
  the id→{title, slug, difficulty} map for history rows.

## Probe lessons from the 3a gate (apply verbatim — these cost re-runs)

- Register body REQUIRES `displayName` (`@NotBlank`, 1–120):
  `{"email":..., "password":..., "displayName":"Gate Probe User"}`.
- MailHog token extraction that works: parse the JSON
  (`/api/v2/messages`), match `$m.Raw.To` against the email, regex
  `[A-Za-z0-9_-]{43}` on `$m.Content.Body` (a raw-substring scan grabs
  the `n` of an escaped `\n` and shifts the token — off-by-one 401).
- PS 5.1: `curl.exe` with explicit `-H "Authorization: Bearer ..."`
  (NEVER `-Headers` hashtable syntax), no `&&` chains, probe script pure
  ASCII, JSON bodies via temp-file `-d "@file"`, quoted `-D` args,
  in-script `Start-Sleep` polling (~2–3 s, ~120 s ceiling).

## Deliverables

1. **ProgressNotesPanel on the learning page** (new component, e.g.
   `src/learning/ProgressNotesPanel.tsx`): renders on `/learn/:slug` for
   **ALL problems — content-null included** (progress is
   content-independent; S2). Placed below the content sections in
   `LearnProblemPage` (the problem UUID comes from the same detail object
   already passed to `WorkspaceSection`). Mode-independent (no
   `MODE_MAPPINGS` change). Contents:
   - Status badge — "Never attempted" (status null) / ATTEMPTED / SOLVED;
     attempts, acceptedCount, solvedAt + lastSubmittedAt rendered
     (formatted; null-safe).
   - **Bookmark toggle** — state from the per-problem query's
     `bookmarked`; `useBookmarkMutation` both ways; optimistic UI allowed
     but must reconcile with the refetch; pending/errone states surfaced.
   - **Notes CRUD** — list oldest first with createdAt/updatedAt; add
     form with a live counter (x/4000) and client-side mirror validation
     (house style: `noValidate` + mirrored JS rules — empty or >4000
     blocked before the call); edit in place (PUT by `noteId`); delete
     (404 → the hook refreshes the list — verify the UX handles it
     gracefully); loading/error/empty states throughout.
2. **Dashboard replacement** (`DashboardPage.tsx` — the unit-1
   placeholder's "What lands here next" panel must go; greeting/roles
   chips may stay if they fit naturally):
   - Summary cards: solvedCount, attemptedCount, currentStreak,
     longestStreak, lastActiveDate (`useProgressSummary`; zeros + null
     render sensibly for a fresh user).
   - Two Sum state card: `useProblemProgress` for the catalog-resolved
     Two Sum id — status badge, attempts, acceptedCount, solvedAt — plus
     a link to `/learn/two-sum`.
   - Submission history: `useSubmissionHistory` with page controls
     (envelope-driven); rows = mode badge (RUN/SUBMIT), status, verdict
     badge (ACCEPTED green; WA/CE/TLE/RE red; FAILED = infra state with
     `message`), problem title + difficulty (one-shot full-catalog fetch
     `size=150` → id→{title, slug, difficulty} map), relative time, link
     to `/learn/:slug`. Empty state ("No submissions yet" + CTA to the
     catalog) + loading/error states.
   - Keep ProtectedRoute + the lazy route chunk exactly as they are.
3. **Dependency hygiene** (3a follow-up): drop the now-unused
   `@monaco-editor/react` + `@monaco-editor/loader` from
   `frontend/package.json` and refresh the lockfile (`npm install`);
   `monaco-editor` itself stays (3a uses it). Build must stay green.
4. **Tests** (vitest, mocking the API layer per the existing patterns):
   panel — status-badge states incl. null, bookmark toggle both ways +
   pending, notes add/edit/delete flows, counter + client-side bound
   rejection (0 and 4001 chars), 404-refresh path; dashboard — summary
   cards (zeros + populated), Two Sum card, history rows (mode/verdict
   badges, catalog mapping, relative time), empty state, page controls.

## Acceptance criteria (testable)

- **AC1** `npm run lint`, `npx tsc --noEmit`, `npm run test`,
  `npx prettier --check .`, `npm run build` exit 0; the 134 existing
  tests stay green alongside the new ones.
- **AC2** `npm run test` green with the coverage listed in deliverable 4.
- **AC3** Live through `:5173`, fresh registered user, ONE self-contained
  probe script (apply the probe lessons verbatim): register 201 →
  MailHog token → verify 204 → login 200 → summary 200 (zeros) →
  per-problem (Two Sum) 200 (`status: null`) → bookmark POST 200
  (`bookmarked: true`) → bookmark DELETE 204 → note POST 201 → GET list
  200 → PUT 200 → note body 4001 chars → **400** → note DELETE 204 →
  PUT unknown noteId → **404** → SUBMIT known-good payload 202 → poll →
  **ACCEPTED** → per-problem now `status: SOLVED`, `attempts >= 1`,
  `acceptedCount >= 1`, `solvedAt` set → summary `solvedCount: 1` →
  submissions history 200 contains the entry (`mode: SUBMIT`,
  `verdict: ACCEPTED`) → one correlation echo (sent == echoed). Paste
  status/body excerpts (poll transcripts elided to first/last poll).
- **AC4** Hygiene: 0 TODO/FIXME/XXX under `frontend/src` (new UI strings
  included); 0 CDN refs in `src/` AND `dist/`; 0 `any` in exported
  types; no NEW hardcoded hosts (pre-existing MailHog dev notes stay as
  they are); lockfile updated with the dropped deps (AC deliverable 3).
- **AC5** Build output: dashboard chunk stays lazy; NO monaco in the
  dashboard chunk; LearnProblemPage chunk within ~10 kB of its 42.86 kB
  baseline (the panel rides along; paste the chunk list + sizes).
- **AC6** `docs/CHECKLIST.md` updated in the same commit (tracker row
  P5-u3b → replied; resume point). **No phase box ticked, no gate
  verdict.**

## Context-frugality + resilience protocol (graded — two sessions died on context)

- Read ONLY this brief + targeted greps/reads of the files you touch.
  Never read files >200 lines without offset/limit; never read
  package-lock.json or node_modules (grep them).
- Redirect EVERY heavy command (`npm run *`, builds, probes) to
  `C:\Users\Home\AppData\Local\Temp\opencode\p5-u3b\*.log|*.txt`; read
  ONLY tails (`Get-Content -Tail 40`). Never let full test/build/probe
  output land in your context.
- **FIRST ACTION after reading the brief:** `git add -A` +
  `git commit -m "wip: P5 3b checkpoint"` (checkpoint commits ALLOWED;
  final `feat:` commit follows; never rewrite history).
- Surgical edits only; no re-reads of regions you just edited.
- Start `npm run dev` via the shell background parameter for the probe;
  STOP it (taskkill the wrapper PID tree) before replying.

## Definition of done / constraints

Per `.kilo/agent/implementer.md` (adapted: no Testcontainers/mvn items —
Phase 5 touches no backend). Commit: `feat: P5 unit 3b — <summary>`
(checkpoints allowed; includes CHECKLIST). **Do not push.** No scope
creep into unit 4 (no nginx/compose/helm/CI/Playwright/RUNBOOK).
Escalate conflicts via the Reply, not improvisation.

## Reply

(Append below: summary, evidence per AC1–AC6, deviations, proposed
follow-ups.)

### Reply (Implementer, 2026-12-27)

**Summary.** Delivered all four deliverables on top of the 3a-gated API
layer: (1) `frontend/src/learning/ProgressNotesPanel.tsx` — status badge
(null-safe "Never attempted"), bookmark toggle with pending state, notes
CRUD with x/4000 live counter + `noValidate` mirrored bound, 404 →
list-refresh UX, loading/error/empty states; wired below the content
sections of `LearnProblemPage` for ALL problems incl. content-null, using
the problem UUID from the detail object. (2) `frontend/src/pages/
DashboardPage.tsx` rewritten — placeholder gone; summary cards, Two Sum
state card (id resolved from the catalog by `slug === 'two-sum'`, never
hardcoded in production code), paginated submission history (mode +
verdict badges, FAILED infra state with message, one-shot `size=150`
catalog map for title/difficulty/slug, relative time, learn links, empty
state + CTA, envelope-driven page controls). ProtectedRoute + lazy route
untouched. Shared time helpers extracted to `frontend/src/app/time.ts`.
(3) Dropped `@monaco-editor/react` + `@monaco-editor/loader` from
`package.json`, lockfile refreshed (`npm install` exit 0; 0
`@monaco-editor` entries remain; `monaco-editor` itself kept for 3a).
(4) 23 new vitest tests (panel 14 + dashboard 9); the 134 existing stay
green.

**AC1 — toolchain.** All exit 0: `npm run lint`, `npx tsc --noEmit`,
`npm run test` (**157/157**, 17 files = 134 existing + 23 new),
`npx prettier --check .` (5 touched files needed `--write` once, then
clean), `npm run build`. Logs:
`C:\Users\Home\AppData\Local\Temp\opencode\p5-u3b\{lint,tsc,test-full,
prettier2,build}.log`.

**AC2 — coverage.** `ProgressNotesPanel.test.tsx` (14): badge states
incl. null/ATTEMPTED/SOLVED, bookmark both ways + aria-pressed + pending
disable, add (counter ticks, POST body, list refresh, input clears) /
edit (PUT by `noteId`) / delete, 0-char and 4001-char rejection before
any call, 404-on-delete refresh path, skeletons + separate progress/
notes error surfaces. `DashboardPage.test.tsx` (9): summary zeros +
populated + error, Two Sum card slug-resolved + fresh-user, history rows
(SUBMIT/ACCEPTED green, RUN/WRONG_ANSWER, FAILED + message, catalog
mapping, relative times, learn links), empty state + catalog CTA,
envelope page controls (Previous/Next disabled at edges, `page=1`
request), history error. `LearnProblemPage.test.tsx` kept green by
extending its fetch mock to serve `/api/v1/progress/` (mock-only change).

**AC3 — live through :5173.** ONE self-contained ASCII probe
(`Temp\opencode\p5-u3b\probe-ac3.ps1`, probe lessons applied verbatim:
`displayName` on register; MailHog via JSON parse + recipient match +
`[A-Za-z0-9_-]{43}` on `Content.Body`; explicit `-H "Authorization:
Bearer ..."`; JSON bodies via temp-file `--data-binary "@file"`;
Start-Sleep polling). Fresh user, full journey, **ALL CHECKS PASSED**
(run 2; `probe-ac3-run2.log`). Excerpts (poll transcript elided to the
first terminal poll):

```
register -> 201
verification token extracted (43 chars)
verify-email -> 204
login -> 200 (accessToken present)
summary -> zeros + null lastActiveDate
correlation echo: 3ec13e85-aa77-466a-9f14-26a4ee4b4be1   (sent == echoed)
catalog resolves two-sum -> 00000002-0000-4000-8000-00000000002c
progress -> status null, attempts 0, bookmarked false
bookmark POST -> 200 {bookmarked:true}
progress shows bookmarked:true
bookmark DELETE -> 204
progress shows bookmarked:false again
note POST -> 201 (noteId e2ae09f8-...)
notes list -> 2 entries, oldest first
note PUT -> 200 with updated body
oversized note -> 400            (4001 chars)
note DELETE -> 204
notes list back to 1 entry
PUT unknown noteId -> 404
submit -> 202 (submissionId 21e64f7b-..., status QUEUED)
submission COMPLETED with verdict ACCEPTED (mode SUBMIT)
progress -> SOLVED with attempts/accepted/solvedAt populated
summary -> solvedCount 1
history entry found (mode SUBMIT, verdict ACCEPTED, totalElements 1)
PROBE RESULT: ALL CHECKS PASSED
```

Run 1 (`probe-ac3.log`) had exactly one FAIL — a probe-side bug, not a
server/implementation issue: PS 5.1 `ConvertFrom-Json` emits a JSON array
as ONE object, so `@($json | ConvertFrom-Json)` wrapped the whole array
as a single item (Count=1, bodies member-enumerated together). Fixed the
probe (direct assignment), re-ran green. Dev server started via the shell
background parameter for the probe and taskkilled (PID tree) afterwards.

**AC4 — hygiene.** 0 case-sensitive TODO/FIXME/XXX under `frontend/src`
(the single case-insensitive hit is the UUID-v4 template in
`api/correlation.ts` — the known u1 false positive); 0 CDN refs in `src/`
AND `dist/`; 0 `any` (`: any|<any>|as any` sweep over all `src/**/*.{ts,
tsx}`); no NEW hardcoded hosts (zero localhost/http strings in the five
new/touched source files; a `new URL(..., 'http://localhost')` parse base
in the dashboard test was removed in favour of a regex); lockfile updated
with the dropped deps (0 `@monaco-editor` entries post-`npm install`).
`npm install` reported 5 pre-existing vulnerabilities — untouched by this
unit, not a blocker.

**AC5 — build output.** Dashboard chunk stays lazy:
`DashboardPage-CZtobHoW.js` **7.17 kB** (gzip 2.29), **0** monaco
references inside it. `LearnProblemPage-B6c7LXjo.js` **41.69 kB** (gzip
12.55) vs the 42.86 kB baseline → **−1.17 kB** (the shared time helpers
land in their own 6.52 kB `time-*.js` chunk, so the panel rides along
net-negative), well inside the ~10 kB envelope. Monaco unchanged: own
chunk `MonacoEditor-BRPKxk3r.js` 3,303.70 kB (gzip 848.73) + CSS
132.99 kB + `editor.worker` 231.35 kB.

**AC6 — CHECKLIST.** Tracker row P5-u3's 3b segment → IMPLEMENTED +
REPLIED, resume-point header + a new UPDATE entry, same commit. No phase
box ticked, no gate verdict written.

**Deviations.**

1. Checkpoint commit: the protocol's FIRST ACTION `git add -A` +
   `git commit -m "wip: P5 3b checkpoint"` found the tree already clean
   (nothing to commit); proceeded without a checkpoint — the final
   `feat:` commit carries everything. No impact on the result.
2. Probe-side PS 5.1 `ConvertFrom-Json` array-wrapping bug (AC3 above) —
   fixed inside the probe script; run 1 → run 2 green.
3. `LearnProblemPage.test.tsx`: fetch mock extended to serve the progress
   endpoints so the now-rendered panel keeps the existing tests green
   (mock-only; no test logic changed).

**Proposed follow-ups.** None blocking. F19 candidate (identity
bean-validation 400 shape) carries unchanged from the 3a gate → Phase 8
decision. Unit 4 (delivery + E2E + a11y) is next per the umbrella.

## Gate verdict — P5-u3b: PASS (2026-12-27, Supervisor)

Independent re-runs on `8e4f31a` (tree clean; commit scope verified =
`frontend/**` + CHECKLIST + this brief only, via `git diff --stat
ff58d92..8e4f31a` — 11 files, +1646/−83):

- **Toolchain (Supervisor re-run, `Temp\opencode\p5-u3b-gate\`):**
  `npm run lint` / `npx tsc --noEmit` / `npm run test` /
  `npx prettier --check .` / `npm run build` — ALL exit 0; vitest
  **157/157** (17 files, 5.95 s).
- **AC5 chunk evidence (Supervisor's own build):** `DashboardPage-*.js`
  **7.17 kB** (gzip 2.29) lazy, **0** monaco refs inside; `time-*.js`
  6.52 kB own chunk; `LearnProblemPage-*.js` **41.69 kB** (gzip 12.55)
  vs 42.86 kB baseline → **−1.17 kB** (net-negative via the time-chunk
  split; well inside the ~10 kB envelope); Monaco unchanged (3,303.70 kB
  own chunk + 132.99 kB CSS + 231.35 kB worker).
- **Supervisor's OWN live probe** (`live-probe.ps1`, `probe-1.log`,
  through `:5173`, fresh user, ONE script): register 201 → MailHog
  43-char token → verify 204 → login 200 → catalog 200 → Two Sum
  resolved by slug → summary zeros → per-problem `status: null` +
  `bookmarked: false` → bookmark POST 200 (`bookmarked: true`) + visible
  → DELETE 204 + visible false → note POST 201 (`noteId`) → PUT 200 →
  4001-char body **400** → list 200 (edited body, oldest-first) →
  DELETE 204 → unknown noteId PUT **404** → SUBMIT 202 → COMPLETED
  **ACCEPTED** → per-problem `SOLVED` attempts=1 accepted=1 solvedAt
  set → summary `solvedCount: 1` → history 200 entry `mode: SUBMIT`
  `verdict: ACCEPTED` → correlation echo exact (sent == echoed on the
  bookmark POST). **35/35 PASS, first run clean** — the probe lessons
  baked into this brief eliminated every 3a-gate re-run cause.
- **Sweeps (Supervisor):** TODO/FIXME/XXX (case-sensitive) = **0** under
  `src/`; CDN (`jsdelivr|cdn.`) = **0** in `src/` AND `dist/assets/`;
  `any` = **0**; `@monaco-editor/react|loader` lockfile entries = **0**
  (dep hygiene verified); hardcoded Two Sum UUID hits are **test
  fixtures only** (`.test.ts(x)` + `twoSumContent.json`/`twoSumSteps.json`
  test data) — runtime code resolves by slug (`DashboardPage.tsx`
  catalog lookup), per the brief rule.
- **Deviations reviewed — all ACCEPTED:** (1) checkpoint commit skipped
  because the tree was already clean at session start (no impact — final
  commit is self-contained); (2) probe-side PS 5.1 `ConvertFrom-Json`
  array-wrapping bug fixed probe-side (run 1 → run 2 green; matches the
  Supervisor's own gate experience on the same platform); (3)
  `LearnProblemPage.test.tsx` fetch-mock extension is mock-only — no
  test logic changed.
- **Observation (non-blocking, follow-up):** `npm install` reported 5
  pre-existing vulnerabilities — untouched by this unit; triage with
  `npm audit` in a Phase 8 dependency-hygiene pass (same lane as F19).

**Verdict: PASS.** Phase 5 now has u1+u2+u3a+u3b gated; **unit 4**
(delivery: Dockerfile/nginx/compose `web`/helm web chart/CI job +
Playwright E2E against compose + axe a11y + RUNBOOK frontend section +
full-reactor regression) is next, then the Phase 5 verdict.

# Brief P5-u3b: progress/notes panel (learning page) + dashboard

- Phase: 5 slice unit 3b (second half of the re-sliced unit 3) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: issued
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

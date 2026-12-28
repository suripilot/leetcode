# Brief P5-u2: Catalog (roadmap) + Two Sum learning page + visualization renderer

- Phase: 5 slice unit 2 (of 4) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: issued
- Read together with: `docs/briefs/P5-frontend.md` (umbrella — decisions
  D1–D9, phase-gate criteria). Unit 1 (`P5-u1-scaffold-auth.md`, gate PASS
  on `6e7ece1`) delivered the scaffold, API client, auth store, shell,
  routing and the five auth pages — build ON TOP of it, do not restructure.

## Mission (demo definition)

A logged-in user browses the 150-problem catalog (categories, difficulty
filter, pagination), opens **Two Sum**, and the learning page renders the
full content experience: beginner explanation, an interactive array +
hashmap visualization player (prev/next/speed/reset), both approaches with
code + complexity, the step-by-step execution trace, read-only test-case
definitions, the Big-O comparison, knowledge checks graded client-side, and
the six-mode switcher. A content-less problem (e.g. 3Sum) degrades
gracefully. All data flows through the Vite dev-server proxy to the live
stack.

## Scope boundaries

In scope: **`frontend/**`** and `docs/CHECKLIST.md` (status only). Out of
scope — do not touch: any `services/**`, `common/**`, `config-repo/**`,
`deploy/**`, `.github/**`, `docs/RUNBOOK.md`, ADRs, the Java reactor, the
unit-1 pages except the nav addition below. **Monaco stays unimported** —
the code workspace (section F: editor, run/submit, draft-save, hints panel)
ships in unit 3. If a unit-2 need appears to require a backend/infra change:
STOP and report it in the Reply.

## Supervisor slicing clarification (S1)

The umbrella's U2 row says "rendering ALL content sections A–I"; that is
the PHASE-level goal. Section F (Monaco editor + run/submit/draft-save +
hints panel) is unit-3 scope by the umbrella's U3 row ("Monaco workspace")
and the unit-1 gate note ("Monaco first rendered in unit 3"). **Unit 2
delivers sections A, B, C, D, E, G (read-only), H, I** — eight of nine —
with zero placeholder code: the F section simply does not exist on the page
yet; unit 3 inserts it between E and G. No "coming soon" stubs.

## Binding decisions (from the umbrella; restated where unit 2 binds)

- **D2** stack unchanged; MUI for components, Tailwind for layout — both
  genuinely used. New npm deps only if genuinely needed (record each in the
  Reply; lockfile update in the same commit).
- **D3** relative `/api/v1/**` paths only — every call goes through the
  existing API client (correlation-id, Bearer, RFC 7807 parsing, refresh
  rotation). Never hardcode hosts/ports.
- **D4** extend `src/api/` with the catalog/learning/visualization
  endpoint functions + types; no `any` in exported signatures.
- **D6** the six learning modes are a **view-layer mapping** over the same
  content (visibility/order/emphasis) — no new endpoints. Knowledge checks
  are graded **client-side** with `localStorage` persistence; server-side
  progress tracking is an explicit follow-up, NOT this unit.
- **D7** `content: null` problems render catalog metadata + a graceful
  "rich content is being authored" state — no dead links, no errors.
- **D9** vitest + Testing Library for everything below.

## Verified API facts (Supervisor probed live 2026-12-27 — do not re-audit)

All via gateway `:8080`; the Vite proxy forwards `/api`. All endpoints
require `PROBLEM_VIEW` (FREE_USER carries it). Shapes below are the ACTUAL
JSON (camelCase).

- `GET /api/v1/categories` → array of
  `{id, name, slug, position, problemCount}` — 23 categories, problemCount
  sums to 150. Example: `{"id":"00000001-…-01","name":"Array / String","slug":"array-string","position":1,"problemCount":24}`.
- `GET /api/v1/problems?categorySlug=<slug>&difficulty=EASY|MEDIUM|HARD&page=<n>&size=<n>`
  → stable envelope `{content, page, size, totalElements, totalPages}`
  (NOT Spring Page). `content[]` items:
  `{id, title, slug, difficulty, categoryId, position}`. Defaults: page 0,
  size 50 (max 150). Filters optional and composable; `categorySlug` must
  match `[a-z0-9]+(-[a-z0-9]+)*`; invalid `difficulty` → 400 problem+json.
  Live: total 150; `categorySlug=array-string&difficulty=EASY` → 9 items.
- `GET /api/v1/problems/{slug}` → `{id, title, slug, difficulty, categoryId,
  position, sourceUrl, topics: [{name, slug}], content}`. `two-sum`:
  `content` non-null, `sourceUrl` `https://leetcode.com/problems/two-sum/`,
  topics `Array, Hash Table`. `3sum`: `content` **null** (149 problems are
  like this until Phase 7). Probe a nonexistent slug and record the actual
  status in the Reply (do not assume).
- `PublishedContent` keys (Two Sum, `version: 1`):
  - `explanation`: `{hints: [4 strings], paragraphs: [4 strings]}`.
  - `approaches`: array of 2 — `{name, description, language ("java"),
    code, notes, timeComplexity, spaceComplexity}`. Names: "Brute force:
    all pairs" (O(n^2)/O(1)), "One pass with a hashmap" (O(n)/O(n)).
  - `executionTrace`: `{approach: "One pass with a hashmap", input:
    {"nums":[2,7,11,15],"target":9}, result: {"sum":9,"values":[2,7],
    "indices":[0,1]}, steps: [2 × {step, index, value, complement, hit,
    hashmapState, explanation}]}`.
  - `complexityComparison`: `{summary, optimized: {time, space},
    bruteForce: {time, space}}`.
  - `knowledgeChecks`: array — `{id ("kc-1"…), question, options: [4],
    answerIndex, feedback}`.
  - `visualization`: `{problemId, primitiveId, primitiveName
    ("array-hashmap"), stepsEndpoint ("/api/v1/visualizations/<uuid>/steps")}`.
  - `testCases`: 3 visible — `{id ("tc-visible-1"…), input, hidden: false,
    explanation, expectedOutput}`. Hidden cases NEVER appear in content
    (they live in the execution worker); do not build UI that expects them.
- `GET /api/v1/visualizations/{problemId}/steps` →
  `{problemId, primitive, version, steps: [{action, target, data}]}`.
  Two Sum: primitive `array-hashmap`, version 1, **5 steps**. Actual data
  shapes (the renderer must handle exactly these, via a primitive registry):
  - `{"action":"scan","target":"array","data":{"array":[2,7,11,15],"index":0,
    "value":2,"target":9,"hashmap":{},"complement":7}}`
  - `{"action":"lookup","target":"hashmap","data":{"hit":false,"key":7,
    "note":"…","hashmap":{}}}` (final lookup adds `result`, `foundAt`)
  - `{"action":"record","target":"hashmap","data":{"key":2,"array":[…],
    "hashmap":{"2":0},"position":0}}`
- `GET /api/v1/visualizations` → `[{problemId, primitive, version,
  stepCount}]` (currently only Two Sum). `GET /api/v1/visualizations/primitives`
  → `[{name, spec}]` (currently `array-hashmap`).

## Deliverables

1. **API layer** (`src/api/`): typed functions + types for categories,
   problems list (filter/page params — omit undefined), problem detail,
   visualization steps (+ summaries/primitives if the UI uses them).
   TanStack Query hooks: `useCategories`, `useProblems(filters)`,
   `useProblemDetail(slug)`, `useVisualizationSteps(problemId)` — stable
   query keys, loading/error exposed via the existing error boundary
   patterns.
2. **Routes + nav**: `/problems` (roadmap) and `/learn/:slug` (learning
   page), both under `<ProtectedRoute>`; add a "Problems" link to the
   AppBar nav when authenticated. `/dashboard` placeholder stays untouched
   (unit 3 replaces it). Code-split both new routes (`React.lazy`).
3. **Roadmap page** (`/problems`): category list with problemCounts
   (sidebar or chip row — MUI/Tailwind), difficulty filter (All/Easy/Medium/
   Hard), pagination driven by the envelope (`page`, `totalPages`), problem
   rows: position, title, difficulty chip (color-coded), link to
   `/learn/:slug`. Filters compose into query state; loading skeletons;
   error state; empty-results state.
4. **Learning page** (`/learn/:slug`), section order A, B, C/D, E, G, H, I:
   - Header: title, difficulty chip, topics chips, `sourceUrl` external
     link, position/category context.
   - **A explanation**: paragraphs; hints in a collapsible/expandable panel.
   - **B visualization player**: fetch steps from `content.visualization.stepsEndpoint`
     (relative). Controls: prev, next, play/pause with a speed selector
     (e.g. 0.5×/1×/2×), reset; step counter `n / N`; boundary clamping;
     autoplay stops at the last step. Render the `array-hashmap` primitive
     through a **primitive registry** (`array-hashmap` renderer handles
     `scan`/`lookup`/`record` actions: array cells with index/value/
     complement highlighting; hashmap entries from `data.hashmap`; the
     `note` text surfaced). Registry pattern so future primitives plug in
     without touching the player. Keyboard accessible; respects
     `prefers-reduced-motion` (no autoplay by default then).
   - **C+D approaches**: one card per approach — name, description,
     language badge, code in a styled `<pre>` block (no syntax-highlight
     library this unit), notes, time/space complexity.
   - **E execution trace**: input/result summary + table of steps (step,
     index, value, complement, hit, hashmapState, explanation).
   - **G test cases (read-only)**: from `content.testCases` — input,
     expected output, explanation per case; one line of product copy:
     hidden test cases run server-side in the sandbox and pass/fail
     arrives with the workspace (unit 3).
   - **H complexity comparison**: summary paragraph + optimized vs
     bruteForce cards (time/space).
   - **I knowledge checks**: per question — options as radios, check
     button → grade client-side against `answerIndex` → show `feedback`;
     persist per-problem choice + correctness in `localStorage`; reset
     button. No server calls (D6).
   - **Mode switcher (D6)**: six modes — Guided / Practice / Revision /
     Interview / Challenge / Visual — implemented as a PURE DATA mapping
     (mode → per-section visibility/collapse/order emphasis), persisted per
     problem in `localStorage`. Required mapping (do not improvise):
     - Guided: all sections visible in order; hints expanded; visualization
       at step 0 paused; checks open.
     - Practice: explanation paragraphs collapsed; approaches behind
       "reveal" toggles; visualization + checks open.
     - Revision: explanation + complexityComparison + checks prominent;
       trace + visualization collapsed.
     - Interview: explanation paragraphs visible, hints hidden; approaches
       hidden behind reveal; checks hidden; visualization available.
     - Challenge: hints hidden; approaches hidden; checks FIRST (before
       any reveal); remaining sections collapsed.
     - Visual: visualization first and enlarged; all other sections
       collapsed.
   - **D7 content-null**: metadata + topics + sourceUrl still render; a
     graceful "rich content is being authored" state replaces sections
     A–I; navigation out stays healthy.
5. **Tests** (vitest + Testing Library; commit the REAL Two Sum content
   JSON as a test fixture — it is published catalog content):
   - API/hooks: filter param serialization (undefined omitted), query keys,
     error → `ApiError`; correlation-id present on every mocked request
     (the existing client already injects it — assert it on the new calls).
   - Roadmap page: categories render with counts; difficulty filter +
     pagination drive the request params; empty + error states.
   - Learning page: every section renders from the fixture (assert actual
     Two Sum strings: a hint, an approach name, a trace explanation, a
     comparison summary, a check question); header fields; content-null
     state for a `{content: null}` fixture.
   - Visualization player: prev/next/reset; play advances on a timer and
     stops at the end; speed selector changes the interval; step counter;
     clamping; array/hashmap render assertions (e.g. complement 7 visible
     at step 1); unknown primitive → graceful fallback (registry miss).
   - Knowledge checks: correct/incorrect grading, feedback shown, choice +
     result persist across remounts (localStorage), reset clears.
   - Mode switcher: the mapping table drives section visibility (assert
     per mode); selection persists; default = Guided.

## Acceptance criteria (testable)

- **AC1** `npm run lint`, `npx tsc --noEmit`, `npm run build` exit 0; the
  unit-1 suite (39 tests) stays green alongside the new tests.
- **AC2** `npm run test` green; covers every bullet of deliverable 5 (paste
  file/test totals).
- **AC3** Live data path THROUGH the Vite proxy (`:5173`), fresh registered
  user (register → MailHog token → verify → login — reuse the pattern from
  `...\opencode\p5-u1\live-probe.ps1`): login 200 → categories 200 (23,
  sum 150) → problems filtered 200 → `two-sum` detail 200 with content
  non-null → steps 200 (5 steps) → `3sum` detail 200 with `content: null`
  → nonexistent slug: record ACTUAL status → invalid difficulty: 400.
  Paste every status/body excerpt.
- **AC4** Correlation: mocked tests assert `X-Correlation-Id` on the new
  client calls; one live `curl -D` echo on a catalog call (sent == echoed).
- **AC5** Hygiene: zero TODO/FIXME/stub markers under `frontend/src`; zero
  secrets; no hardcoded hosts outside `vite.config.ts` + README; no `any`
  in exported API types; Monaco still unimported (`git grep monaco` under
  `src/` = 0 hits).
- **AC6** Perf sanity: `/problems` + `/learn/:slug` are lazy chunks in the
  build output (paste the chunk list from the build log).
- **AC7** `docs/CHECKLIST.md` updated in the same commit (tracker row
  P5-u2 → replied; resume point). **No phase box ticked, no gate verdict.**

## Verification commands (run all; paste raw output — summaries only)

```powershell
cd frontend
npm run lint
npx tsc --noEmit
npm run test
npm run build
# live data path per AC3 through http://localhost:5173 (npm run dev in the
# background; STOP it afterwards; fresh ASCII probe script)
```

## Context discipline (graded)

Heavy output (`npm` scripts, build, probe transcripts) →
`C:\Users\Home\AppData\Local\Temp\opencode\p5-u2\*.log|*.txt`. Paste only
summaries into the Reply (~40-line cap per command): command → exit code →
key lines.

## Definition of done / constraints

Per the umbrella DoD + `.kilo/agent/implementer.md`. PS 5.1 rules:
`curl.exe`, no `&&` chains, probe scripts pure ASCII, JSON bodies via
temp-file `-d "@file"`. Commit convention: `feat: P5 unit 2 — <summary>`
(one commit; CHECKLIST inside it). **Do not push** — the Supervisor pushes.
No scope creep (especially: no Monaco, no execution API calls, no
server-side check tracking); escalate conflicts via the Reply instead of
improvising.

## Reply

(Append below: summary, evidence per AC, deviations + ADR refs, proposed
follow-ups.)

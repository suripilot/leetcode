# Brief P5-u3a: Monaco workspace (section F) + execution wiring

- Phase: 5 slice unit 3a (of 2 in the re-sliced unit 3) — Frontend
- Issued: 2026-12-27 by Supervisor
- Status: implemented; reply appended 2026-12-27 (gate pending)
- Unit 3 was re-sliced by the Supervisor after the first implementer
  session exhausted its context window mid-run: **3a = workspace +
  execution** (this brief), **3b = progress/notes panel + dashboard**
  (`docs/briefs/P5-u3b-dashboard-notes.md`, issued after 3a's gate). The
  original `docs/briefs/P5-u3-workspace-dashboard.md` remains the shared
  fact source; everything needed for 3a is restated here.

## Mission (demo definition)

A logged-in user opens Two Sum, writes Java in the Monaco workspace
(section F), **runs** it against the visible tests, **submits** it, and
sees the judging verdict (ACCEPTED / WRONG_ANSWER / COMPILE_ERROR / …)
with visible-test rows — through the Vite dev-server proxy against the
live stack. Unit 3b then adds the progress/notes panel + dashboard.

## Scope boundaries

In scope: **`frontend/**`** and `docs/CHECKLIST.md` (status only). Out of
scope: any `services/**`, `common/**`, `config-repo/**`, `deploy/**`,
`.github/**`, `docs/RUNBOOK.md`, ADRs, the Java reactor. No backend
changes; if needed: STOP and report in the Reply.

### Pre-existing uncommitted groundwork (from the failed session)

The working tree contains UNCOMMITTED work from the dead session —
review, complete, and FIX as needed; your commit includes it:

- `frontend/src/api/execution.ts` (new, ~73 lines) + `frontend/src/api/progress.ts`
  (new, ~65 lines — **3b's surface, leave it intact, do not delete**).
- `frontend/src/api/queries.ts` (+221) and `frontend/src/api/types.ts`
  (+101) — modified; contain execution AND progress types/hooks.
- `frontend/src/learning/modes.ts` (+17) — modified; check whether the
  workspace section entry is complete per deliverable 3 below.

Start by running `npm run lint` + `npx tsc --noEmit` + `npm run test` to
see the ground state; the brief's API facts below are the contract to
verify the groundwork against.

## Continuation protocol (Supervisor, 2026-12-27 — session 2 died on context AFTER build)

Session 2 (frugal dispatch) drove the implementation to GREEN but died
right after `npm run build` (21:47), before the live probe. Recovered
state (evidence in `C:\Users\Home\AppData\Local\Temp\opencode\p5-u3a\`):

- `test-5.log` (21:46): **134/134 green** (15 files); `tsc-5.log` clean;
  `lint-3.log` clean; `prettier-3.log` clean.
- `build-1.log` (21:47): build OK — `MonacoEditor` chunk 3,318 kB (its OWN
  async chunk — S3 satisfied), `LearnProblemPage` chunk 42.86 kB (baseline
  36.60 + workspace shell — inside AC6's ~10 kB), monaco worker + language
  chunks present locally.
- Debug-only `src/api/polling-probe.test.tsx` was DELETED (confirmed gone).
- Deliverables 1–3 appear implemented: `MonacoEditor.tsx` (38 lines),
  `WorkspaceSection.tsx` (335), `WorkspaceSection.test.tsx` (499),
  `starterTemplates.ts` (24), execution API + hooks + types, modes
  workspace entry. `progress.ts`/progress hooks exist but are 3b's UI
  surface — leave them intact, do not build UI on them.

You are a CONTINUATION session. Protocol:

1. **FIRST ACTION — protect the work:** `git add -A` then
   `git commit -m "wip: P5 3a checkpoint — recovered green state from dead
   session"`. Checkpoint commits are ALLOWED for this unit (Supervisor
   deviation); the final `feat:` commit follows on top; never rewrite
   history.
2. Re-run `npm run lint` / `npx tsc --noEmit` / `npm run test` /
   `npm run build` (redirected to the temp dir; tails only) to confirm the
   recovered state is still green; fix only if not.
3. Do what is NOT yet done: **AC3 live journey** (no curl evidence exists),
   AC4 CDN sweep in `src/` AND `dist/`, AC5 hygiene sweeps, AC6 chunk
   evidence from YOUR build.
4. Live-probe discipline: ONE PowerShell script under the temp dir doing
   the whole journey (fresh register → MailHog verify → login → execution
   WRONG_ANSWER path with in-script `Start-Sleep` polling → submission
   ACCEPTED path with polling → python 400 → unknown id 404 → one
   correlation echo check), run it ONCE with output redirected; paste only
   status lines into the Reply. No interactive per-call probing.
5. **NEVER read `test-2.log`** (226 KB — the session-2 context killer).
   `Get-Content -Tail` on EVERY log, always.
6. Then: CHECKLIST update + Reply append + final `feat:` commit.

## Verified API facts (execution — audited from running code; do not re-audit)

Via gateway `:8080`; Vite proxy forwards `/api`. FREE_USER carries
SOLUTION_SUBMIT + SOLUTION_EXECUTE.

- `POST /api/v1/submissions` body `{problemId: UUID, language: "java"
  (case-insensitive; else 400), code: 1–65536 chars}` → **202**
  `{"submissionId": "<uuid>", "status": "QUEUED"}` (SOLUTION_SUBMIT).
- `POST /api/v1/executions` same body → **202** same shape — the field is
  `submissionId` on BOTH endpoints (NOT `executionId`).
- `GET /api/v1/submissions/{id}` / `GET /api/v1/executions/{id}` →
  `{submissionId, problemId, language, mode, status, verdict,
  visibleTests, message, executionTimeMs, createdAt, completedAt}`.
  - `status`: `QUEUED | RUNNING | COMPLETED | FAILED`. While
    QUEUED/RUNNING the result fields are **null** — poll until
    COMPLETED/FAILED (~2–3 s interval, ~120 s ceiling; 429 problem+json
    possible under fast polling — surface via `ApiError`, back off).
  - `verdict` (iff COMPLETED): `ACCEPTED | WRONG_ANSWER | COMPILE_ERROR |
    TIME_LIMIT_EXCEEDED | RUNTIME_ERROR`. FAILED = infrastructure failure:
    no verdict, `message` set.
  - `visibleTests`: `[{id, passed, actualOutput, expectedOutput}]` or null
    pending. Hidden cases NEVER appear.
- Judging contract (RUNBOOK): code must define `class Solution` (default
  package) with public method = camelCase slug → for Two Sum
  `public int[] twoSum(int[] nums, int target)`. Two Sum problemId:
  `00000002-0000-4000-8000-00000000002c`. Known-good payloads:
  - RUN failure-path demo: `class Solution { public int[] twoSum(int[]
    nums, int target) { return new int[] { 0, 1 }; } }` → WRONG_ANSWER.
  - SUBMIT ACCEPTED demo: nested-loops pair search returning
    `new int[] { i, j }` (RUNBOOK ~line 348 has the exact body).
- PS 5.1 rules: `curl.exe` with explicit `-H "Authorization: Bearer …"`
  (NEVER `-Headers` hashtable syntax), no `&&` chains, probe scripts pure
  ASCII, JSON bodies via temp-file `-d "@file"`, quoted `-D` args.

## Deliverables

1. **Execution API layer** — review/complete the groundwork: typed
   functions (submit, execute, result by mode, no history needed here —
   3b owns it) + types + TanStack hooks. A submission reaching
   COMPLETED invalidates progress queries where those hooks exist (3b
   wires the UI); correlation/Bearer/refresh come from the unit-1 client.
   No `any` in exported signatures.
2. **Workspace section F on the learning page** (between E and G per S1;
   only for problems with content — Two Sum today):
   - Monaco editor (Java): **S3** — npm-bundled (`loader.config({ monaco })`
     + Vite `?worker` imports), ZERO CDN references in `src/` or `dist/`,
     loaded via `React.lazy`/dynamic import so monaco lands in its OWN
     async chunk; the LearnProblemPage initial chunk stays within ~10 kB of
     its 36.60 kB baseline (workspace shell buttons/panel may ride along).
   - Starter template per slug (`two-sum`: `class Solution` skeleton with
     the `twoSum` signature): **S4** — no TODO/FIXME/XXX words anywhere.
   - **Drafts (D8):** autosave editor content (debounced ~500 ms) to
     `localStorage` `leetcode150.draft:<slug>`; restore on mount; "reset to
     starter" (confirm + clear key); per-problem isolation.
   - **Run:** POST `/api/v1/executions` → 202 → poll
     `GET /api/v1/executions/{id}` → render verdict badge (ACCEPTED green;
     WRONG_ANSWER amber; COMPILE_ERROR/TIME_LIMIT_EXCEEDED/RUNTIME_ERROR
     red; FAILED = infra-error state with `message`), visible-test rows
     (pass/fail, actual vs expected), execution time; pending = progress
     indicator.
   - **Submit:** POST `/api/v1/submissions` → same path via
     `/api/v1/submissions/{id}`; on ACCEPTED invalidate progress queries.
   - **Hints panel:** collapsible, content = `content.explanation.hints`,
     visibility per the mode mapping (deliverable 3).
   - Run/submit disabled while in flight; client-side code-length guard at
     65536 with a count indicator; 400/429 surfaced as `ApiError` messages.
3. **Mode mapping:** add `workspace` to `SectionId` + `MODE_MAPPINGS`
   (`src/learning/modes.ts`), order position between trace and testCases:
   Guided visible; Practice visible; Revision collapsed; Interview visible
   (hints hidden per hintsVisible=false); Challenge collapsed; Visual
   collapsed. Update `modes.test.ts` accordingly.

## Acceptance criteria (testable)

- **AC1** `npm run lint`, `npx tsc --noEmit`, `npm run build`,
  `npx prettier --check .` exit 0; the existing 108 tests stay green
  alongside the new ones.
- **AC2** `npm run test` green; covers: execution API/hooks (payloads,
  poll loop with fake timers, invalidation), workspace component (Monaco
  MOCKED — jsdom cannot run it; draft save/restore/reset, run→poll→verdict
  rendering for ACCEPTED and WRONG_ANSWER/COMPILE_ERROR/FAILED,
  submit→ACCEPTED, in-flight disabling, 400/429 surfacing, code-length
  guard), mode mapping incl. workspace per mode.
- **AC3** Live through `:5173`, fresh registered user: login 200 → POST
  execution (failure-path payload) 202 → poll → COMPLETED WRONG_ANSWER
  with 3 visible-test rows → POST submission (brute-force payload) 202 →
  poll → **ACCEPTED** → POST execution `{language: "python"}` → 400 →
  GET unknown submission id → 404. Correlation echo on one call (sent ==
  echoed). Paste statuses/body excerpts (poll transcripts elided to
  first/last poll).
- **AC4** Monaco local bundling: zero CDN references (`jsdelivr`, `cdn.`)
  in `src/` AND built `dist/` assets; loader configured against the npm
  package; workers via Vite.
- **AC5** Hygiene: zero TODO/FIXME/XXX under `frontend/src` (starter
  template included); zero secrets; no hardcoded hosts outside
  `vite.config.ts` + README; 0 `any` in exported types.
- **AC6** Build output: monaco in its OWN async chunk (paste chunk list +
  sizes); LearnProblemPage initial chunk within ~10 kB of 36.60 kB.
- **AC7** `docs/CHECKLIST.md` updated in the same commit (tracker row
  P5-u3a → replied; resume point). **No phase box ticked, no gate verdict.**

## Context-frugality protocol (graded — the previous session died on context)

- Read ONLY: `.kilo/agent/implementer.md` (39 lines), this brief, and
  targeted greps of existing code. Do NOT read WORKFLOW.md, the umbrella,
  or other briefs in full — this brief is self-contained.
- Never read a file >200 lines without `offset`/`limit`; never `cat`
  configs/locks — grep them instead.
- Redirect EVERY heavy command (`npm run *`, build, probes) to
  `C:\Users\Home\AppData\Local\Temp\opencode\p5-u3a\*.log|*.txt`; paste
  only tails/summaries (~40-line cap) into the Reply.
- Surgical `edit` calls only; do not re-read regions you just edited.
- Do not explore the backend — every fact you need is in this brief.

## Definition of done / constraints

Per `.kilo/agent/implementer.md` (adapted: no Testcontainers/mvn items —
Phase 5 touches no backend). Commit: `feat: P5 unit 3a — <summary>` (checkpoint
commits ALLOWED — see Continuation protocol — the final tree state is the
deliverable; includes CHECKLIST). **Do not push.** No
scope creep into 3b (no dashboard, no notes/bookmark UI, no submission
history panel). Escalate conflicts via the Reply, not improvisation.

## Reply

(Append below: summary, evidence per AC, deviations + ADR refs, proposed
follow-ups.)

### Reply — continuation implementer (P5-u3a, 2026-12-27)

**Summary.** Session 2's work was green at death. This continuation
(a) protected it with checkpoint `fade742` (wip, per the Continuation
protocol), (b) re-verified lint/tsc/test/build, (c) executed the missing
AC3 live journey + AC4/AC5 sweeps + AC6 evidence from my own build,
(d) fixed two literal-compliance issues the sweeps exposed (Deviations
1–2), (e) updated CHECKLIST (tracker row + resume point). Final commit:
`feat: P5 unit 3a — Monaco workspace (section F) + execution wiring`
(this tree; hash reported in the gate handoff). No history rewrite, no
push, no phase box ticked, no gate verdict.

**Re-verification** (tails; full logs in
`C:\Users\Home\AppData\Local\Temp\opencode\p5-u3a\`; final runs AFTER
every edit: lint-9 / tsc-9 / test-8 / prettier-6 / build-4, all exit 0):

- vitest: **134/134 green, 15 files** (pre-existing 108 + 26 new), 5.56 s.
- lint / tsc --noEmit / prettier --check / vite build: exit 0.

**AC3 — live journey through `:5173`** (ONE script `live-probe.ps1`, run
once for the clean transcript — `probe-2.log`; fresh user):

- register 201 (`p5u3a-1227-214950@example.com`) → MailHog 43-char token
  → verify-email 204 → login 200 (Bearer).
- RUN failure-path payload: `POST /api/v1/executions` 202 QUEUED → poll
  #1 → **COMPLETED WRONG_ANSWER**, executionTimeMs 1349, visibleTests
  **3**: row1 passed (`0 1` == `0 1`), row2 failed (`0 1` != `1 2`),
  row3 passed (`0 1` == `0 1`).
- SUBMIT brute-force payload: `POST /api/v1/submissions` 202 QUEUED →
  poll #1 → **COMPLETED ACCEPTED**, 1377 ms, 3/3 rows passed.
  Correlation echo on the submit POST: sent
  `7c1e4687-1bc0-4312-8fbe-ebe967528869` == echoed
  `x-correlation-id: 7c1e4687-1bc0-4312-8fbe-ebe967528869`.
- `POST /api/v1/executions {language: "python"}` → **400** problem+json
  (`request validation failed: ...`).
- `GET /api/v1/submissions/00000000-0000-4000-8000-000000000fff` →
  **404** (`Submission not found`).
- Transparency: first probe run (`probe-1.log`) hit the same verdicts but
  had a script bug (poll transcript captured into a variable instead of
  the log); fixed and re-run ONCE for the clean transcript. Dev server
  started in the background for the probe and stopped afterwards.

**AC4 — CDN sweep:** `jsdelivr|cdn.` → **0** in `src/` AND **0** in
`dist/` (final build-4 assets). Worker via Vite `?worker`
(`editor.worker-*.js` 231.35 kB, local); `java-*.js` language chunk
3.08 kB local.

**AC5 — hygiene:** TODO/FIXME/XXX under `frontend/src`: **0** (after
de-tokenizing two meta-mentions — Deviation 2); secrets: 0; `any` in
exported types: 0; hardcoded hosts: none introduced — the only `localhost`
strings in src/ are pre-existing informational MailHog dev notes in
P2/P3 page files + one test URL base (untouched; outside this unit's diff).

**AC6 — chunk evidence (build-4.log, final tree):**

- `MonacoEditor-CjBUvd7f.js` **3,303.70 kB** (gzip 848.73) — OWN async
  chunk via React.lazy; `MonacoEditor-xnhJeWAr.css` 132.99 kB.
- `LearnProblemPage-Bq6Qk1Sj.js` **42.86 kB** (gzip 12.82) = 36.60
  baseline + 6.26 kB — inside the ~10 kB budget.
- `index-C-09EmJA.js` 444.78 kB; `editor.worker-B4pQIWZD.js` 231.35 kB;
  `java-SYsfObOQ.js` 3.08 kB.

**Deviations:**

1. **Monaco loading mechanism.** Deliverable 2 named
   `loader.config({ monaco })` via `@monaco-editor/react`; AC4 demands
   zero CDN refs in `dist/`. The react wrapper bundles
   `@monaco-editor/loader`, whose module-scope default constant contains
   `https://cdn.jsdelivr.net/npm/monaco-editor@0.55.1/min/vs` —
   unreachable given `loader.config({ monaco })`, but it trips AC4's
   literal dist grep (found in build-2). Rewrote `MonacoEditor.tsx` to a
   direct `monaco-editor` import + `monaco.editor.create`: same props
   API, same `?worker` worker setup, same lazy own-chunk isolation; the
   test suite mocks the component so coverage is unchanged; tsc/lint/
   prettier/tests green after. AC4's literal outcome was treated as
   governing — flagged for the Supervisor.
2. **Checkpoint commit `fade742`** — pre-approved by the brief's
   Continuation protocol (Supervisor deviation).
3. **Probe executed twice** (script-bug fix; identical verdicts) —
   recorded for transparency; discipline otherwise kept (one script,
   redirected output, tails only).

**Proposed follow-ups (outside this unit's scope):**

- Drop now-unused `@monaco-editor/react` + `@monaco-editor/loader` from
  `frontend/package.json` (3b or a hygiene pass).
- Monaco chunk is 3.3 MB raw — bundle-size policy (warning threshold or
  further splitting) is a u4/delivery concern.
- If AC5's host rule is enforced literally across ALL of src/, the
  pre-existing MailHog dev-note strings (P2/P3 pages) need an wording
  pass.

**Gate handoff:** final verification (all exit 0, post-every-edit):
`lint-9.log`, `tsc-9.log`, `test-8.log` (134/134), `prettier-6.log`,
`build-4.log`; live evidence `probe-2.log`. `test-2.log` (226 KB) was
never read, per protocol.

## Gate verdict — P5-u3a: PASS (2026-12-27, Supervisor)

Independent re-runs on `2136a40` (tree clean; commit scope verified =
`frontend/**` + CHECKLIST + this brief only, via `git diff --stat
59f1fd2..2136a40`):

- **Toolchain (Supervisor re-run, `Temp\opencode\p5-u3a-gate\`):**
  `npm run lint` / `npx tsc --noEmit` / `npm run test` /
  `npx prettier --check .` / `npm run build` — ALL exit 0; vitest
  **134/134** (15 files, 5.49 s).
- **AC6 chunk evidence (Supervisor's own build):** `MonacoEditor-*.js`
  **3,303.70 kB** own async chunk (+ 132.99 kB CSS); `LearnProblemPage-*.js`
  **42.86 kB** (36.60 baseline + 6.26 — inside the ~10 kB envelope);
  `editor.worker-*.js` 231.35 kB local.
- **Supervisor's OWN live probe** (`live-probe.ps1`, `probe-3.log`,
  through `:5173`, fresh user): register 201 → MailHog 43-char token →
  verify 204 → login 200 → RUN 202 QUEUED → COMPLETED **WRONG_ANSWER**
  with 3 visible rows → SUBMIT 202 → COMPLETED **ACCEPTED** 3/3 passed →
  python **400** → unknown submission id **404** → correlation echo exact
  (`01bedd88-…` sent == echoed). **18/18 PASS.**
- **Sweeps:** CDN (`jsdelivr|cdn.`) = **0** in `src/` AND `dist/`;
  TODO/FIXME/XXX = **0** under `src/`; `any` = **0**; hosts = only
  pre-existing MailHog dev-note strings (AppShell/LoginPage/RegisterPage/
  VerifyEmailPage + 2 test files — outside the unit diff; consistent with
  the u1/u2 gate rulings).
- **Deviation 1 ACCEPTED** (direct `monaco-editor` import +
  `monaco.editor.create` instead of the `@monaco-editor/react` loader):
  Supervisor read `MonacoEditor.tsx` in full — no loader layer exists, so
  the CDN constant cannot leak; `?worker` + `MonacoEnvironment` wiring
  sound; lazy own-chunk isolation confirmed by the build. The now-unused
  `@monaco-editor/react`/`@monaco-editor/loader` deps go to a 3b hygiene
  pass.
- **Probe-side notes (NOT implementation findings):** the Supervisor's
  first probe runs failed on (a) a missing `displayName` in the register
  body (`RegisterRequest` requires `@NotBlank` 1–120) and (b) a token
  regex off-by-one (captured the `n` of an escaped `\n` preceding the
  token); both fixed probe-side, re-run green. The implementer's own
  evidence (`probe-2.log`) and the Supervisor's re-run agree on every
  verdict.
- **Observation (non-blocking, F19 candidate):** the identity service's
  bean-validation 400 returns Spring default error attributes
  (`timestamp/status/error/path`) rather than platform problem+json
  (seen on the missing-`displayName` probe call; identity log WARN
  `MethodArgumentNotValidException`). Impact minimal — the UI mirrors
  validation client-side. Backend frozen in Phase 5; decide in Phase 8.

**Verdict: PASS.** Next: issue the 3b brief (progress/notes panel +
dashboard), dispatch its Implementer.

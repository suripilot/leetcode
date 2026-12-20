# Workflow — Supervisor / Implementer loop

Roles: `.kilo/agent/supervisor.md` (Principal Architect & Delivery Supervisor) and
`.kilo/agent/implementer.md` (Senior developer). Phase plan and per-phase gates:
`.kilo/plans/1797716570334-supervisor-implementer-workflow.md`; the standing
Phase Gate Checklist and the live status ledger live in `docs/CHECKLIST.md`.

## Delegation model

- **Default path: cross-session briefs.** The Supervisor session orchestrates and
  writes delegation briefs under `docs/briefs/`. An Implementer session (started
  with the `implementer` agent) picks up one brief, implements it, and replies in
  the same file. This is the primary mechanism, not a fallback: Supervisor
  sessions may only have read-only subagents available, in which case briefs are
  the only delegation channel.
- If a Supervisor session has write-capable subagents, it may delegate via the
  Task tool instead; the brief body is the task prompt and the same
  definition-of-done and verification rules apply.
- The Supervisor never edits feature code. The Implementer never edits the
  architecture plan, ADRs, or `docs/WORKFLOW.md` without Supervisor approval
  (updating `docs/CHECKLIST.md` status is required by the Definition of Done).

## The loop (ordered procedure)

1. **Audit** (Supervisor). Verify current state against the CHECKLIST phase
   status and the architecture plan. Evidence-based only: grep/read the code,
   run the verification commands. Record findings with evidence.
2. **Brief** (Supervisor). Emit the next delegation brief using the template in
   `.kilo/agent/supervisor.md`. One phase (or phase slice) per brief. Register
   the brief in the CHECKLIST delegation-brief tracker.
3. **Implement** (Implementer session/worker). Execute the brief within its
   scope boundaries. Run every required verification command and paste the raw
   output into the brief's `## Reply`. Update `docs/CHECKLIST.md` in the same
   commit as the work.
4. **Verify gate** (Supervisor). Re-run the audit independently — never trust
   the reply. Run the Phase Gate Checklist for the phase. Verdict:
   **PASS / PASS-WITH-FINDINGS / FAIL**. FAIL → findings list → new or revised
   brief. A failed gate is never resolved by negotiation.
5. **Advance.** Next brief, or phase sign-off. Every 3 phases the Supervisor
   produces a readiness snapshot: what works end-to-end, what is missing,
   top risks.

## Brief mechanics

- Location: `docs/briefs/<TASK-ID>-<slug>.md`. Task IDs are `P<phase>[-<slice>]`
  (e.g. `P2`, `P2.5`, `P3`).
- Lifecycle, tracked in the brief header and the CHECKLIST tracker:
  `issued → in-progress → replied → gate-PASS | gate-FAIL`.
- Replies are appended under `## Reply` in the same file (threaded). When both
  sessions share a board, mirror material updates (blockers, gate verdicts)
  there as well.
- Verification commands must be exact and paste-able on the Windows PowerShell
  dev host (`curl.exe`, quoted `-D` args, no `&&` chains).

## Phase order and sequencing dependencies

2 Identity & RBAC → 2.5 Observability → 3 Learning + Visualization →
4 Execution + Progress → 5 Frontend → 6 Notification + Analytics →
7 Admin & content ops → 8 Hardening / production readiness.

- Phase 3 seeds catalog content, but Phase 5 is the first place it becomes
  user-visible.
- Phase 4's outbox → `submission-events` is a prerequisite for Phase 6
  consumers: do not start notification work before execution persistence
  exists.
- Phase 2.5 (observability) lands early and explicitly so every later phase is
  built on tracing/metrics rather than bolting them on at Phase 8.

## Gate criteria

The standing Phase Gate Checklist (code / tests / observability / delivery) is
in `docs/CHECKLIST.md`; the Supervisor runs it per phase together with the
phase-specific gate from the workflow plan. Production-readiness sign-off
criteria (Phase 8) are in `.kilo/agent/supervisor.md`.
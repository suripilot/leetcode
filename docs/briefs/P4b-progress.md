# Brief P4b: Progress — submission consumer, streaks, bookmarks, notes

- Phase: 4 slice B (of 2) — Execution + Progress
- Issued: 2026-12-20 by Supervisor (revision 1 split of P4)
- Status: issued — **starts only after P4a's gate verdict is recorded**
  (see `docs/briefs/P4a-execution-core.md` § Gate verdict)
- Read together with: `docs/briefs/P4-execution-progress.md` (shared
  registry — audit facts, decisions D1–D8, requirements) and
  `.kilo/agent/implementer.md`. Decision D7 binds this slice; the D8
  hygiene rules apply; D1–D6 are P4a's finished work — read-only
  reference.

## Precondition

P4a gate-PASS (interim verdict in the P4a brief). At your start, the
Supervisor will have updated the facts you need (new test totals, any
P4a findings that touch progress). If the P4a Reply records a decision
or pattern that changes D7's assumptions, that Reply section supersedes
this brief — escalate via your Reply rather than improvising.

## Scope

**In scope:**

- `services/progress/**` — per D7, in full:
  - pom: `common-events` (brings spring-kafka) + test-scope
    `testcontainers-kafka`.
  - Kafka consumer: `@KafkaListener(topics = EventTopics.SUBMISSION_EVENTS)`,
    group `progress-submission-consumer`; W3C `traceparent` extraction
    continuing the producer's trace in a `consume submission-events`
    span; payload `correlationId` into MDC; dedupe via
    `progress.consumer_dedup` (`ON CONFLICT DO NOTHING`, same
    transaction as the state updates).
  - Semantics per D7/ADR-010 §7: attempts on every event;
    accepted_count/solved_at/status + UTC streak per
    `leetcode150.progress.streak-timezone` only on `ACCEPTED`
    (same-day no-op / yesterday +1 / reset to 1; longest = max).
    `topic_mastery` untouched; progress publishes NO events in P4.
  - Migration `V3__bookmarks_notes.sql`: `progress.bookmark`
    (PK (user_id, problem_id)), `progress.note` (body 1–4000 CHECK,
    index (user_id, problem_id)), `progress.consumer_dedup` (event_id
    PK). Remote IDs only, no cross-DB FKs.
  - API per D7 (all `PROBLEM_VIEW`, owner-scoped, 404 foreign/unknown):
    summary, per-problem state, bookmark upsert/delete, notes CRUD;
    route-collision test (`summary`/`notes` literals vs `{problemId}`).
- `config-repo/progress.yaml` — additive `spring.kafka` consumer
  settings (bootstrap `${KAFKA_BOOTSTRAP_SERVERS:kafka:9092}`, String
  deserializers, group).
- `docs/RUNBOOK.md`, `docs/CHECKLIST.md` — same commit as the work.

**Out of scope:** `services/execution/**`, `services/learning/**`,
`sandbox-image/**`, compose, init-secrets, init-databases (P4a-finished
— read-only reference); everything the umbrella lists as out of scope;
`progress-events` publishing (Phase 6).

## Acceptance criteria (this slice)

From the umbrella § Acceptance criteria:

- **AC5 — Progress updates on solve.** Live E2E: submit a correct Two
  Sum solution through the P4a pipeline → poll to COMPLETED → within
  seconds `GET /api/v1/progress/summary` shows `solvedCount=1`,
  `currentStreak=1`, `longestStreak=1`, and
  `GET /api/v1/progress/{twoSumId}` shows SOLVED + attempts/accepted
  counters. Integration tests: dedupe replay (same eventId twice →
  state changes once); streak day-boundary unit tests (same-day no-op,
  yesterday +1, gap reset, longest tracking); traceparent continuation
  asserted (consumer span joins the producer trace — follow the
  `OutboxRelayIntegrationTest`/`InMemorySpanExporter` precedent; Kafka
  container `apache/kafka:4.3.1`).
- **AC7 — Bookmarks + notes.** Full CRUD per D7 with owner scoping;
  validation (blank/oversized body → 400); idempotent bookmark upsert /
  delete; unit + integration coverage; route-collision test.
- **AC8 (this slice's share):** full reactor unit + integration suites
  green (state new totals); F12 replay of **progress V1–V3** (3 files)
  against throwaway `postgres:17-alpine`, `ON_ERROR_STOP=1`, CLEAN +
  sanity counts (bookmark/note/consumer_dedup tables exist); hygiene
  greps clean; helm 10/10; CHECKLIST + RUNBOOK same commit; **no
  push**; no phase box ticked; no gate verdict written.

## Verification commands

Same host rules as the umbrella § Verification (PowerShell 5.1,
`curl.exe`, quoted `-D` args, no `&&`, temp JSON under
`C:\Users\Home\AppData\Local\Temp\opencode\`). Adapted:

```powershell
mvn.cmd -B -ntp test
mvn.cmd -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"

# F12 replay — progress V1–V3 (throwaway postgres:17-alpine, port 55432)
# ... same loop pattern as the P4a brief, files:
#   services/progress/src/main/resources/db/migration/V1__progress_baseline.sql
#   services/progress/src/main/resources/db/migration/V2__outbox_events.sql
#   services/progress/src/main/resources/db/migration/V3__bookmarks_notes.sql
# sanity: \dt progress.* + counts on bookmark/note/consumer_dedup

# Rebuild + restart progress only
docker compose -f deploy/docker-compose.yml --profile full up -d --build progress

# Live probes (bootstrap admin): submit correct Two Sum via P4a
# endpoints → poll COMPLETED → wait seconds → progress summary + state;
# bookmark upsert/delete idempotency; note create/list/update/delete;
# 404 foreign id; 400 blank body; 401 unauthenticated; dedupe evidence
# (redelivery or manual replay — document the method); consumer span in
# the same trace as the submission (Tempo probe by trace id).

# Helm 10/10 render loop; hygiene greps on services/progress.
```

**Output economy:** faithful, complete results; repetitive Maven
progress lines may be collapsed; never alter totals or failures.

## Reply

Append under `## Reply` (this file): AC5/AC7/AC8 evidence, raw output,
probe script + output, out-of-scope follow-ups as proposals only.
CHECKLIST P4b tracker row → `replied`; commit; **do not push**. The
Supervisor then records the Phase 4 acceptance verdict in the umbrella
brief. Conflicts: STOP → Reply → clean tree.
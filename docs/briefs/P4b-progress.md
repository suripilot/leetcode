# Brief P4b: Progress — submission consumer, streaks, bookmarks, notes

- Phase: 4 slice B (of 2) — Execution + Progress
- Issued: 2026-12-20 by Supervisor (revision 1 split of P4)
- Status: **complete — all 3 units gated; Phase 4 closed 2026-12-27**
  (unit verdicts below; umbrella `docs/briefs/P4-execution-progress.md`
  § Phase 4 acceptance verdict)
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

### Unit 1 Reply — submission consumer, dedupe, streaks, read API (2026-12-27)

**Unit 1 scope landed:** Kafka consumer + dedupe + streak semantics +
migration V3 + read API (`summary` + per-problem) + tests + RUNBOOK/
CHECKLIST. **AC7 bookmark/note CRUD REST deferred to unit 2** (entities,
repositories, DTOs and `NoteRequest` validation exist as audited WIP; no
bookmark/note endpoints are exposed yet). No phase box ticked, no gate
verdict written, nothing pushed. One local commit on `master`.

#### Decisions & deviations

1. **Per-problem for a never-attempted problem → 200 with `status` null**
   (not 404). The umbrella D7 default ("status null/ATTEMPTED per your
   model — document") and the `ProblemProgressResponse` javadoc agree;
   progress holds no problem catalog (no cross-DB reads), so an unknown
   problem id is indistinguishable from a never-attempted one. Documented
   in the `ProgressController` javadoc; asserted by
   `ProgressApiIntegrationTest.perProblemDefaultsForANeverAttemptedProblem`.
2. **Route collision:** the literal `summary` segment wins over the
   `{problemId}` variable (Spring pattern specificity); a non-UUID literal
   (`/api/v1/progress/notes`) is a 400 UUID-conversion failure, not a
   summary hit. Asserted by `literalSummaryWinsOverTheProblemIdVariable`.
3. **Test wiring:** `src/test/resources/application.yml` sets
   `spring.kafka.listener.auto-startup: false` + `group-id:
   progress-test-consumer` so migration/API contexts boot without Kafka;
   `SubmissionConsumerIntegrationTest` flips auto-startup via
   `DynamicPropertySource` + Kafka Testcontainer. Kafka Testcontainers:
   `apache/kafka:4.3.1` only (pom comment: 3.9.x rejects Testcontainers
   2.0.5's listener scheme).
4. **Backlog caveat resolved in the opposite direction (live):** the P4a
   probe backlog did NOT replay on first boot — Kafka's 7-day retention
   had already deleted it. Topic `submission-events` log-start offset 8 /
   log-end offset 9; the 8 events from 2026-12-20 (offsets 0–7) are gone,
   only the demo event (offset 8) remained. The fresh group consumed
   exactly one event, so the before/after delta is clean. The RUNBOOK
   still documents first-boot backlog behavior for environments where a
   backlog exists.

#### AC5 evidence

- **Unit:** `StreakCalculatorTest` 5/5 — same-day no-op, yesterday +1,
  gap reset to 1, first solve, longest = max.
- **Integration** (`mvn.cmd -B -ntp -pl services/progress -am test
  "-DexcludedGroups=" "-Dgroups=integration"`): progress module **13/13**
  green — `ProgressApiIntegrationTest` 8 (summary defaults/owner
  scoping, per-problem defaults/own state + bookmark, route collision,
  401 unauthenticated ×2, 403 without `PROBLEM_VIEW` ×2),
  `ProgressMigrationIntegrationTest` 1 (Flyway V1–V3, 7 tables incl.
  `bookmark`/`note`/`consumer_dedup`), `SubmissionConsumerIntegrationTest`
  3 (ACCEPTED → state+streak; WRONG_ANSWER → attempt-only, streak
  untouched; duplicate `eventId` applied once),
  `SubmissionEventConsumerTraceIntegrationTest` 1 (traceparent
  continuation: hand-built SDK + `InMemorySpanExporter`, MDC capture via
  a subclassed applier, real Kafka record with an injected traceparent
  header — `OutboxRelayIntegrationTest` precedent). `common-events`
  `OutboxRelayIntegrationTest` 2/2 via `-am`.
- **Dedupe method (documented):** redelivery is simulated at the IT level
  — the same `eventId` is published twice through a real Kafka producer
  and the applier transaction is asserted to run once
  (`duplicateEventIdIsAppliedOnlyOnce`). Live redelivery/Tempo trace-id
  probes deferred to the slice gate (unit 2) together with the AC7
  probes; the ITs are the binding AC5 evidence per the brief's wording.
- **Live E2E (fresh user — trivially possible via register + MailHog
  verify):** probe script `live-demo.ps1`, transcript
  `live-demo-transcript.txt` under
  `C:\Users\Home\AppData\Local\Temp\opencode\p4b-u1\`. Raw output:

  ```text
  === 1. REGISTER fresh demo user p4b-demo-20261227201951@leetcode150.dev ===
  {"userId":"3ef91315-8d6f-4a85-a124-b27b369bd9ac","email":"p4b-demo-20261227201951@leetcode150.dev"}
  register HTTP 201
  === 2. WAIT for verification mail (MailHog :8025) ===
  verifyToken found: True (attempt 0)
  === 3. VERIFY email ===
  verify-email HTTP 204
  === 4. LOGIN ===
  login userId: 3ef91315-8d6f-4a85-a124-b27b369bd9ac roles: FREE_USER
  === 5. SUMMARY BEFORE (fresh user) ===
  {"solvedCount":0,"attemptedCount":0,"currentStreak":0,"longestStreak":0,"lastActiveDate":null}
  before HTTP 200
  === 6. SUBMIT correct Two Sum ===
  submissionId: 5a63088d-cbcc-43d9-a3f8-7c07aecc0c15 status: QUEUED
  === 7. POLL to terminal ===
  terminal status: COMPLETED verdict: ACCEPTED
  === 8. WAIT for consumer lag (8s) ===
  === 9. SUMMARY AFTER ===
  {"solvedCount":1,"attemptedCount":1,"currentStreak":1,"longestStreak":1,"lastActiveDate":"2026-12-28"}
  after HTTP 200
  === 10. PER-PROBLEM ===
  {"problemId":"00000002-0000-4000-8000-00000000002c","status":"SOLVED","attempts":1,"acceptedCount":1,"solvedAt":"2026-12-28T02:19:56.009911Z","lastSubmittedAt":"2026-12-28T02:19:56.009911Z","bookmarked":false}
  per-problem HTTP 200
  === 11. 401 probe (no Authorization) ===
  no-auth HTTP 401
  no-auth per-problem HTTP 401
  ```

  **Delta verdict:** `solvedCount` 0→1, `attemptedCount` 0→1,
  `currentStreak` 0→1, `longestStreak` 0→1, `lastActiveDate`
  null→2026-12-28 (UTC day — server clock was 2026-12-27 20:19 CST =
  2026-12-28 02:19 UTC; streak-timezone UTC per D7). The consumer applied
  the ACCEPTED event inside the 8-second window. Kafka topic shows the
  event at offset 8 with `correlationId` + the group at lag 0.

#### AC8 evidence

- **Full-reactor unit:** `mvn.cmd -B -ntp test` → **160/160** green
  (baseline 155 + 5 new streak tests): 7 (common-events) + 2
  (common-security) + 10 (common-web) + 4 (gateway) + 55 (identity) + 12
  + 14 + 13 + 38 (services) + 5 (progress). `unit-full-reactor.log`.
- **F12 replay:** progress V1–V3 against throwaway `postgres:17-alpine`
  (:55432), `ON_ERROR_STOP=1` — all three files exit 0; `\dt progress.*`
  = 7 tables (`user_problem_state`, `streak`, `topic_mastery`,
  `outbox_event`, `bookmark`, `note`, `consumer_dedup`); sanity counts
  all 0. Container removed afterwards.
- **Helm:** 9/9 app charts render exit 0 + `library-chart` exit 0 (no
  chart changes in this unit).
- **Hygiene:** TODO/FIXME/XXX = 0 under `services/progress/src`; no
  cross-DB FKs (V3 remote ids only, comment-stated); secrets Vault-only
  (`VAULT_TOKEN` env); correlation id → MDC + span attribute via
  `common-web CorrelationIds` in the consumer; `X-Correlation-Id` echoed
  by the common-web filter on the read API.
- **Scope:** diff touches only `services/progress/**`,
  `config-repo/progress.yaml`, `docs/RUNBOOK.md`, `docs/CHECKLIST.md`,
  this brief. `services/execution/**`, `services/learning/**`,
  `sandbox-image/**`, compose, helm, init scripts untouched.
- Full-reactor INTEGRATION re-run deferred to the slice gate (unit 2);
  module integration green as above.

#### Files (unit 1)

- New: `internal/web/ProgressController.java`; tests
  `ProgressApiIntegrationTest`, `SubmissionConsumerIntegrationTest`,
  `SubmissionEventConsumerTraceIntegrationTest`, `TestJwksServer`,
  `internal/StreakCalculatorTest`.
- Modified: `ProgressMigrationIntegrationTest` (V3 expectations),
  `src/test/resources/application.yml` (kafka test defaults),
  `pom.xml` (+common-events, +testcontainers-kafka,
  +opentelemetry-sdk-testing — WIP), `config-repo/progress.yaml`
  (+spring.kafka consumer block — WIP), `docs/RUNBOOK.md` (progress
  consumer & read API section), `docs/CHECKLIST.md` (tracker row).
- Committed as audited WIP alongside: `api/` DTOs (incl. bookmark/note
  DTOs for unit 2), `internal/` domain (entities, repositories,
  `StreakCalculator`, `SubmissionEventApplier`,
  `SubmissionEventConsumer`, configuration), V3 migration.

#### Follow-ups (proposals only, out of unit 1 scope)

- Unit 2: AC7 bookmark/note CRUD REST + validation ACs + route-collision
  extension (`notes` literal), live dedupe/Tempo probes, full-reactor
  integration re-run.
- `api/BookmarkResponse.java`, `api/NoteRequest.java`,
  `api/NoteResponse.java` are committed but not yet referenced by any
  controller (WIP for unit 2).

### Unit 1 gate verdict — Supervisor (2026-12-27) — PASS

Scope gated: **unit 1 only** (consumer/dedupe/streaks/V3/read API). P4b was
re-sliced by user direction into 3 units after two full-slice Implementer
dispatches were cancelled; the inherited WIP was audited and kept.

- Commit `abe4d96` (35 files, +2169/−7), tree clean; scope confined to
  `services/progress/**`, `config-repo/progress.yaml`, `docs/**`.
- Supervisor **re-ran independently** (Reply not trusted; logs under
  `C:\Users\Home\AppData\Local\Temp\opencode\p4b-u1-gate\`):
  - Full-reactor unit: **160/160**, BUILD SUCCESS (`unit.log`).
  - Module integration `-pl services/progress -am` +
    `"-DexcludedGroups=" "-Dgroups=integration"`: common-events 2/2 +
    progress **13/13** (API 8, migration 1, consumer 3, trace 1), BUILD
    SUCCESS (`integration2.log`). Note: bare `-pl` **without `-am`** fails
    dependency resolution (sibling SNAPSHOTs are not installed locally).
  - F12 replay V1–V3, throwaway `postgres:17-alpine` (:55432), schema
    pre-created, `ON_ERROR_STOP=1`: 3× exit 0; `\dt progress.*` = 7 tables;
    sanity counts 0; container removed.
  - Hygiene: TODO/FIXME/XXX = 0; `REFERENCES` in migrations = 0 (remote
    ids only); no hardcoded secrets; Kafka Testcontainers `apache/kafka:4.3.1`
    only; controller constructor-injected, `PROBLEM_VIEW`-gated,
    owner-scoped.
- **Live re-probe** (Supervisor's own fresh user
  `p4b-gate-20261227202339@leetcode150.dev`; `gate-probe.ps1` +
  transcript): summary before `{0,0,0,0,null}` → submit correct Two Sum →
  COMPLETED/ACCEPTED → after `{solvedCount:1, attemptedCount:1,
  currentStreak:1, longestStreak:1, lastActiveDate:"2026-12-28"}` (UTC day;
  server clock 20:23 `-0600`); per-problem SOLVED attempts=1 accepted=1
  bookmarked=false; 401 ×2.
- DB/Kafka evidence: `consumer_dedup` rows 1→2; state row
  `SOLVED|1|1|solved_at set`; streak `1|1|2026-12-28`; group
  `progress-submission-consumer` **lag 0** (offset 10/10); topic tail
  (offset 9) = the gate event carrying live `traceparent` +
  `correlationId` headers.
- Reply decisions **accepted**: #1 never-attempted → 200 + `status` null
  (D7 default, no catalog cross-read); #2 literal `summary` wins the route
  collision (IT-asserted); #4 backlog claim verified — 7-day retention had
  deleted offsets 0–7 (log-start 8), so the fresh group consumed only new
  events. Running progress image built 02:17:24Z, minutes before the
  commit; endpoint behavior confirms unit-1 code is what is live.
- Findings: **none blocking**. Next: unit 2 (AC7 bookmark/note CRUD REST +
  validation + route-collision extension + live dedupe/Tempo probes +
  full-reactor integration re-run), then unit 3 slice-gate polish
  (helm 10/10 re-check, full probe matrix, Phase 4 verdict in the umbrella
  brief). Supervisor pushed `abe4d96` + this verdict commit.

### Unit 2 Reply — bookmarks + notes CRUD (AC7) + live probes (2026-12-27)

**Unit 2 scope landed:** AC7 bookmark/note CRUD REST on the audited WIP
(DTOs/entities/repositories kept as-is — all correct), request validation,
route-collision extension, live probes (CRUD/idempotency/validation/404/
401 + manual dedupe replay + Tempo trace probe), full-reactor integration
re-run, RUNBOOK/CHECKLIST. No phase box ticked, no gate verdict written,
nothing pushed. One local commit on `master`.

#### Decisions & deviations

1. **No migration changes** — V3 already carries `progress.bookmark` /
   `progress.note` exactly per D7; unit 2 added zero new migration files,
   so **no F12 replay was needed** (stated per the unit brief; the unit-1
   V1–V3 replay stands).
2. **D7 route shapes implemented as written** — bookmark is
   `POST`/`DELETE /api/v1/progress/{problemId}/bookmark` (not PUT); notes
   are `GET/POST /api/v1/progress/{problemId}/notes` +
   `PUT/DELETE /api/v1/progress/notes/{noteId}`. The literal `notes`
   segment appears both as a sub-resource and (with `{noteId}`) as a
   second-level literal — neither can collide with `{problemId}` (Spring
   pattern specificity); asserted by
   `literalNotesSegmentsNeverCollideWithTheProblemIdVariable` (bare
   `/api/v1/progress/notes` stays the unit-1 400 UUID-conversion failure;
   `/api/v1/progress/notes/{uuid}` reaches the owner-scoped note handler →
   404 for an unknown id, never a conversion 400).
3. **404/400 mapping** — new `ProgressExceptionHandler` (`@RestControllerAdvice`,
   `internal/web`) mirrors the execution service's `ExecutionExceptionHandler`
   pattern: `NoteNotFoundException` → 404 problem+json,
   `MethodArgumentNotValidException`/`ConstraintViolationException` → 400,
   `MethodArgumentTypeMismatchException` → 400 (keeps the unit-1 bare
   `notes` literal contract).
4. **Write transactions** — controller write methods carry `@Transactional`
   (the `@Modifying` native upsert/delete need one); reads stay
   transaction-free. Constructor injection extended with `NoteRepository`
   only — no new services, no new beans beyond the advice.
5. **Probe-script counting artifact (documented, not a product issue):**
   the transcript's `@($json | ConvertFrom-Json).Count` idiom on PS 5.1
   mis-counts an empty JSON array as 1 ("foreign list size: 1", "final list
   size: 1"). Ground truth re-verified: raw API bodies are `[]` for both the
   foreign user and the post-delete owner, and
   `SELECT count(*) FROM progress.note` = 0 after cleanup. The ITs assert
   list sizes through Jackson (`json().size()`), deterministically.

#### AC7 evidence

- **Unit:** `NoteRequestValidationTest` 4/4 — normal + exactly-4000 body
  valid; null/empty/whitespace rejected; 4001 rejected (the API-side twin
  of the `progress.note` CHECK).
- **Integration** (`mvn.cmd -B -ntp -pl services/progress -am test
  "-DexcludedGroups=" "-Dgroups=integration"`): progress module **24/24**
  green — `BookmarkNoteApiIntegrationTest` 11 new:
  `bookmarkUpsertIsIdempotentAndFlipsThePerProblemFlag`,
  `bookmarkDeleteIsIdempotent` (delete-without-bookmark also 204),
  `bookmarksAreOwnerScoped` (foreign delete cannot remove the owner's row),
  `noteCrudHappyPath`, `noteListIsOldestFirst` (+ other-problem note
  excluded), `blankAndOversizedBodiesAre400` (empty/whitespace/4001 on
  POST and PUT; 4000 = valid boundary → 201),
  `foreignAndUnknownNoteIdsAre404` (PUT+DELETE, owner still intact),
  `literalNotesSegmentsNeverCollideWithTheProblemIdVariable`,
  `unauthenticatedBookmarkAndNoteProbesAre401` (×6 routes),
  `aTokenWithoutProblemViewGets403OnBookmarkAndNoteRoutes` (×6 routes),
  `noteIdsAreUniquePerCreate`; plus unit 1's 13 unchanged
  (`ProgressApiIntegrationTest` 8 — incl. the unit-1 bookmarked flag test —
  migration 1, consumer 3, trace 1). `common-events` 2/2 via `-am`.
- **Live probes** (fresh user `p4b-u2-20261227203105@leetcode150.dev`,
  script `live-u2.ps1`, transcript `live-u2-transcript.txt` under
  `C:\Users\Home\AppData\Local\Temp\opencode\p4b-u2\`; second user
  `p4b-u2-b-...` for the foreign probes). Key HTTP codes:

  ```text
  register 201 / verify-email 204 / login ok (userId b39ab3ef-37be-435a-8c0f-a351ad499edd)
  submit Two Sum -> COMPLETED/ACCEPTED; summary {solvedCount:1, attemptedCount:1,
    currentStreak:1, longestStreak:1, lastActiveDate:"2026-12-28"}
  bookmark POST#1 200 {"problemId":"...002c","bookmarked":true}
  bookmark POST#2 200 (identical body - idempotent)
  per-problem bookmarked=true 200
  bookmark DELETE#1 204 / DELETE#2 204 (idempotent)
  per-problem bookmarked=false 200
  note create x2 -> 201 (noteId bab7c8f4..., ac398eea...)
  list -> 200, 2 items oldest first
  update note1 -> 200 body "first note edited" (updatedAt advanced)
  foreign PUT note1 404 / foreign DELETE note1 404 / foreign list [] (owner-scoped)
  blank body 400 / whitespace 400 / 4001 chars 400 / blank on PUT 400
  unknown note PUT 404 / unknown note DELETE 404
  delete note1 204 / delete note2 204 / final list []
  no-token POST bookmark 401 / GET notes 401 / POST notes 401 / PUT notes 401
  ```

- **Live dedupe evidence (manual replay — method + result):** took the
  demo user's already-applied `submission.completed` event
  (`eventId=b9005929-e89c-4285-9fd4-97075d33bf0e`, submission
  `e786dc1e-...`) from `submission-events`
  (`kafka-console-consumer.sh ... --property print.headers=true`), then
  re-published the **identical payload + eventId + original `traceparent`
  header** via `kafka-console-producer.sh --property parse.headers=true`
  inside `leetcode150-kafka-1` (header section + TAB + payload). Topic
  tail confirms two records with the same eventId/header. Consumer log:

  ```text
  2026-12-28T02:31:10Z Processed submission.completed eventId=b9005929-... verdict=ACCEPTED   (original)
  2026-12-28T02:32:06Z Skipped duplicate submission.completed eventId=b9005929-... (replay)
  ```

  `progress.consumer_dedup` count **unchanged at 3** (ON CONFLICT DO
  NOTHING inserted no row); user state `SOLVED|1|1` and streak `1|1|
  2026-12-28` unchanged before/after; summary identical
  (`{1,1,1,1,"2026-12-28"}`).

- **Tempo trace probe:** the event's `traceparent` header carries trace
  `35f606de6a81b71dede9900fe65de097`. `GET localhost:3200/api/traces/<id>`
  returns (OTLP-shaped batches):

  ```text
  execution | publish submission-events    | span=z+Ob8gQmEAc= parent=(root)
  progress  | consume submission-events    | span=+2DmYtYYyzg= parent=z+Ob8gQmEAc=
  progress  | consume submission-events    | span=a1lb6q7wK4U= parent=z+Ob8gQmEAc=
  ```

  The consumer span joins the **same trace** as the submission's relay
  publish leg — and the replayed consumption appears as a second child
  span (same traceparent replayed), on the same trace. Note: the relay's
  `publish` span is the trace root (it does not continue the submission
  HTTP trace); the AC5 binding evidence for producer→consumer continuation
  remains the unit-1 IT `SubmissionEventConsumerTraceIntegrationTest`.

#### AC8 share (this unit)

- **Full-reactor unit:** `mvn.cmd -B -ntp test` → **164/164** green
  (160 baseline + 4 new validation tests): 7 + 2 + 10 + 4 + 55 + 12 + 14
  + 13 + 38 + 9 (progress) + 0 + 0. `unit-full-reactor.log`.
- **Full-reactor integration re-run** (deferred from unit 1):
  `mvn.cmd -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"` →
  **102/102** green, BUILD SUCCESS (`it-full2.log`): common-events 2,
  identity 13, user-rbac 12, learning 17, visualization 9, execution 23,
  progress **24**, notification 1, analytics 1. (The dispatch estimate of
  ~91 assumed unit 1 added 12 progress ITs; unit 1 actually added 13 and
  the P4a 79 baseline counts differ by one outside progress — actual
  totals above are authoritative.)
- **F12:** no migration files touched by unit 2 → replay not needed
  (decision #1 above); unit-1's V1–V3 replay stands.
- **Hygiene:** TODO/FIXME/XXX = 0 under `services/progress/src`; migration
  `REFERENCES` = 0 (V3 unchanged, remote ids only); no hardcoded secrets;
  Kafka listener auto-startup still false in `src/test/resources/application.yml`
  (untouched — the new ITs need no Kafka); `X-Correlation-Id` echo via the
  common-web filter unchanged.
- **Scope:** diff touches only `services/progress/**`, `docs/RUNBOOK.md`,
  `docs/CHECKLIST.md`, this brief. Helm/compose/init scripts/other services
  untouched (helm re-check deferred to unit 3 per the re-slice).

#### Files (unit 2)

- New: `internal/web/ProgressExceptionHandler.java`; tests
  `BookmarkNoteApiIntegrationTest`, `api/NoteRequestValidationTest`.
- Modified: `internal/web/ProgressController.java` (bookmark upsert/delete +
  notes CRUD + javadoc), `docs/RUNBOOK.md` (endpoint table extended,
  "NOT part of this slice" note replaced by the route-collision contract),
  `docs/CHECKLIST.md` (P4b tracker row → unit 2 replied), this brief.
- Audited WIP kept unchanged: `api/BookmarkResponse|NoteRequest|NoteResponse`,
  `internal/Bookmark(+Pk)|BookmarkRepository|Note|NoteRepository|NoteNotFoundException`.

#### Follow-ups (proposals only, out of unit 2 scope)

- Unit 3: helm 10/10 re-check, full Phase-4 probe matrix, Phase 4 verdict
  in the umbrella brief.
- Optional: the relay `publish` span not continuing the submission HTTP
  trace is by-design per unit 1 (documented above); if Phase 6 ever wants
  one end-to-end trace from HTTP submit through consumer, that is a
  common-events change — not proposed now.

### Unit 2 gate verdict — Supervisor (2026-12-27) — PASS

Scope gated: **unit 2 only** (AC7 bookmark/note CRUD REST + validation +
route-collision extension + live dedupe/Tempo probes). Commit `e9d4e93`
(7 files, +762/-15), tree clean; scope confined to `services/progress/**`
+ `docs/**`. No migration files touched → F12 replay not needed (unit 1's
V1-V3 replay stands).

- Supervisor **re-ran independently** (Reply not trusted; logs under
  `C:\Users\Home\AppData\Local\Temp\opencode\p4b-u2-gate\`):
  - Module IT `-pl services/progress -am`: common-events 2/2 + progress
    **24/24** (BookmarkNoteApi 11, ProgressApi 8, Migration 1, Consumer 3,
    Trace 1), BUILD SUCCESS (`module.log`).
  - Full-reactor unit: **164/164**, BUILD SUCCESS (`unit.log`) - baseline
    160 + 4 new `NoteRequestValidationTest`; progress module unit 9/9.
  - Full-reactor integration: **102/102**, BUILD SUCCESS (`integration.log`):
    common-events 2, identity 13, user-rbac 12, learning 17, visualization 9,
    execution 23, progress 24, notification 1, analytics 1. Implementer's
    totals confirmed; the dispatch estimate of ~91 is void.
- Code review: idempotent bookmark upsert via
  `INSERT ... ON CONFLICT (user_id, problem_id) DO NOTHING`; delete
  idempotent (0 rows -> 204); owner-scoped queries everywhere;
  `NoteNotFoundException` -> 404 and validation/type-mismatch -> 400
  problem+json (mirrors the execution handler); constructor injection kept;
  literal `notes`/`summary` segments win the `{problemId}` collision (IT
  `literalNotesSegmentsNeverCollideWithTheProblemIdVariable`).
- Independent live probe (probe v3, fresh users A+B,
  `gate-probe-v3-transcript.txt`): summary zeros -> `{1,1,1,1,"2026-12-28"}`
  after COMPLETED/ACCEPTED; bookmark POST x2 identical 200 + flag flips
  true/false, DELETE x3 -> 204/204/204; note create x2 -> 201, list
  oldest-first, update -> 200 (edited body verified); **boundary verified
  live: blank/whitespace/4001 chars -> 400, exactly 4000 -> 201**; unknown
  id -> 404 x2; foreign PUT/DELETE -> 404/404 + foreign list `[]` + owner's
  note unchanged; no-token -> 401 x2; cleanup leaves 0 note rows; Kafka lag
  0 (16/16).
- **Dedupe replay (independent):** republished the captured record
  byte-identical (payload + `traceparent` header) via
  `kafka-console-producer.sh --property parse.headers=true` ->
  `Skipped duplicate submission.completed eventId=d9078894-...` with a NEW
  spanId but the SAME traceId; `consumer_dedup` stayed 6, state `SOLVED|1|1`
  and streak untouched.
- **Tempo (independent):** trace `33285e11514d2b8938c1b8d26a3b6e3a` =
  `execution publish submission-events` (root) + **two** `progress consume
  submission-events` child spans (original + replay) - trace continuation
  confirmed live; processing logs carry ECS `traceId`/`spanId`/`correlationId`.
- Hygiene: 0 TODO/FIXME/XXX under `services/progress/src`; 0 `REFERENCES`
  in migrations; no secrets; Kafka listener auto-startup still false in
  test yml (new ITs need no Kafka).
- Supervisor probe-script bugs documented for the record (no product
  defects found): v1 used `.id` instead of `noteId`, hit `GetOffsetShell`
  removed in Kafka 4.x, and replayed an empty payload; v2 had PS stdin-pipe
  CRLF corrupting `--timeout-ms` and argument-mode `+` concatenation
  splitting the `-d` argument (truncated JSON sent; the `400000000000`
  write-out was 400 + curl `000` codes for stray URL args), so the
  4000/4001 boundary was not genuinely exercised until v3.

**Verdict: PASS.** Resume point -> **unit 3** slice-gate polish: helm 10/10
re-check, full Phase-4 probe matrix, Phase 4 acceptance verdict in the
umbrella brief `docs/briefs/P4-execution-progress.md` + CHECKLIST Phase 4
box, then push.

### Unit 3 slice-gate polish - Supervisor (2026-12-27) - complete

Unit 3 was Supervisor-run (verification-only, no feature code, no
Implementer commit): helm 10/10, F12 5/5-file replay clean (execution
V1-V2 + progress V1-V3), hygiene 0/0, execution-worker Running, full live
probe matrix green on a fresh user (five verdicts with submissionIds,
hidden-leak 0 + fixed message, RUN mode 202+poll, negatives
401/400x3/404/422, gateway-internal 401, pagination envelope, AC7
compact re-run, AC5 delta, outbox parity 21/21 + traceparent tail).
Evidence + **Phase 4 acceptance verdict: PASS-WITH-FINDINGS** (F15
carried, non-blocking): umbrella brief `docs/briefs/P4-execution-progress.md`
§ Phase 4 acceptance verdict. **Phase 4 closed**; resume point -> Phase 5.
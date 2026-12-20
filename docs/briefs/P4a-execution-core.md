# Brief P4a: Execution core — submission API, worker, sandbox, judging content

- Phase: 4 slice A (of 2) — Execution + Progress
- Issued: 2026-12-20 by Supervisor (revision 1 split of P4)
- Status: issued — **revision 2 recovery in progress** (two Implementer
  sessions died on the harness context ceiling; the slice's code is
  complete as uncommitted WIP, verification is pending — see §
  Supervisor revision 2)
- Read together with: `docs/briefs/P4-execution-progress.md` (the
  shared registry: verified current state, binding decisions D1–D8,
  requirements — read it end to end first) and
  `.kilo/agent/implementer.md`. Decisions D1–D6 bind this slice; D7 is
  P4b's; D8 is shared.

## Supervisor revision 2 (2026-12-20) — context-limit recovery, remainder split

The revision-1 P4a session ALSO died on the harness context ceiling
(123.3k + 8k > 131k) — but far later: it completed the bulk of the
slice's CODE before dying during verification. Current tree state
(uncommitted, yours to inherit — audit per § Inherited state review
items):

- `services/execution`: API + `internal/` domain/client + full
  `internal/worker/` package (SubmissionWorker, SandboxRunner,
  VerdictMapper, ExecutionProperties, WorkerConfiguration, ...) +
  migrations V1–V2 + tests (`SubmissionApiIntegrationTest` covering
  verdicts/containment/negatives/pagination end-to-end,
  `SubmissionEventsKafkaIntegrationTest` for the outbox→Kafka leg,
  `LearningJudgingClientContractTest`, `SandboxHostConfigTest` for
  hardening flags, `VerdictMapperTest`, `FakeLearningJudgingServer`,
  `TestJwksServer`) + pom/yml changes.
- `services/learning`: internal judging endpoint (`InternalJudgingController`,
  `JudgingService`, `ServiceTokenFilter`, DTOs, exception) + tests
  (`JudgingEndpointIntegrationTest`, `JudgingServiceTest`) +
  `LearningExceptionHandler` change.
- `sandbox-image/`: Dockerfile + TestHarness.java; the image
  `leetcode150/execution-sandbox:latest` EXISTS locally (437MB) —
  rebuild it from the current Dockerfile before integration tests.
- config-repo (execution.yaml, learning.yaml), compose (worker socket
  mount), init-databases.sql, init-secrets.sh — all modified.
- NOT done: any verification evidence, RUNBOOK, CHECKLIST row update,
  Reply, commit. `ldb_execution` does NOT exist on the dev volume;
  the running stack is the PRE-P4 image.
- Coverage gap (verify first): AC2's four LIVE containment tests
  (network egress attempt, memory bomb OOM, file-write denial, bounded
  fork bomb — against the real daemon via the production runner,
  asserting container removal + host health) appear ABSENT — only
  flag-level assertions exist (`SandboxHostConfigTest`). Add a
  dedicated integration test class if your audit confirms.

**Division of labour (revision 2):**

- THIS session (finish & verify): audit + fix; unit suite green; AC2
  containment tests (if missing); integration suite green; F12 replay
  (execution V1–V2); sandbox image rebuild; helm render; hygiene
  greps; RUNBOOK; CHECKLIST P4a row → replied; Reply; local commit.
- The SUPERVISOR GATE (after your Reply): stack rebuild,
  `ldb_execution` creation + Vault re-seed, live probes (verdicts via
  the API, hidden-leak grep, negatives, `execution-worker` Running /
  F4a, preflight fail-fast), independent suite re-runs, verdict, push.
  Do NOT rebuild the compose stack, run live probes, create
  `ldb_execution`, or re-seed Vault — verification commands #5–#7 are
  GATE-EXECUTED.

**MANDATORY evidence protocol (the context ceiling is the binding
constraint — both prior sessions died on it):** redirect EVERY heavy
command's output to a file under `C:\Users\Home\AppData\Local\Temp\opencode\p4a\`
(PowerShell `*>` redirection), e.g.
`mvn.cmd -B -ntp test *> unit.log`; inspect with `Select-String` /
`Get-Content -Tail`; paste into the Reply the command, the summary
lines (test totals, BUILD result), any failure excerpts verbatim, and
the log path. NEVER cat a full log into context; never paste more than
~40 lines of any single command's output. Logs stay on disk — the gate
re-runs everything independently.

## Precondition — SATISFIED

P3 gate passed; ADR-010 accepted; P4 issued (then split). The prior
Implementer session died on the harness context ceiling — its WIP is
yours to inherit (next section). Work economically: this phase was
split precisely because one session's context is not enough; do not
re-read files the registry already describes unless you are modifying
them.

## Inherited state (dead session — audit before trusting)

Committed (local only, unpushed): `e6fc54a` — CHECKLIST P4 tracker row
`issued → in-progress`. Uncommitted working-tree WIP, execution service
only — **audit each piece against D1–D6, fix deviations, complete what
is missing; do not discard blindly and do not trust blindly**:

- Modified: `services/execution/pom.xml`,
  `services/execution/src/main/resources/application.yml`
- New `services/execution/src/main/java/com/leetcode150/execution/`:
  - `api/`: `PageResponse`, `SubmissionAcceptedResponse`,
    `SubmissionRequest`, `SubmissionResultResponse`, `VisibleTestResult`
  - `internal/`: `ExecutionSecurityConfiguration`, `ExecutionService`,
    `JudgedContent`, `JudgedTestCase`, `LearningJudgingClient`,
    `LearningJudgingClientException`, `ProblemNotJudgableException`,
    `Submission`, `SubmissionMode`, `SubmissionNotFoundException`,
    `SubmissionRepository`, `SubmissionStatus`,
    `web/ExecutionController`, `web/ExecutionExceptionHandler`
  - `resources/db/migration/`: `V1__execution_baseline.sql`,
    `V2__outbox_events.sql`

Review items (verify, fix if wrong):

1. `ExecutionSecurityConfiguration` — common-web's
   `AcademySecurityConfiguration` already secures every service
   (actuator/docs permit + `leetcode150.security.permit-paths` + JWT
   resource server). If this class duplicates that, delete it; keep only
   what D2 genuinely needs (e.g. method security enabling — check how
   learning/user-rbac enable `@PreAuthorize` and follow that exact
   pattern).
2. Domain classes sit under `internal/` — check the repo convention
   (learning/identity package layout) and move if it differs.
3. Migrations V1/V2 — check column-for-column against D1 (CHECK
   constraints, `idx_submission_queued` partial index, outbox DDL
   mirroring progress V2 byte-for-byte modulo schema name).
4. `LearningJudgingClient` — check against D4: constructor-injected
   `RestClient`, 2s/3s timeouts, correlation interceptor,
   `X-Service-Token` from `leetcode150.service.token`, circuit breaker,
   fail-closed exception, base URL config key.
5. `application.yml` — check against D1: datasource `ldb_execution`,
   hikari pool name, `flyway.enabled` + `flyway.schemas: execution`,
   `jpa.hibernate.ddl-auto: validate`, `open-in-view: false`,
   `leetcode150.events.outbox.schema: execution`; pom against D1
   (`spring-boot-flyway` mandatory — F4b lesson).
6. API DTOs/controller — check against D2 (field names, status codes,
   authority annotations, validation, pagination envelope shape).

## Scope

**In scope (the umbrella's phase minus progress):**

- `services/execution/**` — complete per D1 (DB/schema/outbox config),
  D2 (HTTP API), D3 (worker pipeline — **closes F4a**), D5 (sandbox
  runner client), D6 (verdicts, fail-fast order, hidden-test
  containment).
- `services/learning/**` — ONLY the internal judging endpoint per D4:
  `GET /internal/v1/problems/{problemId}/judging` + `ServiceTokenFilter`
  copy + `config-repo/learning.yaml` permit-paths. Public catalog APIs
  and `HiddenTestCaseStripper` behaviour must not change.
- `sandbox-image/**` — Dockerfile + `TestHarness.java` + build notes
  per D5 (currently empty — you fill it).
- `config-repo/execution.yaml` — additive keys: `compile-timeout: 15s`,
  `max-pids: 64`, `poll-interval`, `batch-size`, plus outbox enablement
  (`leetcode150.events.outbox.{enabled: true, topic: submission-events}`)
  and Kafka producer settings following the `config-repo/identity.yaml`
  template. `config-repo/learning.yaml` — permit-paths.
- `deploy/docker-compose.yml` — Docker socket mount on
  `execution-worker` ONLY, with the explanatory comment (D8).
- `deploy/docker/postgres/init-databases.sql` — add `ldb_execution`.
- `deploy/vault/init-secrets.sh` — `secret/execution` gains datasource
  creds + `leetcode150.service.token` (KEEP the existing
  `leetcode150.execution.sandbox-image` key — `vault kv put` overwrites
  the whole secret); `secret/learning` gains `leetcode150.service.token`.
- `docs/RUNBOOK.md`, `docs/CHECKLIST.md` — same commit as the work.

**Out of scope:** `services/progress/**` business code (P4b — leave the
service untouched); everything the umbrella lists as out of scope
(gateway, identity, user-rbac code, visualization, notification,
analytics, `common/**`, topic_mastery, progress-events publishing, k8s
manifests, frontend, CI workflows).

## Definition of done (this slice)

Revision-2 scope (this session): inherited-WIP audit findings in the
Reply; unit + integration suites green (new totals stated); AC2
containment tests added if missing; F12 replay clean; sandbox image
rebuilt; helm 10/10; hygiene greps clean; RUNBOOK + CHECKLIST updated
in the same commit; Reply appended; local commit made; **no push**; no
phase box ticked; no gate verdict written. Live probes, the stack
rebuild, and the DB/Vault steps are GATE-executed (revision 2).

## Acceptance criteria (this slice)

From the umbrella's AC set — full text in
`docs/briefs/P4-execution-progress.md` § Acceptance criteria:

- **AC1 — Judging pipeline verdicts** (five verdict classes for Two Sum
  via the real sandbox, integration tests + live probes with
  submissionIds).
- **AC2 — Sandbox security suite** (network egress, memory bomb, file
  write outside /work+tmpfs, bounded fork bomb — all against the real
  daemon via the production runner component; container removal
  asserted; host healthy).
- **AC3 — Hidden-test containment** (failing-hidden SUBMIT response
  carries the fixed message and zero hidden ids/inputs/expected values,
  asserted programmatically over the serialized response; RUN mode never
  receives hidden cases; live grep-clean probe; log lines clean).
- **AC4 — Persistence + outbox** (status transitions + verdict +
  visible_results + correlation_id persist; one `submission.completed`
  event per COMPLETED submission on `submission-events` with W3C
  `traceparent` header and payload `correlationId` — integration test
  mirroring `OutboxRelayIntegrationTest` with `apache/kafka:4.3.1`;
  FAILED rows publish nothing; judging-payload contract tests on both
  sides).
- **AC6 — API semantics + security negatives** (202+poll both
  endpoints; 404 foreign/unknown; 400 bad language/blank/oversized;
  401 unauthenticated live; 403 ADMIN-role token lacking
  SOLUTION_*; 422 no PUBLISHED content; pagination envelope; internal
  judging endpoint 401 on missing/wrong `X-Service-Token` and
  unreachable through the gateway — live probe from :8080 expecting
  404/401).
- **AC8 (partial — delivery)**: full reactor unit + integration suites
  green (baseline was 111 unit + 51 integration — state the new
  totals); F12 replay of **execution V1–V2** (the two files this slice
  owns) against throwaway `postgres:17-alpine`, `ON_ERROR_STOP=1`,
  CLEAN + sanity count; hygiene greps clean; helm 10/10; RUNBOOK
  covers the D8 items relevant to this slice (sandbox build,
  `ldb_execution` creation, Vault re-seed, worker profile, user-code
  contract, probes); **no push**. The `execution-worker` Running
  proof (F4a closed) and the preflight fail-fast demonstration are
  GATE-executed per revision 2.

(AC5/AC7 are P4b's — do not implement progress features. The umbrella's
AC8 full-suite requirement is satisfied per-slice by running the full
reactor suites each time.)

## Verification commands (adapted from the umbrella § Verification)

Windows PowerShell 5.1; `curl.exe`, quoted `-D` args, no `&&` chains;
JSON via temp files under `C:\Users\Home\AppData\Local\Temp\opencode\`.

```powershell
# 1. Full reactor unit suite
mvn.cmd -B -ntp test

# 2. Integration suite (Docker required)
mvn.cmd -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"

# 3. F12 replay — THIS SLICE'S FILES ONLY (execution V1–V2)
docker run -d --name p4a-replay -e POSTGRES_PASSWORD=postgres -p 127.0.0.1:55432:5432 postgres:17-alpine
Start-Sleep -Seconds 8
$files = @(
  "services/execution/src/main/resources/db/migration/V1__execution_baseline.sql",
  "services/execution/src/main/resources/db/migration/V2__outbox_events.sql"
)
foreach ($f in $files) {
  docker cp $f p4a-replay:/tmp/$(Split-Path $f -Leaf)
  docker exec -e PGPASSWORD=postgres p4a-replay psql -U postgres -v ON_ERROR_STOP=1 -f "/tmp/$(Split-Path $f -Leaf)"
  if ($LASTEXITCODE -ne 0) { "REPLAY FAIL: $f"; break } else { "REPLAY CLEAN: $f" }
}
docker exec -e PGPASSWORD=postgres p4a-replay psql -U postgres -c "\dt execution.*" -c "SELECT count(*) FROM execution.submission;"
docker rm -f p4a-replay

# 4. Sandbox image build
docker build -t leetcode150/execution-sandbox:latest sandbox-image/

# 5. ldb_execution on the dev volume (idempotent guard) + Vault re-seed
docker compose -f deploy/docker-compose.yml exec -T postgres psql -U postgres -tc "SELECT 1 FROM pg_database WHERE datname='ldb_execution'" | Select-String -Quiet
docker compose -f deploy/docker-compose.yml exec -T postgres psql -U postgres -c "CREATE DATABASE ldb_execution;"
# Vault: RUNBOOK re-seed procedure (init-secrets.sh idempotent KV puts); verify:
docker compose -f deploy/docker-compose.yml exec -T vault sh -c "vault kv get -field=leetcode150.service.token secret/execution"
docker compose -f deploy/docker-compose.yml exec -T vault sh -c "vault kv get -field=leetcode150.execution.sandbox-image secret/execution"

# 6. Rebuild + restart the touched services
docker compose -f deploy/docker-compose.yml --profile full up -d --build learning execution execution-worker
docker compose -f deploy/docker-compose.yml ps  # execution-worker must show Running (F4a)

# 7. Live probes (bootstrap admin = SUPER_ADMIN, has both SOLUTION_*
#    authorities): five verdict submissions + poll loop + submissionIds;
#    failing-hidden SUBMIT response saved to a temp file and grepped for
#    tc-hidden-1/tc-hidden-2/their inputs/expected values (must be 0);
#    RUN-mode probe; 401 unauthenticated; 404 foreign id; 400 bad
#    language; pagination envelope; gateway probe of
#    /internal/v1/problems/{twoSumId}/judging (expect 404/401);
#    submission-events evidence (relay log line or metric counter).
#    Paste the full probe script + output.

# 8. Helm (all 10 charts)
Get-ChildItem deploy/helm -Directory | Where-Object { $_.Name -ne "library-chart" } | ForEach-Object { helm template $_.Name "deploy/helm/$($_.Name)" *> $null; "$($_.Name): exit $LASTEXITCODE" }

# 9. Hygiene
git grep -n "TODO\|FIXME\|XXX" -- services/execution services/learning sandbox-image
git grep -n "password\s*=\s*\"" -- services/execution services/learning
```

**Output economy:** governed by the § Supervisor revision 2 MANDATORY
evidence protocol (file redirection + summaries, ~40-line paste cap per
command) — read it before running any verification command. Context
discipline is a deliverable: keep reads targeted (the registry already
summarized the audit facts; do not re-read precedents unless the audit
requires it).

## Reply

Append under `## Reply` (this file): inherited-WIP audit findings (what
you kept/fixed/rewrote and why), AC1–AC4/AC6/AC8 evidence, raw
verification output, live probe script + output, follow-ups discovered
outside scope (proposals only — never in the diff). Then update the
CHECKLIST P4a tracker row to `replied`, commit (message precedent
`git log --oneline -5`), and **do not push**. If the brief conflicts
with reality or ADR-010: STOP, append the conflict to the Reply, leave
the tree clean.
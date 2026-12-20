# Brief P4a: Execution core — submission API, worker, sandbox, judging content

- Phase: 4 slice A (of 2) — Execution + Progress
- Issued: 2026-12-20 by Supervisor (revision 1 split of P4)
- Status: **parked — replied** (2026-12-20): the revision-2
  finish-and-verify session completed the slice; everything committed
  at `3bf060d` (Reply below, lines 298–561). Unit suite green
  full-reactor (153 tests); integration evidence is module-level
  (exec4: containment 4/4 + API 17/17; kafka-race-fix2: 2/2); the
  full-reactor integration run was interrupted at park (partial logs
  preserved under `...\p4a\`). Gate pending: stack rebuild +
  `ldb_execution` + Vault re-seed + live probes + independent re-runs +
  verdict (division of labour per § Supervisor revision 2)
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

### Reply — Implementer (revision 2, finish-and-verify session)

Date: 2026-12-20. Scope: `services/execution/**` (API + worker), learning
internal judging endpoint, `sandbox-image/**`, `config-repo/execution.yaml`
+ `config-repo/learning.yaml`, compose socket mount (worker only),
`init-databases.sql`, `init-secrets.sh`, RUNBOOK, CHECKLIST. GATE-executed
items (stack rebuild, live probes, DB/Vault steps) were NOT run here.

**PARKED 2026-12-20 per Supervisor order**: this session completed the
slice, filled this Reply, updated RUNBOOK + CHECKLIST, and committed
locally; the full-reactor integration re-run was killed at park time
(module-level evidence below; partial log preserved as-is). No push —
the Supervisor pushes; the gate re-runs everything independently.

#### 1. Inherited-WIP audit

The dead session's uncommitted WIP was audited file-by-file against the
umbrella decisions (D1–D6, D8) and ADR-010. Verdicts:

- **KEEP (no change):** security config (stateless + method security with
  explicit authorities), `internal/` package convention, V1/V2 Flyway
  migrations, `LearningJudgingClient` (2s connect / 3s read timeouts,
  service-token header, circuit-breaker class from common libs), DTOs +
  `ExecutionController` (owner-scoped reads, `X-Correlation-Id` in/out),
  worker package (`SubmissionWorker` claim/SKIP LOCKED + startup recovery,
  `SandboxRunner` hardened flag set per ADR-010 §3, `VerdictMapper` mapping
  table, `ExecutionProperties`, `WorkerConfiguration`), learning internal
  judging endpoint (D4: `ServiceTokenFilter`, `JudgingService`,
  `InternalJudgingController` — never gateway-routed, hidden cases intact
  for judging only), config-repo (`execution.yaml` limits + outbox relay,
  `learning.yaml` judging toggle), compose socket mount on
  `execution-worker` ONLY with the ADR-010 §3 comment, `init-databases.sql`
  (`ldb_execution`), `init-secrets.sh` (learning service-token block;
  execution keeps the `sandbox-image` key — `vault kv put` overwrites the
  whole secret), sandbox image (D5: non-root, cap-drop, read-only rootfs,
  no-new-privileges, network none; `TestHarness.java` exit-code contract
  0=OK / 2=threw).
- **FIX 1 (hygiene):** removed the unused
  `jakarta.validation.constraints.Pattern` import from
  `ExecutionController` (grep-clean requirement).
- **FIX 2 (latent defect, found by the integration suite):**
  `WorkerConfiguration.dockerClient()` called
  `DockerClientImpl.getInstance(config)`. docker-java ≥ 3.4 removed
  `DockerCmdExecFactory`; the single-arg `getInstance` leaves the transport
  null, so the FIRST command (`pingCmd()` in worker preflight) threw
  `NullPointerException: dockerCmdExecFactory was not specified` — the
  preflight then misreported it as "Docker daemon unreachable", which
  masked the real cause and took down all 23 execution integration tests
  at context startup. Fixed by wiring the zerodep transport explicitly:
  `new ZerodepDockerHttpClient.Builder().dockerHost(config.getDockerHost())
  .sslConfig(config.getSSLConfig()).build()` + two-arg
  `DockerClientImpl.getInstance(config, httpClient)`. The single
  construction site is the only `DockerClient` in the codebase (grep
  verified); the preflight's fail-loud behaviour is unchanged and correct
  (cause chain preserved). This is the docker-java 3.7.1 literal pin
  (F10/F13 class) biting for real — the pin stays, per umbrella decision.
- **FIX 3 (latent defect, found by the integration suite):** the
  exec-stdin file transfer (`sh -c "cat > /work/..."` fed via
  `execStartCmd.withStdIn`) can never work with docker-java's hijacked
  transport: the zerodep `HijackingHttpRequestExecutor` pumps the stdin
  stream but never shuts the socket's write side, so the container side
  never sees EOF — `cat` blocked until the compile-timeout wall-clock
  expired on EVERY transfer (all 23 integration tests FAILED at judging,
  containment tests errored in `transferFile`). Replaced with the Docker
  archive API (`CopyArchiveToContainerCmd`, the `docker cp` channel — the
  same socket every other command travels, so ADR-010 §3's constraints
  still hold: no bind mounts, no host paths, no shared volumes), with a
  dependency-free ustar writer (`SandboxRunner.tarArchive`, entries owned
  by the sandbox user via `copyUIDGID`). The now-dead `Phase.TRANSFER`
  enum value and the exec stdin machinery were removed; the new writer is
  unit-tested (`SandboxTransferTest`, 5 tests: ustar layout, checksum,
  padding/trailer, determinism, overflow rejection). The first iteration
  of the rewrite also mixed the two mutually exclusive builder modes
  (`withHostResource` — host-path source — together with
  `withTarInputStream`), which docker-java rejects at build time
  ("Only one of host resource or tar input stream should be defined";
  caught by `integration-exec2.log`); corrected to the canonical
  tar-stream mode (`withTarInputStream` + `withRemotePath("/work")`).
  This design was nevertheless daemon-incompatible — superseded by
  FIX 5.
- **FIX 4 (test-side deviation):** `SubmissionApiIntegrationTest
  .awaitTerminal` hardcoded `/api/v1/submissions/{id}` for polling, so
  RUN-mode tests (SOLUTION_EXECUTE bearer) got 403 — that endpoint is
  guarded by SOLUTION_SUBMIT. Polling now uses the mode-appropriate
  endpoint (`/api/v1/executions/{id}` for RUN; both resolve the same id
  space via `ExecutionService.getForUser`).
- **FIX 5 (latent defect, found by the integration suite — final
  transfer design):** the archive-API transfer of FIX 3 cannot work on
  this stack at all, for two independent reasons. (a) The daemon refuses
  archive extraction into any path that is not a volume on a
  read-only-rootfs container — moby `checkIfPathIsInAVolume` (tmpfs does
  not qualify); a CLI `docker cp` probe against the production container
  shape fails with "container rootfs is marked read-only"
  (`cp-probe.log`). (b) docker-java's `copyArchiveToContainerCmd` PUT
  nonetheless reported success (no exception) although the file never
  landed anywhere in the container — a standalone probe test against the
  dev daemon (Docker 29.10.2, overlayfs) found no trace of it
  (`probe1.log`; `find / -name Solution.java` empty). Replaced with
  base64-via-exec transfer: worker-side `Base64` encoding in 4-aligned
  65,536-char chunks, `sh -c "printf %s '<chunk>' | base64 -d >>
  /work/<file>"` execs run as the sandbox user under a bounded 30 s
  budget (first chunk truncates, the rest append). Still ADR-010 §3
  compliant (same Docker socket; no bind mounts, no host paths, no
  shared volumes), files still owned by the sandbox user (the exec runs
  as uid/gid 10001), and each `sh -c` argument stays far below the
  Linux per-argument limit (MAX_ARG_STRLEN = 128 KiB) even for the
  largest admissible payload (65,536 code characters ≈ 256 KiB of
  base64 ≈ 4 chunks). The ustar writer, `SANDBOX_USER_UID` and the
  archive machinery are gone; `SandboxTransferTest` now covers the
  encoding (6 tests: chunk alignment, redirect sequencing,
  ASCII/quoting safety, round-trips incl. multi-byte UTF-8 and empty
  content, filename guard). The execution-module integration re-run
  (`integration-exec4.log`) confirmed the fix: containment 4/4 + API
  17/17 green (exec3 baseline: 11 failures, all the same
  `file not found: /work/Solution.java` signature — containment 4,
  API 6, Kafka 1). The only remaining failure was the Kafka happy
  path — see FIX 6/7.
- **FIX 6 (test-side race, exposed by FIX 5):** the Kafka happy-path
  test read `execution.outbox_event.status` immediately after
  `awaitTerminal` returned, but the row lands PENDING inside the
  verdict's transaction and the relay is asynchronous — its next poll
  (≤ 200 ms away) claims the row and the producer's FIRST send pays
  the Kafka bootstrap (~2 s here). exec4: `expected: <PUBLISHED> but
  was: <PENDING>`; the log shows the relay thread initialising its
  producer at 16:39:06.2 while the test failed at 16:39:06.9 and tore
  the context down mid-bootstrap. The relay itself is healthy
  (`OutboxRelayIntegrationTest` 2/2 green in the same run; no relay
  errors in the execution logs). The test never reached this
  assertion before exec4 (exec3 died earlier on the transfer bug), so
  the race was latent. Fixed with a bounded wait for PUBLISHED
  (30 s deadline, 250 ms tick — the same style as the test's other
  wait loops); `kafka-race-fix2.log` green.
- **FIX 7 (test-context tracing config, exposed by FIX 6):** with the
  race fixed, the same test failed the W3C sampled-flag assertion —
  traceparent flags `02` (unsampled) instead of `01`/`03`
  (`kafka-race-fix.log`). Cause: the common-events relay test
  hand-builds an always-on `SdkTracerProvider` (stable green), while
  the execution worker context uses the Boot-autoconfigured SDK and
  neither the module YAML nor the test set
  `management.tracing.sampling.probability` — the default ratio
  sampler dropped the relay's root producer span. The deployed dev
  stack samples everything (`config-repo/application.yaml`, P2.5 D2:
  probability 1.0). Fixed by mirroring that property in the test's
  `@DynamicPropertySource` — the test context now matches the
  deployed config the traceparent contract is written against. No
  app/common-lib change.

#### 2. AC coverage map

- **AC1 — judging pipeline verdicts:** covered by unit + integration
  suites (VerdictMapper mapping table unit-tested; end-to-end verdict flow
  exercised through the worker in integration — GATE runs the live
  five-verdict probes).
- **AC2 — sandbox containment:** the gap identified in revision 1 is
  filled: `SandboxContainmentIntegrationTest` (4 tests, worker profile,
  PRODUCTION `SandboxRunner` + `VerdictMapper`, real Docker):
  1. network egress blocked → `RUNTIME_ERROR` (a breach would surface as
     `WRONG_ANSWER`, so the verdict itself proves containment),
  2. memory bomb → `RUNTIME_ERROR` (exit 137 / OOM path),
  3. file write outside `/work` → `ACCEPTED` (read-only rootfs),
  4. bounded fork bomb (512 cap, children hold pids via `sleep 2`) →
     `ACCEPTED` via `--pids-limit`.
  Each test asserts no container residue (image-filtered list — the runner
  sets no names) and host health afterwards (benign Two Sum still
  ACCEPTED).
- **AC3 — owner-scoped reads / 404 on foreign ids:** `SubmissionApiIntegrationTest`
  (17 tests) + unit tests.
- **AC4 — hidden cases never leak:** D6 filtering unit-tested; learning
  judging endpoint returns hidden flag intact for the worker only
  (5 new learning integration tests green — `integration-attempt1-npe.log`:
  `JudgingEndpointIntegrationTest` 5/5).
- **AC6 — outbox relay:** `SubmissionEventsKafkaIntegrationTest` (2
  tests) — COMPLETED + verdict in the SAME transaction as the
  `submission-events` outbox row; traceparent (W3C format + sampled
  flag, FIX 7) + correlation id asserted; FAILED publishes nothing.
- **AC8 (partial):** worker profile explanation + F4a closure note are in
  the RUNBOOK; the live "worker stays Running" proof is GATE-executed.

#### 3. Verification results (file-redirected evidence protocol)

All heavy commands redirected via `*>` to
`C:\Users\Home\AppData\Local\Temp\opencode\p4a\`; only summary lines
pasted. Logs: `unit.log` (pre-FIX-3 baseline) + `unit-exec2..8.log`
(unit iterations) + `unit-final.log` (final full-reactor — COMPLETE:
BUILD SUCCESS, MVN_EXIT=0); `integration-final.log` (final full-reactor —
PARTIAL: killed at park time mid learning-module start-up, preserved
as-is) + the execution-module iteration chain
`integration-attempt1-npe.log` (FIX 2; also carries the learning 5/5
evidence), `integration-exec.log` (FIX 3), `integration-exec2.log` (FIX 3
builder-mode), `integration-exec3.log` (FIX 5), `integration-exec4.log`
(FIX 6/7 exposed), `kafka-race-fix.log` (FIX 7), `kafka-race-fix2.log`
(green); diagnostics `cp-probe.log` + `probe1.log` (archive-API
silent drop), `compile8.log` (FIX 2), `hygiene-final.log`
(post-rewrite hygiene re-run); `sandbox-build.log`, `f12-replay.log`,
`helm.log`, `helm-library.log`.

- **Unit suite:** full reactor `mvn -B -ntp test` — **153 tests, 0
  failures / 0 errors / 0 skipped** (baseline 111 + 42 new: execution 37,
  learning +5; execution grew 31 → 37 across the session — the 5
  `SandboxTransferTest` tar-writer tests removed with the archive machinery
  were replaced by 6 encoding tests in the FIX-5 rewrite). BUILD SUCCESS,
  MVN_EXIT=0. Per-module summary lines (`unit-final.log`): Common Events 7,
  Common Security 2, Common Web 10, Config Server 0, API Gateway 3,
  Identity 55, User RBAC 12, Learning 14 (incl. `JudgingServiceTest` 5),
  Visualization 13, Execution 37 (`VerdictMapperTest` 19,
  `SandboxHostConfigTest` 8, `SandboxTransferTest` 6,
  `LearningJudgingClientContractTest` 4), Progress / Notification /
  Analytics 0 each.
- **Integration suite:** baseline 51; the slice adds 28 tests (5
  learning judging-endpoint + 4 AC2 containment + 17 execution API +
  2 Kafka execution). The full-reactor re-run was killed at park time
  (both attempts' partial logs preserved: `integration-final.log`,
  `integration-final2.log`); the GATE re-runs everything independently.
  Module-level evidence at park: the execution module is green
  class-by-class — `integration-exec4.log` (containment 4/4, API 17/17),
  `kafka-race-fix2.log` (Kafka 2/2) — and the full-reactor UNIT suite
  is green (153). Iteration history: attempt 1 died on the docker-java
  transport NPE — FIX 2, `integration-attempt1-npe.log`; attempt 2
  exposed the stdin-transfer hang — FIX 3, `integration-exec.log`;
  `integration-exec2.log` caught the mutually-exclusive builder modes
  (FIX 3 correction); `integration-exec3.log`: 11 uniform `file not
  found` failures — FIX 5; `integration-exec4.log`: transfer green,
  Kafka race — FIX 6; `kafka-race-fix.log`: sampled flag — FIX 7;
  `kafka-race-fix2.log`: class 2/2 green.
- **F12 replay:** throwaway `postgres:17-alpine` (port 55432),
  `CREATE SCHEMA execution;` + V1/V2 with `ON_ERROR_STOP=1` →
  `PSQL_EXIT=0`, 2 tables, 5 indexes (`idx_outbox_pending`,
  `idx_submission_queued`, `idx_submission_user_problem` + 2 pkeys);
  container removed. Clean.
- **Sandbox image:** rebuilt `docker build -t
  leetcode150/execution-sandbox:latest sandbox-image/` — success.
- **Helm:** 10/10 charts render (9 app charts + library-chart, all exit
  0).
- **Hygiene greps:** `TODO|FIXME|XXX` and `password\s*=\s*"` clean across
  `services/execution`, `services/learning`, `sandbox-image`; re-run
  after the transfer rewrite (`hygiene-final.log`: no TODO/FIXME/XXX,
  no System.out/printStackTrace, no archive-mechanism remnants, no
  probe-container residue).

#### 4. Findings / follow-ups (proposals only — never in this diff)

- **docker-java 3.7.1 literal pin** (`services/execution/pom.xml`) joins
  F10/F13 in the dependency-hygiene follow-up class — and now has a
  concrete failure mode attached (the transport NPE above): a Boot-BOM or
  central-managed version would have been caught by the suite, the pin
  hides drift.
- **F9-class tracing gap:** `LearningJudgingClient` uses the same static
  `RestClient.builder()` pattern as `UserRoleClient` (no injected
  `ObservationRegistry`), so the execution→learning hop starts its own
  trace; the worker poll loop has no incoming server span at all. The
  correlation-id leg IS preserved (common-web
  `CorrelationIdClientHttpRequestInterceptor` propagates
  `X-Correlation-Id` from MDC). Fixing requires common-lib work — out of
  P4a scope; proposal for the F9 follow-up.
- **Preflight message honesty:** any `RuntimeException` from `pingCmd()`
  is reported as "daemon unreachable". After FIX 2 the class of bug that
  triggered this is gone, but a future client-side error would still be
  mislabelled (cause chain is preserved, so diagnosis stays possible).
  Minor proposal.

#### 5. Scope compliance

`services/progress/**` and `common/**` untouched (git status verified).
No phase box ticked, no gate verdict written. No push.

---

## Gate verdict — P4a interim (2026-12-20, Supervisor) — **FAIL**

Independent gate verification (logs under
`C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\`; the compose stack
was found DOWN at gate start — only Vault was up — and was rebuilt):

| Check | Result |
|---|---|
| Unit suite (full reactor) | BUILD SUCCESS, 153 tests, 0 failures/errors/skipped — matches Reply |
| F12 replay (execution V1–V2, fresh schema `CREATE SCHEMA execution`) | CLEAN; 2 tables (submission, outbox_event); sanity count 0 |
| Helm | 9/9 app charts render exit 0 (library-chart dependency exercised) |
| Hygiene (TODO/FIXME/XXX, plaintext passwords, `@Autowired` in main) | clean (grep exit 1) |
| Scope (`3bf060d`) | 61 files; no `common/**`, no `services/progress/**` |
| Live Flyway proof | `ldb_execution` created; history rows = Schema Creation + V1 + V2, all `success = t`; execution API `/actuator/health` UP |
| **execution-worker** | **FAILED** — preflight: `Docker daemon unreachable`, cause `java.net.BindException: Permission denied` on `/var/run/docker.sock` inside the container (socket `srw-rw---- root:root`; image user `1001:1001`) → exits 1 → no judging; live probes/F4a closure blocked |
| Live probes, fail-fast demo, full-reactor integration | NOT YET — blocked / queued (integration suite running at verdict time) |

**Findings:**

- **F14 (blocking, this slice)** — the worker container's non-root user
  (1001:1001) cannot connect to the mounted Docker socket (`root:root`
  0660 on Docker Desktop). The socket IS mounted (worker only, ADR-010
  §3); the process lacks permission. Evidence: `Worker preflight failed:
  Docker daemon unreachable` → `BindException: Permission denied`; socket
  probe inside a container: `srw-rw---- 1 root root /var/run/docker.sock`;
  worker image `Config.User = 1001:1001`. Fix: compose `group_add` on
  `execution-worker` (Docker Desktop: root group 0; Linux: `DOCKER_GID`),
  plus a RUNBOOK troubleshooting note. The preflight fail-fast itself
  behaved correctly (loud, non-zero exit, cause chain preserved) — that
  behaviour is NOT the defect.
- **F15 (non-blocking, dependency hygiene)** — docker-java 3.7.1 literal
  pin (`services/execution/pom.xml`) joins the F10/F13 class.
- **F9 note extended** — the execution→learning `RestClient` uses the
  static builder pattern (no injected `ObservationRegistry`, same as F9's
  `UserRoleClient`); trace discontinuity on that hop (correlation-id leg
  preserved). Out of P4a scope; proposal for the F9 follow-up.

## Supervisor revision 3 (micro-fix, 2026-12-20)

**Scope (only these):**

1. `deploy/docker-compose.yml` — `execution-worker` service: add
   `group_add` so the container process can use the mounted socket:
   `group_add: ["${DOCKER_GID:-0}"]` with a comment explaining
   platform-neutrality (0 = root group on Docker Desktop; on Linux
   `DOCKER_GID=$(stat -c %g /var/run/docker.sock)`). Do NOT switch the
   container to root; do NOT move the socket mount anywhere else.
2. `docs/RUNBOOK.md` — Phase 4: the socket group requirement
   (`DOCKER_GID`) + the failure signature (`BindException: Permission
   denied` / "daemon unreachable" with the socket mounted).
3. Optional hygiene (same commit): the preflight error-message suggestion
   from the Reply § 4 (minor) — leave unless a one-line improvement fits
   the existing cause chain.

**Verification (by the Implementer):**
`docker compose -f deploy/docker-compose.yml --profile full up -d execution-worker`
→ `docker compose ps` shows `execution-worker` **Running**; its logs show
preflight OK and the poll loop (no exit). Do NOT run live probes, the
fail-fast demo, or DB/Vault steps (gate-executed on re-run).

**Reply/ledger:** append a short `### Reply — Implementer (revision 3)`
note (what changed + the Running evidence); flip the CHECKLIST P4a row
suffix to `revision 3 fix landed — gate re-run pending`; commit locally;
no push. Then the gate re-runs the blocked checks + integration + verdict.

### Reply — Implementer (revision 3)

**Changed (in-scope):**
- `deploy/docker-compose.yml` — `execution-worker`: added
  `group_add: ["${DOCKER_GID:-0}"]` with a comment (root group 0 on Docker
  Desktop; on Linux set `DOCKER_GID=$(stat -c %g /var/run/docker.sock)`).
  Container user stays `1001:1001`; socket mount unchanged.
- `docs/RUNBOOK.md` — Phase 4: new "Worker Docker socket permissions
  (`DOCKER_GID`)" subsection (Linux group setup + troubleshooting for
  `BindException: Permission denied` / "daemon unreachable" with the socket
  mounted).
- No Java change (optional preflight-message tweak skipped to keep the
  image/source identical).

**F14 verification (partial — permission fixed, new blocker exposed):**
`docker compose -f deploy/docker-compose.yml --profile full up -d
--force-recreate execution-worker` → `docker inspect`: `User=1001:1001`,
`GroupAdd=[0]`. Preflight now passes (socket permission resolved):

```
{"log":{"level":"INFO","logger":"...worker.SubmissionWorker"},"message":"Worker preflight OK: Docker daemon reachable, sandbox image leetcode150/execution-sandbox:latest present"}
{"log":{"level":"INFO","logger":"...worker.SubmissionWorker"},"message":"Execution worker started (poll-interval=PT1S, batch-size=4, sandbox-image=leetcode150/execution-sandbox:latest)"}
{"log":{"level":"INFO","logger":"...worker.SubmissionWorker"},"message":"Execution worker stopped"}
```

**However, the container does NOT stay Running:**
`leetcode150-execution-worker-1 | exited | Exited (0) 21 seconds ago`.
Logs end with `SpringContextShutdownHook` → `Execution worker stopped`
~0.05s after startup, exit 0. Cause (previously masked by the preflight
throw): `SubmissionWorker.start()` (line 94) calls
`pollThread.setDaemon(true)`; with `--spring.main.web-application-type=none`
no non-daemon thread remains after `main` returns, so the JVM exits 0 and
the shutdown hook stops the context. This contradicts the class Javadoc
("keeps the worker JVM alive (the container shows Running, never
Exited(0))").

**Stopped per contract** (discovery outside revision 3 scope; no
architecture improvised, no Java diff, no image rebuild while the
Supervisor's Maven suite runs). **Proposed F16 (blocking, one line):**
remove `pollThread.setDaemon(true)` (or set it `false`) in
`SubmissionWorker.java:94` so the poll thread keeps the non-web worker JVM
alive; add a regression assertion if feasible; rebuild the execution
image and re-verify worker Running + preflight/poll loop. F14 itself is
confirmed fixed by the preflight OK above. Logs:
`C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\worker-fix.log`.

## Supervisor revision 4 (micro-fix, 2026-12-20)

**Finding F16 (blocking, this slice)** — Supervisor independently verified:
`SubmissionWorker.start()` (`SubmissionWorker.java:94`) marks the poll thread
daemon (`pollThread.setDaemon(true)`). Under
`--spring.main.web-application-type=none` no non-daemon thread remains after
`main` returns, so the worker JVM exits **0** immediately and the Spring
shutdown hook stops the context — contradicting the class Javadoc ("keeps the
worker JVM alive (the container shows Running, never Exited(0))"). Evidence:
worker state `exited | 0` with logs `preflight OK` → `Execution worker
started` → `Execution worker stopped` within ~0.05s
(`worker-fix.log`). F14 is confirmed fixed by revision 3
(`GroupAdd=[0]`, preflight OK).

**Revision-4 scope (only these):**

1. `services/execution/src/main/java/com/leetcode150/execution/internal/worker/SubmissionWorker.java`
   — remove `pollThread.setDaemon(true)` (default non-daemon) at line 94 so
   the poll thread keeps the non-web worker JVM alive. Do not change
   `stop()`, `isRunning()`, startup recovery, `preflight()`, or any judging
   behaviour; touch the surrounding Javadoc/comment only if needed.
2. Regression check (if cleanly feasible with the module's existing test
   dependencies — no new dependencies): a focused unit test asserting
   `start()` leaves the poll thread non-daemon and `stop()` terminates it
   (mock collaborators). If the harness cost is not justified, state why in
   the Reply and skip; do not over-engineer. **Maven caution:** the
   Supervisor's full-reactor integration run may still be writing `target/`
   — check `C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\integration.log`
   for an `MVN_EXIT=` marker; if absent, do not run Maven concurrently (do
   the Docker rebuild/verification first; run the targeted test only after
   the marker appears, or report it as not run). Do NOT run full suites.
3. Do NOT run live probes, the fail-fast demo, or DB/Vault steps
   (gate-executed on re-run).

**Verification (by the Implementer):**

- Rebuild the shared execution image:
  `docker compose -f deploy/docker-compose.yml --profile full build execution`
  (`execution-worker` and `execution` share image
  `leetcode150/execution:latest`). Then
  `docker compose -f deploy/docker-compose.yml --profile full up -d --force-recreate execution-worker execution`
  so both containers run the rebuilt image; confirm the execution API
  health is still UP.
- Wait ~10–15s, then `docker compose -f deploy/docker-compose.yml ps -a`:
  `execution-worker` must show **Running** (not exited). Redirect worker
  logs to `C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\worker-fix2.log`
  and confirm: preflight OK, `Execution worker started`, no
  `Execution worker stopped`, still Running after the wait.
- If the worker still exits: STOP, append observations to the Reply, leave
  tree clean, report — do not improvise architecture.

**Reply / ledger:** append a short `### Reply — Implementer (revision 4)`
with what changed + Running evidence. Update the CHECKLIST P4a row suffix to
`revision 4 fix landed — gate re-run pending`. Commit locally on top of HEAD
(do NOT push). Final message: commit hash, files changed, Running evidence
(state + 2–3 log lines), anything unexpected.

### Reply — Implementer (revision 4)

**Changed:**
- `services/execution/src/main/java/com/leetcode150/execution/internal/worker/SubmissionWorker.java`
  — removed `pollThread.setDaemon(true)` (line 94): the poll thread is now
  non-daemon by default and keeps the non-web worker JVM alive. No other
  behaviour changed (stop/isRunning/recovery/preflight/judging untouched).
- `services/execution/src/test/java/com/leetcode150/execution/internal/worker/SubmissionWorkerLifecycleTest.java`
  (new, focused) — asserts `start()` leaves `execution-worker-poll`
  non-daemon and alive, and `stop()` terminates it (mocked collaborators,
  no new dependencies). Targeted run after `MVN_EXIT=0` appeared in
  `integration.log`: `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` —
  BUILD SUCCESS.

**Verification:**
- Image rebuilt (`docker compose ... build execution`, exit 0); both
  `execution` and `execution-worker` recreated
  (`up -d --force-recreate execution-worker execution`, exit 0).
- `docker compose -f deploy/docker-compose.yml ps`:
  `leetcode150-execution-1 | running | Up 40 seconds (healthy)` and
  `leetcode150-execution-worker-1 | running | Up 29 seconds` (still Running
  after the wait; `worker-fix2.log` has 0 `worker stopped`/ERROR lines).
- Worker logs (`C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\worker-fix2.log`):
  - `Worker preflight OK: Docker daemon reachable, sandbox image leetcode150/execution-sandbox:latest present`
  - `Execution worker started (poll-interval=PT1S, batch-size=4, sandbox-image=leetcode150/execution-sandbox:latest)`
  - `Started ExecutionApplication in 5.084 seconds`

F14 + F16 are both resolved; ready for the gate re-run (live probes,
fail-fast demo, full-reactor integration, verdict).

## Gate re-run verdict — P4a interim #2 (2026-12-20, Supervisor) — **FAIL**

Independent verification after revisions 3–4 (logs under
`C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\`):

| Check | Result |
|---|---|
| F14 socket permission | FIXED — `GroupAdd=[0]` on worker, preflight OK inside container |
| F16 worker liveness | FIXED — `SubmissionWorker.java:94` non-daemon; worker `running`; lifecycle test present; unit re-run **154 tests, 0 failures** (`unit-rerun.log`) |
| Full-reactor integration | PASS — BUILD SUCCESS, `MVN_EXIT=0`, all reactor modules SUCCESS, **79 tests, 0 failures** (`integration.log`) |
| F12 replay / helm / hygiene / scope | unchanged migrations; helm 9/9 + hygiene clean from interim gate; only compose/docs + execution Java/test touched |
| Live probes | BLOCKED by F17 + F18 below |
| Fail-fast demo | queued after F17/F18 |

**Findings:**

- **F17 (blocking, deployment wiring):** `execution` and
  `execution-worker` receive no `LEARNING_URI` in compose (`x-app-env`
  lacks it; only the gateway sets it) and none in helm
  `execution/values.yaml`. `application.yml` maps
  `leetcode150.services.learning.base-url: ${LEARNING_URI:http://localhost:8083}`,
  so inside the containers the client calls `http://localhost:8083` →
  `ResourceAccessException ... Connection refused` → fail-closed **422**
  `"Problem content is not available for judging"` on every
  `POST /api/v1/submissions`. Evidence: execution error log stack,
  422 body, direct `wget` to `http://learning:8083/internal/v1/...` with
  `X-Service-Token` returns 200. Integration tests override the property
  in-process, which is why suites stayed green.
- **F18 (blocking for live probes through the gateway):**
  `services/gateway/src/main/java/com/leetcode150/gateway/config/CorrelationIdFilter.java:27`
  sets the response `X-Correlation-Id` inside
  `.then(Mono.fromRunnable(...))` after the response is committed →
  `ReadOnlyHttpHeaders.set` throws `UnsupportedOperationException`, Netty
  logs `Error finishing response. Closing connection`, and `curl.exe`
  exits **18** (partial transfer) on the 422 through the gateway (login
  200 exits 0). Pre-existing from `e1b3cee` (outside the P4a diff),
  surfaced by the live probes; must be fixed for clean AC6 negative/error
  responses through the gateway.

## Supervisor revision 5 (micro-fix, 2026-12-20)

**Scope (only these):**

1. `deploy/docker-compose.yml` — add `LEARNING_URI: http://learning:8083`
   to the environment of BOTH `execution` and `execution-worker` (mirror
   identity's `USER_RBAC_URI` precedent). Do not add to `x-app-env`; keep
   the diff minimal.
2. `deploy/helm/execution/values.yaml` — add
   `LEARNING_URI: http://learning:8083` under `app.env` (mirror gateway /
   identity values).
3. `services/gateway/src/main/java/com/leetcode150/gateway/config/CorrelationIdFilter.java`
   — set the response header **before commit** via
   `exchange.getResponse().beforeCommit(() -> { ...headers.set(HEADER,
   finalCorrelationId); return Mono.empty(); })` instead of the
   post-commit `.then(Mono.fromRunnable(...))`; keep request mutation and
   filter order unchanged. Optional: a focused test only if cheap with
   existing test deps (no new deps); regression criterion is no
   `ReadOnlyHttpHeaders` error.
4. `docs/RUNBOOK.md` — optional one-line Phase 4 note that `execution` /
   `execution-worker` require `LEARNING_URI` in deployments; keep brief.

**Verification (by the Implementer — not the full live-probe suite):**

- Rebuild/restart: `docker compose -f deploy/docker-compose.yml --profile full up -d --build execution execution-worker gateway`
  (`vault-init` one-shot may re-run, idempotent). Confirm `execution`
  healthy, `execution-worker` Running (preflight OK + started, no
  stopped/ERROR), gateway healthy; `docker inspect` shows
  `LEARNING_URI=http://learning:8083` on both execution containers.
- Smoke only (via gateway, temp JSON files, `curl.exe`):
  login → `POST /api/v1/submissions` with the correct Java Two Sum
  solution → **202** (not 422) and curl exit **0**; poll
  `GET /api/v1/submissions/{id}` → **COMPLETED / verdict ACCEPTED**
  (~30s budget); `GET /api/v1/submissions/{unknownId}` with token →
  **404** and curl exit **0**; gateway logs after restart show 0
  `UnsupportedOperationException` / `Error finishing response` for these
  calls.
- Do NOT run the five-verdict set, hidden-leak grep, fail-fast demo,
  or DB/Vault steps (gate).

**Reply / ledger:** append `### Reply — Implementer (revision 5)` with
the evidence; update the CHECKLIST P4a row suffix to
`revision 5 fix landed — gate re-run pending`; commit locally on top of
HEAD (**do NOT push**); tree clean. Final message: commit hash, files
changed, smoke evidence (statuses + curl exit codes + gateway error
count), anything unexpected.

### Reply — Implementer (revision 5)

**Changed:**
- `deploy/docker-compose.yml` — `LEARNING_URI: http://learning:8083` added
  to the environment of BOTH `execution` and `execution-worker` (not
  `x-app-env`).
- `deploy/helm/execution/values.yaml` — `LEARNING_URI: http://learning:8083`
  added under `app.env`.
- `services/gateway/src/main/java/com/leetcode150/gateway/config/CorrelationIdFilter.java`
  — response `X-Correlation-Id` is now set in
  `exchange.getResponse().beforeCommit(...)` instead of the post-commit
  `.then(Mono.fromRunnable(...))`; request mutation and order unchanged.
- `services/gateway/src/test/java/com/leetcode150/gateway/config/CorrelationIdFilterTest.java`
  (new, focused) — asserts request header propagation and response header
  set before commit with no error; targeted run after Maven free:
  `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` — BUILD SUCCESS.
- `docs/RUNBOOK.md` — one-line Phase 4 note that both execution containers
  require `LEARNING_URI=http://learning:8083` in deployments.

**Verification:**
- `docker compose -f deploy/docker-compose.yml --profile full up -d --build execution execution-worker gateway`
  exit 0 (execution, execution-worker, gateway recreated).
- `docker inspect` env: `execution` and `execution-worker` both show
  `LEARNING_URI=http://learning:8083`.
- State: `execution | running | Up 34s (healthy)`,
  `execution-worker | running | Up 23s`, `gateway | running | Up 34s (healthy)`.
  Worker log (`worker-r5.log`): `Worker preflight OK: Docker daemon
  reachable, sandbox image leetcode150/execution-sandbox:latest present`;
  `Execution worker started (poll-interval=PT1S, batch-size=4,
  sandbox-image=leetcode150/execution-sandbox:latest)`; 0
  stopped/ERROR lines.
- Smoke via gateway (`curl.exe`, temp JSON files):
  - `POST /api/v1/auth/login` → **200**, curl exit **0**.
  - `POST /api/v1/submissions` (correct Java Two Sum) → **202**,
    curl exit **0** (`{"submissionId":"fadee29e-b0a9-4905-8972-8586300b2191","status":"QUEUED"}`).
  - `GET /api/v1/submissions/{id}` → **200**, curl exit **0**,
    `status=COMPLETED`, `verdict=ACCEPTED`.
  - `GET /api/v1/submissions/{unknownId}` → **404**, curl exit **0**
    (`{"detail":"Submission not found: ...","status":404,"title":"Not Found"}`).
  - Gateway log (`gateway-r5.log`, since recreate):
    **0** lines matching `UnsupportedOperationException` /
    `Error finishing response` / `ReadOnlyHttpHeaders`.

F17 + F18 resolved; ready for gate re-run (five-verdict set, hidden-leak
grep, fail-fast demo, verdict).

## Gate verdict — P4a final (2026-12-20, Supervisor) — **PASS-WITH-FINDINGS**

Independent final verification against `15d8442` (logs under
`C:\Users\Home\AppData\Local\Temp\opencode\p4a-gate\`):

| Check | Evidence |
|---|---|
| Revision fixes | F14 socket (`GroupAdd=[0]`, preflight OK); F16 non-daemon (`worker Running`, lifecycle test); F17 `LEARNING_URI=http://learning:8083` in both containers + helm; F18 gateway `beforeCommit` + `CorrelationIdFilterTest` |
| Unit suite (full reactor) | BUILD SUCCESS, `MVN_EXIT=0`, **155 tests, 0 failures/errors/skipped** (`unit-final.log`) |
| Integration suite (full reactor) | BUILD SUCCESS, `MVN_EXIT=0`, 16 reactor modules SUCCESS, **79 tests, 0 failures** (`integration-final.log`) |
| F12 replay | migrations unchanged since clean replay of V1–V2 on fresh schema (`ON_ERROR_STOP=1`, 2 tables + indexes, sanity 0) |
| Helm | 9/9 app charts render exit 0 (incl. changed `execution/values.yaml`; library chart) |
| Hygiene / scope | TODO/FIXME/XXX = 0; no `common/**`, no `services/progress/**`; diff = execution + gateway F18 + compose/helm/RUNBOOK/docs |
| Worker liveness | `execution-worker` running (preflight OK, started, no stopped/ERROR) |
| Fail-fast demo | Vault patched to `absent-gate-tag` → worker exited **1** with `Worker preflight failed: sandbox image ... is absent — build it first` ← `NotFoundException 404`; restored → Running |
| Live probes (`probes-final.log`) | login 200; five verdicts all match with `curlExit=0`: ACCEPTED 1482ms, WRONG_ANSWER 1375ms, COMPILE_ERROR 827ms, TIME_LIMIT_EXCEEDED 5906ms, RUNTIME_ERROR 1374ms; hidden-leak count **0** + fixed message `One or more hidden test cases failed`; RUN mode COMPLETED/ACCEPTED, 3 visible, leak 0; 401 no token; 404 unknown id; 400 bad language; 400 blank code; 422 unknown problem; pagination page=0 size=2 totalElements=8 totalPages=4; gateway internal 401 no token / 404 with token; direct learning 401/200 |
| Outbox / Kafka | gate rows persist mode/status/verdict/correlation_id/visible_results; 8 outbox rows PUBLISHED; 8 `submission.completed` events on `submission-events` incl. `p4a-gate-corr-hidden` + `-run`; live record carries `traceparent` header |
| Gateway logs | after rev 5 + probes: 0 `UnsupportedOperationException`, 0 `ReadOnlyHttpHeaders`, 0 `Error finishing response` |

**AC closure:** AC1 (five verdict classes), AC2 (containment suite 4/4 in
integration), AC3 (hidden containment live + programmatic tests), AC4
(persistence + outbox payload/correlation + Kafka `traceparent`; integration
Kafka 2/2), AC6 (API semantics/security negatives live + 17 integration), AC8
partial (155 unit + 79 integration green, F12 replay, helm 9/9, hygiene clean,
RUNBOOK covers D8 items, worker Running proof, fail-fast demo). **F4a closed**;
F14/F16/F17/F18 verified fixed.

**Non-blocking follow-ups (tracked; not in diff):**

- **F15** — `docker-java 3.7.1` literal pin in `services/execution/pom.xml`
  (F10/F13 dependency-hygiene class) — proposal only.
- **F9 note extended** — execution→learning `RestClient` uses the static
  builder (no injected `ObservationRegistry`), so the trace restarts at the
  hop; `X-Correlation-Id` propagation preserved. Common-lib fix belongs to
  the F9 follow-up.
- **Minor proposal** — worker preflight catch-all labels any `RuntimeException`
  from `pingCmd()` as "daemon unreachable"; cause chain is preserved. Optional
  message polish.

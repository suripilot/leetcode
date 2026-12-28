# Brief P4: Execution + Progress — submission pipeline, sandbox, judging events, progress tracking

- Phase: 4 — Execution + Progress
- Issued: 2026-12-20 by Supervisor
- Status: **SPLIT into slices 2026-12-20 (Supervisor revision 1)** —
  execution as **P4a** (`docs/briefs/P4a-execution-core.md`) and
  **P4b** (`docs/briefs/P4b-progress.md`). Reason: the first Implementer
  session hit the harness context ceiling (131k tokens) mid-task after
  landing only the execution API skeleton; the workflow plan explicitly
  allows phase-slice briefs. This file remains the **shared registry**
  for both slices: verified current state, binding decisions D1–D8,
  requirements. Each slice brief adds its own scope, acceptance
  criteria, and verification commands — a slice session reads this file
  AND its slice brief end to end. **Phase 4 CLOSED 2026-12-27 — verdict
  PASS-WITH-FINDINGS** (§ Phase 4 acceptance verdict; slices P4a `15d8442`
  + P4b all gated; F15 carried to Phase 8).

## Precondition — SATISFIED (2026-12-20)

P3 gate passed (PASS-WITH-FINDINGS, commit `8ce3b0d` pushed; CI + Release
green). ADR-010 accepted at this issuance (next free ADR number: **011**).
The overdue readiness snapshot (plan: every 3 phases) was produced the same
day: `docs/readiness-snapshot-2026-12-20.md`.

## Verified current state (Supervisor audit, 2026-12-20 — trust these facts)

**Execution service (greenfield).** `services/execution` contains only
`ExecutionApplication.java` (`scanBasePackages = "com.leetcode150"`), an
`application.yml` (Vault + config-server imports, JWKS resource server,
port 8085, health probes), and the pom. **No DB config, no Flyway, no JPA,
no common-events, no business code.** Pom deps today: common-web,
validation, actuator, oauth2-resource-server, spring-cloud config + vault,
test starter.

**Progress service (schema-only).** `services/progress` has the app class +
`application.yml` (port 8086, `ldb_progress`, `flyway.schemas: progress`,
`jpa.hibernate.ddl-auto: validate`), two migrations —
`V1__progress_baseline.sql` (`progress.user_problem_state` PK
(user_id, problem_id) with status ATTEMPTED/SOLVED/REVIEW, attempts,
accepted_count, last_submitted_at, solved_at; `progress.streak`
current/longest/last_active_date; `progress.topic_mastery` dormant) and
`V2__outbox_events.sql` (`progress.outbox_event` + partial
`idx_outbox_pending`) — plus `ProgressMigrationIntegrationTest`. Zero
business code. Pom has JPA/Flyway (`spring-boot-flyway` ✓ per F4b)/postgres/
Testcontainers (junit + postgres); **no common-events, no testcontainers-kafka**.

**Compose.** `execution` (healthcheck :8085) and `execution-worker` (same
image; `command: ["--spring.profiles.active=worker",
"--spring.main.web-application-type=none"]`; depends_on execution healthy)
both exist under the `full` profile. The worker exits 0 immediately — that
is finding **F4a**, closed by this brief. The only `/var/run/docker.sock`
mount in compose belongs to promtail. `deploy/docker/Dockerfile.service`:
build stage `maven:3.9-eclipse-temurin-25`, runtime
`eclipse-temurin:25-jre-alpine`, non-root uid 1001. Root pom:
`<java.version>25</java.version>`, Boot parent 4.2.1.

**Database + secrets.** `deploy/docker/postgres/init-databases.sql` creates
7 DBs (identity, rbac, learning, visualization, progress, notification,
analytics) — **no `ldb_execution`**; all services connect as the single
superuser `postgres`. `deploy/vault/init-secrets.sh` seeds per-service KV:
the five DB-backed apps get `spring.datasource.username/password`; identity
+ user-rbac additionally get `leetcode150.service.token` (dev default
`dev-service-token`, env `LEETCODE150_SERVICE_TOKEN`); **`secret/execution`
already exists with exactly one key**: `leetcode150.execution.sandbox-image`
(dev default `leetcode150/execution-sandbox:latest`). Secret/learning has
no service token yet.

**Gateway (no changes needed).** Routes pre-exist:
`Path=/api/v1/executions/**,/api/v1/submissions/**` → execution (rate
limiter replenishRate 10 / burst 20) and `Path=/api/v1/progress/**` →
progress. Only `/api/v1/auth/**` is public; everything else requires a JWT.
`/internal/**` is not routed.

**Config repo.** `execution.yaml`: `leetcode150.execution.{timeout: 5s,
max-memory-mb: 256, max-cpu-seconds: 10}`. `progress.yaml`:
`leetcode150.progress.streak-timezone: UTC`. `learning.yaml`: only
`catalog-cache-ttl` (no `permit-paths` yet). `identity.yaml` is the relay
template: `leetcode150.events.outbox.{enabled: true, topic: user-events}` +
`spring.kafka` producer String serializers; the schema (`identity`) is set
in the service's own `application.yml` ("persistence topology").

**Common libs (inherited, do not reinvent).** common-web auto-registers
`CorrelationIdFilter` (HIGHEST_PRECEDENCE; MDC key `correlationId`; echoes
`X-Correlation-Id`), `TracingMdcFilter`, `CorrelationSpanProcessor`,
`CurrentUserArgumentResolver` (`CurrentUser` principal), and
`AcademySecurityConfiguration` (permit list = actuator/docs +
`leetcode150.security.permit-paths`; everything else authenticated; JWT
resource server). common-events: `OutboxEventWriter` (unconditional bean,
EntityManagerFactory-based → JPA required), `OutboxRelay` gated on
`leetcode150.events.outbox.enabled=true` (topic required; SQL targets
`<schema>.outbox_event`; extracts `correlationId` from the payload JSON;
injects W3C `traceparent` explicitly; key = aggregateId; SKIP LOCKED
batches; metrics `leetcode150.outbox.events.{published,failed}`).
`SubmissionCompletedEvent` (submissionId, userId, problemId, language,
verdict, correlationId, …) and `EventTopics.SUBMISSION_EVENTS /
PROGRESS_EVENTS` already exist — **use as-is; common-events must not
change**. common-events pom brings `spring-boot-starter-kafka` (compile
scope) transitively.

**Inter-service + internal-endpoint precedents.** `UserRoleClient`
(identity→rbac): constructor-injected `RestClient` +
`SimpleClientHttpRequestFactory` (2s connect / 3s read) +
`CorrelationIdClientHttpRequestInterceptor` + optional `X-Service-Token`
from `leetcode150.service.token` + resilience4j circuit breaker (window 20,
min 5 calls, 50% threshold, 10s open) + fail-closed exception.
`InternalRoleController` on `/internal/v1/...`; `ServiceTokenFilter`
(user-rbac): guards the `/internal/` prefix, requires `X-Service-Token`,
`MessageDigest.isEqual`, blank expected/presented → 401 problem+json;
filter-chain permit comes from `config-repo/user-rbac.yaml`
`permit-paths: [/internal/v1/**]` bound by `AcademySecurityConfiguration`.
F9 (trace discontinuity on that call) is carried — do not replicate
blindly; verify tracing on the new call.

**Content to judge.** Two Sum: problem id
`00000002-0000-4000-8000-00000000002c`, slug `two-sum`, EASY, category
Hashmap, position 44; content v1 PUBLISHED (`learning.problem_content`,
`test_cases` maps to `List<Map<String,Object>>` on `ProblemContentEntity`).
Test cases: `tc-visible-1/2/3` (`{"nums":[2,7,11,15],"target":9}` → `[0,1]`;
`[3,2,4]/6` → `[1,2]`; `[3,3]/6` → `[0,1]`) and `tc-hidden-1/2`
(`[1,5,8,12]/9` → `[0,2]`; `[-1,-2,-3,-4,-5]/-8` → `[2,4]`), each
`{"id","input","expectedOutput","hidden"}`. Approach code snippets are
**bare methods** (`public int[] twoSum(int[] nums, int target) {...}`) —
user submissions are complete classes; see decision D5 for the contract.

**RBAC seeds.** Permissions `PROBLEM_VIEW` (…0101), `SOLUTION_SUBMIT`
(…0102), `SOLUTION_EXECUTE` (…0103) exist; 0102+0103 are granted to
SUPER_ADMIN (…0001), INSTRUCTOR (…0004), PREMIUM_USER (…0005), FREE_USER
(…0006 — the registration default). ADMIN (…0002) and CONTENT_MANAGER
(…0003) lack both — useful for 403 negatives. No RBAC migration needed.

**Test precedent.** `OutboxRelayIntegrationTest` (common-events):
`postgres:17-alpine` + `apache/kafka:4.3.1` Testcontainers (comment:
3.9.x rejects Testcontainers 2.0.5's listener scheme), manual DDL mirroring
the migration, `InMemorySpanExporter`, raw `KafkaConsumer` asserting the
`traceparent` header. Current baseline: **111 unit + 51 integration** green.

**Monolith prior art is empty.** `git ls-tree a521572` shows
`backend/execution-worker`, `backend/platform/platform-execution`,
`backend/platform/platform-progress` as skeletons only — nothing to recover.
The root `sandbox-image/` directory exists and is **empty** — you fill it.

## Scope boundaries

**In scope:**
- `services/execution/**` (everything: API, worker, sandbox client, DB,
  outbox) and `services/progress/**` (consumer + bookmarks/notes/state API).
- `services/learning/**`: ONLY the new internal judging endpoint + its
  security wiring (permit-paths config, ServiceTokenFilter copy) — the
  public catalog APIs and `HiddenTestCaseStripper` must not change behaviour.
- `config-repo/execution.yaml`, `config-repo/progress.yaml`,
  `config-repo/learning.yaml` (additive keys only).
- `deploy/docker-compose.yml` (worker socket mount only),
  `deploy/docker/postgres/init-databases.sql` (one line),
  `deploy/vault/init-secrets.sh` (secret/execution DB creds + service token;
  secret/learning service token).
- `sandbox-image/**` (new: Dockerfile, harness source, build notes).
- `docs/RUNBOOK.md`, `docs/CHECKLIST.md` (same commit as the work).

**Out of scope (no scope creep):** gateway; identity; user-rbac code
(read its patterns, don't touch); visualization; notification; analytics;
`common/**` (common-events contract is fixed — `SubmissionCompletedEvent`
is used as-is; if you find a genuine need to change a shared lib, STOP and
escalate via the Reply); `topic_mastery` wiring (dormant by decision D7);
publishing `progress-events` (Phase 6); k8s worker manifests (Phase 8);
frontend; CI workflow changes.

## Recoverable prior art

- `services/identity/.../internal/rbac/UserRoleClient.java` — the exact
  RestClient + interceptor + circuit-breaker + service-token pattern for
  the new learning client.
- `services/user-rbac/.../internal/ServiceTokenFilter.java` +
  `config-repo/user-rbac.yaml` — the `/internal/**` guard pattern to copy
  into learning.
- `config-repo/identity.yaml` + `services/identity/src/main/resources/application.yml`
  — relay config split (config-repo: enabled+topic; service yml: schema).
- `services/learning/.../V3__outbox_events.sql` / `services/progress/.../V2__outbox_events.sql`
  — the outbox DDL to mirror for execution V2.
- `common/common-events/src/test/.../OutboxRelayIntegrationTest.java` —
  Testcontainers Kafka/Postgres + traceparent assertion precedent for the
  consumer and relay tests.
- `docs/briefs/P3-learning-visualization.md` — reply format/evidence
  standard for this repo.
- Monolith `a521572`: execution/progress skeletons only — nothing to reuse.

## Binding design decisions

ADR-010 (accepted at issuance) is the architecture authority; the decisions
below turn it into an implementable contract. Do not improvise beyond them —
conflicts escalate via the Reply.

### D1 — Execution DB and schema

`ldb_execution` (add the line to `init-databases.sql`; on the existing dev
volume create it manually once — RUNBOOK documents the command). Flyway:

- `V1__execution_baseline.sql` — `CREATE TABLE execution.submission (`
  `id UUID PK, user_id UUID NOT NULL, problem_id UUID NOT NULL` *(remote ID,
  no cross-DB FK)*, `mode VARCHAR(8) NOT NULL CHECK (mode IN ('RUN','SUBMIT'))`,
  `language VARCHAR(16) NOT NULL, code TEXT NOT NULL,`
  `status VARCHAR(16) NOT NULL DEFAULT 'QUEUED' CHECK (status IN ('QUEUED','RUNNING','COMPLETED','FAILED')),`
  `verdict VARCHAR(32), visible_results JSONB, message TEXT,`
  `correlation_id VARCHAR(64), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),`
  `started_at TIMESTAMPTZ, completed_at TIMESTAMPTZ);` plus
  `CREATE INDEX idx_submission_queued ON execution.submission (created_at)
  WHERE status = 'QUEUED';` and
  `CREATE INDEX idx_submission_user_problem ON execution.submission (user_id, problem_id, created_at DESC);`
- `V2__outbox_events.sql` — byte-for-byte the progress V2 pattern with
  schema `execution` (`execution.outbox_event` + `idx_outbox_pending`).
- Service `application.yml` additions (mirror learning/identity): datasource
  `jdbc:postgresql://${POSTGRES_HOST:localhost}:${POSTGRES_PORT:5432}/ldb_execution`,
  hikari pool-name `execution-pool`, `flyway.enabled: true`,
  `flyway.schemas: execution`, `jpa.open-in-view: false`,
  `jpa.hibernate.ddl-auto: validate`, and
  `leetcode150.events.outbox.schema: execution` (persistence topology).
- Pom additions: `spring-boot-starter-data-jpa`, `flyway-core`,
  **`spring-boot-flyway`** (F4b lesson — without it Flyway never runs on
  Boot 4), `flyway-database-postgresql`, `postgresql`, `common-events`,
  `com.github.docker-java:docker-java-api` + `docker-java-transport-zerodep`
  (literal version pin, property in the module pom with a comment; the gate
  registers the hygiene finding — do not hide it).

### D2 — HTTP API (execution)

All endpoints: JWT-secured via the existing resource server; user identity
from `CurrentUser`; `@PreAuthorize` per endpoint; Bean Validation on every
request DTO; RFC 7807 problem+json errors (existing exception-handler
pattern); request-scoped INFO logs carry `correlationId` via MDC (the
filter already sets it).

- `POST /api/v1/submissions` — authority `SOLUTION_SUBMIT`. Body:
  `{"problemId": "<uuid>", "language": "java", "code": "<source>"}`;
  `language` must equal `java` (case-insensitive, else 400); `code`
  `@NotBlank @Size(max = 65536)`; `problemId` required. Response **202**:
  `{"submissionId": "<uuid>", "status": "QUEUED"}`.
- `POST /api/v1/executions` — authority `SOLUTION_EXECUTE`, same body and
  202 shape (`executionId` field name: keep `submissionId` for both — one
  table, one id concept; document in RUNBOOK).
- `GET /api/v1/submissions/{id}` and `GET /api/v1/executions/{id}` — own
  rows only, foreign/unknown id → **404**. Response when COMPLETED:
  `{"submissionId","problemId","language","mode","status","verdict",`
  `"visibleTests":[{"id","passed","actualOutput","expectedOutput"}],`
  `"message","executionTimeMs","createdAt","completedAt"}`; when QUEUED/
  RUNNING the result fields are null/absent. `visibleTests` contains
  **visible cases only** (D6). `verdict` values per ADR-010 §6.
- `GET /api/v1/submissions?problemId=&page=&size=` — the caller's own
  submissions, newest first, flat pagination envelope exactly like the
  learning catalog (`totalElements/page/size/totalPages/content`), default
  size 20, max 100; `problemId` optional filter.
- Status codes: 400 validation, 401 unauthenticated (gateway + resource
  server), 403 missing authority, 404 foreign/unknown id, 422 problem has
  no PUBLISHED content or the judging fetch fails (fail-closed, message
  must not leak internals).

### D3 — Worker pipeline (closes F4a)

Worker profile (`@Profile("worker")` beans + config): a `SmartLifecycle`
poller (fixed delay ~1s, config key
`leetcode150.execution.poll-interval`, default 1s) that:

1. Startup recovery: `UPDATE execution.submission SET status='QUEUED',
   started_at=NULL WHERE status='RUNNING'` (single worker instance owns the
   queue — ADR-010 §2), then a preflight: ping the Docker daemon and check
   the sandbox image exists (`leetcode150.execution.sandbox-image` from
   Vault config); on failure log the precise cause and **exit non-zero**
   (loud, not silent — F4a's "exits 0" must never recur).
2. Claim a batch (`FOR UPDATE SKIP LOCKED`, limit ~4, config
   `batch-size`): set `status='RUNNING'`, `started_at=now()`.
3. Per row: set MDC `correlationId` from the stored row (generate + persist
   a fresh UUID at enqueue time if absent — the API always stores it);
   fetch judging content (D4); build the sandbox run (D5); map the outcome
   to a verdict (D6); persist `COMPLETED` + verdict + `visible_results` +
   `message` + `executionTimeMs` + `completed_at` **and insert the
   `SubmissionCompletedEvent` outbox row in the same transaction** (payload
   JSON must include `correlationId` — the relay extracts it). Any
   infrastructure failure (daemon error, content fetch failure after
   retries) → `status='FAILED'` + `message`; no outbox row.
4. Clear MDC per row; one request-scoped INFO log line per processed
   submission (`Processed submission ... mode=... verdict=...`, P2.5/P3
   precedent); custom counter `leetcode150.execution.submissions` tagged
   `verdict` (+ `mode`).
5. Graceful shutdown: stop claiming, let the in-flight row finish or
   revert it to `QUEUED`, exit 0. The API side (no worker profile) never
   touches the Docker client.

The relay runs in both containers (config-gated, SKIP LOCKED-safe); the
worker writes the rows, either instance publishes.

### D4 — Judging content: learning-internal endpoint + execution client

Learning side:
- `GET /internal/v1/problems/{problemId}/judging` →
  `{"problemId","slug","entryMethod","testCases":[{"id","input",
  "expectedOutput","hidden"}]}` — ALL cases, hidden flagged. 404 when the
  problem has no PUBLISHED content. `entryMethod` = camelCase of the slug
  (`two-sum` → `twoSum`).
- Wiring: copy the user-rbac pattern — `ServiceTokenFilter` (learning's
  `internal` package) + `config-repo/learning.yaml` gains
  `leetcode150.security.permit-paths: [/internal/v1/**]`. Public API
  behaviour untouched.

Execution side (`LearningJudgingClient`): the `UserRoleClient` template
exactly — constructor-injected `RestClient`, `SimpleClientHttpRequestFactory`
(2s/3s), `CorrelationIdClientHttpRequestInterceptor`, `X-Service-Token`
from `leetcode150.service.token`, circuit breaker, fail-closed. Base URL
from `leetcode150.services.learning.base-url` (default
`http://localhost:8083`). Verify tracing continuity across the call (F9 was
a carried finding on the identity→rbac call — do not silently replicate a
discontinuity; if Boot's RestClient instrumentation does not continue the
trace here, note it in the Reply as a finding, don't fix common libs).

Vault: `init-secrets.sh` — `secret/execution` gains
`spring.datasource.username/password` (keep the existing sandbox-image key —
`vault kv put` overwrites the whole secret) + `leetcode150.service.token`;
`secret/learning` gains `leetcode150.service.token`. Re-seeding on the
running dev Vault must be idempotent (RUNBOOK: the re-seed command).

### D5 — Sandbox image + runner (fill `sandbox-image/`)

- `sandbox-image/Dockerfile`: multi-stage; build stage compiles the harness
  (`TestHarness.java`) against a Jackson jar fetched from Maven Central
  (build-time network is fine); runtime stage `eclipse-temurin:25-jdk-alpine`
  (full JDK — `javac` required; alpine keeps it small and has busybox
  `tar`/`sh`), dedicated non-root user (e.g. uid 10001), harness classes +
  jar baked under `/opt/runner`. Build/tag:
  `docker build -t leetcode150/execution-sandbox:latest sandbox-image/`
  (RUNBOOK step; the name matches the Vault-seeded config key — CI does NOT
  build it; the worker preflight fails loudly if it is missing).
- Transfer protocol (ADR-010 §3): worker creates the container from the
  image with the hardening flag set, then pushes files via exec stdin:
  `/work/Solution.java` (user code), `/work/tests-visible.json` and
  `/work/tests-hidden.json` (SUBMIT mode only; RUN mode writes only the
  visible file), each `{"entryMethod","cases":[{"id","input",
  "expectedOutput"}]}`. Then exec: `javac -parameters -d /work/classes
  /work/Solution.java` → `java -cp /work/classes:/opt/runner/classes:<jackson-jars>
  TestHarness /work/tests-visible.json[ /work/tests-hidden.json]` with
  working dir `/work`; the harness writes `/work/result.json` and prints it
  to stdout. Collect exit code + stdout; `docker rm -f` the container in a
  `finally` (ephemeral, no residue).
- Hardening flags (identical on every platform — plan Risks):
  `NetworkConfig-none`, `User` = the image's non-root uid, `ReadRootfs=true`
  + tmpfs mounts for `/work` (size ~64m) and `/tmp` (~16m), `CapDrop=ALL`,
  `SecurityOpt=no-new-privileges`, `Memory=<max-memory-mb>m` +
  `MemorySwap` equal (no swap escape), `CpuShares`/`NanoCpus`=1.0,
  `PidsLimit=<max-pids>`. Wall-clock: the whole run (extract+compile+test)
  is killed at `leetcode150.execution.timeout` for the test phase; add
  config keys to `config-repo/execution.yaml`: `compile-timeout: 15s` and
  `max-pids: 64` (keep `timeout: 5s`, `max-memory-mb: 256`;
  `max-cpu-seconds` stays as documentation unless you implement a CPU-time
  check — say which you did in the Reply).
- Harness (`TestHarness.java`, baked into the image): loads the tests file
  (Jackson), instantiates `Solution` reflectively, finds `entryMethod`,
  binds parameters **by name** from each case's `input` JSON object
  (requires `-parameters`), invokes, compares actual vs `expectedOutput`
  with semantic deep equality (numbers via `BigDecimal.compareTo`, arrays
  element-wise in order, objects key-wise). Per-case result:
  `{id, passed, actualOutput}` for visible cases; for hidden cases ONLY
  `{passed}` — no id, no values. Final line: one JSON object
  `{"visiblePassed":n,"visibleTotal":n,"hiddenAllPassed":bool,
  "compileOk":true}`-style aggregate; uncaught exceptions → non-zero exit +
  stderr (worker maps to RUNTIME_ERROR). Keep it dependency-light and
  deterministic.
- User-code contract (document in RUNBOOK + brief reply): submissions must
  define `class Solution` (filename `Solution.java` is imposed by the
  transfer step); entry method = D4's `entryMethod`; public methods only
  are considered.

### D6 — Verdicts, fail-fast order, hidden-test containment

- Order: compile → visible tests → (SUBMIT mode only, and only if all
  visible passed) hidden tests. First failure decides the verdict; later
  phases are skipped.
- Mapping: `javac` non-zero → `COMPILE_ERROR` (message: sanitized compiler
  output, truncated ~2000 chars — it is the user's own code, no hidden
  data can appear there). Test-phase wall-clock exceeded →
  `TIME_LIMIT_EXCEEDED`. Exit 137 / OOM-kill → `RUNTIME_ERROR` (message
  "memory limit exceeded"). Harness non-zero without timeout →
  `RUNTIME_ERROR` (message: exception line from stderr, truncated). All
  selected cases passed → `ACCEPTED`. Any case failed → `WRONG_ANSWER`.
- Containment (gate AC3): the API response's `visibleTests` carries
  **visible cases only** — hidden ids/inputs/expected values never appear
  in any HTTP response, log line, or metric. When hidden tests fail, the
  `message` is a fixed string (e.g. "One or more hidden test cases failed")
  with **no counts and no ids**. RUN-mode responses are structurally
  identical (their `verdict` simply never reflects hidden tests).
- `visible_results` (JSONB) stores exactly what the API may return.

### D7 — Progress: consumer + state/streak/bookmarks/notes

- Pom: add `common-events` (brings spring-kafka) + test-scope
  `testcontainers-kafka`. Config: `config-repo/progress.yaml` gains
  `spring.kafka` consumer settings (bootstrap `${KAFKA_BOOTSTRAP_SERVERS:kafka:9092}`,
  String deserializers, group `progress-submission-consumer`) — the listener
  itself is a `@KafkaListener(topics = EventTopics.SUBMISSION_EVENTS)` bean
  (manual ack is unnecessary: dedupe makes redelivery safe).
- Consumer flow per record: extract W3C `traceparent` from headers via
  `W3CTraceContextPropagator.extract` and continue the trace in a
  `consume submission-events` span (mirror the relay's producer-span
  style); put payload `correlationId` into MDC for the handling logs;
  **dedupe**: `INSERT INTO progress.consumer_dedup (event_id) ... ON
  CONFLICT DO NOTHING` — if no row inserted, skip (already processed) —
  in the SAME transaction as the state updates below.
- Semantics (ADR-010 §7): deserialize `SubmissionCompletedEvent` (common
  contract, used as-is). `attempts += 1` on every event (upsert
  `user_problem_state`, status ATTEMPTED→SOLVED transitions per accepted).
  On `verdict == "ACCEPTED"`: `accepted_count += 1`; first solve sets
  `solved_at` + status SOLVED; streak per `leetcode150.progress.streak-timezone`
  (UTC): today == `last_active_date` → no-op; == yesterday → `current_streak
  += 1`; else → `current_streak = 1`; `longest_streak = max(longest,
  current)`; `last_active_date = today`; `last_submitted_at = occurredAt`.
  `topic_mastery` untouched (dormant). Progress publishes NO events in P4.
- Migration `V3__bookmarks_notes.sql`:
  `progress.bookmark (user_id UUID, problem_id UUID, created_at, PK
  (user_id, problem_id))`; `progress.note (id UUID PK, user_id UUID NOT
  NULL, problem_id UUID NOT NULL, body TEXT NOT NULL CHECK (char_length
  (body) BETWEEN 1 AND 4000), created_at, updated_at)` + index
  `(user_id, problem_id)`; `progress.consumer_dedup (event_id UUID PK,
  processed_at TIMESTAMPTZ NOT NULL DEFAULT now())`. Remote IDs only, no
  cross-DB FKs.
- API (all `@PreAuthorize("hasAuthority('PROBLEM_VIEW')")`, owner-scoped —
  foreign/unknown ids → 404, no RBAC migration):
  - `GET /api/v1/progress/summary` → `{"solvedCount","attemptedCount",
    "currentStreak","longestStreak","lastActiveDate"}` (own aggregates +
    streak row).
  - `GET /api/v1/progress/{problemId}` → `{"problemId","status","attempts",
    "acceptedCount","solvedAt","lastSubmittedAt","bookmarked"}` (defaults
    when never attempted: status null/ATTEMPTED per your model — document).
  - `POST /api/v1/progress/{problemId}/bookmark` → 200
    `{"problemId","bookmarked":true}` (idempotent upsert);
    `DELETE .../bookmark` → 204 (idempotent).
  - `GET /api/v1/progress/{problemId}/notes` → own notes, oldest first;
    `POST .../notes` body `{"body":"..."}` (`@NotBlank @Size(max=4000)`)
    → 201; `PUT /api/v1/progress/notes/{noteId}` → 200;
    `DELETE /api/v1/progress/notes/{noteId}` → 204. (Literal `summary`/
    `notes` segments never collide with the `{problemId}` UUID variable —
    verify with a test.)

### D8 — Compose, RUNBOOK, CHECKLIST hygiene

- `deploy/docker-compose.yml`: add the Docker socket mount
  (`/var/run/docker.sock:/var/run/docker.sock`) to **`execution-worker`
  only** — a comment must state why (ADR-010 §3) and that the API container
  deliberately stays socket-free.
- RUNBOOK (operator-facing, same commit): sandbox image build step; manual
  `CREATE DATABASE ldb_execution` for existing volumes; Vault re-seed
  command; worker profile explanation + F4a closure note; the user-code
  contract (class Solution / entry method); submission/run probes incl.
  the poll loop; Windows-vs-Linux sandbox note (ADR-010 Consequences).
- CHECKLIST: tracker row P4 → `in-progress` then `replied` (lifecycle);
  do NOT tick the Phase 4 box and do NOT write a gate verdict (Supervisor
  grades at the gate — P3 precedent).

## Requirements (industry standard)

Per `.kilo/agent/implementer.md` non-negotiables — constructor injection
only; no TODOs/stubs; secrets via Vault only (the new tokens/creds);
`X-Correlation-Id` on every inbound request AND every outbound call
(the learning client uses the common-web interceptor; the worker stamps
stored correlation ids into events + logs); OTel from the common libs;
remote IDs only (no cross-DB FKs/reads); every RestClient call
constructor-injected with explicit timeouts + circuit breaker; Bean
Validation on all external inputs; structured JSON logs; **contract tests
for the new inter-service payload** (judging endpoint ↔ client: shape
assertions on both sides). F4b lesson: `spring-boot-flyway` is mandatory
for execution. F12 standing rule: every new migration file replays clean
against a throwaway Postgres before you reply.

## Acceptance criteria (testable)

Plan gate mapping: AC1+AC2 = correct/wrong/TLE/compile-error + sandbox
security suite; AC3 = hidden tests never leak; AC4 = persistence + outbox;
AC5 = progress updates on solve; AC6–AC8 = API/security/delivery.

- **AC1 — Judging pipeline verdicts.** For Two Sum via the real sandbox:
  the optimized hashmap solution → `ACCEPTED`; an incorrect solution
  (e.g. returns wrong positions) → `WRONG_ANSWER`; an infinite loop
  (`while(true){}` after a valid compile) → `TIME_LIMIT_EXCEEDED`; a syntax
  error → `COMPILE_ERROR`; a runtime exception (e.g. `nums[10]`) →
  `RUNTIME_ERROR`. Evidence: integration tests (tagged `integration`,
  real daemon via the production runner component) + live probes pasted
  in the Reply (each with submissionId + final verdict).
- **AC2 — Sandbox security suite.** Four containment tests against the
  real daemon using the production sandbox runner: (a) network egress
  attempt (`new Socket("example.com",80)` / `wget`) fails inside the
  sandbox; (b) memory bomb (allocate past `max-memory-mb`) is OOM-killed —
  verdict `RUNTIME_ERROR`, host + stack stay healthy; (c) file write
  outside `/work`+tmpfs (e.g. `/etc/x`, `/opt/x`) is denied; (d) fork bomb
  (`while(true) new ProcessBuilder("sh","-c",":"){start()}` — keep it
  bounded in the test) is contained by `--pids-limit`, host stays healthy.
  Every test asserts the container is removed afterwards. Evidence: test
  names + raw output.
- **AC3 — Hidden tests never leak.** (a) SUBMIT-mode response for a
  solution passing all visible but failing a hidden case: verdict
  `WRONG_ANSWER`, `message` fixed string, and the full response JSON
  contains none of `tc-hidden-1`, `tc-hidden-2`, their inputs, or their
  expected values (assert programmatically in an integration test over the
  serialized response). (b) RUN mode never receives hidden cases (assert
  the tests file written for RUN mode + response shape). (c) Live probe:
  the failing-hidden submission's response greps clean for hidden ids/
  values. (d) Log lines for judged submissions contain no hidden-case
  data.
- **AC4 — Persistence + outbox → `submission-events`.** Submission rows
  persist (status transitions, verdict, visible_results, correlation_id);
  the relay publishes one `submission.completed` event per COMPLETED
  submission to `submission-events` with the W3C `traceparent` header and
  `correlationId` in the payload (integration test mirroring
  `OutboxRelayIntegrationTest`: real Kafka container, raw consumer
  asserts header + payload); FAILED rows publish nothing; contract tests
  pin the judging payload shape on both sides.
- **AC5 — Progress updates on solve.** Live E2E: submit a correct Two Sum
  solution → poll to COMPLETED → within seconds `GET /api/v1/progress/summary`
  shows `solvedCount=1`, `currentStreak=1`, `longestStreak=1`, and
  `GET /api/v1/progress/{twoSumId}` shows SOLVED + attempts/accepted
  counters. Integration tests: dedupe replay (same eventId twice → state
  changes once); streak day-boundary logic (same-day no-op, yesterday +1,
  gap reset, longest tracking) as unit tests; traceparent continuation
  asserted (consumer span joins the producer trace).
- **AC6 — API semantics + security negatives.** 202+poll contract for
  both endpoints; 404 on foreign/unknown ids (submissions, notes,
  bookmark); 400 on bad language/blank/oversized code; 401 unauthenticated
  (live probe through the gateway); 403 for a user lacking
  `SOLUTION_SUBMIT`/`SOLUTION_EXECUTE` (integration test — follow the
  existing integration auth pattern; ADMIN-role token is the natural
  negative); 422 when the problem has no PUBLISHED content; pagination
  envelope on the list endpoint; internal judging endpoint rejects a
  missing/wrong `X-Service-Token` with 401 (integration test) and is not
  reachable through the gateway (live probe: 404/401 from :8080).
- **AC7 — Bookmarks + notes.** Full CRUD per D7 with owner scoping;
  validation (blank/oversized body → 400); idempotent bookmark upsert/
  delete; unit + integration coverage; route-collision test (`summary`,
  `notes` literals vs `{problemId}`).
- **AC8 — Delivery, hygiene, migrations (F12).** Full reactor unit suite
  green + integration suite green (counts pasted; baseline was 111 unit +
  51 integration — state the new totals); F12 replay of EVERY migration
  file owned by this phase against a throwaway `postgres:17-alpine`
  (`ON_ERROR_STOP=1`): execution V1–V2 + progress V1–V3 (5 files) CLEAN,
  with sanity counts (submission table queryable; bookmark/note/dedup
  tables exist); hygiene greps clean (no TODO/stub markers, no plaintext
  secrets beyond the documented dev defaults); `helm template` renders all
  10 charts; compose stack healthy with **`execution-worker` Running**
  (F4a closed — paste `docker compose ps` + worker log lines) and the
  preflight fail-fast demonstrated once (e.g. temporarily point the image
  config at a nonexistent tag in a throwaway run, paste the loud error,
  restore); CHECKLIST + RUNBOOK updated in the same commit; no phase box
  ticked; **no push to origin** (Supervisor pushes at the gate).

## Verification commands (run all; paste raw output into the reply)

Windows PowerShell 5.1 host; `curl.exe`, quoted `-D` args, no `&&`
chains; JSON via temp files under `$env:TEMP\opencode\`.

```powershell
# 1. Full reactor unit suite (expect BUILD SUCCESS; paste totals)
mvn.cmd -B -ntp test

# 2. Integration suite (Docker required; expect BUILD SUCCESS)
mvn.cmd -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"

# 3. F12 migration replay — throwaway Postgres, every file this phase owns
docker run -d --name p4-replay -e POSTGRES_PASSWORD=postgres -p 127.0.0.1:55432:5432 postgres:17-alpine
Start-Sleep -Seconds 8
$files = @(
  "services/execution/src/main/resources/db/migration/V1__execution_baseline.sql",
  "services/execution/src/main/resources/db/migration/V2__outbox_events.sql",
  "services/progress/src/main/resources/db/migration/V1__progress_baseline.sql",
  "services/progress/src/main/resources/db/migration/V2__outbox_events.sql",
  "services/progress/src/main/resources/db/migration/V3__bookmarks_notes.sql"
)
foreach ($f in $files) {
  docker cp $f p4-replay:/tmp/$(Split-Path $f -Leaf)
  docker exec -e PGPASSWORD=postgres p4-replay psql -U postgres -v ON_ERROR_STOP=1 -f "/tmp/$(Split-Path $f -Leaf)"
  if ($LASTEXITCODE -ne 0) { "REPLAY FAIL: $f"; break } else { "REPLAY CLEAN: $f" }
}
docker exec -e PGPASSWORD=postgres p4-replay psql -U postgres -c "SELECT count(*) FROM execution.submission;" -c "SELECT count(*) FROM progress.note;"
docker rm -f p4-replay

# 4. Sandbox image build (RUNBOOK step — do this before the stack rebuild)
docker build -t leetcode150/execution-sandbox:latest sandbox-image/

# 5.ldb_execution for the existing dev volume (idempotent guard) + Vault re-seed
docker compose -f deploy/docker-compose.yml exec -T postgres psql -U postgres -tc "SELECT 1 FROM pg_database WHERE datname='ldb_execution'" | Select-String -Quiet
docker compose -f deploy/docker-compose.yml exec -T postgres psql -U postgres -c "CREATE DATABASE ldb_execution;"
# Vault: follow the RUNBOOK re-seed procedure (init-secrets.sh is idempotent
# KV puts); verify afterwards:
docker compose -f deploy/docker-compose.yml exec -T vault sh -c "vault kv get -field=leetcode150.service.token secret/execution"

# 6. Rebuild + restart the touched services (compose builds from source)
docker compose -f deploy/docker-compose.yml --profile full up -d --build learning execution execution-worker progress
docker compose -f deploy/docker-compose.yml ps  # execution-worker must show Running (F4a)

# 7. Live probes (login as the bootstrap admin — SUPER_ADMIN has both
#    SOLUTION_* authorities; use temp files for JSON bodies):
$login = curl.exe -s -X POST http://localhost:8080/api/v1/auth/login -H "Content-Type: application/json" -d '{\"email\": \"admin@leetcode150.dev\", \"password\": \"Dev-Bootstrap-Admin-2026!\"}' | ConvertFrom-Json
$tok = $login.accessToken
# ... submission probes: POST correct/wrong/loop/syntax/runtime solutions,
#     poll GET /api/v1/submissions/{id} until COMPLETED, print verdicts;
#     hidden-leak grep on the failing-hidden response; progress summary +
#     state; bookmark/note CRUD; 401 unauthenticated; gateway probe of the
#     internal path (expect 404/401). Paste the full probe script + output.

# 8. Helm (all 10 charts must render)
Get-ChildItem deploy/helm -Directory | Where-Object { $_.Name -ne "library-chart" } | ForEach-Object { helm template $_.Name "deploy/helm/$($_.Name)" *> $null; "$($_.Name): exit $LASTEXITCODE" }

# 9. Hygiene
git grep -n "TODO\|FIXME\|XXX" -- services/execution services/progress sandbox-image
git grep -n "password\s*=\s*\"" -- services/execution services/progress
```

## Supervisor revision 1 (2026-12-20) — context-limit split

The first Implementer session (started at this brief's issuance) died on
the harness context ceiling (accumulated prompt 124.6k tokens + 8k max
output > 131k limit; requests are never truncated) after producing:

- commit `e6fc54a` (local only, unpushed): CHECKLIST P4 tracker row
  `issued → in-progress`;
- uncommitted working-tree WIP: the execution API skeleton (pom +
  application.yml + `api/` DTOs + `internal/` domain/client classes +
  migrations V1–V2 — full inventory and review items in the P4a brief
  § Inherited state).

No worker code, sandbox image, learning judging endpoint, progress
changes, tests, live probes, or Reply were produced. The phase is split
into **P4a (execution core)** and **P4b (progress)** per the plan's
phase-slice allowance; decisions D1–D8 in this file are unchanged and
bind both slices. Gate structure: P4a receives an interim gate verdict
in its own brief (§ Gate verdict); the **Phase 4 acceptance verdict is
recorded in this file** after P4b's gate. D8's CHECKLIST instruction is
superseded: slice rows P4a/P4b carry the lifecycle; the P4 row records
the phase verdict at the end.

**Revision 2 (same day):** the P4a session also died on the context
ceiling (123.3k + 8k > 131k) — far later, after completing the slice's
code (uncommitted: execution API + worker + tests, learning judging
endpoint + tests, sandbox image built locally, deploy/config changes;
no Reply, no commit; AC2 live-containment tests missing). Remainder
split: a finish-and-verify Implementer session (unit/integration/F12/
AC2 tests/docs/commit, file-redirected evidence protocol), then the
Supervisor gate executes the stack rebuild + live probes + independent
re-runs + verdict. See the P4a brief § Supervisor revision 2.

**Park (same day, after revision 2):** the phase was parked at commit
`3bf060d` (tree clean, pushed): P4a code complete (FIX 1–7 incl.
base64-via-exec sandbox transfer), Reply appended (unit 153 green
full-reactor; integration evidence module-level), full-reactor
integration interrupted at park (partial logs preserved). Park
incident: the park order was misrouted to the dead first session,
which executed it against the shared tree in parallel with the
revision-2 worker (duplicate Reply appended + removed; worker's
evidence JVMs killed; a stop order then ended the worker). Resuming
Supervisor: run the P4a interim gate per § revision 2 (stack rebuild,
`ldb_execution` + Vault re-seed, live probes incl. hidden-leak grep +
preflight fail-fast, independent full-suite re-runs, F12 spot re-run,
scope review of FIX 1–7, docker-java literal-pin hygiene finding
(F10/F13 line), F9-class trace note), then the P4b session.

## Phase 4 acceptance verdict (2026-12-27, Supervisor) - **PASS-WITH-FINDINGS**

Phase 4 was delivered and gated in four steps: P4a (execution core, gate
PASS-WITH-FINDINGS on `15d8442`), then P4b re-sliced by user direction
into 3 units - unit 1 (consumer/dedupe/streaks/read API, gate PASS on
`abe4d96`), unit 2 (AC7 bookmark/note CRUD, gate PASS on `e9d4e93`),
unit 3 (slice-gate polish, Supervisor-run verification-only, no feature
code - this section). All evidence below was re-run independently by
the Supervisor; unit verdicts live in the slice briefs.

### Unit 3 evidence (2026-12-27; logs under `C:\Users\Home\AppData\Local\Temp\opencode\p4-u3-gate\`)

- **Helm (AC8):** 10/10 charts render - 9 app charts + library-chart,
  all exit 0 (`helm.txt`).
- **F12 (AC8), full phase set on a fresh throwaway `postgres:17-alpine`:**
  execution V1-V2 + progress V1-V3 = **5/5 files CLEAN** with
  `ON_ERROR_STOP=1` and schemas pre-created; sanity:
  `execution.submission`=0, `progress.note`=0, tables present in both
  schemas; container removed (`f12-replay.ps1`).
- **Hygiene (AC8):** 0 TODO/FIXME/XXX and 0 plaintext-password hits
  across `services/execution`, `services/progress`, `sandbox-image`.
- **Compose (AC8):** execution healthy, **execution-worker running**
  (F4a closed), progress/kafka/postgres/gateway healthy; worker +
  outbox-relay logs ECS-structured with correlationId.
- **Live probe matrix (fresh FREE_USER through gateway :8080;
  `matrix-transcript.txt`, `run-probe.ps1`):**
  - **AC1** five verdicts, each with submissionId: correct hashmap ->
    ACCEPTED (`6da825be`); swapped index pairs -> WRONG_ANSWER
    (`8f0ef46f`); `while(true)` with reachable break ->
    TIME_LIMIT_EXCEEDED (`4ebf65b4`, "Execution exceeded the time
    limit"); syntax error -> COMPILE_ERROR (`e2b25c97`, javac message);
    `nums[10]` -> RUNTIME_ERROR (`9ad92c0f`, "Test case tc-visible-1
    threw an exception").
  - **AC3** visible-pass/hidden-fail solution -> WRONG_ANSWER + fixed
    message "One or more hidden test cases failed"; response grep:
    `tc-hidden`=0, hidden inputs=0, hidden expected values absent
    (visibleTests exposes only tc-visible ids/outputs). RUN mode:
    `POST /api/v1/executions` -> **202** `{submissionId, QUEUED}` ->
    COMPLETED/ACCEPTED with `mode=RUN`, tc-hidden grep=0, 3 visible
    results only. (403 + `X-Service-Token` negatives + hidden-data log
    asserts: integration tests, green.)
  - **AC4** outbox parity: **21 submissions = 21 PUBLISHED, 0 other
    statuses**; topic tail record carries a live `traceparent:00-...`
    header; progress `consumer_dedup`=13 = every consumed event.
  - **AC5** summary zeros -> `{solvedCount:1, attemptedCount:1,
    currentStreak:1, longestStreak:1, lastActiveDate:"2026-12-28"}`;
    per-problem SOLVED attempts=7 accepted=2. Dedupe replay, streak
    day-boundary units, traceparent continuation: unit 1/2 gate
    evidence (live replay -> `Skipped duplicate` + Tempo trace with two
    consume spans at the unit-2 gate).
  - **AC6** no-token 401; bad language / blank / 200k-char code ->
    400 x3; unknown submission 404; content-less published problem
    (merge-sorted-array) -> **422**; gateway probe of
    `/internal/v1/problems/{id}/judging` -> **401**; pagination
    envelope `content,page,size,totalElements,totalPages`.
  - **AC7** compact re-run: bookmark POST 200 / DELETE 204; note
    create 201 / list 1 / delete 204 (full evidence: unit-2 gate).
  - **AC2** `SandboxContainmentIntegrationTest`:
    networkEgressIsBlockedInsideTheSandbox,
    memoryBombIsContainedByTheMemoryLimit,
    fileWriteOutsideWorkIsDenied, forkBombIsStoppedByThePidsLimit
    (+ no-container-residue / host-health asserts) - green in the
    unit-2-gate full-reactor IT re-run.
- **Suites (AC8, fresh at the unit-2 gate; code unchanged since
  `e9d4e93`):** full-reactor unit **164/164**; full-reactor
  integration **102/102** (AC8 baseline was 111 unit + 51 integration;
  new totals stated). Progress module IT 24/24 + common-events 2/2.
- **Fail-fast (AC8):** demonstrated once at the P4a gate (nonexistent
  image tag -> loud preflight error, exit 1; restored) - AC requires one
  demonstration; not repeated.
- **Supervisor script bugs during unit 3 (documented; no product
  defects):** the matrix script polled `/api/v1/executions/{executionId}`
  but RUN returns `submissionId` like SUBMIT (fixed, re-probed green);
  the verdict-expectation echo printed the hashtable type instead of the
  field value (cosmetic; the verdicts themselves were correct).

### Ledger after Phase 4

- Closed during the phase: F4a (worker lifecycle), F8/F18 (gateway
  correlation header), F14/F16/F17 (P4a revisions 3-5).
- Extended: F9 (execution->learning trace note; non-blocking).
- **Open, non-blocking: F15** (`docker-java` 3.7.1 literal pin) -
  carries into Phase 8 (hardening / dependency scanning).
- No new findings from P4b units 1-3.

**Phase 4 verdict: PASS-WITH-FINDINGS** (all AC1-AC8 verified; single
carried non-blocking finding F15). CHECKLIST Phase 4 box ticked; resume
point -> Phase 5 (Frontend) brief issuance.

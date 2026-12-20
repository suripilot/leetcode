# ADR-010: Phase 4 execution architecture — submission DB, socket-driven sandbox, internal judging content

## Status

Accepted (2026-12-20, by Supervisor at P4 brief issuance)

## Context

The workflow plan's Phase 4 requires: execution API + worker; sandbox image
(Java 25, non-root, `--network=none`, CPU/mem/pids/time limits); compile →
visible tests → hidden tests; submission persistence; outbox →
`submission-events`; progress tracking/streaks/bookmarks/notes consumers.

Three pre-existing facts constrain the design:

1. **ADR-004 § Consequences** documents the execution service as "publishes
   directly (no database) and is the documented exception" to the
   transactional-outbox pattern. The plan's "submission persistence; outbox →
   `submission-events`" directly contradicts that exception. The plan is the
   authoritative deliverable; the ADR-004 exception predates any execution
   implementation and must be superseded rather than honoured.
2. **Compose already anticipates the worker split**: the `execution-worker`
   service runs the same image as `execution` with
   `--spring.profiles.active=worker --spring.main.web-application-type=none`.
   It currently exits 0 immediately (finding F4a) because no worker code
   exists. The Docker socket mount in compose belongs to promtail, not to
   execution — sandbox daemon access is therefore an open design decision.
3. **The public problem API strips hidden test cases** (P3, decision D3:
   `HiddenTestCaseStripper`, 3 visible / 2 hidden for Two Sum). Judging needs
   the hidden cases; they must reach the executor without ever passing through
   the gateway or any public response.

The monolith snapshot (`a521572`) contains only skeletons for
`execution-worker`, `platform-execution`, and `platform-progress` — there is
no prior implementation to recover.

## Decision

1. **Execution owns `ldb_execution`.** `init-databases.sql` gains
   `CREATE DATABASE ldb_execution;` (fresh volumes only — existing dev
   volumes need the manual `CREATE DATABASE` step documented in the RUNBOOK).
   Flyway owns the schema: `V1__execution_baseline.sql` (the `submission`
   table, single table with a `mode` column `RUN | SUBMIT`) and
   `V2__outbox_events.sql` (`execution.outbox_event`, mirroring the
   identity/learning/progress DDL exactly, including the partial
   `idx_outbox_pending` index). **ADR-004 § Consequences' sentence "The
   execution service publishes directly (no database) and is the documented
   exception" is superseded**: execution becomes a transactional-outbox
   producer like every other service. Topic provisioning is unchanged
   (dev auto-create materialises `submission-events` on first publish).

2. **Worker model.** One jar/image, two run shapes (as compose already
   encodes): the `execution` web service owns the HTTP API (enqueue +
   status), and the `execution-worker` container (worker Spring profile,
   web application type none) owns the judging loop: claim `QUEUED` rows →
   fetch judging content → run the sandbox → persist verdict → write the
   outbox row in the same transaction. The worker profile also enables the
   Docker client beans. The worker keeps the JVM alive through a
   `SmartLifecycle` poller (closing F4a: the container must show `Running`,
   not `Exited(0)`), performs a startup recovery pass (`RUNNING` rows reset
   to `QUEUED` — a single worker instance owns the queue), and shuts down
   gracefully on SIGTERM. A preflight check fails fast with a clear error
   (non-zero exit) when the Docker daemon is unreachable or the sandbox
   image is absent.

3. **Sandbox: ephemeral containers from a dedicated image, driven over the
   Docker socket mounted into the worker only.** The API container never
   sees the socket. Image `leetcode150/execution-sandbox:latest` (the name
   is already pre-seeded in Vault under `secret/execution` →
   `leetcode150.execution.sandbox-image`), built from the repo-root
   `sandbox-image/` directory: JDK 25 base (full JDK — `javac` is required),
   non-root user, the test harness baked in at image build time. Every run
   container is created with the identical hardening flag set on **every
   platform** (plan Risks: Windows Docker Desktop vs Linux deltas must not
   change the limits): `--network=none`, non-root `USER`, `--read-only`
   rootfs with `--tmpfs` only for the work directory, `--cap-drop=ALL`,
   `--security-opt=no-new-privileges`, `--memory` + `--memory-swap` (config
   `leetcode150.execution.max-memory-mb`), `--cpus`, `--pids-limit` (new
   config key `max-pids`), and a wall-clock kill at
   `leetcode150.execution.timeout`. Source and test files cross into the
   container via `docker exec` stdin (`cat > /work/...`) — no bind mounts,
   no host paths, no shared volumes (which would risk cross-submission
   reads); the container is removed after every run. Client: `docker-java`
   (`docker-java-api` + `docker-java-transport-zerodep`), a literal version
   pin — the same dependency-hygiene class as F10/F13, registered as a
   finding at the gate rather than hidden.

4. **Judging content flows through a new learning-internal API.** Learning
   exposes `GET /internal/v1/problems/{problemId}/judging` returning slug,
   entry method, and ALL test cases (hidden flagged). It is permitted at the
   filter-chain level via `leetcode150.security.permit-paths` (the exact
   user-rbac mechanism) and guarded by a `ServiceTokenFilter` copy of the
   user-rbac pattern (`X-Service-Token`, constant-time compare, fail-closed).
   The shared token is seeded into `secret/learning` and `secret/execution`
   by `init-secrets.sh` (Vault re-seed is idempotent). Execution calls it
   with the established `UserRoleClient` pattern: constructor-injected
   `RestClient`, explicit timeouts, correlation-ID interceptor, circuit
   breaker, fail-closed. The public catalog APIs and the hidden-test
   stripper are untouched; the gateway never routes `/internal/**`.

5. **Harness conventions.** User code must define `class Solution`; the
   entry method is `camelCase(problem.slug)` (Two Sum → `twoSum`); method
   parameters bind by name from the test case's `input` JSON object (user
   code compiled with `javac -parameters`); actual vs `expectedOutput` is a
   semantic deep-equality comparison. Hidden-test results (ids, inputs,
   expected values, counts) never leave the sandbox: the in-sandbox result
   file carries per-visible-test detail plus a single aggregate flag for
   hidden tests, and the API layer strips even the aggregate.

6. **Verdicts and lifecycle.** `ACCEPTED`, `WRONG_ANSWER`, `COMPILE_ERROR`,
   `TIME_LIMIT_EXCEEDED`, `RUNTIME_ERROR` (includes OOM-kill and uncaught
   exceptions). Submission status: `QUEUED → RUNNING → COMPLETED | FAILED`
   (FAILED = infrastructure error, deliberately not a verdict). Fail-fast
   order: compile → visible tests → hidden tests; `SUBMIT` mode runs hidden
   tests only when all visible pass, `RUN` mode never requests or runs them.
   Every `COMPLETED` submission (any verdict) publishes a
   `SubmissionCompletedEvent` through the outbox — the record in
   common-events is used as-is; no shared-library change.

7. **Progress consumes `submission-events` — the platform's first Kafka
   consumer.** Dedupe by `eventId` (new `progress.consumer_dedup` table,
   insert-if-absent in the same transaction as the state update — ADR-004's
   idempotency rule); extract the W3C `traceparent` header to continue the
   producer's trace; take `correlationId` from the payload into MDC for the
   handling logs. Semantics: `attempts` increments on every event;
   `accepted_count`, `solved_at`, and the UTC-date streak (config
   `leetcode150.progress.streak-timezone`) update only on `ACCEPTED`
   (same-day no-op, yesterday +1, otherwise reset to 1; `longest_streak`
   tracks the max). `topic_mastery` stays dormant (the plan's Phase 4 line
   names tracking/streaks/bookmarks/notes, not mastery) and progress does
   NOT publish `progress-events` in P4 (Phase 6 wires consumers). Bookmarks
   and notes are new `progress` tables (V3) with owner-scoped CRUD reusing
   `PROBLEM_VIEW` — no new RBAC permission in this phase.

8. **Async contract.** Both `POST /api/v1/submissions` and
   `POST /api/v1/executions` return `202` with an id; clients poll
   `GET .../{id}` until `COMPLETED`/`FAILED`. One table, one pipeline; mode
   distinguishes them. Ownership is enforced in-service (foreign ids → 404).

## Consequences

- **Security trade-off, documented:** a Docker-socket mount confers
  root-equivalent power over the daemon. Mitigations: worker-only mount
  (the API and every other service stay socket-free), the hardened flag set
  above, ephemeral per-run containers, dev-only scope. The plan assigns the
  production sandbox security review to Phase 8; this ADR is its input.
- **Windows vs Linux:** the flag set is platform-agnostic; Docker Desktop
  serves `/var/run/docker.sock` to Linux containers identically. Cluster
  parity (NetworkPolicy, socket-free alternatives) is Phase 8 work (F11-
  adjacent).
- `ldb_execution` must be created manually on existing dev Postgres
  volumes — the init script only runs on first start (RUNBOOK step).
- The docker-java literal pin joins F10/F13 in the dependency-hygiene
  follow-up class.
- Progress establishes the consumer pattern (dedupe + traceparent +
  correlation MDC) that Phase 6 reuses for `notification-events` and
  `analytics-events`.
- F4a closes when the worker container demonstrably stays `Running` with a
  poll loop and fails fast (loudly) without its prerequisites.

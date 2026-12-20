# Brief P3-0: Flyway autoconfiguration fix for the five dormant services (closes F4b)

- Phase: 3 prerequisite (slice P3-0) — closes CHECKLIST follow-up **F4b**
- Issued: 2026-12-20 by Supervisor
- Status: **gate-PASS** (verdict 2026-12-20, § Gate verdict below — F4b closed)

Gate: the standing Phase Gate Checklist in `docs/CHECKLIST.md`. The phase-specific
criterion is the F4b finding itself (`docs/briefs/P2-identity-rbac.md` § Gate
verdict): Flyway must actually run for `learning`, `visualization`,
`notification`, `progress`, `analytics` — Phase 3 cannot start without learning's
migrations (incl. the catalog seed) being applicable.

## Revision 1 (2026-12-20, Supervisor) — SQL fixes approved

**ADR-009 is ACCEPTED** (status flipped in the ADR; § Supervisor
verification records the independent evidence: full-repo 11-file sweep —
9 clean + exactly the two defects; both fixes proven against fresh
`postgres:17-alpine`; strict UUID scan bounds Finding 2; replacement
tokens unique). The Implementer's escalation handling was correct and
complete: stop clause honored, no silent SQL edits, ADR drafted, evidence
pasted.

**Authorized — exactly two edits, nothing else:**

1. `services/learning/src/main/resources/db/migration/V2__catalog_seed.sql`
   line 187: `SELECT id, t.id FROM learning.problem p CROSS JOIN learning.topic t`
   → `SELECT p.id, t.id FROM learning.problem p CROSS JOIN learning.topic t`
   (token occurs exactly once in the file — verified).
2. `services/visualization/src/main/resources/db/migration/V1__visualization_baseline.sql`
   line 11: `'00000000-0000-0000-0000-00000101'` →
   `'00000000-0000-0000-0000-000000000101'`.

The Constraints clause "no SQL edits — escalate instead" is superseded for
exactly these two edits; any other SQL edit still triggers the stop
clause. The "7 of 9" tally in the Reply text is a wording error (its own
table lists 8 files; the repo has 11 — 9 clean + these 2 failures); the
completion pass re-runs the full sweep on the fixed files (expect 11/11
clean) per F12.

**Complete the brief in one pass (remaining work):**

- The two SQL fixes above.
- Four remaining integration tests (visualization, notification,
  progress, analytics) per D3: Testcontainers `postgres:17-alpine`,
  `@Tag("integration")`, no `@Autowired` (F1 lesson), test
  `application.yml` isolation like learning's; the five poms already
  carry the BOM-managed Testcontainers deps (commit `60ce8dc`).
- AC2: full integration suite green — expect 32 (27 pre-existing + 5
  new); learning's test must now pass.
- AC3: live proof — `docker compose ... up -d --build` the five
  services, then: Flyway "Successfully applied" lines in each
  container's logs; psql probes — learning DB: 150 problems / 23
  categories / 2 topics / 2 `problem_topic` links; visualization DB: 1
  primitive with the padded UUID; the other three DBs: baseline tables +
  `flyway_schema_history` with `success = true` rows; stack back to 21
  healthy containers.
- AC4: hygiene grep re-run; CHECKLIST updated in the same commit (P3-0
  row, resume point, F4b annotated fix-landed/AC3-proven — formal
  closure happens at the gate verdict, not here); RUNBOOK line added
  (now truthful after the fixes).
- Reply: append a "Revision 1 completion" section with raw evidence;
  brief Status → `replied`.
- Commit locally (message style `fix: ...`); **no push** (Supervisor
  pushes at gate). Do not tick phase boxes; do not write a verdict.

## Verified current state (Supervisor audit, 2026-12-20 — trust these facts)

- **The gap:** `services/identity/pom.xml:45-48` and `services/user-rbac/pom.xml`
  declare `org.springframework.boot:spring-boot-flyway` alongside
  `org.flywaydb:flyway-core` + `flyway-database-postgresql`. Boot 4 split
  autoconfiguration means `flyway-core` alone does **not** auto-configure Flyway.
  The five dormant services declare only the two `org.flywaydb` artifacts
  (pom lines 37-44 in each) — Flyway never runs for them.
- **DB state (probed on the running compose stack):** `ldb_identity` / `ldb_rbac`
  fully migrated in schemas `identity` / `rbac`. The five dormant databases are
  **completely empty** — no schemas, no tables, no `flyway_schema_history`.
  The architecture plan's "catalog seeded in the learning DB" statement is stale
  for this environment: `V2__catalog_seed.sql` has never been applied here.
- **Schema config already exists:** all five `application.yml` files set
  `spring.flyway.schemas: <service>` (learning:22, visualization:22,
  notification:22, progress:22, analytics:22). Only the autoconfiguration
  dependency is missing.
- **Migration content exists:** learning `V1__learning_baseline.sql` (creates
  `learning.category/problem/topic/problem_topic/problem_content`),
  `V2__catalog_seed.sql` (categories + problems + topics + problem_topic),
  `V3__outbox_events.sql`; visualization `V1`; progress `V1`+`V2`; notification
  `V1`; analytics `V1`.
- **Compose services build from source** (`Dockerfile.service` runs
  `mvn package` inside the image) — a pom change requires
  `docker compose ... up -d --build` for live verification.
- The five poms already carry `spring-boot-starter-test` / Testcontainers deps,
  but have **no `src/test` tree yet** — the tests are new files.
- `execution` has no flyway dependency and no migrations — deliberately untouched
  here (Phase 4 adds them together with its first migration).

## Scope boundaries

**In scope:**

- `services/learning/pom.xml`, `services/visualization/pom.xml`,
  `services/notification/pom.xml`, `services/progress/pom.xml`,
  `services/analytics/pom.xml` — add the missing dependency only.
- One new integration test per service (new `src/test` tree), tagged
  `integration`, Testcontainers — see D3/AC2.
- `docs/CHECKLIST.md` — F4b follow-up entry → resolved; note the seed-state
  correction (the five DBs were empty; the catalog seed applies with this fix);
  **same commit as the work**.
- `docs/RUNBOOK.md` — one line in the DB/stack section: the five services'
  schemas are Flyway-managed and migrate on startup.

**Out of scope (no scope creep):**

- The `execution` service (no migrations exist yet — Phase 4).
- Migration SQL content (existing V1/V2/V3 files are correct as-is; if a
  migration fails against a fresh DB, STOP and escalate — do not edit SQL).
- `application.yml` / config-repo / Vault / deploy files / CI workflows.
- Any production code — this slice adds no runtime code.

## Binding design decisions

- **D1 — Dependency only, BOM-managed, zero versions.** Add
  `org.springframework.boot:spring-boot-flyway` with **no `<version>`**
  (root pom inherits `spring-boot-starter-parent` 4.2.1), placed exactly as in
  `services/identity/pom.xml:45-48` (immediately after `flyway-core`). Verify
  resolution via `mvn -B -ntp dependency:tree
  "-Dincludes=org.springframework.boot:spring-boot-flyway"` — it must appear at
  a BOM-managed version in all five modules. If the artifact is unmanaged or
  conflicts with Boot 4.2.1: **STOP and escalate** (ADR path) — never pin
  silently.
- **D2 — No baseline/repair configuration.** The five DBs are empty (verified
  above), so plain migrate-from-zero is correct. Do not add
  `baseline-on-migrate`, `clean-disabled`, or any other Flyway config.
- **D3 — Per-service regression test (the point of this slice).** One
  integration test per service (tagged `integration`, Testcontainers Postgres 17
  — mirror `services/user-rbac`'s existing Testcontainers setup): boot the
  application context against the container, then assert (a) the context starts,
  (b) `flyway_schema_history` exists in the service's schema, (c) the baseline
  tables from that service's V1 exist. For **learning**, additionally assert the
  seeded catalog: `learning.problem` row count = **150** and `learning.category`
  count = **23** (the plan's official figures). If a service's context genuinely
  cannot boot without external infra beyond Postgres (check its dependencies
  first), add the needed containers (Redis 7 etc.); if it cannot boot at all
  without something outside the brief's scope — escalate, do not weaken the test.
- **D4 — Live proof on the compose stack.** Rebuild + restart exactly the five
  services (`docker compose --profile full up -d --build learning
  visualization notification progress analytics` from `deploy/`), then verify
  Flyway logs, schemas/tables, catalog counts, and that the rest of the stack
  stays healthy. The monitoring profile is not needed for this slice.

## Requirements (industry standard)

Per `.kilo/agent/implementer.md`: no production code changes; tests tagged
`integration`; no TODOs/stubs; no plaintext secrets; CHECKLIST updated in the
same commit; raw verification output pasted into the Reply.

## Acceptance criteria (testable)

- **AC1.** All five poms declare `spring-boot-flyway`; `dependency:tree` shows
  it at a BOM-managed version in all five modules; full-reactor unit suite
  `mvn -B -ntp test` green (no regressions).
- **AC2.** Integration suite green: `mvn -B -ntp test "-DexcludedGroups="
  "-Dgroups=integration"` — existing tests plus the five new context tests.
- **AC3.** Live proof (compose, five services rebuilt): each service's log shows
  Flyway applying its migrations; `psql` shows the schema + V1 tables present in
  all five DBs; `ldb_learning` shows 150 problems / 23 categories; all five
  containers healthy; the remaining stack containers unaffected.
- **AC4.** Hygiene + docs: `git grep -niE "TODO|FIXME|placeholder" -- services`
  clean; CHECKLIST (F4b resolved + seed-state correction) and RUNBOOK (one line)
  updated in the same commit; Reply appended with raw output.

## Verification commands (run all; paste raw output into the reply)

```powershell
# From the repo root:
mvn -B -ntp dependency:tree "-Dincludes=org.springframework.boot:spring-boot-flyway"
mvn -B -ntp test
mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"
git grep -niE "TODO|FIXME|placeholder" -- services        # must return nothing

# Live proof (from deploy/):
docker compose --profile full up -d --build learning visualization notification progress analytics
docker compose --profile full ps                           # all healthy

# Flyway applied (per service — JSON logs; case-insensitive grep):
docker compose logs --since 5m learning 2>&1 | Select-String -Pattern "flyway|migrat" -CaseSensitive:$false

# Schema + tables + catalog counts:
docker compose exec -T postgres psql -U postgres -d ldb_learning -Atc "select count(*) from learning.problem"
docker compose exec -T postgres psql -U postgres -d ldb_learning -Atc "select count(*) from learning.category"
docker compose exec -T postgres psql -U postgres -d ldb_learning -Atc "select version, description, success from learning.flyway_schema_history order by installed_rank"
# Repeat the flyway_schema_history query for ldb_visualization, ldb_notification,
# ldb_progress, ldb_analytics (schema name = service name in each).
```

## Definition of done

Per `.kilo/agent/implementer.md`: five new integration tests green; full
reactor unit suite + integration suite green; `docs/CHECKLIST.md` +
`docs/RUNBOOK.md` updated **in the same commit**; no deviation expected (if one
arises: ADR — next free number **ADR-009**); this brief's `## Reply` appended
with all pasted verification output.

## Constraints

- No scope creep; no production code; no SQL edits — escalate instead.
- Do NOT push to origin; commit locally (Supervisor handles push/CI at gate).
- Windows dev host: PowerShell 5.1; `curl.exe`; quote `-D` args; no `&&` chains.
- Do not touch the running monitoring stack containers; this slice works with
  the `full` profile only.

## Reply

**Escalated — a revised brief is required (ADR-009, Proposed). Stopped per the
brief's own stop clause; no SQL was edited.** (Implementer, 2026-12-20)

### Summary

- **Done + verified:** `spring-boot-flyway` added to all five poms (D1
  placement, BOM-managed, zero versions); `dependency:tree` resolves it at
  4.2.1 in all five modules; full-reactor unit suite green (89 tests, BUILD
  SUCCESS). The learning D3 regression test was written (new `src/test` tree,
  Testcontainers Postgres 17, tagged `integration`) — and it immediately
  earned its keep: it caught **two migrations that fail deterministically on
  any fresh DB**.
- **Stop clause triggered:** "if a migration fails against a fresh DB, STOP
  and escalate — do not edit SQL." Before writing the four remaining tests,
  every migration file was replayed against a throwaway `postgres:17-alpine`
  (fresh DBs, empty schemas, `psql -v ON_ERROR_STOP=1`). 7 of 9 files apply
  cleanly; **learning V2** and **visualization V1** fail (details + proven
  one-token fixes below). Deviation recorded as **ADR-009 (Proposed)**.
  AC2/AC3/AC4 cannot complete until the Supervisor approves the SQL fixes.
- **Live stack deliberately untouched:** no `--build` was run. Rebuilding now
  would crash-loop learning + visualization (Flyway failure fails context
  startup). The 21 running containers are unchanged (pre-fix images); the
  five DBs remain empty (baseline probe below).

### Evidence per AC

**AC1 — MET.**

- All five poms: `spring-boot-flyway` inserted immediately after `flyway-core`
  (identity:45-48 placement), no `<version>`. Representative diff (the other
  four poms are identical):

```diff
--- a/services/learning/pom.xml
+++ b/services/learning/pom.xml
@@ -38,6 +38,10 @@
       <groupId>org.flywaydb</groupId>
       <artifactId>flyway-core</artifactId>
     </dependency>
+    <dependency>
+      <groupId>org.springframework.boot</groupId>
+      <artifactId>spring-boot-flyway</artifactId>
+    </dependency>
     <dependency>
       <groupId>org.flywaydb</groupId>
       <artifactId>flyway-database-postgresql</artifactId>
```

- `mvn -B -ntp dependency:tree "-Dincludes=org.springframework.boot:spring-boot-flyway"`
  (exit 0) — BOM-managed 4.2.1 in all seven declaring modules (the five new
  plus pre-existing identity/user-rbac):

```text
identity      -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
user-rbac     -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
learning      -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
visualization -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
progress      -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
notification  -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
analytics     -> [INFO] \- org.springframework.boot:spring-boot-flyway:jar:4.2.1:compile
```

- `mvn -B -ntp test` (exit 0, BUILD SUCCESS, all 16 reactor modules) — 89 unit
  tests, 0 failures (same count as the P2.5 gate; no regressions):

```text
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 10, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 55, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

**AC2 — BLOCKED (this is the escalation).**
`mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"` (exit 1):

- Existing suites green: common-events 2/2, identity 13/13, user-rbac 12/12
  (27 total — identical to the P2.5 gate re-run).
- The new `LearningMigrationIntegrationTest` errors — **not a test defect**:
  Flyway autoconfiguration now demonstrably works (`FlywayAutoConfiguration
  $FlywayConfiguration` → `flywayInitializer` bean ran; history table created;
  V1 applied), then `V2__catalog_seed.sql` fails:

```text
[ERROR] Tests run: 1, Failures: 0, Errors: 1, Skipped: 0 <<< FAILURE!
        -- in com.leetcode150.learning.LearningMigrationIntegrationTest
2026-12-20T14:42:13.583-06:00  INFO 24688 --- [learning] [main] o.f.core.FlywayExecutor
  : Database: jdbc:postgresql://localhost:65192/ldb_learning?loggerLevel=OFF (PostgreSQL 17.12)
2026-12-20T14:42:13.637-06:00  INFO 24688 --- [learning] [main] JdbcTableSchemaHistory
  : Creating Schema History table "learning"."flyway_schema_history" ...
2026-12-20T14:42:13.711-06:00  INFO 24688 --- [learning] [main] DbMigrate
  : Migrating schema "learning" to version "1 - learning baseline"
2026-12-20T14:42:13.769-06:00  INFO 24688 --- [learning] [main] DbMigrate
  : Migrating schema "learning" to version "2 - catalog seed"
2026-12-20T14:42:13.842-06:00  WARN 24688 --- [learning] [main] ConfigServletWebServerApplicationContext
  : Exception encountered during context initialization - cancelling refresh
  attempt: ... Error creating bean with name 'flywayInitializer' defined in
  class path resource [org/springframework/boot/flyway/autoconfigure/
  FlywayAutoConfiguration$FlywayConfiguration.class]: Failed to execute
  script V2__catalog_seed.sql
Caused by: org.postgresql.util.PSQLException: ERROR: column reference "id" is ambiguous
  Position: 67
```

- Reactor: `Service :: Learning FAILURE [7.738 s]`; visualization, execution,
  progress, notification, analytics SKIPPED (halt on first failure).
- The four remaining test trees were **not** created — stop clause; writing
  them now would only reproduce the same class of failure (visualization V1
  is also defective) without the Supervisor's decision.

**AC3 — NOT ATTEMPTED (deliberate, per the stop clause).** Rebuilding the five
services would produce images in which Flyway runs on startup and fails in
learning (V2) and visualization (V1) → context-startup failure → containers
crash-loop. The stop rule outranks the live proof; AC3 is re-run under the
revised brief after the SQL fixes. Baseline state preserved and probed:

```text
# before-state probe (running compose stack, postgres container):
ldb_learning : 0 tables
ldb_visualization : 0 tables
ldb_notification : 0 tables
ldb_progress : 0 tables
ldb_analytics : 0 tables
```

Stack state: 21 containers running/healthy (full + monitoring profiles),
untouched by this slice.

**AC4 — PARTIAL.**

- Hygiene: `git grep -niE "TODO|FIXME|placeholder" -- services` → **no
  matches** (exit 1).
- `docs/CHECKLIST.md` updated **in the same commit**: P3-0 tracker row →
  replied (escalated); resume point updated; F4b entry annotated (root cause
  confirmed, deps committed — but F4b stays **open** until the catalog seed
  actually applies, i.e. until AC3 passes).
- `docs/RUNBOOK.md` line **deferred**: "the five services' schemas are
  Flyway-managed and migrate on startup" would be false on the live stack
  until the fixes land. To be added under the revised brief.
- This Reply appended; brief Status set to `replied (escalated)`.

### Migration sweep (escalation core)

Method: throwaway `postgres:17-alpine` container; fresh `ldb_<service>`
databases with empty schemas; every migration file replayed in version order
via `psql -U postgres -d <db> -v ON_ERROR_STOP=1 -f <file>`; container
removed after evidence capture. Scratch artifacts only — repo untouched.

```text
learning V1__learning_baseline.sql           exit 0  (clean)
learning V2__catalog_seed.sql                exit 3  (FAILS - defect 1)
learning V3__outbox_events.sql               exit 0  (clean)
visualization V1__visualization_baseline.sql exit 3  (FAILS - defect 2)
notification V1__notification_baseline.sql   exit 0  (clean)
progress V1__progress_baseline.sql           exit 0  (clean)
progress V2__outbox_events.sql               exit 0  (clean)
analytics V1__analytics_baseline.sql         exit 0  (clean)
```

**Defect 1 — `services/learning/.../V2__catalog_seed.sql:186-187`.** The
`problem_topic` seed reads `SELECT id, t.id FROM learning.problem p CROSS JOIN
learning.topic t WHERE ...` — the unqualified `id` is ambiguous because both
CROSS JOINed tables have an `id` column. Deterministic on every fresh DB:

```text
INSERT 0 23     (categories)
INSERT 0 150    (problems)
INSERT 0 2      (topics)
psql:.../V2__catalog_seed.sql:187: ERROR:  column reference "id" is ambiguous
LINE 2: SELECT id, t.id FROM learning.problem p CROSS JOIN learning....
```

Proven fix (one token): qualify as `SELECT p.id, t.id` —

```text
INSERT 0 2                       (fixed statement re-run)
problems=150
categories=23
topics=2
problem_topic=2
```

— exactly the official plan figures the D3 test asserts.

**Defect 2 — `services/visualization/.../V1__visualization_baseline.sql:11`.**
The seed row's UUID literal `00000000-0000-0000-0000-00000101` has an
8-hex-digit final group (UUID requires 12):

```text
CREATE TABLE
psql:.../V1__visualization_baseline.sql:14: ERROR:  invalid input syntax for type uuid:
  "00000000-0000-0000-0000-00000101"
```

Proven fix: pad the final group to `00000000-0000-0000-0000-000000000101` —

```text
 padded_uuid_ok
--------------------------------------
 00000000-0000-0000-0000-000000000101
(1 row)
INSERT 0 1
 primitives
------------
          1
```

Both defects were invisible until now because Flyway never ran against these
databases (F4b). Neither database has any Flyway history to repair, so D2's
plain migrate-from-zero remains correct once the SQL is fixed.

### Deviations

1. **Brief audit fact corrected:** "The five poms already carry
   `spring-boot-starter-test` / Testcontainers deps" — they did **not**; each
   carried only `spring-boot-starter-test`. Added
   `org.testcontainers:testcontainers-junit-jupiter` +
   `testcontainers-postgresql` (test scope, **no version** — root Testcontainers
   BOM 2.0.5), mirroring identity/user-rbac. Required by D3; no pinning.
2. **Stop clause triggered** (two fresh-DB migration failures) → escalation
   instead of SQL edits; recorded as **ADR-009 (Proposed)** — the brief's DoD
   reserves exactly this number for deviations arising here. ADR acceptance
   is the Supervisor's; no ADR was accepted unilaterally.
3. The new test avoids finding F1's pattern: no `@Autowired` field injection —
   the database is queried with plain JDBC against the same Testcontainers
   instance the application booted on.

### What the Supervisor must decide

Issue a revised P3-0 brief approving **exactly** the two one-token SQL fixes
from ADR-009 (qualify `p.id` in learning V2; pad the UUID literal in
visualization V1). The Implementer then completes in one pass: the two SQL
fixes, the four remaining test trees, full AC2, AC3 live proof (`--build` +
Flyway logs + psql probes), the RUNBOOK line, hygiene re-run, and F4b closure.

### Proposed follow-up (not in this diff)

Add an ephemeral-DB migration replay (every service's migrations against a
throwaway Postgres) to CI or the gate checklist — both defects would have
been caught before any brief was written (see ADR-009 § Consequences).

### Commit

Local only (**not pushed**), single commit containing: the five pom edits, the
learning `src/test` tree (test class + test `application.yml`), ADR-009, this
Reply + status change, and the CHECKLIST updates.

## Revision 1 completion (Implementer, 2026-12-20)

**Complete — all acceptance criteria green. Awaiting the gate verdict.**

### The two authorized SQL fixes (exactly; nothing else touched)

`git diff` on the working tree confirmed exactly two changed lines before
anything else was done:

```diff
--- a/services/learning/src/main/resources/db/migration/V2__catalog_seed.sql
+++ b/services/learning/src/main/resources/db/migration/V2__catalog_seed.sql
@@ -184,4 +184,4 @@
 INSERT INTO learning.problem_topic (problem_id, topic_id)
-SELECT id, t.id FROM learning.problem p CROSS JOIN learning.topic t WHERE p.slug = 'two-sum' AND t.slug IN ('array', 'hash-table');
+SELECT p.id, t.id FROM learning.problem p CROSS JOIN learning.topic t WHERE p.slug = 'two-sum' AND t.slug IN ('array', 'hash-table');

--- a/services/visualization/src/main/resources/db/migration/V1__visualization_baseline.sql
+++ b/services/visualization/src/main/resources/db/migration/V1__visualization_baseline.sql
@@ -8,7 +8,7 @@
 INSERT INTO visualization.primitive (id, name, spec) VALUES (
-    '00000000-0000-0000-0000-00000101',
+    '00000000-0000-0000-0000-000000000101',
     'array-hashmap',
```

### Full-repo sweep re-run on the FIXED files (F12 standing rule)

Method identical to the escalation sweep: throwaway `postgres:17-alpine`
(`p30-sweep`), fresh `ldb_*` databases with empty schemas, all 11 migration
files of all seven schema-owning services replayed in version order via
`psql -U postgres -d <db> -v ON_ERROR_STOP=1 -f <file>`; container removed
after capture.

```text
ldb_identity      / V1__identity_baseline.sql      exit 0
ldb_identity      / V2__outbox_events.sql          exit 0
ldb_rbac          / V1__rbac_baseline.sql          exit 0
ldb_learning      / V1__learning_baseline.sql      exit 0
ldb_learning      / V2__catalog_seed.sql           exit 0   (fixed)
ldb_learning      / V3__outbox_events.sql          exit 0
ldb_visualization / V1__visualization_baseline.sql exit 0   (fixed)
ldb_notification  / V1__notification_baseline.sql  exit 0
ldb_progress      / V1__progress_baseline.sql      exit 0
ldb_progress      / V2__outbox_events.sql          exit 0
ldb_analytics     / V1__analytics_baseline.sql     exit 0
=== sweep: 11 files, 0 failures ===

Data probes (fixed files):
problems=150
categories=23
topics=2
problem_topic=2
primitives=1 id=00000000-0000-0000-0000-000000000101 name=array-hashmap
```

**11/11 clean** (the earlier "7 of 9" wording in the first Reply was the
noted error — the repo has 11 migration files).

### AC2 — integration suite green (32/32)

Four new test trees landed (visualization, notification, progress,
analytics), each mirroring the learning pattern: test `application.yml`
(vault/config disabled, `flyway.schemas`, `ddl-auto: validate`,
`server.port: 0`) + one `@SpringBootTest(RANDOM_PORT)` + `@Testcontainers` +
`@Tag("integration")` class with a static `postgres:17-alpine` container,
`@DynamicPropertySource`, plain JDBC assertions, no `@Autowired` (F1
lesson). Visualization additionally asserts the seeded primitive row with
the padded UUID. No pom changes were needed (BOM-managed Testcontainers
deps from `60ce8dc`).

```text
mvn -B -ntp test                                            -> 89 unit tests, 0 failures, BUILD SUCCESS (unchanged)
mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration" -> exit 0, BUILD SUCCESS:

Tests run: 2  -- in com.leetcode150.common.events.OutboxRelayIntegrationTest
Tests run: 13 -- in com.leetcode150.identity.IdentityIntegrationTest
Tests run: 12 -- in com.leetcode150.rbac.RbacIntegrationTest
Tests run: 1  -- in com.leetcode150.learning.LearningMigrationIntegrationTest
Tests run: 1  -- in com.leetcode150.visualization.VisualizationMigrationIntegrationTest
Tests run: 1  -- in com.leetcode150.progress.ProgressMigrationIntegrationTest
Tests run: 1  -- in com.leetcode150.notification.NotificationMigrationIntegrationTest
Tests run: 1  -- in com.leetcode150.analytics.AnalyticsMigrationIntegrationTest
= 32/32 (27 pre-existing + 5 new)
```

**Test-side correction (no migration/config change):** the learning
test's version-list assertion first failed `expected: <[1, 2, 3]> but was:
<[null, 1, 2, 3]>` — Flyway records a `SCHEMA`-type marker row
(`<< Flyway Schema Creation >>`, version NULL, rank 0) when it creates the
schema itself. Verified: the live identity/rbac histories carry the same
marker rows; the P2 tests simply never asserted against the history table.
All five tests now filter version lists by `type = 'SQL'` (the
`success = false` count still covers all rows).

### AC3 — live proof on the rebuilt stack

```text
docker compose --file deploy/docker-compose.yml --profile full build \
    learning visualization notification progress analytics   -> exit 0
docker compose --file deploy/docker-compose.yml --profile full \
    up -d learning visualization notification progress analytics
    -> five containers Recreated + started; all healthy
```

Flyway log evidence (live containers; JSON logs; every service migrated
from `"Current version of schema \"<svc>\": null"`):

```text
learning:      Successfully applied 3 migrations to schema "learning", now at version v3 (execution time 00:00.116s)
visualization: Successfully applied 1 migration to schema "visualization", now at version v1 (execution time 00:00.016s)
notification:  Successfully applied 1 migration to schema "notification", now at version v1 (execution time 00:00.019s)
progress:      Successfully applied 2 migrations to schema "progress", now at version v2 (execution time 00:00.043s)
analytics:     Successfully applied 1 migration to schema "analytics", now at version v1 (execution time 00:00.015s)
```

psql probes (all five DBs):

```text
ldb_learning:      problems=150  categories=23  topics=2  problem_topic=2
                   history: 1 learning baseline / 2 catalog seed / 3 outbox events — all success=true
ldb_visualization: primitives=1 id=00000000-0000-0000-0000-000000000101 name=array-hashmap
                   history: 1 visualization baseline — success=true
ldb_notification:  tables: message, preference, flyway_schema_history
                   history: 1 notification baseline — success=true
ldb_progress:      tables: outbox_event, streak, topic_mastery, user_problem_state, flyway_schema_history
                   history: 1 progress baseline / 2 outbox events — success=true
ldb_analytics:     tables: event_rollup_daily, problem_stats, user_activity_daily, flyway_schema_history
                   history: 1 analytics baseline — success=true
```

Stack state: **21 containers running** (full + monitoring profiles), all
healthy (mailhog has no healthcheck by design); monitoring stack untouched
(no rebuilds, no restarts).

### AC4 — hygiene + docs (same commit)

```text
git grep -niE "TODO|FIXME|placeholder" -- services              -> no matches (exit 1)
git grep --untracked -niE "TODO|FIXME|placeholder" -- services  -> no matches (exit 1)  [covers the new test trees]
```

- `docs/CHECKLIST.md` — P3-0 row → replied; resume point updated; F4b
  annotated **fix-landed / AC3-proven** (formal closure deferred to the
  gate verdict, per the brief). Same commit. No phase boxes ticked; no
  verdict written.
- `docs/RUNBOOK.md` — Flyway-managed-schemas line added (truthful after
  the fixes). Same commit.

### Commit (Revision 1)

Local only (**not pushed**), single commit containing: the two authorized
SQL fixes, the four new test trees, the learning test's `type = 'SQL'`
correction, the CHECKLIST updates, the RUNBOOK line, and this Reply +
status change.

## Gate verdict (Supervisor, 2026-12-20)

**PASS** — no findings. **F4b is hereby closed.**

Every Reply claim was independently re-verified at the gate (commit
`d63c3a8`, tree clean, 3 commits ahead of origin at verdict time):

- **SQL scope:** `git show d63c3a8` on both migration files — exactly the
  two authorized edits (learning V2 `SELECT p.id, t.id`; visualization V1
  padded UUID `00000000-0000-0000-0000-000000000101`), one token each,
  nothing else touched.
- **F12 sweep (gate re-run):** fresh throwaway `postgres:17-alpine`, all
  **11** committed migration files, fresh schemas per service,
  `ON_ERROR_STOP=1`: **11/11 CLEAN**; learning counts 23|150|2|2;
  visualization primitive `00000000-0000-0000-0000-000000000101 |
  array-hashmap`.
- **AC2 (gate re-run):** `mvn test` exit 0, BUILD SUCCESS, **89 unit**
  (sum of 11 module summaries — identical to the claim);
  `mvn test "-DexcludedGroups=" "-Dgroups=integration"` exit 0,
  BUILD SUCCESS, **32/32** (2+13+12+1+1+1+1+1 across the eight
  integration classes) — identical to the Reply.
- **AC3 (gate re-run):** live container logs show "Successfully applied"
  for all five services (execution times match the Reply's paste to the
  millisecond); psql probes: `ldb_learning` 23|150|2|2 with history 4 ok /
  0 failed (3 SQL + 1 SCHEMA marker — independently corroborating the
  `type = 'SQL'` test fix), `ldb_visualization` padded UUID +
  array-hashmap, notification/progress/analytics carry their baseline
  tables; every history `success = true`, zero failed rows anywhere. 21
  containers healthy; the five were recreated by the Implementer's build;
  monitoring untouched (Up 33–34 min, never rebuilt).
- **AC4:** hygiene greps clean at the gate (exit 1, tracked); CHECKLIST +
  RUNBOOK confirmed inside commit `d63c3a8`; no phase box ticked and no
  verdict written by the Implementer — scope discipline respected.
- **Process:** the escalation was handled exactly per the brief's stop
  clause (no silent SQL edits); ADR-009 accepted with the Supervisor's
  independent verification recorded in the ADR; Revision 1 authorized
  only the two fixes; the completion Reply corrected the "7 of 9"
  tally itself.

Standing-gate items: Code n/a (no production code beyond SQL), Tests ✓
(integration-tagged, full reactor green), Observability n/a (no new
endpoints; baseline intact), Delivery ✓ (compose healthy; docs in the
same commit; deviation ADR'd), **Migrations ✓** (F12 replay, twice).

Phase 3's blocking condition is cleared: learning's migrations —
including the catalog seed — apply on a fresh DB and on the live stack.
Push follows with CI + Release verification per the F6 precedent.

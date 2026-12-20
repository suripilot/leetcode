# Brief P3-0: Flyway autoconfiguration fix for the five dormant services (closes F4b)

- Phase: 3 prerequisite (slice P3-0) — closes CHECKLIST follow-up **F4b**
- Issued: 2026-12-20 by Supervisor
- Status: issued

Gate: the standing Phase Gate Checklist in `docs/CHECKLIST.md`. The phase-specific
criterion is the F4b finding itself (`docs/briefs/P2-identity-rbac.md` § Gate
verdict): Flyway must actually run for `learning`, `visualization`,
`notification`, `progress`, `analytics` — Phase 3 cannot start without learning's
migrations (incl. the catalog seed) being applicable.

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

(Append below: summary, evidence per AC, deviations + ADR refs, follow-ups.)

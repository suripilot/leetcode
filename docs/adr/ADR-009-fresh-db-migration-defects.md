# ADR-009: Fresh-DB migration defects in learning V2 and visualization V1 (P3-0 escalation)

## Status

Proposed (2026-12-20) — drafted by the Implementer per brief P3-0's
Definition of Done ("if one arises: ADR — next free number ADR-009");
acceptance is the Supervisor's. A revised P3-0 brief is required before any
SQL edit (brief constraint: "no SQL edits — escalate instead").

## Context

Brief P3-0 adds `org.springframework.boot:spring-boot-flyway` to the five
dormant services (`learning`, `visualization`, `notification`, `progress`,
`analytics`) so Boot 4 actually auto-configures Flyway and migrates on
startup; the Phase 3 gate requires learning's migrations — including the
catalog seed — to be applicable (finding F4b).

Before writing the D3 tests, the brief's stop clause was exercised: every
migration file was replayed against a throwaway `postgres:17-alpine`
container (fresh databases, empty schemas, `psql -v ON_ERROR_STOP=1`, one
file at a time, in version order). Result: seven of nine migration files
apply cleanly; **two fail deterministically on any fresh DB**. Both defects
were invisible until now because Flyway never ran against these five
databases (F4b). The brief states the existing SQL is "correct as-is" and
forbids editing it ("if a migration fails against a fresh DB, STOP and
escalate — do not edit SQL"), so the Implementer stopped and escalated.

### Finding 1 — `services/learning/.../V2__catalog_seed.sql:186-187`

The `problem_topic` seed reads:

```sql
INSERT INTO learning.problem_topic (problem_id, topic_id)
SELECT id, t.id FROM learning.problem p CROSS JOIN learning.topic t
WHERE ...
```

The unqualified `id` is ambiguous: both `learning.problem` and `learning.topic`
(CROSS JOINed) have an `id` column. Postgres rejects it on every fresh DB:

```
ERROR:  column reference "id" is ambiguous
LINE 2: SELECT id, t.id FROM learning.problem p CROSS JOIN learning....
```

Proven fix (one token): qualify as `SELECT p.id, t.id`. Re-running the fixed
statement yields `INSERT 0 2`; the full V2 then produces exactly the official
plan figures — 23 categories, 150 problems, 2 topics, 2 `problem_topic` links.

### Finding 2 — `services/visualization/.../V1__visualization_baseline.sql:11`

The seed row's UUID literal `00000000-0000-0000-0000-00000101` has an
8-hex-digit final group (UUID requires 12), so it is not a valid UUID:

```
ERROR:  invalid input syntax for type uuid: "00000000-0000-0000-0000-00000101"
```

Deterministic on every fresh DB. Proven fix: pad the final group to
`00000000-0000-0000-0000-000000000101` — verified to parse (`::uuid`
round-trip) and to insert the seed row.

### Clean files

`learning` V1/V3, `notification` V1, `progress` V1/V2, `analytics` V1 all
apply cleanly against a fresh DB.

## Decision (proposed)

Approve **exactly two one-line SQL fixes** via a revised P3-0 brief:

1. `V2__catalog_seed.sql:186` — `SELECT id, t.id` → `SELECT p.id, t.id`.
2. `V1__visualization_baseline.sql:11` — UUID literal
   `00000000-0000-0000-0000-00000101` → `00000000-0000-0000-0000-000000000101`.

No other content changes. Rationale: the five databases are empty and these
migrations have never run anywhere, so editing the originals in place is
safe — no Flyway baseline/repair and no follow-up migration is needed, and
D2's plain migrate-from-zero remains correct. Both fixes are proven against a
fresh `postgres:17-alpine`.

Alternatives considered and rejected:

- **Flyway baseline/repair** — not applicable; no history exists to repair,
  and D2 explicitly keeps migrate-from-zero.
- **Rewriting the seed statements** — disproportionate; each defect is a
  one-token fix.
- **Deferring P3-0** — blocks Phase 3; the gate requires the catalog seed to
  be applicable.

After approval, the Implementer applies the two fixes and completes the
remaining brief work: four more integration tests, AC2/AC3/AC4, the RUNBOOK
line, and F4b closure.

## Consequences

- Until the fixes land, rebuilding the five compose services would
  crash-loop `learning` and `visualization` (Flyway failure fails context
  startup). The live stack therefore stays on the pre-fix images; no
  `--build` was run.
- F4b stays **open** until the live proof (AC3) passes with the fixes in.
- Process note (proposed follow-up, Supervisor's call): these migration
  files were never exercised against a fresh DB. A verification step that
  replays all migrations on an ephemeral Postgres before any phase gate that
  depends on them would have caught both defects earlier.
# Brief P3: Learning + Visualization — catalog APIs, Two Sum rich content, step schema

- Phase: 3 — Learning + Visualization
- Issued: 2026-12-20 by Supervisor
- Status: **issued** (2026-12-20 — P2.5 + P3-0 gates passed)

Gate: the Phase 3 gate in
`.kilo/plans/1797716570334-supervisor-implementer-workflow.md` — "catalog count
= 150 + category counts match official plan; Two Sum content versioned;
step-schema validation tests" — plus the standing Phase Gate Checklist in
`docs/CHECKLIST.md` (from P2.5 on, the Observability line is graded for real).

## Precondition — SATISFIED (2026-12-20)

**P3-0 (Flyway autoconfiguration, F4b) passed its gate 2026-12-20** — verdict
in `docs/briefs/P3-0-flyway-autoconfig.md` § Gate verdict; F4b closed.
`ldb_learning` / `ldb_visualization` schemas are migrated and the
150-problem / 23-category catalog is seeded by Flyway on the compose stack
(gate-probed live: learning 150/23/2/2, visualization primitive present).

## Verified current state (Supervisor audit, 2026-12-20 — trust these facts)

- `services/learning` and `services/visualization` contain **zero Java code**
  beyond their `*Application` classes — no entities, repositories, services, or
  controllers exist yet. Both modules are green-field for this brief.
- **learning schema** (`V1__learning_baseline.sql`): `learning.category`,
  `learning.problem` (slug unique, difficulty CHECK, `published BOOLEAN`),
  `learning.topic`, `learning.problem_topic`, and `learning.problem_content`
  (PK `(problem_id, version)`, status DRAFT/PUBLISHED/ARCHIVED, JSONB columns
  `explanation`, `approaches`, `execution_trace`, `complexity_comparison`,
  `test_cases`, `knowledge_checks`, `visualization`; unique partial index —
  **at most one PUBLISHED version per problem**).
- **Catalog seed** (`V2__catalog_seed.sql`): exactly **150 problems**,
  **23 categories** (positions 1-23), 2 topics; every problem row carries
  `published = TRUE`, `source_url`, `retrieved_at DATE '2026-12-19'`.
  **Two Sum**: id `00000002-0000-4000-8000-00000000002c`, slug `two-sum`,
  EASY, category `Hashmap` (`00000001-0000-4000-8000-000000000005`), position 44.
- **visualization schema** (`V1__visualization_baseline.sql`): only
  `visualization.primitive` (name unique, spec JSONB) with one seeded row
  `array-hashmap` (steps sketch: scan array → lookup hashmap → record hashmap).
  **No per-problem visualization table exists** — this brief adds it.
- **Gateway routes already exist** (`services/gateway/src/main/resources/application.yml`):
  learning ← `/api/v1/problems/**,/api/v1/categories/**,/api/v1/content/**`
  (rate limit 30/60); visualization ← `/api/v1/visualizations/**` (20/40).
  Gateway requires JWT on everything except the auth paths — **no gateway
  changes needed or allowed**.
- **RBAC**: all six seeded roles hold `PROBLEM_VIEW` (rbac seed lines 69-94);
  constant `Permissions.PROBLEM_VIEW` exists in common-security.
- Compose services build from source (`Dockerfile.service`) — live verification
  needs `docker compose ... up -d --build learning visualization`.

## Scope boundaries

**In scope:**

- `services/learning/**` — entities, repositories, services, controllers for
  the catalog + problem detail + published rich content; Flyway migration
  `V4__two_sum_content.sql` (versioned Two Sum rich content, sections A-I);
  unit + integration tests.
- `services/visualization/**` — step-schema (JSON Schema) + validator,
  entities/repositories/services/controllers, Flyway migration
  `V2__visualization_content.sql` (per-problem visualization table + seeded
  Two Sum steps); unit + integration tests.
- `docs/RUNBOOK.md`, `docs/CHECKLIST.md` — updated in the same commit.

**Out of scope (no scope creep):**

- Gateway changes (routes/security already correct), other services, common
  libs (consume, never modify), frontend/React renderer framework (Phase 5),
  execution/sandbox (Phase 4), content CRUD + publish workflow +
  `content-events` publishing (Phase 7 — the learning outbox table stays
  dormant, same precedent as P2), internal execution access to hidden tests
  (Phase 4), admin endpoints, rate-limit config changes.

## Recoverable prior art

- P2 controller/security patterns: `git show 5e3632a -- services/identity services/user-rbac`
  (constructor-injected controllers, `@PreAuthorize` usage, error model,
  integration-test harness with Testcontainers + fake collaborators).
- `common/common-web` — error model, `CorrelationIdFilter`, OpenAPI config,
  tracing/metrics inheritance (P2.5): consume, do not fork.
- `common/common-security` — `Roles`, `Permissions`, claim→authorities
  conversion: consume as-is.
- `services/learning/.../V1__learning_baseline.sql` + `V2__catalog_seed.sql` —
  the live schema + catalog facts (above). Do not re-add or edit baselines.
- P3-0 integration-test harness (commits `60ce8dc` + Revision 1):
  `LearningMigrationIntegrationTest` and the per-service test trees —
  Testcontainers `postgres:17-alpine`, `@Tag("integration")`, no
  `@Autowired` (plain JDBC against the container), test `application.yml`
  isolation (vault/config disabled), and the `flyway_schema_history`
  `type = 'SQL'` filter lesson (exclude Flyway's schema-creation marker
  row when asserting applied versions). Reuse the pattern for P3's
  persistence tests.

## Binding design decisions

Disagreeing is allowed only via escalation, not by silent deviation.

- **D1 — API surface.** learning:
  - `GET /api/v1/categories` — all 23 categories (name, slug, position,
    problem count).
  - `GET /api/v1/problems` — catalog list; optional filters `categorySlug`,
    `difficulty`; optional `page`/`size` (default size 50); sorted by
    category position → problem position.
  - `GET /api/v1/problems/{slug}` — detail: metadata + topics (names/slugs via
    `problem_topic`) + the PUBLISHED rich-content version if one exists (null
    otherwise).
  visualization:
  - `GET /api/v1/visualizations/primitives` — seeded primitives (name + spec).
  - `GET /api/v1/visualizations` — summary list (problemId, primitive,
    version, step count).
  - `GET /api/v1/visualizations/{problemId}/steps` — full step sequence for a
    problem; 404 when none.
  Response DTOs are Java records; Bean Validation on all inputs (page bounds,
  slug/id formats). No standalone topics/roadmap endpoint — the roadmap is
  derived client-side from categories+problems in Phase 5.
- **D2 — Visibility model.** Catalog metadata is public fact (seed already
  sets `published = TRUE` on all 150 — keep it; do not add a migration that
  flips it). Rich content is served **only** when `problem_content.status =
  'PUBLISHED'`; the unique partial index is the enforcement. In this phase
  only Two Sum gets a content row (version 1, PUBLISHED); the other 149 have
  none (Phase 7 authors them).
- **D3 — Hidden test cases never leave learning.** `problem_content.test_cases`
  JSONB holds visible AND hidden entries; every public response MUST strip
  `hidden = true` entries (assert exact visible-vs-hidden counts in tests).
  The internal path by which execution will consume hidden tests is Phase 4
  scope — do not build any internal endpoint now.
- **D4 — Two Sum rich content = versioned JSON in a Flyway migration.**
  Author `V4__two_sum_content.sql`: one INSERT into `learning.problem_content`
  for `00000002-0000-4000-8000-00000000002c`, `version = 1`, `status =
  'PUBLISHED'`. Section mapping (columns are fixed by V1):
  `explanation` = A (original beginner explanation, several short paragraphs)
  + hints (progressive, 3+); `approaches` = C+D (array: brute force AND
  optimized hashmap, each with name, description, **Java 25 code**, complexity
  notes); `execution_trace` = E (step-by-step table for nums=[2,7,11,15],
  target=9); `complexity_comparison` = H (Big-O comparison data: time/space,
  both approaches); `test_cases` = G (≥2 visible + ≥2 hidden, with inputs,
  expected outputs, explanation); `knowledge_checks` = I (3-5 questions,
  multiple-choice with feedback); `visualization` = B (reference to the
  `array-hashmap` primitive — id/name + problem link, no step data here).
  **License constraint:** all prose and code is ORIGINAL — do not copy
  LeetCode statement text (titles/slugs/difficulties are facts; explanations,
  hints, solutions, tests, and questions are authored here).
- **D5 — Visualization step schema + content.** Define a JSON Schema
  (draft 2020-12) for a step sequence: `{ problemId (UUID), primitive (name,
  must exist in `visualization.primitive`), version (integer), steps (array) }`
  with per-step `{ action, target, data }` where action/target vocabularies
  are defined by the primitive spec (seeded `array-hashmap` actions: scan,
  lookup, record; targets: array, hashmap — extend the vocabulary ONLY via
  the primitive spec, never ad-hoc). New migration
  `V2__visualization_content.sql`: create the per-problem table
  (`visualization.visualization`: problem_id UUID **plain remote reference —
  no FK** (cross-DB rule), primitive reference, version, status, steps JSONB,
  timestamps; follow the V1 naming/style conventions) and seed the Two Sum
  walkthrough for nums=[2,7,11,15], target=9 (scan → lookup → record →
  found, with renderer-relevant state data per step). The validator runs in
  the service; unit tests prove malformed sequences are rejected (unknown
  action, unknown target, malformed step data, missing required fields,
  non-array steps — ≥5 negative cases); an integration test proves the seeded
  content validates and is served.
- **D6 — Cross-service references.** visualization references learning's
  problem ids as plain UUIDs; use the literal Two Sum id from the seed at
  authoring time (above). No cross-DB FKs, no runtime cross-service reads.
- **D7 — Auth.** No gateway/security-config changes: JWT is already required
  at the edge. In-service, every new endpoint requires the `PROBLEM_VIEW`
  authority (method security per the P2 pattern, constructor-injected).
  Negative tests: unauthenticated → 401 (live via gateway + integration);
  token lacking PROBLEM_VIEW → 403 (slice/integration test with a crafted
  test-only token — all six seeded roles hold PROBLEM_VIEW, so the wrong-role
  negative must be synthesized).
- **D8 — Observability inherits.** common-web/common-events already provide
  tracing/metrics/correlation (P2.5). New endpoints must appear in traces with
  a `correlation.id` attribute and in Prometheus HTTP metrics — verified live
  (AC6). No per-service observability code.

## Requirements (industry standard)

Per `.kilo/agent/implementer.md`: constructor injection only; Bean Validation
on all request inputs; no TODOs/stubs; `X-Correlation-Id` propagation
unchanged (inherited); no plaintext secrets; no cross-DB FKs; structured JSON
logs; unit + Testcontainers integration tests for all new logic and
persistence; security negative tests for every new endpoint.

## Acceptance criteria (testable)

- **AC1.** Catalog: `GET /api/v1/categories` returns 23 categories;
  `GET /api/v1/problems` serves all 150 (paged/unfiltered count = 150);
  filters work (categorySlug=hashmap, difficulty=EASY/MEDIUM/HARD spot
  checks). Verified by integration tests on the seeded schema AND a live
  count probe.
- **AC2.** `GET /api/v1/problems/two-sum` returns metadata + topics +
  PUBLISHED v1 content with every section key present (D4 mapping); hidden
  test cases stripped (visible count in response = visible count in seed;
  hidden count = 0 in response, > 0 in DB).
- **AC3.** Versioning: content v1 PUBLISHED is returned by default; a second
  PUBLISHED version for the same problem violates the unique partial index
  (integration test asserting the constraint); non-PUBLISHED content is never
  served (status filter test).
- **AC4.** Visualization: seeded Two Sum steps served via
  `GET /api/v1/visualizations/00000002-0000-4000-8000-00000000002c/steps` and
  pass schema validation; validator rejects ≥5 malformed variants (unit);
  primitives endpoint serves `array-hashmap`.
- **AC5.** Security negatives: no token → 401 (live via gateway +
  integration); token without PROBLEM_VIEW → 403 (test).
- **AC6.** Observability: a live traced request through the gateway shows
  gateway + learning (and visualization) spans with matching
  `correlation.id`; `/actuator/prometheus` on learning/visualization exposes
  the new endpoints' HTTP metrics; log lines carry correlationId/traceId.
- **AC7.** Suites: `mvn -B -ntp test` green full reactor; integration suite
  green (learning + visualization now carry real Testcontainers coverage).
- **AC8.** Hygiene + delivery: `git grep` TODO/stub/secret scans clean;
  CHECKLIST + RUNBOOK updated in the same commit; `helm template` for all
  charts still renders (no chart changes expected — prove it); deviations
  ADR'd (next free number: **ADR-010** — ADR-009 was consumed by the P3-0
  escalation). Migration replay per the standing F12 rule is part of this
  AC: all learning (V1-V4) + visualization (V1-V2) migration files
  replayed clean against a throwaway Postgres before the reply.

## Verification commands (run all; paste raw output into the reply)

```powershell
# From the repo root:
mvn -B -ntp test
mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"
git grep -niE "TODO|FIXME|placeholder" -- services        # must return nothing
git grep -nE "BEGIN (RSA |EC )?PRIVATE KEY"               # must return nothing

# Migration replay (standing F12 rule): EVERY time a migration file is
# authored/edited, and once more before replying — throwaway
# postgres:17-alpine container; per service drop/create the schema, replay
# its files in version order with psql -v ON_ERROR_STOP=1; expect ALL clean
# (learning V1-V4, visualization V1-V2). P3-0 precedent: two seeded
# migrations were broken on fresh DBs and only the replay caught them.

# Live (from deploy/):
docker compose --profile full up -d --build learning visualization
docker compose --profile full ps

# Auth (bootstrap admin from RUNBOOK; PowerShell JSON via temp files under
# C:\Users\Home\AppData\Local\Temp\opencode\):
curl.exe -i -X POST http://localhost:8080/api/v1/auth/login -H "Content-Type: application/json" -d "@C:\Users\Home\AppData\Local\Temp\opencode\p3-login.json"
# then with the access token:
curl.exe -i -H "Authorization: Bearer <token>" "http://localhost:8080/api/v1/categories"
curl.exe -i -H "Authorization: Bearer <token>" "http://localhost:8080/api/v1/problems?size=150"
curl.exe -i -H "Authorization: Bearer <token>" "http://localhost:8080/api/v1/problems/two-sum"
curl.exe -i -H "Authorization: Bearer <token>" "http://localhost:8080/api/v1/visualizations/00000002-0000-4000-8000-00000000002c/steps"
curl.exe -i "http://localhost:8080/api/v1/categories"                       # expect 401
curl.exe -s http://localhost:9090/api/v1/targets                            # learning+visualization up

# Traces + metrics (AC6): Tempo search by service.name=learning for the probe
# window; docker compose exec -T learning wget -qO- http://localhost:8083/actuator/prometheus

# Charts (no changes expected):
helm template learning deploy/helm/learning
helm template visualization deploy/helm/visualization
```

## Definition of done

Per `.kilo/agent/implementer.md`: unit tests for all new logic (catalog
services, content stripping, step validator); Testcontainers integration tests
for all new persistence (learning catalog/content, visualization content);
security negatives (401/403) for every new endpoint; full reactor green;
`docs/CHECKLIST.md` (tracker row status + resume point + any new
follow-ups — phase boxes/gate items are Supervisor-graded at the gate) and
`docs/RUNBOOK.md` (new endpoints, query recipes) updated **in the same commit**;
ADR filed for any deviation (next: ADR-010); this brief's `## Reply` appended
with all pasted verification output.

## Constraints

- No scope creep; anything discovered outside the boundaries goes into the
  reply as a proposed follow-up, never into the diff.
- Deviations from this brief or the architecture plan require an ADR.
- Do NOT push to origin; commit locally (Supervisor handles push/CI at gate).
- Windows dev host: PowerShell 5.1; `curl.exe`; quote `-D` args; no `&&`
  chains; JSON bodies via temp files.
- Do not touch the monitoring stack containers; work with the `full` profile.

## Reply

(Append below: summary, evidence per AC, deviations + ADR refs, follow-ups.)

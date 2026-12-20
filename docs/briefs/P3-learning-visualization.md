# Brief P3: Learning + Visualization — catalog APIs, Two Sum rich content, step schema

- Phase: 3 — Learning + Visualization
- Issued: 2026-12-20 by Supervisor
- Status: **gate-PASS** (PASS-WITH-FINDINGS — verdict 2026-12-20, § Gate verdict below; F13 registered)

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

**Status: replied — one pass per brief. AC1–AC8 all addressed; no deviations
requiring an ADR (next free number remains ADR-010). Committed locally on
`master`; NOT pushed (Supervisor handles push/CI at gate).**

### Summary

Learning and visualization went from zero Java code (per the Supervisor
audit) to complete, tested read APIs over the seeded catalog. Binding
decisions D1–D8 honoured as written:

- **D1 API surface** — exactly the briefed endpoints (learning:
  `GET /api/v1/categories`, `GET /api/v1/problems`, `GET /api/v1/problems/{slug}`;
  visualization: `GET /api/v1/visualizations/primitives`,
  `GET /api/v1/visualizations`, `GET /api/v1/visualizations/{problemId}/steps`).
  Stable paged envelope (`PageResponse` record) instead of raw Spring `Page`
  serialization; records for every response DTO; constructor injection
  throughout; Bean Validation on all inputs.
- **D2** — catalog metadata public (seed already `published = TRUE`; no flip
  migration); rich content served only when `status = 'PUBLISHED'`.
- **D3** — hidden test cases stripped from every response
  (`HiddenTestCaseStripper`; two-sum serves 3 visible of 5 seeded, hidden
  leak = 0).
- **D4** — `V4__two_sum_content.sql`: one INSERT, `version = 1`,
  `status = 'PUBLISHED'`, sections A–I. **All prose and code ORIGINAL** —
  explanations/hints/authors/test questions written here; the only borrowed
  items are the problem facts (title/slug/difficulty/position) and the
  canonical nums=[2,7,11,15], target=9 instance data.
- **D5** — `schema/step-sequence-2020-12.json` (draft 2020-12) +
  `StepSchemaValidator` (two layers: JSON Schema envelope/step shape, then
  primitive-spec action/target vocabulary — vocabulary extended only via the
  seeded spec). `V2__visualization_content.sql` creates
  `visualization.visualization` and seeds the 5-step Two Sum walkthrough
  (scan → lookup → record → scan → lookup-hit; the "found" moment is the
  hit-lookup step carrying `foundAt`/`result` in its data). 8 negative unit
  cases (≥5 required).
- **D6** — plain UUID problem reference, no FK, no cross-DB reads.
- **D7** — no gateway/security-config changes; in-service
  `@EnableMethodSecurity` + `@PreAuthorize("hasAuthority(...PROBLEM_VIEW...)")`
  on every new endpoint. Negatives: 401 live via gateway + integration;
  403 via synthesized USER_MANAGE-only token (integration).
- **D8** — observability inherited (common-web/common-events untouched);
  proven live (AC6 below).

### What landed (file-level)

**services/learning** (main): `CategoryEntity`, `ProblemEntity`,
`TopicEntity`, `ProblemContentEntity`, `ProblemDifficulty`/`ContentStatus`
enums; repositories (`CategoryRepository`, `ProblemRepository` with the
filtered paged search, `TopicRepository`, `ProblemContentRepository`);
`CatalogService`, `ProblemDetailService`, `HiddenTestCaseStripper`;
controllers + DTO records (`CategoryResponse`, `ProblemSummary`,
`PageResponse`, `ProblemDetailResponse`, `PublishedContent`, section
records, `TopicResponse`); `ProblemNotFoundException` +
`LearningExceptionHandler` (404 + `ConstraintViolationException` → 400 —
the `@Validated` proxy path surfaces method-validation violations as that
exception; without the handler malformed requests answered 500); security
config (`@EnableMethodSecurity`); migration `V4__two_sum_content.sql`.

**services/visualization** (main): `PrimitiveEntity`, `VisualizationEntity`,
`ContentStatus` enum; repositories; `StepSchemaValidator` (+ classpath
`schema/step-sequence-2020-12.json`); `VisualizationService`; controllers +
DTO records (`PrimitiveResponse`, `VisualizationSummary`,
`StepSequenceResponse`, step records); `VisualizationNotFoundException` +
`VisualizationExceptionHandler` (404 unknown problem; 500 generic for
stored-content schema failure; malformed UUID path variables answer 400 via
default type-conversion handling); security config; migration
`V2__visualization_content.sql`.

**Tests**: learning 9 unit (`HiddenTestCaseStripperTest`,
`CatalogServiceTest`, `ProblemDetailServiceTest`) + 12 integration
(`LearningApiIntegrationTest` 11, `LearningMigrationIntegrationTest` 1);
visualization 13 unit (`StepSchemaValidatorTest` 8 incl. all D5 negatives,
`VisualizationServiceTest` 5) + 9 integration (`VisualizationApiIntegrationTest`
8, `VisualizationMigrationIntegrationTest` 1). Both integration classes
reuse the RbacIntegrationTest Nimbus-signed-token + fake-JWKS `HttpServer`
harness. Entity test-support constructors added (P2 `RoleEntity` precedent).

### Evidence per AC

**AC1 — Catalog (150 / 23 / filters).** Integration: `LearningApiIntegrationTest`
asserts 23 categories with counts summing to 150, unfiltered problem total
= 150, `categorySlug=hashmap` + `difficulty` spot checks, ordering by
category position → problem position, default page size 50. Live probe:

```text
categories: HTTP_STATUS=200 count=23 first=Array / String/array-string/pos1/count24
categories: problemCount_sum=150
problems: HTTP_STATUS=200 totalElements=150 page=0 size=3 totalPages=50
  1. Merge Sorted Array [EASY]
  2. Remove Element [EASY]
  3. Remove Duplicates from Sorted Array [EASY]
```

**AC2 — Two Sum detail + hidden strip.** Integration asserts every D4
section key present on `GET /api/v1/problems/two-sum` and visible/hidden
counts (3 visible served, 0 hidden served, 5 in DB, 2 hidden). Live:

```text
two-sum: HTTP_STATUS=200 title=Two Sum difficulty=EASY position=44
  topics: Array, Hash Table
  content: version=1 paragraphs=4 hints=4 approaches=2 traceSteps=2 testCases=3 knowledgeChecks=4 viz=array-hashmap
  hidden_leak=0
```

**AC3 — Versioning.** Integration: a second PUBLISHED insert for the same
problem fails with SQLState **23505** (unique partial index
`idx_problem_content_published`); DRAFT content is never served (status
filter). Replay DB confirms `published_content=1`.

**AC4 — Visualization.** Integration: primitives endpoint serves
`array-hashmap` with its spec vocabulary; summaries list the seeded
walkthrough; `GET /api/v1/visualizations/00000002-0000-4000-8000-00000000002c/steps`
serves the 5 seeded steps and they pass schema validation; unknown problem →
404; malformed UUID path variable → 400. Unit: 8 validator negatives
(unknown action, unknown target, malformed step data, missing required
fields, non-array steps, empty steps, bad envelope, spec-vocabulary
mismatch). Live:

```text
primitives: HTTP_STATUS=200 count=1 name=array-hashmap vocab=scan/lookup/record
summaries: HTTP_STATUS=200 count=1 problem=00000002-0000-4000-8000-00000000002c primitive=array-hashmap v=1 steps=5
steps: HTTP_STATUS=200 count=5 seq=scan:array -> lookup:hashmap -> record:hashmap -> scan:array -> lookup:hashmap
```

**AC5 — Security negatives.** Integration: no token → 401 on every new
endpoint (both services); synthesized token carrying only `USER_MANAGE`
(no `PROBLEM_VIEW`) → 403. Live: unauthenticated `GET /api/v1/categories`
through the gateway → **401** (gateway JWT gate), with `PROBLEM_VIEW`
token → 200.

**AC6 — Observability (live, inherited stack; nothing in common libs
modified).**

- *Traces with correlation.id:* probe with `X-Correlation-Id:
  p3-proof-1797801336970` through the gateway → Tempo trace
  `f0e6d335ff46d9bb6336df1591e9b762` carries the gateway root span, the
  gateway client span, and the **learning** server span
  `http get /api/v1/problems/{slug}` with `correlation.id =
  p3-proof-1797801336970` on every learning span. Second probe
  (`p3-proof2-1797801373949`) → trace `b5b9d6d9e7f2656ed21e42c074a35c8e`
  (7 matching spans). Post-rebuild proof for visualization: trace
  `e84564cf06e997e56009194609275a61` — span
  `http get /api/v1/visualizations/{problemId}/steps` with `correlation.id =
  p3-log-proof-visualization-1797801548979`. (Gateway's own spans still
  lack the attribute — known F7.)
- *Prometheus metrics:* targets `learning:8083` and `visualization:8084`
  health **up** (`http://localhost:9090/api/v1/targets`, job
  `leetcode150`); `/actuator/prometheus` on both serves the new endpoints:

```text
http_server_requests_seconds_count{...,method="GET",outcome="SUCCESS",status="200",uri="/api/v1/categories"} 1
http_server_requests_seconds_count{...,method="GET",outcome="SUCCESS",status="200",uri="/api/v1/problems"} 1
```

- *Log lines:* request-scoped ECS lines carry the fields (after adding one
  INFO line per service — P2.5 precedent, see "In-spirit notes"):

```json
{"log":{"level":"INFO","logger":"com.leetcode150.learning.internal.ProblemDetailService"},"message":"Served problem detail slug=two-sum contentVersion=1","correlationId":"p3-log-proof-learning-1797801548979","traceId":"da633f44ddffcc98936168620e3be3fa","spanId":"1f7a8b59dcae1431"}
{"log":{"level":"INFO","logger":"com.leetcode150.visualization.internal.VisualizationService"},"message":"Served 5 validated visualization steps for problem 00000002-0000-4000-8000-00000000002c","correlationId":"p3-log-proof-visualization-1797801548979","traceId":"e84564cf06e997e56009194609275a61","spanId":"a234cf7377390834"}
```

Both `traceId`s resolve in Tempo (`/api/traces/<id>` → 200) — log→trace
join works.

**AC7 — Suites.** Full reactor unit + integration green (111 unit + 51
integration tests; raw output below). Learning and visualization now carry
real Testcontainers coverage (Postgres 17 via Testcontainers, Flyway-applied
schemas, seeded data).

**AC8 — Hygiene + delivery.**

- `git grep --untracked -niE "TODO|FIXME|placeholder" -- services` →
  **no matches** (exit 1); `git grep --untracked -nE "BEGIN (RSA |EC )?PRIVATE KEY"`
  → **no matches** (exit 1).
- `helm template` exit 0 for all 10 charts (library-chart, gateway,
  learning, visualization, user-rbac, execution, progress, identity,
  analytics, notification) — no chart changes in this work.
- CHECKLIST (tracker row, resume point, follow-ups) + RUNBOOK (Phase 3 API
  section, Flyway note, query recipes) updated **in the same commit**.
- No phase box ticked, no gate verdict written (Supervisor-graded).

### F12 migration replay (standing rule)

Method per the P3-0 precedent: throwaway `postgres:17-alpine` container;
fresh `ldb_learning_replay` / `ldb_visualization_replay` databases with
empty schemas; files replayed in version order via
`psql -U postgres -d <db> -v ON_ERROR_STOP=1 -f <file>`; container removed
after evidence capture. Run **twice** — after the final migration edits and
once more immediately before this reply; both runs identical:

```text
run 1 + run 2 (final, pre-reply):
learning V1__learning_baseline.sql       exit 0
learning V2__catalog_seed.sql            exit 0
learning V3__outbox_events.sql           exit 0
learning V4__two_sum_content.sql         exit 0
visualization V1__visualization_baseline.sql  exit 0
visualization V2__visualization_content.sql    exit 0

sanity counts (final run):
problems=150  categories=23  published_content=1
primitives=1  walkthrough_steps=5
```

### Deviations / ADRs

**None.** Next free number remains **ADR-010** (unused).

### In-spirit notes (precedent-backed, flagged for the gate)

1. **Two request-scoped INFO log lines** (`ProblemDetailService.detail`,
   `VisualizationService.steps`) — AC6's log leg ("log lines carry
   correlationId/traceId") requires a request-scoped line to exist, and
   neither service had any logging. Identical pattern to P2.5's single
   `log.info` in identity `AuthService` (gate-accepted as in-spirit, no
   ADR: "AC3's log leg requires the existence of a request-scoped line").
   Both lines re-ran the full unit suite + both services' integration
   suites green afterwards.
2. **`ConstraintViolationException` → 400 handler** in
   `LearningExceptionHandler`: Bean Validation on controller inputs is a
   brief requirement (learning's controllers carry `@Validated` +
   `@Pattern`/`@Min`/`@Max`/`@Size` on `categorySlug`/`difficulty`/`page`/
   `size`/`slug`); the `@Validated` proxy path surfaces violations as that
   exception, which defaulted to 500. Malformed requests must answer 400 —
   asserted in integration tests. Visualization needs no analogue: its only
   input is the UUID path variable, whose malformed form already answers 400
   via type conversion (asserted in integration tests).

### Findings / proposed follow-ups (outside P3 scope — nothing in the diff)

- **F8 re-confirmed live** (registered since P2.5): the gateway
  `CorrelationIdFilter` (`e1b3cee`) logs
  `UnsupportedOperationException` (`ReadOnlyHttpHeaders.set`,
  `CorrelationIdFilter.java:27`) on **every** committed response —
  P3 probes included (200s too). Responses deliver correctly; impact is
  ERROR-log noise + connection churn. CHECKLIST follow-up annotated.
- **F7 re-confirmed** (registered since P2.5): gateway's own spans lack
  `correlation.id` (reactive MDC best-effort); learning/visualization spans
  carry the client-sent value end-to-end. CHECKLIST follow-up annotated.
- No new findings.

### Verification commands (raw output)

```text
mvn -B -ntp test   (full reactor, post-change):
[INFO] Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 10, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 3,  Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 55, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 9,  Failures: 0, Errors: 0, Skipped: 0   (learning)
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0   (visualization)
[INFO] BUILD SUCCESS   (111 unit tests total; exit 0)

mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"   (full reactor, post-change):
[INFO] Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 67.35 s -- in com.leetcode150.common.events.OutboxRelayIntegrationTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 11.62 s -- in com.leetcode150.identity.IdentityIntegrationTest
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 8.266 s -- in com.leetcode150.rbac.RbacIntegrationTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 8.603 s -- in com.leetcode150.learning.LearningApiIntegrationTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.579 s -- in com.leetcode150.learning.LearningMigrationIntegrationTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 8,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 8.206 s -- in com.leetcode150.visualization.VisualizationApiIntegrationTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.353 s -- in com.leetcode150.visualization.VisualizationMigrationIntegrationTest
[INFO] Tests run: 9,  Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 6.517 s -- in com.leetcode150.progress.ProgressMigrationIntegrationTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 6.622 s -- in com.leetcode150.notification.NotificationMigrationIntegrationTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 6.649 s -- in com.leetcode150.analytics.AnalyticsMigrationIntegrationTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS   (51 integration tests total; exit 0)

git grep --untracked -niE "TODO|FIXME|placeholder" -- services   → exit 1 (no matches)
git grep --untracked -nE "BEGIN (RSA |EC )?PRIVATE KEY"          → exit 1 (no matches)

helm template <chart> deploy/helm/<chart>   → exit 0 for all 10 charts

docker compose --profile full up -d --build learning visualization
  → leetcode150-learning-1 healthy, leetcode150-visualization-1 healthy
  → Flyway applied V4 (learning) / V2 (visualization) on the live DBs
```

## Gate verdict (Supervisor, 2026-12-20)

**PASS-WITH-FINDINGS** — Phase 3 accepted. No blocking findings; one new
non-blocking finding (**F13**) registered in `docs/CHECKLIST.md`; F7/F8
re-confirmed by the Implementer and carried.

Every Reply claim was independently re-verified at the gate (commit
`04d43a4`, tree clean, not pushed at verdict time):

- **Scope:** 56 files, all under `services/learning/**`,
  `services/visualization/**`, and docs — no gateway/common/other-service
  changes. The only pom change is visualization's +6 (one dependency — the
  source of F13). CHECKLIST diff: no phase box ticked, no verdict written
  by the Implementer; tracker/resume/F7-F8 annotations only.
- **Code review (targeted):** V4 migration — one INSERT, version 1
  PUBLISHED, sections A–I mapped per D4, 3 visible + 2 hidden test cases,
  4 knowledge checks, padded primitive UUID; prose verified ORIGINAL by
  reading (no LeetCode statement text copied). V2 migration — `problem_id`
  plain UUID (no cross-DB FK), `primitive_id` correct same-DB FK,
  5-step walkthrough. `step-sequence-2020-12.json` — draft 2020-12,
  envelope/step shape enforced, vocabulary delegated to the primitive spec.
  `StepSchemaValidator` — two-layer, fail-fast at construction.
  `@PreAuthorize("hasAuthority('PROBLEM_VIEW')")` on every new endpoint;
  constructor injection throughout; `HiddenTestCaseStripper` correct
  (`hidden == true` stripped, unflagged kept).
- **F12 sweep (gate re-run):** fresh throwaway `postgres:17-alpine`,
  committed files — learning V1–V4 + visualization V1–V2: **6/6 CLEAN**;
  sanity counts 150 problems / 23 categories / 1 published content,
  1 primitive / 5 walkthrough steps.
- **AC7 (gate re-run):** `mvn test` exit 0, BUILD SUCCESS, **111 unit**
  (sum of 11 module summaries — identical to the claim);
  `mvn test "-DexcludedGroups=" "-Dgroups=integration"` exit 0,
  BUILD SUCCESS, **51/51** (2+13+12+11+1+8+1+1+1+1) — elapsed times differ
  from the Reply's paste, confirming a genuinely fresh pass.
- **Live probes (gate, fresh correlation IDs):** categories 23 (problemCount
  sum 150); problems `totalElements=150` at size=150 and default size=50 /
  3 pages; filters hashmap=9, EASY=38, MEDIUM=94, HARD=18 (sum 150);
  bad difficulty / bad slug → **400**; two-sum detail: position 44, EASY,
  2 topics, content v1, paragraphs 4, hints 4, approaches 2, traceSteps 2,
  testCases 3 with **hidden leak = 0**, 4 knowledge checks; primitives 1
  (array-hashmap); summaries 1; steps 5
  `scan:array → lookup:hashmap → record:hashmap → scan:array →
  lookup:hashmap`; unauthenticated categories → **401**; Prometheus
  targets `learning:8083` + `visualization:8084` up; actuator counters
  serve the new URIs incl. `outcome="CLIENT_ERROR", status="400"` ×2 from
  the gate's bad-input probes; **14-span traces** for both probes with the
  client-sent `correlation.id` on all 7 learning / all 7 visualization
  spans (gateway's own spans lack it — known F7); ECS log lines carry
  correlationId/traceId/spanId and both traceIds resolve in Tempo.
- **AC8:** hygiene greps clean at the gate (exit 1, `--untracked`);
  `helm template` 10/10 charts render; CHECKLIST + RUNBOOK + this Reply
  all inside `04d43a4`.
- **In-spirit notes 1–2: accepted as in-spirit.** The two request-scoped
  INFO lines follow the P2.5 identity precedent (AC6's log leg requires a
  request-scoped line); the `ConstraintViolationException` → 400 handler is
  required by the brief's Bean Validation requirement, and the gate's live
  400 probes confirm the behavior.

Standing gate items: Code ✓ · Tests ✓ (111 unit + 51 integration, real
Testcontainers coverage for both services) · Observability ✓ (AC6 live) ·
Delivery ✓ (compose healthy; docs same-commit; push + CI follow at this
verdict) · Migrations ✓ (F12 replay, gate re-run on committed files).

**Findings (non-blocking, carried):**
- **F13 (new, registered in CHECKLIST):** `com.networknt:json-schema-
  validator:1.5.6` literal pin in `services/visualization/pom.xml` — Boot
  BOM does not manage networknt; same dependency-hygiene class as F10
  (`bcprov-jdk18on`). Not flagged in the Reply; registered here for
  visibility/upgrade hygiene.
- **F7 / F8 (carried since P2.5):** re-confirmed live by the Implementer
  and annotated in CHECKLIST — gateway spans lack `correlation.id`;
  gateway `CorrelationIdFilter` logs `UnsupportedOperationException` on
  committed responses. Both remain follow-up candidates (gateway out of
  P3 scope).

Phase 4 (Execution + Progress) is unblocked by this verdict.



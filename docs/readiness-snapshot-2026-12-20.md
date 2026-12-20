# Readiness snapshot — 2026-12-20 (end of Phase 3)

Supervisor deliverable per the workflow plan step 5 ("Every 3 phases:
Supervisor produces a readiness snapshot — what works E2E, what's missing,
key risks"). Four phases have completed with gates (1, 2, 2.5, 3); this
snapshot was due at the Phase 3 gate and is produced at P4 issuance.

## What works end-to-end (gate-verified evidence)

**Identity & RBAC (Phase 2 — gate PASS-WITH-FINDINGS).** Register →
login → refresh rotation → JWKS → email verify (MailHog in dev) →
lockout; roles/permissions/assignment/audit; gateway RS256 JWT
validation with claim → authorities mapping. Secrets from Vault only;
JWT key pair under `secret/identity-jwt` (ADR-007).

**Observability (Phase 2.5 — gate PASS-WITH-FINDINGS).** OTel tracing +
metrics inherited by every service via the common libs; ECS structured
JSON logs; transactional outbox relay with explicit W3C `traceparent`
injection through Kafka; monitoring stack (OTel collector, Prometheus,
Grafana, Loki, Promtail, Tempo) under the additive compose `monitoring`
profile + k8s parity manifests. Live proof at the gate: gateway →
service → Kafka round trip visible in Tempo; Prometheus scraping;
Grafana rendering.

**Learning & Visualization (Phase 3 — gate PASS-WITH-FINDINGS).**
Seeded 150-problem catalog / 23 categories / filters (9/38/94/18);
Two Sum rich content sections A–I versioned (content v4); hidden test
cases stripped from every public response (strip verified live: leak
count 0); visualization JSON step-schema + API with a seeded walkthrough.
F12 migration discipline proven: 6/6 files replay clean.

**Platform baseline.** 111 unit + 51 integration tests green; CI +
Release green on `master` @ `8ce3b0d`; compose `full` + `monitoring`
stack healthy (21 containers); `helm template` renders all 10 charts;
Docker Hub images published per commit.

## What is missing

- **Phase 4 — Execution + Progress (brief issued today):** execution API
  + sandbox worker, judging pipeline (compile → visible → hidden),
  submission persistence + outbox → `submission-events`, progress
  consumer/streaks/bookmarks/notes. See `docs/briefs/P4-execution-progress.md`
  and ADR-010. F4a (`execution-worker` exits 0) closes with this phase.
- **Phase 5 — Frontend:** Vite/React/TS/MUI/Tailwind/Monaco/TanStack
  Query; Playwright E2E of the full Two Sum journey.
- **Phase 6 — Notification + Analytics consumers** (first-consumer
  pattern lands in Phase 4's progress service and is reused here).
- **Phase 7 — Admin & content ops** (publish workflow, audit viewer).
- **Phase 8 — Hardening / production readiness**, including the
  production sandbox security review (ADR-010 is its input).
- Known gaps: gateway routing contract tests (F5), k8s
  `kustomization.yaml` (F11), gateway spans lack `correlation.id` (F7).

## Key risks

1. **F8 — gateway `UnsupportedOperationException` on committed
   responses** (ERROR-level noise + connection churn; responses
   deliver correctly). Re-confirmed live on every P3 gateway probe.
   Gateway is out of scope for all issued briefs so far; fix before
   Phase 5 E2E traffic makes the noise load-bearing.
2. **F9 — trace discontinuity on inter-service RestClient hops**
   (identity → user-rbac). Phase 4 adds an execution → learning hop;
   the P4 brief mandates verifying continuity, not replicating blindly.
3. **Sandbox security surface (Phase 4).** Docker-socket access is
   worker-only (ADR-010 §3); the flag set is platform-agnostic, but
   Windows Docker Desktop vs Linux cluster parity is only documented,
   not proven, until Phase 8. Dev-only scope until then.
4. **F3 — dev-only literal secrets in the repo** (bootstrap-admin
   password, `.env.example`). Must be rotated/removed for production
   (Phase 8 sign-off item).
5. **Dependency hygiene.** Literal pins outside the Boot BOM
   (F10 `bcprov-jdk18on`, F13 `json-schema-validator`; Phase 4 will add
   `docker-java` — same class). Upgrade-hygiene follow-up, not
   blocking.
6. **F1/F2 — test-only hygiene:** one test `@Autowired` field
   injection; lockout-recovery coverage unit-only.
7. **Kafka consumer immaturity:** Phase 4 builds the platform's first
   consumer. Precedent gotcha documented: Testcontainers needs
   `apache/kafka:4.3.1` (3.9.x rejects Testcontainers 2.0.5's listener
   scheme).
8. **Cluster verification is structural only:** minikube is not
   running; the AC8 cluster-free precedent holds. k8s parity re-check
   belongs to Phase 8.

## Bottom line

Backend platform is production-shaped through Phase 3: auth, catalog,
observability, and event plumbing are gate-verified with live evidence.
Next up is the highest-risk backend phase (sandboxed execution); ADR-010
and the P4 brief were issued 2026-12-20.
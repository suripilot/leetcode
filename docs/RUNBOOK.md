# Runbook — local development stack

## Prerequisites

- Docker Desktop (or Docker Engine + Compose v2)
- JDK 25 and Maven only if you build outside Docker

## Start everything

```sh
cd deploy
cp .env.example .env   # adjust passwords/tokens if needed
docker compose --profile full up -d --build
```

This single command starts:

| Component    | Image                          | Host port          |
|--------------|--------------------------------|--------------------|
| PostgreSQL   | `postgres:17-alpine`           | 5432               |
| Redis        | `redis:7-alpine`               | 6379               |
| Kafka (KRaft)| `bitnamilegacy/kafka:3.9.0`    | 29092 (external)   |
| Vault (dev)  | `hashicorp/vault:2.2`          | 8200               |
| Config Server| built from `config-repo/`      | 8888               |
| Gateway      | built from source              | 8080               |
| 9 services + execution-worker | built from source | internal only |
| MailHog      | `mailhog/mailhog:v1.0.1`       | 8025 (UI)          |

For lighter work (infrastructure + config server + gateway only, without the
nine application services):

```sh
docker compose up -d --build
```

Compose profiles are additive only; there is no "minimal" profile (see
[ADR-001](adr/ADR-001-compose-profiles.md)). The observability stack runs
under a further additive `monitoring` profile — see
[Monitoring stack](#monitoring-stack-additive-monitoring-profile).

Database schemas are Flyway-managed and migrate on startup: the five
services' schemas (`learning`, `visualization`, `notification`, `progress`,
`analytics`) now behave like `identity`/`rbac` (Boot 4 requires
`spring-boot-flyway` next to `flyway-core` — see ADR-009, brief P3-0); the
learning catalog seed (150 problems / 23 categories) applies with them.
Phase 3 (brief P3) adds `learning` V4 (Two Sum rich content, one PUBLISHED
version) and `visualization` V2 (per-problem `visualization.visualization`
table + the seeded Two Sum walkthrough) — both apply on startup like the
rest.

## Verify

```sh
curl http://localhost:8080/actuator/health   # gateway
curl http://localhost:8888/actuator/health   # config server
```

Application services are reachable exclusively through the gateway:

```sh
curl http://localhost:8080/api/v1/...
```

Vault dev root token: `dev-root-token` (override with `VAULT_DEV_ROOT_TOKEN_ID`
in `.env`). Per-service secrets live under `secret/<service-name>` in KV v2,
seeded by the `vault-init` one-shot container.

MailHog UI: http://localhost:8025

## Monitoring stack (additive `monitoring` profile)

Brief P2.5 added the observability stack behind a further additive profile
(ADR-001 model): without `--profile monitoring`, the default and `full`
invocations start **nothing new**; with it, six containers come up healthy.

```sh
cd deploy
docker compose --profile full --profile monitoring up -d --build
docker compose --profile full --profile monitoring ps   # six healthy containers
```

| Component      | Image                                      | Host port            | Role |
|----------------|--------------------------------------------|----------------------|------|
| OTel Collector| `otel/opentelemetry-collector-contrib:0.167.0` | 4317 (gRPC), 4318 (HTTP) | receives OTLP traces from every service; exports to `tempo:4317` internally |
| Prometheus     | `prom/prometheus:v3.17.0`                  | 9090                 | file-based scrape of `/actuator/prometheus` (gateway + 8 application services = 9 targets; `config-server` and `execution-worker` are excluded — ADR-008 §4) |
| Grafana        | `grafana/grafana:13.4.0`                   | 3000                 | provisioned datasources (Prometheus/Tempo/Loki) + two dashboards |
| Loki           | `grafana/loki:3.6.11`                      | 3100                 | log store |
| Promtail       | `grafana/promtail:3.6.11`                  | — (internal)         | ships Docker container logs to Loki, labelled `compose_service` |
| Tempo          | `grafana/tempo:3.1.2`                      | 3200                 | trace store; the host port is dev-only so the brief's verification commands work from the host (ADR-008 §2) |

Config files live under `deploy/monitoring/**` (collector, prometheus, loki,
promtail, tempo, grafana provisioning + dashboards). Image tags are pinned;
the shell-less images (collector, loki, tempo) use binary `--version`
healthchecks.

Grafana dev credentials: `admin` / `admin` by default — override via
`GRAFANA_SECURITY_ADMIN_USER` / `GRAFANA_SECURITY_ADMIN_PASSWORD` in `.env`
(same dev-only precedent as the bootstrap admin above; never present in
production values). Anonymous **Viewer** access is enabled for dev so
unauthenticated probes (`/api/health`, `/api/search`) work; keep Grafana
bound to localhost in anything shared.

### Operator verification recipes

```sh
# Metrics scraped (Prometheus targets; every service target health "up"):
curl.exe -s http://localhost:9090/api/v1/targets

# A service's metrics endpoint (services are host-internal; run from inside):
docker compose exec -T identity wget -qO- http://localhost:8081/actuator/prometheus

# Traces: find a recent gateway trace, then fetch it by id (AC3/AC5 —
# the trace JSON carries a correlation.id span attribute):
curl.exe -s -G "http://localhost:3200/search" --data-urlencode "limit=5" --data-urlencode "q={resource.service.name=`"gateway`"}"
curl.exe -s "http://localhost:3200/api/traces/<traceId>"

# Logs by correlation id (Loki; Promtail labels every line with compose_service):
curl.exe -s -G "http://localhost:3100/loki/api/v1/query_range" --data-urlencode "query={compose_service=`"identity`"} |~ `"<correlation-id>`"" --data-urlencode "limit=5"

# Kafka round trip: raw records + headers on user-events (traceparent leg):
docker compose exec -T kafka kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic user-events --from-beginning --max-messages 3 --property print.headers=true
```

Grafana UI: http://localhost:3000 — dashboards *Platform overview* (HTTP
rate, JVM heap, outbox published/failed, `up`) and *Correlation lookup*
(paste a correlation id; logs panel links each line's `traceId` into Tempo).

### k8s parity

`deploy/k8s/monitoring/` carries the same stack (namespace `leetcode150`:
collector + prometheus + loki + promtail DaemonSet + tempo + grafana, with
ConfigMap-provisioned datasources/dashboards embedded in the Grafana
manifest) and `deploy/k8s/networkpolicy.yaml` allows Prometheus scraping,
OTLP ingest to the collector, Grafana UI access, and collector/Grafana →
Tempo/Loki — `default-deny-ingress` stays intact.

```sh
kubectl apply -f deploy/k8s/monitoring/
kubectl apply -f deploy/k8s/networkpolicy.yaml
```

## Auth (identity & user-rbac)

Phase 2 turned the gateway from blanket-401 into real JWT validation:
identity signs RS256 access tokens and serves `GET /oauth2/jwks` (identity is
host-internal in compose — check from inside the network with
`docker compose exec identity wget -qO- http://localhost:8081/oauth2/jwks`).

Dev flow through the gateway (port 8080):

1. `POST /api/v1/auth/register` — creates user + credentials (argon2id),
   assigns the default `FREE_USER` role via user-rbac's internal API, sends a
   verification email.
2. Open the MailHog UI (http://localhost:8025), take the verification token
   from the email (or list messages via
   `GET http://localhost:8025/api/v2/messages`), then
   `POST /api/v1/auth/verify-email`.
3. `POST /api/v1/auth/login` → access token (15m) + opaque refresh token (30d).
   Refresh rotates on every use; reusing a rotated token revokes the whole
   family (re-login required). 5 failed logins lock the account for 15m.
4. Call a protected route with `Authorization: Bearer <token>`.

Bootstrap admin (dev only): `vault-init` seeds `secret/identity` with
`leetcode150.bootstrap-admin.email` / `.password` (defaults
`admin@leetcode150.dev` / `Dev-Bootstrap-Admin-2026!`, override via
`BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` env on the `vault-init`
service). identity seeds that account with `SUPER_ADMIN` on first start, so
the `ROLE_MANAGE`-protected assignment API is callable. Never present in
production values.

New env keys on identity (compose + Helm values already set them):
`USER_RBAC_URI` (default `http://user-rbac:8082`), `SMTP_HOST`, `SMTP_PORT`
(MailHog `mailhog:1025`). Non-secret tuning lives in `config-repo/identity.yaml`
(issuer, token TTLs, lockout threshold/duration, `mail.from`) and
`config-repo/user-rbac.yaml` (default role).

Vault keys added by Phase 2:

| Path | Keys | Seeded by |
| --- | --- | --- |
| `secret/identity` | `leetcode150.service.token`, `leetcode150.bootstrap-admin.email`, `leetcode150.bootstrap-admin.password` (plus DB creds) | `vault-init` |
| `secret/user-rbac` | `leetcode150.service.token` (plus DB creds) | `vault-init` |
| `secret/identity-jwt` | `leetcode150.jwt.private-key` (base64 PKCS#8), `leetcode150.jwt.key-id` | **never seeded** — identity auto-bootstraps in dev; production operators pre-seed (ADR-007) |

The shared service token guards `/internal/v1/**` on user-rbac
(`X-Service-Token` header); those endpoints are not routed through the
gateway, and the k8s NetworkPolicy has an explicit identity → user-rbac allow
rule. Login fails closed (503) when user-rbac is unreachable.

## Phase 3 — Learning & visualization APIs

Brief P3 added the catalog + rich-content read APIs. Both services are
host-internal in compose (learning :8083, visualization :8084); probe them
through the gateway (port 8080) with a JWT carrying the `PROBLEM_VIEW`
authority — every seeded role has it (see the Auth section for login). No
token → 401 at the gateway; a token lacking `PROBLEM_VIEW` → 403 from the
service.

| Endpoint | Service | Notes |
| --- | --- | --- |
| `GET /api/v1/categories` | learning | 23 categories (name, slug, position) each with its problem count — counts sum to 150 |
| `GET /api/v1/problems` | learning | paged catalog (`page`/`size`, default 50); filters `categorySlug`, `difficulty` (EASY/MEDIUM/HARD); sorted by category position → problem position |
| `GET /api/v1/problems/{slug}` | learning | metadata + topics + the PUBLISHED rich-content version when one exists (else `content: null`); hidden test cases are stripped from every response |
| `GET /api/v1/visualizations/primitives` | visualization | primitive vocabulary (name + step spec: actions/targets) |
| `GET /api/v1/visualizations` | visualization | summary per published walkthrough (problemId, primitive, version, step count) |
| `GET /api/v1/visualizations/{problemId}/steps` | visualization | schema-validated step sequence; 404 when the problem has none |

Content rules: rich content is versioned (`learning.problem_content`, at
most one PUBLISHED version per problem — unique partial index, a second
PUBLISHED insert fails with SQLState 23505); only `status = 'PUBLISHED'`
rows are ever served. Visualization references learning's problem ids as
plain UUIDs (no cross-DB FKs, no runtime cross-service reads). Every served
step sequence is validated against the JSON Schema (draft 2020-12) plus the
primitive spec's action/target vocabulary before it leaves the service.

Query recipes (PowerShell 5.1 — note the `\"` quoting for the JSON body):

```sh
# Login (bootstrap admin, dev) and capture the token:
$login = curl.exe -s -X POST http://localhost:8080/api/v1/auth/login -H "Content-Type: application/json" -d '{\"email\": \"admin@leetcode150.dev\", \"password\": \"Dev-Bootstrap-Admin-2026!\"}' | ConvertFrom-Json
$tok = $login.accessToken

# Catalog + filters + paging:
curl.exe -s -H "Authorization: Bearer $tok" "http://localhost:8080/api/v1/categories"
curl.exe -s -H "Authorization: Bearer $tok" "http://localhost:8080/api/v1/problems?categorySlug=hashmap&difficulty=EASY&size=5"

# Two Sum detail (published v1 content; 3 visible test cases, hidden stripped):
curl.exe -s -H "Authorization: Bearer $tok" "http://localhost:8080/api/v1/problems/two-sum"

# Seeded Two Sum walkthrough (5 steps, scan/lookup/record vocabulary):
curl.exe -s -H "Authorization: Bearer $tok" "http://localhost:8080/api/v1/visualizations/00000002-0000-4000-8000-00000000002c/steps"

# Per-service metrics (host-internal; run from inside the network):
docker compose exec -T learning wget -qO- http://localhost:8083/actuator/prometheus
docker compose exec -T visualization wget -qO- http://localhost:8084/actuator/prometheus
```

## Phase 4 — Execution & judging

Brief P4 adds the submission pipeline. `execution` runs as TWO containers:
the **API** (`execution`, :8085 — enqueues submissions and serves
owner-scoped reads only; it never touches Docker) and the **worker**
(`execution-worker`, no web server — `--spring.profiles.active=worker`,
the `SmartLifecycle` poll loop that judges QUEUED rows in ephemeral
sandboxes, ADR-010 §2–3). **F4a closure note:** before this slice
`execution-worker` exited 0 immediately (no worker code existed); it now
stays `Running` — `docker compose -f deploy/docker-compose.yml ps` must
show it Running, and its preflight fails LOUDLY (non-zero exit) when the
sandbox image is missing. Both execution containers require
`LEARNING_URI=http://learning:8083` in deployments (compose and helm); the
`application.yml` default `http://localhost:8083` is only for local runs
and yields 422 on submissions inside containers.

### One-time setup on an existing dev volume

The init scripts only run on first start / explicit invocation, so on a
pre-existing volume do this once before the first Phase 4 stack start:

```sh
# 1. The database — init-databases.sql now includes ldb_execution, but it
#    only runs on a fresh volume:
docker compose -f deploy/docker-compose.yml exec -T postgres \
  psql -U postgres -c "CREATE DATABASE ldb_execution;"

# 2. Vault re-seed — `vault kv put` overwrites the whole secret, so re-run
#    the one-shot seeder (secret/execution: DB creds + service token +
#    sandbox-image key; secret/learning: DB creds + the service token
#    guarding the D4 internal judging endpoint):
docker compose -f deploy/docker-compose.yml run --rm vault-init

# 3. The sandbox image — built ONCE per environment (CI does NOT build it):
docker build -t leetcode150/execution-sandbox:latest sandbox-image/
```

Then start the stack as usual (`docker compose --profile full up -d
--build`); Flyway migrates the `execution` schema (V1–V2) on startup.

### Worker profile & the poll loop

The worker polls `execution.submission` every
`leetcode150.execution.poll-interval` (default 1s), judges QUEUED rows,
and writes COMPLETED + verdict in the SAME transaction as the
`submission-events` outbox row (relayed to Kafka, traceparent +
correlation id included). Resource limits (`timeout`, `compile-timeout`,
`max-memory-mb`, `max-pids`) come from `config-repo/execution.yaml`; the
sandbox image reference is a Vault secret (`secret/execution`). Startup
recovery: any row still RUNNING after a restart reverts to QUEUED (single
worker instance owns the queue — ADR-010 §2). The Docker socket is
mounted into `execution-worker` ONLY — the API container and every other
service stay socket-free (ADR-010 §3).

### Worker Docker socket permissions (`DOCKER_GID`)

The worker image runs as non-root `1001:1001`; on Linux hosts the mounted
`/var/run/docker.sock` is normally owned by a non-root group (e.g. `docker`
or `root:root 0660`). Compose adds the socket's group to the worker via
`group_add: ["${DOCKER_GID:-0}"]` — the default `0` (root group) works on
Docker Desktop, where the socket is `root:root` 0660. On a Linux host, set
the group before starting the stack:

```sh
DOCKER_GID=$(stat -c %g /var/run/docker.sock) docker compose -f deploy/docker-compose.yml --profile full up -d execution-worker
```

**Troubleshooting:** if `execution-worker` exits 1 with `Worker preflight
failed: Docker daemon unreachable` and the cause chain shows
`java.net.BindException: Permission denied` on `/var/run/docker.sock` even
though the socket is mounted, the process lacks permission on the socket —
it is a group mismatch, not a missing mount. Fix the `DOCKER_GID` value
(above) and recreate the worker
(`docker compose -f deploy/docker-compose.yml --profile full up -d --force-recreate execution-worker`).
Do not switch the container to root or move the socket mount.

### API surface

| Endpoint | Authority | Notes |
| --- | --- | --- |
| `POST /api/v1/submissions` | `SOLUTION_SUBMIT` | 202 `{submissionId, status: QUEUED}`; full judging incl. hidden cases |
| `POST /api/v1/executions` | `SOLUTION_EXECUTE` | 202, same body; visible-only dry run (hidden never run, D6) |
| `GET /api/v1/submissions/{id}` | `SOLUTION_SUBMIT` | owner-scoped (404 for foreign/unknown); result fields null while QUEUED/RUNNING |
| `GET /api/v1/executions/{id}` | `SOLUTION_EXECUTE` | owner-scoped |
| `GET /api/v1/submissions?problemId&page&size` | `SOLUTION_SUBMIT` | own submissions, newest first; flat pagination envelope; size ≤ 100 |

Verdicts: `ACCEPTED` / `WRONG_ANSWER` / `TIME_LIMIT_EXCEEDED` /
`COMPILE_ERROR` / `RUNTIME_ERROR`. Hidden test data never appears in any
response or log (decision D6); the judging-content endpoint
(`/internal/v1/problems/{id}/judging`) is service-token guarded and NOT
gateway-routed.

### User-code contract (sandbox harness)

- The submission must define `class Solution` in the default package.
- The entry method is the camelCase of the problem slug (`two-sum` →
  `twoSum`) and must be public.
- Parameters are bound BY NAME from each test case's `input` JSON object
  (Two Sum: `int[] nums, int target`); the return value is serialized to
  JSON and compared with the case's `expectedOutput`.
- Java only in P4 (`language: java`); the code body is capped at 65 536
  characters.

### Probes (PowerShell 5.1 — note the `\"` quoting for the JSON body)

```sh
# Login per the Phase 3 section → $tok (seeded roles carry
# SOLUTION_SUBMIT / SOLUTION_EXECUTE).

# Submit (202 QUEUED):
$sub = curl.exe -s -X POST http://localhost:8080/api/v1/submissions -H "Authorization: Bearer $tok" -H "Content-Type: application/json" -d '{\"problemId\": \"00000002-0000-4000-8000-00000000002c\", \"language\": \"java\", \"code\": \"class Solution { public int[] twoSum(int[] nums, int target) { for (int i = 0; i < nums.length; i++) { for (int j = i + 1; j < nums.length; j++) { if (nums[i] + nums[j] == target) { return new int[] { i, j }; } } } return new int[0]; } }\"}' | ConvertFrom-Json

# Poll until COMPLETED (the worker polls every 1s; judging adds seconds):
curl.exe -s -H "Authorization: Bearer $tok" "http://localhost:8080/api/v1/submissions/$($sub.submissionId)"

# Run mode (visible-only dry run):
curl.exe -s -X POST http://localhost:8080/api/v1/executions -H "Authorization: Bearer $tok" -H "Content-Type: application/json" -d '{\"problemId\": \"00000002-0000-4000-8000-00000000002c\", \"language\": \"java\", \"code\": \"class Solution { public int[] twoSum(int[] nums, int target) { return new int[] { 0, 1 }; } }\"}'
```

### Progress consumer & API (P4b units 1–2)

`progress` consumes `submission-events` (group `progress-submission-consumer`,
`auto-offset-reset: earliest` — events published while progress was down are
still applied; dedupe via `progress.consumer_dedup` makes replays safe) and
maintains `user_problem_state` + `streak` (UTC day boundaries per
`leetcode150.progress.streak-timezone`, decision D7). Offsets commit only
after the listener transaction commits, so a crash between apply and commit
redelivers — the dedupe table absorbs it. Ops notes:

- **Backlog on first boot:** a fresh consumer group replays the full
  `submission-events` backlog (earliest). If the stack was used before the
  progress consumer existed, expect pre-existing ACCEPTED submissions to
  land as solved state on first start — verify `GET
  /api/v1/progress/summary` deltas against expectations, not absolutes.
- **Dedupe table growth:** `progress.consumer_dedup` rows are inserted per
  consumed eventId; safe to prune older-than-retention rows manually
  (`DELETE FROM progress.consumer_dedup WHERE processed_at < now() -
  interval '90 days'`), but pruning removes replay protection for events
  older than the prune window.
- **API** (`/api/v1/progress/**` via gateway → progress :8086,
  authority `PROBLEM_VIEW`; every endpoint owner-scoped — foreign/unknown
  ids never surface another user's data):

| Endpoint | Notes |
| --- | --- |
| `GET /api/v1/progress/summary` | owner-scoped solved/attempted counts + current/longest streak + last active date; zeros for an inactive user |
| `GET /api/v1/progress/{problemId}` | owner-scoped state for one problem; never-attempted → 200 with `status` null + zeroed counters (decision D7); literal `summary` segment wins over `{problemId}` |
| `POST /api/v1/progress/{problemId}/bookmark` | 200 `{"problemId","bookmarked":true}` — idempotent upsert (`ON CONFLICT DO NOTHING`) |
| `DELETE /api/v1/progress/{problemId}/bookmark` | 204 — idempotent (deleting a non-bookmark is still 204) |
| `GET /api/v1/progress/{problemId}/notes` | caller's own notes on one problem, oldest first |
| `POST /api/v1/progress/{problemId}/notes` | 201; body `{"body":"..."}` — blank or >4000 chars → 400 (Bean Validation + the `progress.note` CHECK) |
| `PUT /api/v1/progress/notes/{noteId}` | 200 with the updated note; foreign/unknown id → 404 |
| `DELETE /api/v1/progress/notes/{noteId}` | 204; foreign/unknown id → 404 |

Route-collision contract: the literal `summary`/`notes` segments always win
over the `{problemId}` UUID variable; a bare non-UUID literal
(`GET /api/v1/progress/notes`) is a 400 UUID-conversion failure, asserted by
the module integration tests.

### Windows vs Linux

The sandbox hardening flag set is platform-agnostic; Docker Desktop serves
`/var/run/docker.sock` to Linux containers identically (ADR-010
Consequences). The worker-only socket mount is the only `/var/run/docker.sock`
mount in compose besides promtail's. Cluster parity (NetworkPolicy,
socket-free alternatives) is Phase 8 work.

## Phase 5 — Frontend

The SPA ships like every service: `deploy/docker/Dockerfile.web`
(node:24-alpine build stage → pinned nginx:alpine runtime) + an nginx
vhost (`deploy/docker/nginx.conf`, SPA fallback + `/api/` reverse proxy
to the gateway), served by the compose `web` service on `:3000`.

### Dev mode (Vite, :5173)

```sh
cd frontend
npm run dev        # http://localhost:5173 — proxies /api to localhost:8080
```

The dev server proxies `/api` to the gateway (decision D3), so the SPA
only ever calls relative `/api/v1/**` paths — no CORS in any mode.

### Compose web service (:3000)

```sh
cd deploy
docker compose --profile full up -d --build web
docker compose ps web    # STATUS must reach "healthy" (busybox wget on /)
```

```powershell
# PS 5.1 probes (curl.exe, never the curl alias):
curl.exe -s -o NUL -w "%{http_code}`n" http://localhost:3000/               # 200 index
curl.exe -s -o NUL -w "%{http_code}`n" http://localhost:3000/learn/two-sum  # 200 SPA fallback
curl.exe -s -o NUL -w "%{http_code}`n" http://localhost:3000/api/v1/problems # 401 — proxied to the gateway
```

Port is `${WEB_PORT:-3000}` — it collides with Grafana's `GRAFANA_PORT`
(`.env.example` default 3000). If both are wanted, move one:
`$env:WEB_PORT = 3001` (or change `GRAFANA_PORT`).

### E2E (Playwright, against :3000)

Prereqs: the full stack is up under `--profile full` (gateway healthy,
MailHog on `:8025`) AND `web` is up and healthy (above). One-time
browser install, then the suite:

```sh
cd frontend
npx playwright install chromium   # one-time
npm run test:e2e                  # chromium, workers 1, retries 0
```

- `e2e/journey.spec.ts` — the full Two Sum journey: register →
  MailHog token (fetched from the `:8025` API by the test) → verify →
  login → roadmap → learn → visualization step controls → RUN a wrong
  answer → SUBMIT the known-good payload → ACCEPTED → dashboard solved
  delta. The Two Sum id is resolved from the catalog by slug, never
  hardcoded.
- `e2e/a11y.spec.ts` — axe scan of landing, login, roadmap, learning,
  workspace, dashboard; fails on any serious/critical violation
  (moderate/minor counts are logged, not blocking). Authenticated
  pages are reached via API-level register → verify → login and a
  refresh-token seeded into localStorage (seed only while empty —
  refresh tokens rotate).

### Troubleshooting

- **nginx 502 on `/api/**`** — the gateway is down/unhealthy:
  `docker compose ps gateway`; the vhost proxies to `http://gateway:8080`
  (no trailing slash — the full `/api/v1/**` URI passes through).
- **Deep link 404 on hard load/refresh** — the SPA fallback
  (`try_files $uri $uri/ /index.html` in `location /`) is missing or
  edited; restore it and rebuild the image.
- **E2E cannot fetch the verification token** — MailHog must answer on
  `:8025` (`profiles: ["full"]`): `curl.exe -s http://localhost:8025`
  must return the UI HTML; the token is a 43-char `[A-Za-z0-9_-]` string.
- **403 on register/submit through :3000** — the vhost strips `Origin`
  at the proxy boundary (`proxy_set_header Origin ""`): browsers attach
  `Origin` even to same-origin POSTs and the gateway CORS allow-list
  (`CORS_ORIGINS`, vite-dev default) would reject it. Through the vhost
  the SPA is same-origin, so CORS is moot — do not remove that line.
- **web healthcheck failing while the site serves** — the in-container
  probe uses `http://127.0.0.1/` because busybox wget resolves
  `localhost` to ::1 first; the vhost listens on `[::]:80` as well.

## Stop / reset

```sh
docker compose --profile full down                          # stop
docker compose --profile full --profile monitoring down     # stop incl. observability
docker compose --profile full down -v                       # stop and drop volumes (wipes DBs)
```

## Configuration flow

1. `config-server` serves `config-repo/` (native profile locally, git backend
   in the cluster — see ADR-002).
2. Each service imports `vault://` then `configserver:` at startup
   (`spring.config.import`), fail-fast: missing Vault or Config Server stops
   the service instead of running half-configured.
3. Database credentials are **only** read from Vault
   (`spring.datasource.username` / `spring.datasource.password` under
   `secret/<service-name>`); nothing secret is committed to the repository.

## Deploy to minikube

```sh
minikube start --driver=docker --cpus=4 --memory=6144 --addons=ingress --wait=all
# build the stack locally first (docker compose), then load every image the
# cluster needs — the minikube node cannot see the host Docker daemon:
docker compose --profile full build
foreach ($img in <service images + postgres:17-alpine + redis:7-alpine + hashicorp/vault:2.2>) {
  minikube image load $img
}
```

1. `kubectl apply -f deploy/k8s/namespace.yaml`
2. ConfigMaps and Secret (keep the shell scripts LF — CRLF breaks `sh`):

   ```sh
   kubectl -n leetcode150 create configmap postgres-init-sql --from-file=init-databases.sql=deploy/docker/postgres/init-databases.sql
   kubectl -n leetcode150 create configmap vault-init-script --from-file=init-secrets.sh=deploy/vault/init-secrets.sh
   kubectl -n leetcode150 create configmap config-repo --from-file=config-repo/
   kubectl -n leetcode150 create secret generic vault-token --from-literal=token=dev-root-token
   ```

3. `kubectl apply -f deploy/k8s/` for `postgres.yaml`, `redis.yaml`,
   `vault.yaml`, `config-server.yaml`, then `vault-init.yaml` (Job seeds
   `secret/<service>` in Vault; wait for `Completed`).
4. `kubectl apply -f deploy/k8s/networkpolicy.yaml` — **kindnetd enforces
   NetworkPolicies**; the file keeps `default-deny-ingress` plus explicit
   allows (gateway → all services, namespace → gateway for JWKS, namespace →
   infra, identity → user-rbac for `/internal/v1`). Kubelet probes are exempt,
   so readiness/liveness keep working.
5. Helm per service (release name **must** equal the service name so Service
   DNS short names resolve):

   ```sh
   foreach ($svc in gateway,identity,user-rbac,learning,visualization,execution,progress,notification,analytics) {
     helm upgrade --install $svc deploy/helm/$svc -n leetcode150 -f deploy/helm/$svc/values-dev.yaml --wait
   }
   ```

   `values-dev.yaml` scales to 1 replica and points images at the locally
   loaded `leetcode150/<service>` tags.
6. Verify:

   ```sh
    kubectl -n leetcode150 port-forward svc/gateway 8080:8080
    curl.exe http://localhost:8080/actuator/health        # 200
    curl.exe http://localhost:8080/api/v1/auth/register   # 4xx/2xx — identity is live
    curl.exe http://localhost:8080/api/v1/problems        # 401 (JWT enforced)
   ```

Gotchas: do **not** set `command:` on the Vault container (k8s `command`
overrides the image ENTRYPOINT `docker-entrypoint.sh`, breaking `server
-dev`); the shared chart must not be `type: library` or Helm renders zero
dependency resources; chart `description:` values containing `:` must be
quoted in `Chart.yaml`.

## CI/CD — Docker Hub images

`Release` (`.github/workflows/release.yml`) builds every module
(`config-server`, `gateway`, `identity`, `user-rbac`, `learning`,
`visualization`, `execution`, `progress`, `notification`, `analytics`) with
`deploy/docker/Dockerfile.service` and pushes to Docker Hub as
`docker.io/gallantsuri1/<module>` on every push to `master` (tags: `latest`
plus `sha-<commit>`), using GitHub Actions cache per module.

Required GitHub repository secrets (Settings → Secrets and variables →
Actions):

| Secret | Value |
| --- | --- |
| `DOCKERHUB_USERNAME` | `gallantsuri1` |
| `DOCKERHUB_TOKEN` | Docker Hub access token with **Read, Write, Delete** scope (hub.docker.com → Account Settings → Security → Access Tokens → New) |

Helm charts default to `gallantsuri1/<service>:latest`; `values-dev.yaml`
overrides the repository to the locally built `leetcode150/<service>` images
used by `minikube image load`. `Deploy` (`.github/workflows/deploy.yml`)
always pins `app.image.repository=gallantsuri1/<service>` and the chosen tag.
If the Docker Hub repositories are private, create an `imagePullSecret` in
the cluster and set `app.imagePullSecrets` on the release (supported by the
library chart).
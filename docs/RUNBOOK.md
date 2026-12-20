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
[ADR-001](adr/ADR-001-compose-profiles.md)).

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

## Stop / reset

```sh
docker compose --profile full down          # stop
docker compose --profile full down -v       # stop and drop volumes (wipes DBs)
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
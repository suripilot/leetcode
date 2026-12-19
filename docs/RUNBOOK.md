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
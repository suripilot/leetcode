# Delivery checklist

Every feature/phase must tick these boxes before it counts as done.

## Code

- [ ] Constructor injection only (no field injection)
- [ ] No TODOs, stubs, or placeholders in critical paths
- [ ] `X-Correlation-Id` propagated on every inbound request and outbound call
- [ ] Cross-service references stored as remote IDs only (no cross-DB FKs)

## Tests

- [ ] Unit tests for new logic
- [ ] Testcontainers integration tests for persistence (tagged `integration`)
- [ ] Security negative tests (unauthenticated 401, wrong-role 403)
- [ ] Contract tests for gateway routing where applicable

## Configuration & secrets

- [ ] No plaintext credentials in the repository (Vault only)
- [ ] New config keys added to `config-repo/` (non-secret) or Vault seeding
- [ ] `application.yml` defaults work with `docker compose up`

## Delivery

- [ ] `mvn -B -ntp test` green on the full reactor
- [ ] Docker images build via `deploy/docker/Dockerfile.service`
- [ ] Helm chart renders (`helm template`) and values per environment exist
- [ ] CI workflows pass
- [ ] `docs/RUNBOOK.md` updated if operator-facing behavior changed
- [ ] Deviations from the plan recorded as an ADR in `docs/adr/`

## Phase status

- [x] Restructure — monolith replaced by microservices skeleton (10 modules,
      compose stack, Helm library chart, CI/CD workflows, docs)
- [ ] Identity & RBAC — JWT + JWKS issuance, roles/permissions, gateway auth
- [ ] Learning catalog + Two Sum rich content + visualization
- [ ] Execution sandbox + submissions + progress
- [ ] Notification + analytics + outbox/Kafka wiring end-to-end
- [ ] Hardening — HPA, PDB, NetworkPolicy verification, load tests
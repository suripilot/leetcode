# ADR-003: Vault authentication strategy per environment

## Status

Accepted (2026-12-19)

## Context

Every service imports `vault://` at startup and reads its database credentials
from KV v2 path `secret/<service-name>`. The question is how each service
authenticates to Vault in each environment.

## Decision

- **Dev (compose):** Vault runs in dev mode with a root token supplied by
  `VAULT_DEV_ROOT_TOKEN_ID` (default `dev-root-token`). The one-shot
  `vault-init` container seeds KV v2 secrets for all eight Vault-consuming
  apps before any service starts (`service_completed_successfully`). Services
  authenticate with `VAULT_TOKEN` from the environment.
- **Cluster (staging/prod):** Kubernetes service-account auth for each
  service, with Vault policies scoped to that service's own
  `secret/<service-name>` path only. AppRole is the fallback for non-K8s
  runners.
- Secrets are referenced in Helm only via `valueFrom.secretKeyRef`
  (`vault-token` Secret); no literal secret values appear in charts, values
  files, or the repository.

## Consequences

Dev trade-off: a single dev root token is shared by all services — acceptable
because the dev Vault holds no production data and never leaves the machine.
Production requires cluster-side Vault provisioning (out of scope for Phase 1;
tracked in the checklist hardening phase).
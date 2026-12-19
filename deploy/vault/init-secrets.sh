#!/bin/sh
# One-shot init container: seeds Vault KV v2 with per-service secrets.
# Dev environment only: production uses AppRole / Kubernetes auth (see docs).
set -eu

export VAULT_ADDR="${VAULT_ADDR:-http://vault:8200}"
export VAULT_TOKEN="${VAULT_TOKEN:-dev-root-token}"

echo "Waiting for Vault at ${VAULT_ADDR} ..."
i=0
until vault status >/dev/null 2>&1; do
  i=$((i + 1))
  if [ "$i" -ge 30 ]; then
    echo "Vault did not become ready in time" >&2
    exit 1
  fi
  sleep 2
done

vault secrets enable -path=secret kv-v2 >/dev/null 2>&1 || true

DB_USER="${POSTGRES_USER:-postgres}"
DB_PASSWORD="${POSTGRES_PASSWORD:-postgres}"

for app in identity user-rbac learning visualization progress notification analytics; do
  vault kv put "secret/${app}" \
    "spring.datasource.username=${DB_USER}" \
    "spring.datasource.password=${DB_PASSWORD}" >/dev/null
  echo "seeded secret/${app}"
done

vault kv put "secret/execution" \
  "leetcode150.execution.sandbox-image=${EXECUTION_SANDBOX_IMAGE:-leetcode150/execution-sandbox:latest}" >/dev/null
echo "seeded secret/execution"

vault kv put "secret/gateway" "leetcode150.gateway.seeded=true" >/dev/null
echo "seeded secret/gateway"

echo "Vault secrets seeded."
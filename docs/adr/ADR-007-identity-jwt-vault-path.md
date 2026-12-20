# ADR-007: JWT signing key pair under a dedicated Vault path `secret/identity-jwt`

## Status

Accepted (2026-12-20)

## Context

Brief P2 decision D2 places the RSA signing key pair in Vault `secret/identity`
(`leetcode150.jwt.private-key`, `leetcode150.jwt.key-id`) and requires a dev
bootstrap: if absent at startup, identity generates the key pair once, writes
it back, and re-reads to confirm.

`deploy/vault/init-secrets.sh` already seeds `secret/identity` (KV v2) with
the datasource credentials, `leetcode150.service.token`, and the bootstrap
admin keys. Vault KV v2 `put` replaces the whole secret version — a bootstrap
write of `secret/identity` containing only the JWT fields would wipe the
seeded DB credentials, service token, and bootstrap admin keys, breaking
identity startup and inter-service auth on the next boot (and every dev
`down -v` cycle re-seeds them, so the wipe would recur silently).

## Decision

- Store the JWT key pair under a dedicated KV v2 path **`secret/identity-jwt`**
  with the same field names (`leetcode150.jwt.private-key`,
  `leetcode150.jwt.key-id`). `init-secrets.sh` never seeds this path.
- Store the private key as **base64-encoded PKCS#8 DER** (single line, no PEM
  framing). This keeps the repository secret scan (`git grep "BEGIN ...
  PRIVATE KEY"`) clean of framing literals and still lets operators pre-seed
  with standard tooling, e.g. `openssl genpkey -algorithm RSA -pkeyopt
  rsa_keygen_bits:2048 | openssl pkcs8 -topk8 -nocrypt | openssl base64 -A`.
- The D2 bootstrap flow is unchanged: identity reads `secret/identity-jwt` at
  startup; if absent, it generates a 2048-bit RSA key pair once, writes it,
  and re-reads to confirm (read-after-write resolves replica races). The
  private key is never logged, committed, or present in env/config-repo.

## Consequences

- identity owns one extra Vault path; the RUNBOOK documents both paths and
  the production pre-seed step. Production operators pre-seed
  `secret/identity-jwt` (or let the first identity pod bootstrap it in dev).
- Key rotation means writing a new `key-id` + private key under the same
  path; the JWKS endpoint publishes the `kid`, so verifiers pick it up
  without redeployment.
- `secret/identity` stays owned by `vault-init`, so re-seeding never clobbers
  the signing key and vice versa.
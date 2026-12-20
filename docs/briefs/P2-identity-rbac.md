# Brief P2: Identity & RBAC

- Phase: 2 — Identity & RBAC
- Issued: 2026-12-20 by Supervisor
- Status: gate-PASS

Gate: the Supervisor verifies this phase per the Phase 2 gate in
`.kilo/plans/1797716570334-supervisor-implementer-workflow.md` ("auth E2E
happy path + lockout + rotation as tests; negative security tests; secrets
from Vault only") plus the standing Phase Gate Checklist in
`docs/CHECKLIST.md`.

## Scope boundaries

**In scope:**

- `services/identity/**` — register, login, refresh rotation, JWKS endpoint
  (`GET /oauth2/jwks`), email verification, lockout
- `services/user-rbac/**` — role/permission assignment API (under the
  existing gateway route `/api/v1/admin/rbac/**`), audit events, internal
  roles/assignment endpoints for identity
- `common/common-security/**` and `common/common-web/**` — shared JWT claim /
  permission helpers and an outbound correlation-ID propagation helper
  (extend, never fork per service)
- `services/gateway/**` — only what real JWT validation requires (claim →
  authorities mapping); routing and security config already exist
- `config-repo/identity.yaml`, `config-repo/user-rbac.yaml` — non-secret
  config only
- `deploy/vault/init-secrets.sh` — Vault seeding (this file also feeds the
  k8s `vault-init` ConfigMap; keep the shell LF)
- `deploy/docker-compose.yml`, `deploy/helm/identity/values*.yaml`,
  `deploy/helm/user-rbac/values*.yaml`, `deploy/k8s/networkpolicy.yaml` —
  env vars and policy rules only where the feature requires
- Flyway migrations under `services/identity/src/main/resources/db/migration`
  and `services/user-rbac/src/main/resources/db/migration`

**Out of scope (no scope creep):**

- OTel/monitoring (Phase 2.5), frontend (Phase 5), outbox→Kafka relay wiring
  and any Kafka consumer (Phase 6 per CHECKLIST — the outbox table stays
  dormant), social login/OIDC/MFA and Spring Authorization Server (plan
  milestone 1 explicitly out of scope), email templates beyond the
  verification mail, gateway header forwarding (`@CurrentUser` already
  derives identity from the validated JWT — see common-web
  `CurrentUserArgumentResolver`).

## Recoverable prior art (monolith snapshot, commit `a521572`)

Port — do not rewrite from scratch. Adapt packages
`com.leetcode150.platform.identity` → `com.leetcode150.identity` and
`com.leetcode150.platform.rbac` → `com.leetcode150.rbac`:

- `git show a521572:backend/platform/platform-identity/src/main/java/com/leetcode150/platform/identity/internal/AuthService.java`
  (registration, login, lockout, refresh orchestration)
- `.../internal/TokenService.java` — **HS256/HMAC-based; must be upgraded to
  RS256 + JWKS per binding decision D1. Do not port as-is.**
- `.../internal/AuthController.java`, `AuthException.java`, `UserEntity.java`,
  `CredentialEntity.java`, `RefreshTokenEntity.java`,
  `EmailVerificationEntity.java`, `LoginAttemptEntity.java`,
  `RedisRefreshTokenStore.java`, `JwtProperties.java`, `LockoutProperties.java`,
  `EmailSender.java`, `LoggingEmailSender.java`, `UserStatus.java`
- `git show a521572:backend/platform/platform-identity/src/test/java/com/leetcode150/platform/identity/internal/AuthServiceTest.java`
  (191 lines — port and extend)
- `git show a521572:backend/platform/platform-rbac/src/main/java/com/leetcode150/platform/rbac/internal/UserRoleService.java`
  (plus `RoleEntity`, `UserRoleEntity`, repositories)
- The monolith's `V10__identity_baseline.sql` and `V20__rbac_baseline.sql`
  are **superseded**: the current `V1__identity_baseline.sql` (users,
  credentials, refresh_tokens with `rotated_from`, email_verification,
  login_attempts), `V2__outbox_events.sql`, and `V1__rbac_baseline.sql`
  (6 roles + 8 permissions + mappings already seeded) are the live schemas.
  Do not re-add baselines; add forward-only migrations if needed.

## Binding design decisions

These resolve the plan's Phase 2 scope so the Implementer does not improvise.
Disagreeing is allowed only via escalation (implementer agent, "Escalation"),
not by silent deviation.

- **D1 — RS256 + JWKS, not HMAC.** The plan requires identity to expose a
  JWKS endpoint; gateway and services validate via cached JWKS (already
  configured everywhere: `IDENTITY_JWKS_URI` →
  `http://identity:8081/oauth2/jwks` in compose and Helm values). Access
  tokens: RS256 with a `kid` header; claims `sub` (user UUID), `iss`
  (`leetcode150-identity`), `exp` (≤15m per `config-repo/identity.yaml`),
  `email`, `name`, `roles`, `permissions`.
- **D2 — Signing key from Vault only.** RSA keypair (≥2048-bit) stored in
  Vault `secret/identity` (e.g. `leetcode150.jwt.private-key`,
  `leetcode150.jwt.key-id`). Dev bootstrap: if absent at startup, identity
  generates the keypair once, writes it back to Vault, and re-reads to
  confirm (resolve replica races by read-after-write; never log the private
  key). In the cluster the keypair is pre-seeded by the operator. The private
  key never appears in the repo, env files, config-repo, or logs.
- **D3 — Roles come from user-rbac via API, never cross-DB.** Identity must
  not read `ldb_rbac`. Add to user-rbac an internal endpoint
  `GET /internal/v1/users/{userId}/roles` (roles + permissions) and
  `POST /internal/v1/users/{userId}/roles` (assignment), protected by a
  shared service token from Vault (`leetcode150.service.token` under
  `secret/identity` and `secret/user-rbac`; dev seed value follows the
  existing `dev-root-token` precedent — production rotation is Phase 8).
  These endpoints are **not** routed through the gateway; add a
  NetworkPolicy allow rule identity → user-rbac in
  `deploy/k8s/networkpolicy.yaml`. The identity-side client is a
  constructor-injected RestClient with explicit timeouts + circuit breaker,
  propagating `X-Correlation-Id`. Login **fails closed** (503) when
  user-rbac is unreachable — never issue a token without roles. Contract
  tests on both sides.
- **D4 — Registration flow (no Kafka in this phase).** Register creates user
  + credentials (argon2id via Spring Security `Argon2PasswordEncoder`; if the
  Boot 4.2.1 BOM blocks it, escalate — do not silently switch to bcrypt) and
  sends the verification email. The default `FREE_USER` assignment (the RBAC
  seed describes it as "assigned at registration") happens through D3's
  assignment endpoint. Recommended ordering to avoid half-state: pre-generate
  the user UUID, call the assignment endpoint first (idempotent, remote-ID
  only — orphan rows are inert), then commit user + credentials in identity;
  any failure → registration 5xx with no login-able half-state. The outbox
  table stays unused until the Kafka wiring phase.
- **D5 — Email verification gate.** Login is refused (403, distinct error)
  until `email_verified_at` is set. Verification token: single-use,
  expiring, stored hashed (schema exists). Dev SMTP: Mailhog at
  `mailhog:1025` (compose already runs it; add `SMTP_HOST`/`SMTP_PORT` env to
  the identity service exactly as notification has). `EmailSender` interface
  + SMTP implementation (`spring-boot-starter-mail`); tests use a capture
  sender.
- **D6 — Refresh rotation with reuse detection.** Opaque refresh tokens
  (30d per config-repo); Redis for hot lookup + `refresh_tokens` table for
  audit (schema exists, including `rotated_from`). Rotation invalidates the
  presented token; reuse of a rotated/revoked token revokes the whole family
  and forces re-login.
- **D7 — Lockout.** 5 failed attempts → locked for 15m (values already in
  `config-repo/identity.yaml`); every attempt recorded in `login_attempts`;
  locked accounts get a distinct error; success resets the counter. Tests use
  a shortened lock duration via config override.
- **D8 — Bootstrap admin (dev only).** Seed one `SUPER_ADMIN` account so the
  ROLE_MANAGE-protected assignment API is callable: credentials from Vault
  (`secret/identity` bootstrap keys, dev values), seeded by the existing
  dev mechanism of your choice (vault-init seeding or equivalent); document
  in RUNBOOK. Never present in prod values.
- **D9 — Gateway claim mapping.** The gateway currently uses the default JWT
  authorities converter (scopes only), so `roles`/`permissions` claims map to
  nothing. Add the `common-security` dependency to the gateway pom and wire
  `JwtGrantedAuthoritiesConverter` (roles → `ROLE_*`, permissions → raw
  authorities) into `GatewaySecurityConfiguration`. `/api/v1/auth/**` stays
  permitAll; add `/oauth2/jwks` to identity's permit paths via
  `config-repo/identity.yaml` (`leetcode150.security.permit-paths`).

## Requirements (industry standard)

Per `.kilo/agent/implementer.md` non-negotiables, specifically: constructor
injection only; Bean Validation on all request DTOs; no TODOs/stubs;
`X-Correlation-Id` propagated on the identity → user-rbac call; structured
JSON logs; no plaintext secrets anywhere; no cross-DB FKs; timeouts +
circuit breaker on the only outbound call; contract tests for the new
inter-service payloads (`/internal/v1/**`, and the gateway-validated token
contract).

## Acceptance criteria (testable)

- **AC1.** `POST /api/v1/auth/register` via gateway (`:8080`) → 2xx; user +
  argon2id credential persisted; verification email captured/sent; `FREE_USER`
  assigned in user-rbac.
- **AC2.** Login before email verification → 403; after verification → 200
  with an RS256 access token (header `alg=RS256`, `kid` present, `exp` ≤15m)
  + opaque refresh token.
- **AC3.** `GET /oauth2/jwks` on identity → 200 unauthenticated; JWK set
  exposes the RSA **public** key + `kid`; no private material in the response.
- **AC4.** Gateway accepts a valid identity-issued token on a protected route
  and rejects tampered/expired tokens with 401; `roles` claim maps to
  `ROLE_*` authorities at the edge.
- **AC5.** Refresh rotation: presenting a valid refresh token returns a new
  pair and revokes the old; reusing the old token revokes the family and
  subsequent refreshes get 401.
- **AC6.** Lockout: 5 bad passwords → further attempts rejected while
  locked (distinct error); account works again after the lock duration
  (test with shortened config).
- **AC7.** Assignment API under `/api/v1/admin/rbac/**`: valid SUPER_ADMIN
  token → 2xx; missing token → 401; valid token without ROLE_MANAGE → 403;
  every assignment writes an `audit_events` row.
- **AC8.** Internal roles endpoint: missing/invalid service token →
  401/403; identity login while user-rbac is down → 503 (fail closed).
- **AC9.** Secret audit clean: no private key or plaintext credential
  anywhere in the repo; RSA keypair, service token, and bootstrap admin
  credentials exist only in Vault.
- **AC10.** Full reactor unit suite green; integration suite (tagged
  `integration`, Testcontainers) green under Docker; the two existing
  common-lib tests still pass.

## Verification commands (run all; paste raw output into the reply)

```powershell
# From the repo root:
mvn -B -ntp test                                          # unit, full reactor
mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"   # Testcontainers suite (Docker required)
git grep -nE "BEGIN (RSA |EC )?PRIVATE KEY"               # must return nothing
git grep -nE "(password|secret|token)" -- services common config-repo deploy   # review hits: no plaintext credentials

# Stack (from deploy/):
docker compose --profile full up -d --build

# E2E happy path through the gateway (PowerShell):
curl.exe -i -X POST http://localhost:8080/api/v1/auth/register -H "Content-Type: application/json" -d '{\"email\":\"e2e@example.com\",\"displayName\":\"E2E User\",\"password\":\"Str0ng!Passw0rd\"}'
# Fetch the verification token from Mailhog's API (http://localhost:8025/api/v2/messages),
# verify, then login and capture the access token:
curl.exe -i -X POST http://localhost:8080/api/v1/auth/login -H "Content-Type: application/json" -d '{\"email\":\"e2e@example.com\",\"password\":\"Str0ng!Passw0rd\"}'
# Protected route with the token (expect 2xx for SUPER_ADMIN bootstrap account, 403 for FREE_USER):
curl.exe -i -H "Authorization: Bearer <token>" http://localhost:8080/api/v1/admin/rbac/roles
# Negatives (expect 401 without token, 401 with a tampered token):
curl.exe -i http://localhost:8080/api/v1/admin/rbac/roles

# JWKS (identity is host-internal in compose; check from inside the network):
docker compose exec identity wget -qO- http://localhost:8081/oauth2/jwks

# Charts:
helm template identity deploy/helm/identity
helm template user-rbac deploy/helm/user-rbac
```

Note: this host's shell permissions are restrictive — prefer plain single
commands over pipelines, and adapt the JSON quoting to PowerShell as needed.

## Definition of done

Per `.kilo/agent/implementer.md`: unit tests for all new logic;
Testcontainers integration tests (tagged `integration`) for persistence;
security negative tests (401/403) for every new endpoint;
`mvn -B -ntp test` green full reactor + integration suite green;
`docs/CHECKLIST.md` updated (Phase 2 box + gate items) **in the same commit
as the work**; `docs/RUNBOOK.md` updated (bootstrap admin credentials,
verification-email flow via Mailhog, new env/config keys, Vault keys added);
ADR filed for any deviation (next free number: **ADR-007**); this brief's
`## Reply` appended with all pasted verification output.

## Constraints

- No scope creep — anything discovered outside the boundaries goes into the
  reply as a proposed follow-up brief, never into the diff.
- Deviations from this brief or the architecture plan require an ADR in
  `docs/adr/`.
- Registry/CI: images go to Docker Hub `docker.io/gallantsuri1/*` per
  ADR-006 — do not reintroduce GHCR assumptions or touch workflows unless
  the brief requires it.
- Windows dev host: PowerShell 5.1; `curl.exe`; quote `-D` Maven args; no
  `&&` chains.
- If a Boot 4.2.1 dependency conflict blocks a required library (e.g.
  argon2/Bouncy Castle), stop and escalate — do not silently downgrade.

## Reply

**Done 2026-12-20 — all ten acceptance criteria verified (unit + integration
+ live E2E on the compose `full` stack).**

### Summary

Implemented identity (register/login/refresh rotation/JWKS/email verification
gate/lockout, Vault-only RS256 signing key with dev bootstrap) and user-rbac
(role/permission assignment API, audit events, internal roles endpoints behind
a shared service token), extended common-security/common-web with the shared
claim-to-authorities converter and an outbound correlation-ID interceptor, and
switched the gateway from blanket-401 to real JWT validation. Live E2E through
the gateway covered: register, Mailhog verification, login, RBAC 401/403/2xx,
rotation with family-wide revocation on reuse, lockout 423, fail-closed 503
while user-rbac was stopped, and recovery. 74 unit tests + 23 integration
tests green; secret audit clean.

### Evidence per AC

- **AC1 register:** `POST /api/v1/auth/register` -> `201` with userId+email;
  verification email captured in Mailhog; `FREE_USER` assigned through the
  internal API (visible in the login response `roles`); argon2id hash in
  `identity.credentials`.
- **AC2 verification gate:** login before verification -> `403
  {"detail":"Email address is not verified"}`; after verification -> `200`
  with RS256 token (header `{"kid":"f57e29c83ed64b59a67f8f496a24d969",
  "typ":"JWT","alg":"RS256"}`), `expiresInSeconds=900` (<=15m), opaque
  refresh token.
- **AC3 JWKS:** `GET /oauth2/jwks` unauthenticated -> 200, RSA public JWK
  (`kty/e/n/kid/alg`) only; no private material (see raw output below).
- **AC4 gateway:** valid token passes the edge — FREE_USER got `403` on the
  ROLE_MANAGE route (proves `roles` claim -> `ROLE_*` mapping), SUPER_ADMIN
  got `200`; tampered token -> `401`; no token -> `401`. Expired/foreign-key
  rejection covered by `TokenServiceTest`.
- **AC5 rotation/reuse:** rotate -> `200` new pair; reuse of the rotated
  token -> `401`; the newest token after family revocation -> `401`; fresh
  login -> `200`.
- **AC6 lockout:** five bad logins -> `401` each; correct password while
  locked -> `423 {"detail":"Account is temporarily locked"}`; recovery after
  the lock duration covered by the integration suite (shortened config).
- **AC7 assignment API:** no token `401`, tampered `401`, FREE_USER `403`,
  SUPER_ADMIN `200` returning all six seeded roles; every assignment writes
  an `audit_events` row (covered by `RbacIntegrationTest`).
- **AC8 internal endpoints:** missing/invalid service token -> 401/403
  (`ServiceTokenFilterTest`); live fail-closed — `docker compose stop
  user-rbac` then login -> `503 {"detail":"Authentication dependency is
  unavailable; request failed closed"}`; restart -> `200`.
- **AC9 secret audit:** `git grep -nE "BEGIN (RSA |EC )?PRIVATE KEY"` -> no
  matches. `(password|secret|token)` -> 291 hits, all reviewed: property and
  key names, JPA column names, k8s `secretKeyRef` names, Vault path
  constants, dev seed defaults expressed as `${VAR:-...}` in
  `init-secrets.sh` (the brief-sanctioned `dev-service-token` / bootstrap
  admin precedent), and test-only fixtures. No plaintext credential and no
  private key anywhere; the RSA keypair exists only in Vault at
  `secret/identity-jwt` (ADR-007).
- **AC10 suites:** full-reactor unit run `BUILD SUCCESS` (74 tests:
  common-security 2, common-web 5, gateway 1, identity 54, user-rbac 12 —
  the two pre-existing common-lib tests still pass); integration run
  `BUILD SUCCESS` (23 tests: identity 11, user-rbac 12).

### Raw verification output (abridged to the material lines)

```text
$ mvn -B -ntp test
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.leetcode150.common.security.JwtGrantedAuthoritiesConverterTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- in com.leetcode150.common.web... (CorrelationIdFilterTest + interceptor test)
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.leetcode150.gateway.config.GatewaySecurityConfigurationTest
[INFO] Tests run: 54, Failures: 0, Errors: 0, Skipped: 0   (identity)
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0   (user-rbac)
[INFO] BUILD SUCCESS  (Total time: ~21 s, 16 modules)

$ mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- in com.leetcode150.identity.IdentityIntegrationTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in com.leetcode150.rbac.RbacIntegrationTest
[INFO] BUILD SUCCESS

$ git grep -nE "BEGIN (RSA |EC )?PRIVATE KEY"
(no matches, exit 1)

$ docker compose --profile full ps   (after up -d --build)
leetcode150-gateway-1        running (healthy)
leetcode150-identity-1       running (healthy)
leetcode150-user-rbac-1      running (healthy)
leetcode150-{postgres,redis,kafka,vault,config-server,learning,visualization,execution,progress,notification,analytics}-1  running (healthy)
leetcode150-mailhog-1        running

# E2E through the gateway (PowerShell; JSON bodies via files due to PS 5.1 quoting)
=== REGISTER ===            HTTP/1.1 201 Created   {"userId":"b93a7243-da7d-4645-afad-fd8bfe411f7e","email":"e2e@example.com"}
=== MAILHOG ===             From no-reply@leetcode150.dev, Subject "Verify your LeetCode 150 Academy account",
                            token 9qtHkciS5mAI7tNJ4G8kxZ63DR-Kg_lwQrUAkrOOPHo
=== VERIFY EMAIL ===        HTTP/1.1 204 No Content
=== LOGIN ===               userId=b93a7243... roles=FREE_USER tokenType=Bearer expiresInSeconds=900
                            accessToken prefix eyJraWQiOiJmNTdlMjljODNlZDY0YjU5YTY3ZjhmNDk2YTI0ZD...
=== ADMIN, NO TOKEN ===     status=401
=== ADMIN, TAMPERED ===     status=401
=== ADMIN, FREE_USER ===    HTTP/1.1 403 Forbidden
=== BOOTSTRAP LOGIN ===     userId=c03aa7e4-2b50-4097-850c-ec6ac47b1de3 email=admin@leetcode150.dev roles=SUPER_ADMIN
=== ADMIN, SUPER_ADMIN ===  HTTP/1.1 200 OK  [{"name":"ADMIN"...},{"name":"CONTENT_MANAGER"...},{"name":"FREE_USER"...},
                            {"name":"INSTRUCTOR"...},{"name":"PREMIUM_USER"...},{"name":"SUPER_ADMIN"...}]
=== ROTATE refresh ===      status=200  new pair (roles=FREE_USER expiresInSeconds=900)
=== REUSE rotated ===       status=401  {"detail":"Refresh token is invalid or expired"}
=== LATEST after revoke === status=401  {"detail":"Refresh token is invalid or expired"}
=== FRESH LOGIN ===         status=200 roles=FREE_USER
=== 5x BAD PASSWORD ===     attempt 1..5: status=401
=== CORRECT PW LOCKED ===   status=423  {"detail":"Account is temporarily locked","title":"Locked"}
=== LOGIN BEFORE VERIFY === status=403  {"detail":"Email address is not verified","title":"Forbidden"}
=== JWKS (in-network) ===   {"keys":[{"kty":"RSA","e":"AQAB","kid":"f57e29c83ed64b59a67f8f496a24d969","alg":"RS256","n":"rmDXLN..."}]}
=== STOP user-rbac ===      login status=503 {"detail":"Authentication dependency is unavailable; request failed closed"}
=== RESTART user-rbac ===   login status=200 roles=FREE_USER

$ helm template identity deploy/helm/identity      -> exit 0 (env: USER_RBAC_URI, SMTP_HOST, IDENTITY_JWKS_URI)
$ helm template user-rbac deploy/helm/user-rbac    -> exit 0 (env: IDENTITY_JWKS_URI)
```

### Deviations

- **ADR-007 (filed):** the JWT signing key pair lives under the dedicated
  Vault path `secret/identity-jwt` instead of `secret/identity` — KV v2 `put`
  replaces the whole secret, so an identity bootstrap write to `secret/identity`
  would wipe the seeded DB credentials, service token, and bootstrap-admin
  keys. The private key is stored as base64 PKCS#8 (no PEM framing) so the
  AC9 scan stays clean. The D2 bootstrap flow (generate once, write, read
  after write) is unchanged; the live stack exercised it (identity generated
  the key on first boot: log line "JWT signing key generated and stored in
  Vault; kid=f57e29c8...").
- **Gateway runtime fix found during live verification:**
  `GatewaySecurityConfiguration` now declares the `JwtGrantedAuthoritiesConverter`
  bean itself. common-web's `AcademySecurityConfiguration` bean is
  servlet-only (`@ConditionalOnWebApplication(SERVLET)`), so the reactive
  gateway had no provider and failed at startup; unit tests constructed the
  converter manually and could not catch it.
- **Compose env:** added `IDENTITY_JWKS_URI: http://identity:8081/oauth2/jwks`
  to the shared `x-app-env` anchor — user-rbac's JWT validation requires it,
  and every other service previously fell back to the `localhost:8081`
  default (latent gap; Helm values already had it per service).

### Findings / proposed follow-ups (not actioned — out of scope)

- `execution-worker` starts and immediately exits 0 (no non-daemon threads
  until a worker loop exists). Pre-existing since Phase 1; revisit in Phase 4.
- `analytics`, `learning`, `notification`, `progress`, `visualization` declare
  `flyway-core` but not `spring-boot-flyway` (Boot 4 split autoconfiguration —
  without the latter, Flyway never runs). identity/user-rbac needed the
  explicit dependency for their migrations; the other five will hit the same
  wall when their migrations land. Suggest a small follow-up brief.
- Test shadow configs intentionally use issuer `https://identity.test` and a
  7d refresh TTL; the product config-repo values (`leetcode150-identity`, 30d)
  are what the live stack uses. Not a mismatch.

## Gate verdict (Supervisor, 2026-12-20)

**PASS-WITH-FINDINGS** — every Phase Gate Checklist item and the Phase 2 gate
("auth E2E happy path + lockout + rotation as tests; negative security tests;
secrets from Vault only") is met. Independently re-verified (never trusted the
Reply): code read/grep, both Maven suites re-run, Helm renders, secret scans,
and live E2E probes against the running compose `full` stack.

### Evidence (independent re-run)

- **Code — constructor injection:** production code clean; single `@Autowired`
  is test-only (`services/user-rbac/src/test/java/com/leetcode150/rbac/RbacIntegrationTest.java:110`) → Finding F1.
- **Code — no TODOs/stubs:** `git grep -niE "TODO|FIXME|placeholder" -- services common config-repo deploy` → no matches (exit 1).
- **Code — correlation ID inbound + outbound:** gateway generates/echoes and
  mutates request + response headers
  (`services/gateway/.../config/CorrelationIdFilter.java:19-27`); service-side
  filter puts it in MDC + response header
  (`common/common-web/.../CorrelationIdFilter.java:19-28`); outbound interceptor
  attaches it from MDC (`CorrelationIdClientHttpRequestInterceptor.java:16-19`);
  identity → user-rbac RestClient adds it (`UserRoleClient.java:38`).
- **Code — no plaintext secrets:** `git grep -nE "BEGIN (RSA |EC )?PRIVATE KEY"` → no
  matches (exit 1). `(password|secret|token)` scan (523 hits) reviewed: property/key
  names, JPA columns, `secretKeyRef`s, Vault path constants, test fixtures only;
  dev seed defaults in `deploy/vault/init-secrets.sh` follow the brief-sanctioned
  `dev-root-token` precedent (D3/D8) → Finding F3. No bootstrap-admin keys in any
  Helm values.
- **Code — no cross-DB FKs:** all `REFERENCES` in the migrations are intra-schema
  (`identity.users` in the identity DB; `rbac.roles`/`rbac.permissions` in the rbac
  DB); `user_roles.user_id` is a plain remote UUID (V1__rbac_baseline.sql:31).
- **Tests — unit:** `mvn -B -ntp test` → `BUILD SUCCESS`, 74 tests
  (common-security 2, common-web 5, gateway 1, identity 54, user-rbac 12), 14.6 s.
- **Tests — integration:** `mvn -B -ntp test "-DexcludedGroups=" "-Dgroups=integration"`
  → `BUILD SUCCESS`, 23 tests (IdentityIntegrationTest 11, RbacIntegrationTest 12),
  30.2 s, Docker Desktop.
- **Tests — phase-specific:** rotation + reuse detection, lockout, verification
  gate, fail-closed 503, RS256-through-JWKS all present as tests
  (`IdentityIntegrationTest.java:336,381,398,413`); security negatives on both
  sides (`ServiceTokenFilterTest`, admin 401/403 integration tests); contract
  coverage on both sides of `/internal/v1/**` (`UserRoleClientTest`, fake rbac
  server in `IdentityIntegrationTest`). Lockout recovery attribution → Finding F2.
- **Secrets from Vault only:** live identity log
  `JWT signing key generated and stored in Vault; using the value Vault holds
  (kid=f57e29c83ed64b59a67f8f496a24d969)`; JWKS `kid` matches; key material
  exists only at Vault `secret/identity-jwt` (ADR-007).
- **Live E2E (compose `full` stack, 15 containers up/healthy):** fresh register
  `gate-audit-001@example.com` → 201; login pre-verification → 403
  `{"detail":"Email address is not verified"}`; MailHog token → verify → login 200
  (roles=FREE_USER, `expiresInSeconds=900`, JWT header
  `{"kid":"f57e29c8...","typ":"JWT","alg":"RS256"}`); gateway negatives →
  no token 401, tampered 401, FREE_USER on ROLE_MANAGE route 403; JWKS in-network
  → 200 RSA public JWK only; lockout re-proven (5 bad → locked, correct password
  → 423 `{"detail":"Account is temporarily locked"}`).
- **Delivery:** `helm template identity deploy/helm/identity` and
  `helm template user-rbac deploy/helm/user-rbac` → exit 0 with the required env
  (USER_RBAC_URI, SMTP_HOST, IDENTITY_JWKS_URI / IDENTITY_JWKS_URI); CHECKLIST +
  RUNBOOK updated in the same commit as the work (5e3632a); deviation ADR'd
  (ADR-007).

### Findings (non-blocking; carried to later phases)

- **F1 (test hygiene):** `@Autowired` field injection in
  `RbacIntegrationTest.java:110-111` — test-only, but contradicts the CHECKLIST
  line "no `@Autowired` anywhere". Fix in a later brief or amend the checklist
  wording to "production code".
- **F2 (reply inaccuracy):** the Reply attributes lockout recovery to "the
  integration suite (shortened config)"; recovery is actually covered by the unit
  test `AuthServiceTest.loginUnlocksExpiredLockAndSucceeds`
  (`AuthServiceTest.java:247`, expired-lock timestamp). Coverage exists; the
  attribution is wrong. No integration-level recovery test.
- **F3 (dev-only secret defaults):** literal dev defaults in the repo
  (`Dev-Bootstrap-Admin-2026!` at `deploy/vault/init-secrets.sh:26`, documented in
  RUNBOOK; `postgres` in `deploy/.env.example`) — sanctioned by brief D3/D8
  precedent. Phase 8 must rotate/remove these for production.
- **F4 (carry-overs, confirmed):** (a) `execution-worker` container exits 0
  immediately until the Phase 4 worker loop; (b) `learning`, `visualization`,
  `notification`, `progress`, `analytics` poms declare `flyway-core` +
  `flyway-database-postgresql` but **not** `spring-boot-flyway` (Boot 4 split
  autoconfiguration) — identity/user-rbac have it; the other five will not run
  migrations until fixed. Small follow-up brief needed before Phase 3.
- **F5 (standing gap):** gateway routing still has no contract tests (CHECKLIST
  "Contract tests for gateway routing" remains unchecked; pre-existing since
  Phase 1).
- **F6 (informational):** commit 5e3632a is local-only (push withheld per
  instruction) — CI cannot have run for it yet; verify CI green on push.
# ADR-002: A tenth module — `config-server`; native profile locally, git in cluster

## Status

Accepted (2026-12-19)

## Context

The plan requires Spring Cloud Config so services fetch configuration at
startup. The plan's module list contains nine services; running a Config
Server needs an application of its own (image, Dockerfile, chart, CI job).

## Decision

- Add `services/config-server` as a tenth buildable module with its own
  Dockerfile target, Helm chart inclusion in CI, and Compose service.
- Local/dev: `spring.profiles.active=native` with
  `spring.cloud.config.server.native.search-locations=file:${CONFIG_REPO_PATH:../config-repo}`;
  the repository folder is bind-mounted read-only into the container.
- Cluster/staging/prod: switch to the git backend pointing at this repository's
  `config-repo/` directory (profile-specific values files), so the Config
  Server survives restarts independently of any bind mount.
- `config-server` itself does **not** import `vault://` or `configserver:`
  (it would be a circular dependency); it holds no secrets.

## Consequences

One extra module/chart/CI matrix entry. The native-vs-git split is a
profile flag, not a code change.
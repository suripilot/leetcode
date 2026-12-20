# ADR-006: Service images on Docker Hub instead of GHCR

## Status

Accepted (2026-12-20)

## Context

The plan assumed container images would be published to GitHub Container
Registry via the `GITHUB_TOKEN` / `packages: write` permission. The operator
instead requested per-microservice repositories on Docker Hub under the
`gallantsuri1` namespace.

## Decision

- `.github/workflows/release.yml` logs in with repository secrets
  `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN` (Docker Hub access token,
  Read/Write/Delete) and pushes `docker.io/gallantsuri1/<module>`.
- Tags per build: `sha-<commit>` (always) and `latest` (default branch only).
- The `packages: write` permission and GHCR login were removed; workflows
  keep `contents: read`.
- Helm chart defaults point at `gallantsuri1/<service>`; `values-dev.yaml`
  overrides to the locally loaded `leetcode150/<service>` images so minikube
  works without registry access. `deploy.yml` always pins
  `app.image.repository=gallantsuri1/<name>`.
- `library-chart` gained `imagePullSecrets` support for clusters that must
  pull private Docker Hub repositories.

## Consequences

Docker Hub auto-creates each repository on first push; visibility must be set
in the Hub UI (public by default there). If repositories are made private,
every cluster needs an `imagePullSecret` wired through `app.imagePullSecrets`.
Local minikube deployments keep using `minikube image load` with the
`leetcode150/*` tags, so they are unaffected by registry visibility.
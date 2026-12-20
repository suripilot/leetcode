# syntax=docker/dockerfile:1
#
# leetcode150/execution-sandbox — the ephemeral judging sandbox image
# (brief P4, decision D5; ADR-010 §3). Built ONCE per environment:
#
#   docker build -t leetcode150/execution-sandbox:latest sandbox-image/
#
# The image name matches the Vault-seeded leetcode150.execution.sandbox-image
# key (deploy/vault/init-secrets.sh). CI does NOT build it; the worker
# preflight fails loudly (non-zero exit) when it is missing — see RUNBOOK.
#
# Multi-stage: the build stage fetches the Jackson jars from Maven Central
# (build-time network is fine per D5) and compiles TestHarness; the runtime
# stage is a FULL JDK — javac is required to compile the submission — with a
# dedicated non-root user (uid/gid 10001; alpine keeps it small and provides
# busybox sh/tar). The worker creates containers with User=10001:10001, a
# read-only rootfs, and tmpfs over /work and /tmp, so nothing in the image
# needs to be writable at runtime.

# ---------- build stage: compile the harness ----------
FROM eclipse-temurin:25-jdk-alpine AS build

# Exact versions pinned to match the repo's Jackson 3 line (3.1.4); the
# annotations jar deliberately stays on the 2.x line (Jackson 3 keeps using
# com.fasterxml.jackson.core:jackson-annotations 2.21 — see jackson-bom).
ARG JACKSON_VERSION=3.1.4
ARG JACKSON_ANNOTATIONS_VERSION=2.21
ARG MAVEN_CENTRAL=https://repo1.maven.org/maven2

WORKDIR /build

# Dependency-light: jackson-core + jackson-databind (+ annotations).
RUN wget -q "$MAVEN_CENTRAL/tools/jackson/core/jackson-core/$JACKSON_VERSION/jackson-core-$JACKSON_VERSION.jar" \
    && wget -q "$MAVEN_CENTRAL/tools/jackson/core/jackson-databind/$JACKSON_VERSION/jackson-databind-$JACKSON_VERSION.jar" \
    && wget -q "$MAVEN_CENTRAL/com/fasterxml/jackson/core/jackson-annotations/$JACKSON_ANNOTATIONS_VERSION/jackson-annotations-$JACKSON_ANNOTATIONS_VERSION.jar"

COPY TestHarness.java .
RUN javac -parameters \
        -cp "jackson-core-$JACKSON_VERSION.jar:jackson-databind-$JACKSON_VERSION.jar:jackson-annotations-$JACKSON_ANNOTATIONS_VERSION.jar" \
        -d classes TestHarness.java

# ---------- runtime stage ----------
FROM eclipse-temurin:25-jdk-alpine

# Dedicated non-root user (D5): explicit gid so the worker's numeric
# User=10001:10001 always matches the image's owner.
RUN addgroup -g 10001 runner \
    && adduser -D -u 10001 -G runner runner

# Harness classes + jars baked under /opt/runner (D5). The worker's test
# command uses: java -cp /work/classes:/opt/runner/classes:/opt/runner/lib/*
RUN mkdir -p /opt/runner/lib
COPY --from=build /build/classes /opt/runner/classes
COPY --from=build /build/jackson-core-*.jar /build/jackson-databind-*.jar /build/jackson-annotations-*.jar /opt/runner/lib/

# Mount points for the worker's tmpfs mounts (rw,size=64m /work, rw,size=16m
# /tmp). The image directories are owned by the runner user; the tmpfs
# mount itself is world-writable (see the worker's tmpfs options).
RUN mkdir -p /work /tmp \
    && chown -R 10001:10001 /work /tmp /opt/runner

USER 10001:10001
WORKDIR /work

# Keep the container alive for exec sessions (the worker pushes files and
# runs javac/java via docker exec); the worker kills it when done
# (docker rm -f in a finally block — ephemeral, no residue).
CMD ["tail", "-f", "/dev/null"]

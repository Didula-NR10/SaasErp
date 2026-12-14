FROM node:22-bookworm-slim AS node
FROM maven:3.9-eclipse-temurin-21
USER root
RUN apt-get update && apt-get install -y --no-install-recommends postgresql-client openssl python3 sudo procps libstdc++6 && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
RUN java -version && mvn -version && node --version && python3 -c 'import json, secrets, subprocess, pathlib'
ARG RUNNER_UID=10001
ARG RUNNER_GID=10001
# Match the non-root deployment owner so bind-mounted 0700/0600 fixtures stay private.
RUN set -eu; \
    case "$RUNNER_UID" in ''|*[!0-9]*) exit 1;; esac; \
    case "$RUNNER_GID" in ''|*[!0-9]*) exit 1;; esac; \
    test "$RUNNER_UID" -gt 0; test "$RUNNER_UID" -ne 65534; test "$RUNNER_GID" -gt 0; \
    if ! getent group "$RUNNER_GID" >/dev/null; then groupadd --gid "$RUNNER_GID" hich; fi; \
    account="$(getent passwd "$RUNNER_UID" | cut -d: -f1)"; \
    if test -z "$account"; then \
        useradd --uid "$RUNNER_UID" --gid "$RUNNER_GID" --home-dir /home/hich --shell /bin/bash hich; \
    else \
        usermod --home /home/hich --gid "$RUNNER_GID" "$account"; \
    fi; \
    install -d -m 755 -o "$RUNNER_UID" -g "$RUNNER_GID" /home/hich /workspace/Backend; \
    install -d -m 700 -o "$RUNNER_UID" -g "$RUNNER_GID" /home/hich/.m2
ENV HOME=/home/hich MAVEN_CONFIG=/home/hich/.m2
WORKDIR /workspace/Backend
USER ${RUNNER_UID}:${RUNNER_GID}
CMD ["sleep", "infinity"]

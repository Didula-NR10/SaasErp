FROM node:22-bookworm-slim AS node
FROM maven:3.9-eclipse-temurin-21
USER root
RUN apt-get update && apt-get install -y --no-install-recommends postgresql-client openssl python3 sudo procps libstdc++6 && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
RUN java -version && mvn -version && node --version && python3 -c 'import json, secrets, subprocess, pathlib'
WORKDIR /workspace/Backend
CMD ["sleep", "infinity"]

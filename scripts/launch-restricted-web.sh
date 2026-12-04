#!/usr/bin/env bash
set -euo pipefail
# Trusted root harness entrypoint. sudo policy may preserve MORE than requested;
# explicitly unexport everything except this closed runtime allowlist before exec.
for key in $(compgen -e); do
 case "$key" in PATH|JAVA_HOME|HICH_EXECUTION_MODE|DB_HOST|DB_PORT|DB_NAME|DB_RUNTIME_USER|DB_RUNTIME_PASSWORD|REDIS_HOST|REDIS_PORT|REDIS_PASSWORD) ;;
  *) export -n "$key";;
 esac
done
exec /usr/sbin/runuser -m -u nobody -- "${JAVA_HOME:?}/bin/java" -jar "$@"

#!/usr/bin/env bash
set -euo pipefail
# The executable is an explicit trusted-harness argument: PAM can overwrite JAVA_HOME.
selected_java=${1:?Selected Java executable required}
runtime_environment=${2:?Protected runtime environment required}
shift 2
[[ "$selected_java" == /*/bin/java && -x "$selected_java" ]]
[[ -f "$runtime_environment" && ! -L "$runtime_environment" && $(stat -c %a "$runtime_environment") == 600 ]]
# Data only, never source/eval: restore the selected runtime values after sudo/PAM.
while IFS= read -r -d '' entry; do
 key=${entry%%=*}
 case "$key" in JAVA_HOME|HICH_EXECUTION_MODE|DB_HOST|DB_PORT|DB_NAME|DB_RUNTIME_USER|DB_RUNTIME_PASSWORD|REDIS_HOST|REDIS_PORT|REDIS_RUNTIME_DIRECTORY|REDIS_CA_FILE|REDIS_TLS_PORT|SESSION_KEYRING_FILE) export "$entry";;
  *) exit 1;;
 esac
done < "$runtime_environment"
# Trusted root harness entrypoint. sudo policy may preserve MORE than requested;
# explicitly unexport everything except this closed runtime allowlist before exec.
for key in $(compgen -e); do
 case "$key" in PATH|JAVA_HOME|HICH_EXECUTION_MODE|DB_HOST|DB_PORT|DB_NAME|DB_RUNTIME_USER|DB_RUNTIME_PASSWORD|REDIS_HOST|REDIS_PORT|REDIS_RUNTIME_DIRECTORY|REDIS_CA_FILE|REDIS_TLS_PORT|SESSION_KEYRING_FILE) ;;
  *) export -n "$key";;
 esac
done
exec /usr/sbin/runuser -m -u nobody -- "$selected_java" -jar "$@"

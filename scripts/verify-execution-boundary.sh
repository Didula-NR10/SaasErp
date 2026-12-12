#!/usr/bin/env bash
set +x
set -Eeuo pipefail
umask 077
check=artifact-staging
report_failure() {
 local status=$?
 printf 'FAIL: restricted-process check=%s line=%s exit=%s\n' "$check" "$1" "$status" >&2
 return "$status"
}
trap 'report_failure "$LINENO"' ERR
artifact="$PWD/target/erp-0.0.1-SNAPSHOT.jar"
workspace="$(cd .. && pwd)"
stage=$(mktemp -d /tmp/hich-web-boundary.XXXXXX)
chmod 755 "$stage"
cp "$artifact" "$stage/erp.jar"
chmod 444 "$stage/erp.jar"
printf 'sentinel-not-a-credential' > "$stage/privileged-secret"
chmod 600 "$stage/privileged-secret"
process_pid=
cleanup() {
 if [[ -n "$process_pid" ]]; then
  if [[ -n "${child_pid:-}" ]]; then sudo -n kill -TERM "$child_pid" 2>/dev/null || true; fi
  # Let runuser reap the Java child before stopping its wrapper.
  for ((shutdown=0; shutdown<40; shutdown++)); do
    if ! kill -0 "$process_pid" 2>/dev/null; then break; fi
    sleep 1
  done
  sudo -n pkill -KILL -P "$process_pid" 2>/dev/null || true
  wait "$process_pid" 2>/dev/null || true
 fi
 # The isolated runtime directory is intentionally owned by nobody with mode 700.
 # Remove only this harness-created directory as root; never relax secret permissions.
 if [[ -d "$stage/redis-runtime" ]]; then
  [[ "$stage" == /tmp/hich-web-boundary.* ]]
  sudo -n rm -rf -- "$stage/redis-runtime"
  [[ ! -e "$stage/redis-runtime" ]]
 fi
 rm -rf "$stage"
}
trap cleanup EXIT
check=restricted-identity
sudo -n /usr/sbin/runuser -u nobody -- true
check=staged-artifact-access
sudo -n /usr/sbin/runuser -u nobody -- test -r "$stage/erp.jar"
check=privileged-file-denial
for secret in "$stage/privileged-secret" "$workspace/.env" "${RUNNER_TEMP:-/tmp}/hich-migration.env"; do
 if [[ -e "$secret" ]] && sudo -n /usr/sbin/runuser -u nobody -- test -r "$secret"; then
  echo 'FAIL: restricted identity can read a privileged file' >&2; exit 1
 fi
done
if [[ -n "${TEST_DB_HOST:-}" ]]; then
 export DB_HOST="$TEST_DB_HOST" DB_PORT="$TEST_DB_PORT" DB_NAME=hich_erp_test
 export DB_RUNTIME_USER="$TEST_DB_RUNTIME_USER" DB_RUNTIME_PASSWORD="$TEST_DB_RUNTIME_PASSWORD"
fi
# Deliver only scoped runtime files to the separate uid; never the ACL-operations directory.
if [[ -n "${REDIS_RUNTIME_DIRECTORY:-}" ]]; then
 check=redis-independent-secret-delivery
 sudo -n install -d -m 700 -o nobody -g nogroup "$stage/redis-runtime"
 for secret in "$REDIS_RUNTIME_DIRECTORY"/*.properties; do
  name=$(basename "$secret")
  [[ "$name" == auth.properties || "$name" == limiter.properties || "$name" == session-keyring.properties || "$name" =~ ^tenant_[0-9a-f-]{36}\.properties$ ]]
  sudo -n install -m 600 -o nobody -g nogroup "$secret" "$stage/redis-runtime/$name"
 done
 cp "$REDIS_CA_FILE" "$stage/redis-ca.crt"
 chmod 444 "$stage/redis-ca.crt"
 for secret in "$REDIS_RUNTIME_DIRECTORY/../control"/*.properties; do
  if [[ -e "$secret" ]] && sudo -n /usr/sbin/runuser -u nobody -- test -r "$secret"; then
   echo 'FAIL: web identity can read privileged Redis control credentials' >&2; exit 1
  fi
 done
 export REDIS_RUNTIME_DIRECTORY="$stage/redis-runtime" REDIS_CA_FILE="$stage/redis-ca.crt"
 export SESSION_KEYRING_FILE="$stage/redis-runtime/session-keyring.properties"
fi
export HICH_EXECUTION_MODE=web
check=selected-jdk-access
[[ -n "${JAVA_HOME:-}" ]]
java="${JAVA_HOME:?}/bin/java"
sudo -n /usr/sbin/runuser -u nobody -- test -x "$java"
# sudo/PAM may restore the runner image's default JDK instead of setup-java's JDK.
# The launcher and PID verifier must use the same explicitly selected executable.
allowed=JAVA_HOME,HICH_EXECUTION_MODE,DB_HOST,DB_PORT,DB_NAME,DB_RUNTIME_USER,DB_RUNTIME_PASSWORD,REDIS_HOST,REDIS_PORT,REDIS_RUNTIME_DIRECTORY,REDIS_CA_FILE,REDIS_TLS_PORT,SESSION_KEYRING_FILE
write_runtime_environment() {
 : > "$stage/runtime-environment"
 chmod 600 "$stage/runtime-environment"
 for key in JAVA_HOME HICH_EXECUTION_MODE DB_HOST DB_PORT DB_NAME DB_RUNTIME_USER DB_RUNTIME_PASSWORD REDIS_HOST REDIS_PORT REDIS_RUNTIME_DIRECTORY REDIS_CA_FILE REDIS_TLS_PORT SESSION_KEYRING_FILE; do
  if [[ -v "$key" ]]; then printf '%s=%s\0' "$key" "${!key}" >> "$stage/runtime-environment"; fi
 done
}
cd "$stage"
for mode in "" invalid provision central-migrate; do
 check="mode-rejection-${mode:-missing}"
 export HICH_EXECUTION_MODE="$mode"
 write_runtime_environment
 if sudo -n --preserve-env="$allowed" bash "$workspace/scripts/launch-restricted-web.sh" "$java" "$stage/runtime-environment" "$stage/erp.jar" > "$stage/rejected.log" 2>&1; then
  echo 'FAIL: invalid/disabled/missing-credential execution succeeded' >&2; exit 1
 fi
 grep -q 'Execution rejected or failed' "$stage/rejected.log"
 if grep -q 'Tomcat' "$stage/rejected.log"; then echo 'FAIL: rejected mode exposed HTTP' >&2; exit 1; fi
done
check=conflicting-mode-rejection
export HICH_EXECUTION_MODE=web
write_runtime_environment
if sudo -n --preserve-env="$allowed" bash "$workspace/scripts/launch-restricted-web.sh" "$java" "$stage/runtime-environment" "$stage/erp.jar" --execution-mode=central-migrate > "$stage/rejected.log" 2>&1; then echo 'FAIL: conflicting execution mode succeeded' >&2; exit 1; fi
grep -q 'Execution rejected or failed' "$stage/rejected.log"
if grep -q 'Tomcat' "$stage/rejected.log"; then echo 'FAIL: conflicting mode exposed HTTP' >&2; exit 1; fi
check=web-startup
write_runtime_environment
sudo -n --preserve-env="$allowed" bash "$workspace/scripts/launch-restricted-web.sh" "$java" "$stage/runtime-environment" "$stage/erp.jar" > "$stage/web.log" 2>&1 &
process_pid=$!
started=false
for ((attempt=0; attempt<120; attempt++)); do
 if grep -q 'Started ErpApplication' "$stage/web.log"; then started=true; break; fi
 if ! kill -0 "$process_pid" 2>/dev/null; then
  echo 'FAIL: restricted web startup rejected' >&2
  exit 1
 fi
 sleep 1
done
check=web-readiness
[[ "$started" == true ]]
check=no-web-migrations
if grep -qE 'Flyway|DbMigrate' "$stage/web.log"; then echo 'FAIL: web executed migrations' >&2; exit 1; fi
check=web-process-lookup
child_pid=$(sudo -n pgrep -f "^$java -jar $stage/erp.jar" | head -1)
[[ -n "$child_pid" ]]
check=web-process-uid
actual_uid=$(awk '/^Uid:/ {print $2}' "/proc/$child_pid/status")
[[ "$actual_uid" == 65534 ]]
check=web-process-environment
sudo -n /usr/sbin/runuser -u nobody -- cat "/proc/$child_pid/environ" > "$stage/environment"
if tr '\0' '\n' < "$stage/environment" | grep -qE 'MIGRATION|PROVISION|PGPASSWORD|REDIS_PASSWORD|REDIS_CONTROL|HICH_REDIS_SETUP'; then echo 'FAIL: privileged variable in restricted process' >&2; exit 1; fi
check=credential-log-denial
for credential in "${DB_MIGRATION_PASSWORD:-}" "${TEST_DB_MIGRATION_PASSWORD:-}"; do
 if [[ -n "$credential" ]]; then
  content=$(cat "$stage/web.log")
  [[ "$content" != *"$credential"* ]]
 fi
done
printf 'PASS: separate uid; compatible web started; privileged files denied; invalid/conflicting modes rejected; no Flyway; clean environment and logs\n'

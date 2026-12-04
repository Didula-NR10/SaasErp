#!/usr/bin/env bash
set -euo pipefail
umask 077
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
 rm -rf "$stage"
}
trap cleanup EXIT
for secret in "$stage/privileged-secret" "$workspace/.env" "${RUNNER_TEMP:-/tmp}/hich-migration.env"; do
 if [[ -e "$secret" ]] && sudo -n /usr/sbin/runuser -u nobody -- test -r "$secret"; then
  echo 'FAIL: restricted identity can read a privileged file' >&2; exit 1
 fi
done
if [[ -n "${TEST_DB_HOST:-}" ]]; then
 export DB_HOST="$TEST_DB_HOST" DB_PORT="$TEST_DB_PORT" DB_NAME=hich_erp_test
 export DB_RUNTIME_USER="$TEST_DB_RUNTIME_USER" DB_RUNTIME_PASSWORD="$TEST_DB_RUNTIME_PASSWORD"
fi
export HICH_EXECUTION_MODE=web
java="${JAVA_HOME:?}/bin/java"
allowed=HICH_EXECUTION_MODE,DB_HOST,DB_PORT,DB_NAME,DB_RUNTIME_USER,DB_RUNTIME_PASSWORD,REDIS_HOST,REDIS_PORT,REDIS_PASSWORD
cd "$stage"
for mode in "" invalid provision central-migrate; do
 export HICH_EXECUTION_MODE="$mode"
 if sudo -n --preserve-env="$allowed" bash "$workspace/scripts/launch-restricted-web.sh" "$stage/erp.jar" > "$stage/rejected.log" 2>&1; then
  echo 'FAIL: invalid/disabled/missing-credential execution succeeded' >&2; exit 1
 fi
 grep -q 'Execution rejected or failed' "$stage/rejected.log"
 ! grep -q 'Tomcat' "$stage/rejected.log"
done
export HICH_EXECUTION_MODE=web
if sudo -n --preserve-env="$allowed" bash "$workspace/scripts/launch-restricted-web.sh" "$stage/erp.jar" --execution-mode=central-migrate > "$stage/rejected.log" 2>&1; then exit 1; fi
sudo -n --preserve-env="$allowed" bash "$workspace/scripts/launch-restricted-web.sh" "$stage/erp.jar" > "$stage/web.log" 2>&1 &
process_pid=$!
started=false
for ((attempt=0; attempt<120; attempt++)); do
 if grep -q 'Started ErpApplication' "$stage/web.log"; then started=true; break; fi
 if ! kill -0 "$process_pid" 2>/dev/null; then
  echo 'FAIL: restricted web startup rejected' >&2
  grep -E 'Central schema compatibility rejected|Execution rejected or failed' "$stage/web.log" || true
  exit 1
 fi
 sleep 1
done
[[ "$started" == true ]]
! grep -qE 'Flyway|DbMigrate' "$stage/web.log"
child_pid=$(sudo -n pgrep -f "^$java -jar $stage/erp.jar" | head -1)
[[ -n "$child_pid" ]]
actual_uid=$(awk '/^Uid:/ {print $2}' "/proc/$child_pid/status")
[[ "$actual_uid" == 65534 ]]
sudo -n /usr/sbin/runuser -u nobody -- cat "/proc/$child_pid/environ" > "$stage/environment"
if tr '\0' '\n' < "$stage/environment" | grep -qE 'MIGRATION|PROVISION|PGPASSWORD'; then exit 1; fi
for credential in "${DB_MIGRATION_PASSWORD:-}" "${TEST_DB_MIGRATION_PASSWORD:-}"; do
 if [[ -n "$credential" ]]; then
  content=$(cat "$stage/web.log")
  [[ "$content" != *"$credential"* ]]
 fi
done
printf 'PASS: separate uid; compatible web started; privileged files denied; invalid/conflicting modes rejected; no Flyway; clean environment and logs\n'

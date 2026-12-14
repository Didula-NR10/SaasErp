#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077
mode=${1:-run}
[[ "$mode" == run || "$mode" == --preflight ]] || exit 2
source /tmp/stage02fg/environment
for key in $(compgen -e); do
 case "$key" in PATH|HOME|USER|LOGNAME|SHELL|JAVA_HOME|LANG|LC_ALL|TZ|REDIS_HOST|REDIS_PORT|REDIS_TLS_PORT|REDIS_RUNTIME_DIRECTORY|REDIS_CA_FILE|SESSION_KEYRING_FILE|DB_HOST|DB_PORT|DB_NAME|DB_RUNTIME_USER|DB_RUNTIME_PASSWORD|DB_MIGRATION_USER|DB_MIGRATION_PASSWORD|TEST_DB_HOST|TEST_DB_PORT|TEST_DB_NAME|TEST_DB_RUNTIME_USER|TEST_DB_RUNTIME_PASSWORD|TEST_DB_MIGRATION_USER|TEST_DB_MIGRATION_PASSWORD|SONAR_PG_IP|SONAR_PG_CLUSTER|HICH_TENANT_TEST_DIRECTORY) ;; *) export -n "$key";; esac
done
classpath="/workspace/Backend/target/test-classes:/workspace/Backend/target/classes:$(cat /tmp/phase07-classpath)"
javac -cp "$classpath" -d /workspace/Backend/target/test-classes /workspace/Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java /workspace/Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07CapacityCleanup.java
if [[ "$mode" == --preflight ]]; then printf 'PASS workload preflight\n'; exit 0; fi
run_id=${PHASE07_MEMORY_RUN_ID:?Missing run id}
[[ "$run_id" =~ ^[a-zA-Z0-9_-]{1,64}$ ]] || exit 2
output="/workspace/.phase07-memory-gate/$run_id/phase07-memory-gate"
mkdir -p "$output"
result=1
cleanup=1
trap 'printf "workload_exit=%s\ncleanup_exit=%s\n" "$result" "$cleanup" > "$output/exit.marker"' EXIT
set +e
timeout --signal=TERM --kill-after=5s 240s java -cp "$classpath" com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07Capacity memory "$output" > "$output/workload.log" 2>&1
result=$?
if [[ $result -eq 124 || $result -eq 137 ]]; then
 timeout 90s java -cp "$classpath" com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07CapacityCleanup > "$output/timeout-cleanup.log" 2>&1
 cleanup=$?
else
 cleanup=0
fi

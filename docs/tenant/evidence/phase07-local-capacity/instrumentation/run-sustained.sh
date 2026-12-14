#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077
source /tmp/stage02fg/environment
export HICH_TEST_BASELINE_POLICY=true
for key in $(compgen -e); do
 case "$key" in PATH|HOME|USER|LOGNAME|SHELL|JAVA_HOME|LANG|LC_ALL|TZ|REDIS_HOST|REDIS_PORT|REDIS_TLS_PORT|REDIS_RUNTIME_DIRECTORY|REDIS_CA_FILE|SESSION_KEYRING_FILE|DB_HOST|DB_PORT|DB_NAME|DB_RUNTIME_USER|DB_RUNTIME_PASSWORD|DB_MIGRATION_USER|DB_MIGRATION_PASSWORD|TEST_DB_HOST|TEST_DB_PORT|TEST_DB_NAME|TEST_DB_RUNTIME_USER|TEST_DB_RUNTIME_PASSWORD|TEST_DB_MIGRATION_USER|TEST_DB_MIGRATION_PASSWORD|SONAR_PG_IP|SONAR_PG_CLUSTER|HICH_TENANT_TEST_DIRECTORY|HICH_TEST_BASELINE_POLICY) ;; *) export -n "$key";; esac
done
classpath="/tmp/phase07-discovery/classes-v2:/workspace/Backend/target/test-classes:/workspace/Backend/target/classes:$(cat /tmp/phase07-classpath)"
exec java -cp "$classpath" com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07Capacity discovery "$@"

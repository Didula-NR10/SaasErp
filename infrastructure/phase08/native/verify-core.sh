#!/usr/bin/env bash
# Workspace half. Never receives administrator credentials and never installs privileged SQL.
set -euo pipefail
set +x
umask 077
cd /workspace
case "${1:-}" in --prepare|--verify|--recover) mode=$1;; *) exit 64;; esac
: "${PHASE08_TEST_ENV_FILE:?Provide the existing owner-private TEST environment file}"
[[ -f "$PHASE08_TEST_ENV_FILE" && ! -L "$PHASE08_TEST_ENV_FILE" ]]
[[ $(stat -c %u "$PHASE08_TEST_ENV_FILE") = "$(id -u)" && $(stat -c %a "$PHASE08_TEST_ENV_FILE") = 600 ]]
source "$PHASE08_TEST_ENV_FILE"
# Native acceptance is TEST-only; no development/libpq administrator environment reaches Java.
for exported_name in $(compgen -e); do
  case "$exported_name" in DB_*|PG*|JAVA_TOOL_OPTIONS|_JAVA_OPTIONS|JDK_JAVA_OPTIONS|CLASSPATH) unset "$exported_name";; esac
done
[[ ${TEST_DB_NAME:-} = hich_erp_test && ${TEST_DB_MIGRATION_USER:-} = hich_migrator_test ]]
[[ ${TEST_DB_HOST:-} = saas2-sonar-verification-db ]]
export HICH_TEST_BASELINE_POLICY=true
cd Backend
mkdir -p target/phase08-native
if [[ $mode = --prepare ]]; then
  printf '%s\n' '{"status":"BLOCKED","reason":"Native acceptance has not started"}' > target/phase08-native/report.json
  mvn -o -B -ntp -DskipTests test-compile > target/phase08-native/prepare.log 2>&1
  mvn -o -B -ntp -DincludeScope=test -Dmdep.outputFile=target/phase08-native/classpath dependency:build-classpath >> target/phase08-native/prepare.log 2>&1
  cp="target/classes:target/test-classes:$(cat target/phase08-native/classpath)"
  mkdir -p target/phase08-native/classes
  javac --release 21 -cp "$cp" -d target/phase08-native/classes ../infrastructure/phase08/native/Phase08CoreNativeAcceptance.java ../infrastructure/phase08/native/NativeAcceptanceJournal.java >> target/phase08-native/prepare.log 2>&1
  # Restricted central-migration process only; default execution and live flags stay unchanged.
  MIGRATION_ERP_CORE=true bash ../scripts/run-central-migrations.sh hich_erp_test > target/phase08-native/control-migrations.log 2>&1
else
  [[ ${PHASE08_NATIVE_VERIFICATION_APPROVED:-} = true ]]
  archive=$(mktemp -d target/phase08-native/prior-verification.XXXXXXXX)
  for artifact in native.log report.json native.exit native.mode; do
    [[ ! -f target/phase08-native/$artifact ]] || cp -p -- "target/phase08-native/$artifact" "$archive/$artifact"
  done
  cp="target/phase08-native/classes:target/classes:target/test-classes:$(cat target/phase08-native/classpath)"
  if [[ $mode = --verify ]]; then
    printf '%s\n' '{"status":"FAIL","reason":"Native acceptance incomplete"}' > target/phase08-native/report.json
  fi
  native_argument=--authorized-native-test
  if [[ $mode = --recover ]]; then native_argument=--recover-owned-native-test; fi
  set +e
  timeout --signal=TERM --kill-after=10s 180s java -cp "$cp" com.saaserp.erp.shared.tenant.infrastructure.credential.Phase08CoreNativeAcceptance "$native_argument" > target/phase08-native/native.log 2>&1
  native_exit=$?
  set -e
  printf '%s\n' "$native_exit" > target/phase08-native/native.exit
  printf '%s\n' "$mode" > target/phase08-native/native.mode
  if [[ $native_exit != 0 ]]; then
    printf 'FAIL native %s exit=%s; stderr: /workspace/Backend/target/phase08-native/native.log\n' "$mode" "$native_exit" >&2
    exit "$native_exit"
  fi
  if [[ $mode = --recover ]]; then printf 'PASS scoped recovery; native acceptance still pending\n'; else cat target/phase08-native/report.json; fi
fi

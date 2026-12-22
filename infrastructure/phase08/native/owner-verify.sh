#!/usr/bin/env bash
# Owner Docker host only. No container recreation, password arguments, live policy or production deployment.
set -euo pipefail
set +x
umask 077
[[ ${1:-} = --separately-authorized-test-install ]] || exit 64
: "${PHASE08_WORKSPACE_CONTAINER:?Existing workspace container name}"
: "${PHASE08_POSTGRES_CONTAINER:?Existing isolated TEST PostgreSQL container name}"
: "${PHASE08_TEST_ENV_FILE:?Owner-private environment path inside workspace, mode 600}"
: "${PHASE08_ADMIN_SERVICE_FILE:?Existing protected libpq service file inside PostgreSQL container}"
: "${PHASE08_ADMIN_SERVICE:?Service pinned to hich_erp_test and an approved installer identity}"
[[ $PHASE08_WORKSPACE_CONTAINER != "$PHASE08_POSTGRES_CONTAINER" ]]
task=$(mktemp -d)
remote="/tmp/phase08-core-${task##*/}"
created=false
cleanup() {
  if [[ $created = true ]]; then docker exec "$PHASE08_POSTGRES_CONTAINER" rm -rf -- "$remote"; fi
  rm -rf -- "$task"
}
trap cleanup EXIT
docker exec -e PHASE08_TEST_ENV_FILE="$PHASE08_TEST_ENV_FILE" "$PHASE08_WORKSPACE_CONTAINER" bash /workspace/infrastructure/phase08/native/verify-core.sh --prepare
docker cp "$PHASE08_WORKSPACE_CONTAINER:/workspace/infrastructure/postgres/21_configure_erp_core.sql" "$task/21_configure_erp_core.sql"
docker cp "$PHASE08_WORKSPACE_CONTAINER:/workspace/infrastructure/postgres/erp_core_upgrade_capabilities.sql" "$task/erp_core_upgrade_capabilities.sql"
docker cp "$PHASE08_WORKSPACE_CONTAINER:/workspace/infrastructure/postgres/tests/21_configure_erp_core_fixture.sql" "$task/21_configure_erp_core_fixture.sql"
docker exec "$PHASE08_POSTGRES_CONTAINER" mkdir -m 700 -- "$remote"
created=true
docker cp "$task/." "$PHASE08_POSTGRES_CONTAINER:$remote/"
# Service must authenticate without prompting; administrator secrets never enter the workspace.
docker exec -e PGSERVICEFILE="$PHASE08_ADMIN_SERVICE_FILE" -e PGSERVICE="$PHASE08_ADMIN_SERVICE" "$PHASE08_POSTGRES_CONTAINER" psql -X -w --dbname=hich_erp_test -v ON_ERROR_STOP=1 -f "$remote/21_configure_erp_core.sql" -f "$remote/21_configure_erp_core_fixture.sql"
docker exec -e PHASE08_TEST_ENV_FILE="$PHASE08_TEST_ENV_FILE" -e PHASE08_NATIVE_VERIFICATION_APPROVED=true "$PHASE08_WORKSPACE_CONTAINER" bash /workspace/infrastructure/phase08/native/verify-core.sh --verify

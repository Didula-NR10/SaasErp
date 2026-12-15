#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077
# Root is permitted only for the reviewed separate-UID artifact verifier.
if [[ "${1:-}" == boundary ]]; then
 [[ $(id -u) == 0 ]]
else
 [[ $(id -u) -gt 0 && $(id -u) -ne 65534 && $(id -g) -gt 0 ]]
fi
state=/workspace/infrastructure/phase07/isolated/state
set -a
source "$state/environment"
[[ ! -f "$state/github-env" ]] || source "$state/github-env"
[[ ! -f "$state/hich-migration.env" ]] || source "$state/hich-migration.env"
set +a
export RUNNER_TEMP="$state" GITHUB_ENV="$state/github-env"
export HICH_TENANT_TEST_DIRECTORY="$state/hich-tenant-fixture"
export HICH_REDIS_FIXTURE_DIRECTORY="$state/hich-redis-fixture"
export REDIS_RUNTIME_DIRECTORY="$HICH_REDIS_FIXTURE_DIRECTORY/runtime"
export REDIS_CA_FILE="$HICH_REDIS_FIXTURE_DIRECTORY/tls/ca.crt"
export SESSION_KEYRING_FILE="$REDIS_RUNTIME_DIRECTORY/session-keyring.properties"
cd /workspace/Backend
case "${1:-}" in
  step)
    python3 ../infrastructure/phase07/isolated/step.py "$2" > "$state/current-step.sh"
    exec bash "$state/current-step.sh";;
  compile)
    exec mvn -B -ntp -DskipTests test-compile dependency:build-classpath "-Dmdep.outputFile=$state/classpath";;
  capacity)
    [[ "$2" == memory || "$2" == smoke || "$2" == diagnostic25 || "$2" == acceptance ]]
    if [[ "$2" == memory ]]; then export HICH_TEST_BASELINE_POLICY=true; fi
    exec java -cp "$(python3 ../infrastructure/phase07/isolated/private_state.py)" com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07Capacity "$2" "$3";;
  policy-roles)
    for database in hich_erp hich_erp_test; do
      psql -X -w -v ON_ERROR_STOP=1 -h "$TEST_DB_HOST" -U hich_dev -d "$database" --file ../infrastructure/postgres/21_configure_tenant_resource_policy.sql
    done;;
  cleanup) exec java -cp "$(python3 ../infrastructure/phase07/isolated/private_state.py)" com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07CapacityCleanup;;
  focused)
    exec mvn -B -ntp '-Dtest=FencedRuntimeCredentialAuthorityTest,BoundedTenantConnectionProviderTest,TenantCredentialPostgresTest,TenantIdleReclamationPostgresTest,Phase07ProvisioningPostgresTest#currentTenantTransactionsRejectForgeryCrossTenantSqlAndRevokedMembership+deliberateNoisyTenantOverloadPreservesAnotherTenantAndCentralBilling' test;;
  verify) exec mvn -B -ntp verify;;
  boundary) exec bash ../scripts/verify-execution-boundary.sh;;
  guards) cd /workspace; exec node --test .github/scripts/tenant-authority.test.mjs .github/scripts/tenant-credential-pools.test.mjs .github/scripts/tenant-initialization.test.mjs .github/scripts/tenant-provisioning.test.mjs;;
  redis-install)
    export HICH_REDIS_SETUP=isolated-verification
    exec java -cp "$(python3 ../infrastructure/phase07/isolated/private_state.py)" com.saaserp.erp.security.RedisSecurityFixtureInstaller;;
  cleanup-bootstrap)
    exec psql -X -w -v ON_ERROR_STOP=1 -h "$TEST_DB_HOST" -U hich_dev -d hich_erp_test --file ../infrastructure/postgres/tests/20_reconcile_provisioned_fixture_cleanup.sql;;
  *) exit 2;;
esac

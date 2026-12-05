#!/usr/bin/env bash
# Trusted test administration only. Never run against development/production endpoints.
set -euo pipefail
set +x
umask 077
: "${HICH_FIXTURE_DIRECTORY:?Private fixture directory required}"
: "${HICH_FIXTURE_CLUSTER_ID?Expected cluster identity required}"
: "${HICH_FIXTURE_KEY_VERSION:?Fixture key version required}"
[[ "$HICH_FIXTURE_KEY_VERSION" =~ ^[a-zA-Z0-9_-]{1,64}$ ]]
mkdir -p "$HICH_FIXTURE_DIRECTORY"
chmod 0700 "$HICH_FIXTURE_DIRECTORY"
admin_host=${HICH_FIXTURE_ADMIN_HOST:-/var/run/postgresql}
fixture_host=${HICH_FIXTURE_HOST:-127.0.0.1}
fixture_port=${HICH_FIXTURE_PORT:-5432}
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
admin(){ psql -X -w -q -v ON_ERROR_STOP=1 -v VERBOSITY=sqlstate -h "$admin_host" -p "$fixture_port" -U hich_dev -d hich_erp_test "$@"; }
random_password(){ od -An -N32 -tx1 /dev/urandom | tr -d ' \n'; }
export HICH_TENANT_FIXTURE_PASSWORD="$(random_password)"
export HICH_TENANT_ISSUER_PASSWORD="$(random_password)"
check=administrator-cluster
trap 'code=$?; if [[ $code != 0 ]]; then printf "FAIL credential fixture check=%s; private diagnostics retained\n" "$check" >&2; fi' EXIT
cluster=$(admin -Atc 'SHOW cluster_name' 2> "$HICH_FIXTURE_DIRECTORY/setup.log")
[[ "$cluster" == "$HICH_FIXTURE_CLUSTER_ID" ]]
check=restricted-fixture-control
admin -f "$root/tests/setup_tenant_credential_fixture_helpers.sql" >> "$HICH_FIXTURE_DIRECTORY/setup.log" 2>&1
check=fixture-address
address=$(PGPASSWORD="$HICH_TENANT_ISSUER_PASSWORD" psql -X -w -q -h "$fixture_host" -p "$fixture_port" -U hich_issuer_test -d hich_erp_test -Atc 'SELECT host(inet_server_addr())' 2>> "$HICH_FIXTURE_DIRECTORY/setup.log")
[[ "$HICH_FIXTURE_CLUSTER_ID" =~ ^[a-zA-Z0-9_-]{0,80}$ ]]
[[ "$address" =~ ^[a-fA-F0-9:.]+$ ]]
check=nonce-registration
admin -v version="$HICH_FIXTURE_KEY_VERSION" >> "$HICH_FIXTURE_DIRECTORY/setup.log" 2>&1 <<'SQL'
INSERT INTO platform.tenant_credential_nonce(purpose,key_version) VALUES('RUNTIME',:'version'),('MIGRATION',:'version');
SQL
for index in $(seq -w 1 12); do
    suffix=$(printf '%02d' "$((10#$index))")
    company="00000000-0000-0000-0000-000000000d$suffix"
    job="10000000-0000-0000-0000-000000000d$suffix"
    check="foundation-request-$suffix"
    admin -c "INSERT INTO provisioning_security.authority_requests(job_id,company_id,generation,expires_at) VALUES('$job','$company',1,clock_timestamp()+interval '40 seconds')" >> "$HICH_FIXTURE_DIRECTORY/setup.log" 2>&1
    check="restricted-issuer-foundation-$suffix"
    PGPASSWORD="$HICH_TENANT_ISSUER_PASSWORD" psql -X -w -q -v ON_ERROR_STOP=1 -h "$fixture_host" -p "$fixture_port" -U hich_issuer_test -d hich_erp_test -c "SET statement_timeout='5s'; SELECT provisioning_security.prepare_tenant_authority('$job')" >> "$HICH_FIXTURE_DIRECTORY/setup.log" 2>&1
    check="owned-business-fixture-$suffix"
    admin -c "SET ROLE hich_t_o_00000000000000000000000000000d$suffix; CREATE TABLE tenant_00000000000000000000000000000d$suffix.business_probe(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,marker text NOT NULL); INSERT INTO tenant_00000000000000000000000000000d$suffix.business_probe(marker) VALUES('tenant-$suffix')" >> "$HICH_FIXTURE_DIRECTORY/setup.log" 2>&1
    printf 'PASS credential foundation fixture %s\n' "$suffix"
done
{
 printf 'issuerUser=hich_issuer_test\nissuerPassword=%s\n' "$HICH_TENANT_ISSUER_PASSWORD"
 printf 'fixtureUser=hich_tenant_credential_test_control\nfixturePassword=%s\n' "$HICH_TENANT_FIXTURE_PASSWORD"
 printf 'keyVersion=%s\n' "$HICH_FIXTURE_KEY_VERSION"
 printf 'database=hich_erp_test\ncluster=%s\nserverAddress=%s\n' "$HICH_FIXTURE_CLUSTER_ID" "$address"
} > "$HICH_FIXTURE_DIRECTORY/control.properties"
chmod 0600 "$HICH_FIXTURE_DIRECTORY/control.properties"
printf 'PASS credential fixture identities and nonces; secrets retained in private file\n'

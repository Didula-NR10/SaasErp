#!/bin/sh
# Run only INSIDE the existing isolated verification container, after the complete
# workspace isolation preflight. Administrator credentials never leave the container.
set -eu
set +x
umask 077
check=arguments
stage=$(mktemp -d /tmp/hich-authority-check.XXXXXX)
issuer_enabled=false
fixtures_enabled=false
finish() {
    result=$?
    trap - EXIT
    # Fail closed for ONLY logins enabled by this test. Never DROP objects/data.
    if [ "$fixtures_enabled" = true ]; then
        if ! admin <<'SQL' >> "$stage/cleanup.log" 2>&1
ALTER ROLE hich_t_r_00000000000000000000000000000c01_g1 NOLOGIN PASSWORD NULL;
ALTER ROLE hich_t_r_00000000000000000000000000000c02_g1 NOLOGIN PASSWORD NULL;
ALTER ROLE hich_t_m_00000000000000000000000000000c01_g1 NOLOGIN PASSWORD NULL;
ALTER ROLE hich_t_m_00000000000000000000000000000c02_g1 NOLOGIN PASSWORD NULL;
SQL
        then result=1; fi
    fi
    if [ "$issuer_enabled" = true ]; then
        if ! admin -c 'ALTER ROLE hich_issuer_test NOLOGIN PASSWORD NULL' >> "$stage/cleanup.log" 2>&1; then result=1; fi
    fi
    if [ "$result" -eq 0 ]; then printf 'PASS isolated authority checks; ephemeral logins disabled\n';
    else printf 'FAIL authority check=%s; private diagnostics retained inside temporary container\n' "$check" >&2; fi
    exit "$result"
}
trap finish EXIT
[ "$#" -eq 2 ]
expected_ip=$1
expected_cluster=$2
case "$expected_cluster" in sonar-*) ;; *) exit 1;; esac
case "$expected_ip" in *[!0-9.]*|'') exit 1;; esac
# Administrator access uses only the container's existing Unix-socket policy.
# A restored startup gate token is NOT the existing SQL administrator password.
# Never modify pg_hba.conf or transfer the administrator credential.
unset PGPASSWORD PGPASSFILE PGHOST PGHOSTADDR PGSERVICE PGSERVICEFILE
admin() { psql -X -w -q -v ON_ERROR_STOP=1 -h /var/run/postgresql -U hich_dev -d hich_erp_test "$@"; }
login() { login_user=$1; login_password=$2; shift 2; PGPASSWORD="$login_password" psql -X -w -q -v ON_ERROR_STOP=1 -v VERBOSITY=sqlstate -h "$expected_ip" -U "$login_user" -d hich_erp_test "$@"; }
pass() { printf 'PASS %s\n' "$check"; }
assert_admin() { [ "$(admin -Atc "$1" 2> "$stage/assert.log")" = t ]; }
deny() {
    check=$1; user=$2; password=$3; state=$4; sql=$5
    if login "$user" "$password" -c "$sql" > "$stage/denial.log" 2>&1; then return 1; fi
    grep -Eq "ERROR:[[:space:]]+$state([[:space:]]|$)" "$stage/denial.log"
    pass
}
check=isolated-administrator-endpoint
assert_admin "SELECT current_setting('cluster_name')='$expected_cluster' AND current_setting('server_version_num')::int BETWEEN 170000 AND 179999 AND session_user='hich_dev' AND (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)"
pass
check=private-bootstrap-present-and-dormant
assert_admin "SELECT count(*)=3 AND bool_and(NOT rolcanlogin AND NOT rolinherit AND NOT rolsuper AND NOT rolcreatedb AND NOT rolreplication AND NOT rolbypassrls AND rolcreaterole=(rolname='hich_security_owner_test')) FROM pg_roles WHERE rolname IN ('hich_security_owner_test','hich_security_migrator_test','hich_issuer_test')"
assert_admin "SELECT to_regprocedure('provisioning_security.prepare_tenant_authority(uuid)') IS NOT NULL"
pass
check=central-history-snapshot
history_before=$(admin -Atc "SELECT md5(string_agg(row_to_json(h)::text,'' ORDER BY schema_name,installed_rank)) FROM (SELECT 'platform' schema_name,* FROM platform.flyway_schema_history UNION ALL SELECT 'billing' schema_name,* FROM billing.flyway_schema_history) h" 2> "$stage/history.log")
[ -n "$history_before" ]
# Test-only random credentials, generated within the isolated container.
random_password() { od -An -N32 -tx1 /dev/urandom | tr -d ' \n'; }
AUTHORITY_ISSUER_PASSWORD=$(random_password)
AUTHORITY_RUNTIME_A_PASSWORD=$(random_password)
AUTHORITY_RUNTIME_B_PASSWORD=$(random_password)
AUTHORITY_MIGRATION_A_PASSWORD=$(random_password)
AUTHORITY_MIGRATION_B_PASSWORD=$(random_password)
export AUTHORITY_ISSUER_PASSWORD AUTHORITY_RUNTIME_A_PASSWORD AUTHORITY_RUNTIME_B_PASSWORD AUTHORITY_MIGRATION_A_PASSWORD AUTHORITY_MIGRATION_B_PASSWORD
check=issuer-test-only-activation
issuer_enabled=true
admin > "$stage/setup.log" 2>&1 <<'SQL'
SET password_encryption='scram-sha-256';
\getenv issuer_password AUTHORITY_ISSUER_PASSWORD
ALTER ROLE hich_issuer_test LOGIN PASSWORD :'issuer_password';
SQL
issuer=hich_issuer_test
check=actual-issuer-connection
[ "$(login "$issuer" "$AUTHORITY_ISSUER_PASSWORD" -Atc "SELECT session_user='hich_issuer_test' AND current_setting('cluster_name')='$expected_cluster' AND host(inet_server_addr())='$expected_ip'" 2> "$stage/issuer.log")" = t ]
pass
check=naming-bounds-and-environment
assert_admin "SELECT provisioning_security.tenant_role_name('00000000-0000-0000-0000-000000000c01','runtime',9223372036854775807)::text='hich_t_r_00000000000000000000000000000c01_g9223372036854775807' AND octet_length(provisioning_security.tenant_role_name('00000000-0000-0000-0000-000000000c01','runtime',9223372036854775807)::text)=62"
pass
deny issuer-target-table-denial "$issuer" "$AUTHORITY_ISSUER_PASSWORD" 42501 'SELECT * FROM provisioning_security.authority_requests'
deny issuer-role-creation-denial "$issuer" "$AUTHORITY_ISSUER_PASSWORD" 42501 'CREATE ROLE authority_forbidden'
deny unknown-job-denial "$issuer" "$AUTHORITY_ISSUER_PASSWORD" 55000 "SET statement_timeout='5s'; SELECT provisioning_security.prepare_tenant_authority('00000000-0000-0000-0000-000000000c00')"
check=stage-negative-requests
admin >> "$stage/setup.log" 2>&1 <<'SQL'
INSERT INTO provisioning_security.authority_requests(job_id,company_id,generation,expires_at) VALUES
('10000000-0000-0000-0000-000000000c03','00000000-0000-0000-0000-000000000c03',1,clock_timestamp()-interval '1 second'),
('10000000-0000-0000-0000-000000000c04','00000000-0000-0000-0000-000000000c04',1,clock_timestamp()+interval '40 seconds');
SQL
deny expired-job-denial "$issuer" "$AUTHORITY_ISSUER_PASSWORD" 55000 "SET statement_timeout='5s'; SELECT provisioning_security.prepare_tenant_authority('10000000-0000-0000-0000-000000000c03')"
deny unbounded-statement-denial "$issuer" "$AUTHORITY_ISSUER_PASSWORD" 55000 "SET statement_timeout=0; SELECT provisioning_security.prepare_tenant_authority('10000000-0000-0000-0000-000000000c04')"
for tenant in 01 02; do
    check=stage-protected-request-$tenant
    admin -c "INSERT INTO provisioning_security.authority_requests(job_id,company_id,generation,expires_at) VALUES('10000000-0000-0000-0000-000000000c$tenant','00000000-0000-0000-0000-000000000c$tenant',1,clock_timestamp()+interval '40 seconds')" >> "$stage/setup.log" 2>&1
    check=actual-issuer-prepare-$tenant
    login "$issuer" "$AUTHORITY_ISSUER_PASSWORD" -c "SET statement_timeout='5s'; SELECT provisioning_security.prepare_tenant_authority('10000000-0000-0000-0000-000000000c$tenant')" >> "$stage/prepare.log" 2>&1
    pass
    deny replay-denial-$tenant "$issuer" "$AUTHORITY_ISSUER_PASSWORD" 55000 "SET statement_timeout='5s'; SELECT provisioning_security.prepare_tenant_authority('10000000-0000-0000-0000-000000000c$tenant')"
done
runtime_a=hich_t_r_00000000000000000000000000000c01_g1
runtime_b=hich_t_r_00000000000000000000000000000c02_g1
migration_a=hich_t_m_00000000000000000000000000000c01_g1
migration_b=hich_t_m_00000000000000000000000000000c02_g1
owner_a=hich_t_o_00000000000000000000000000000c01
owner_b=hich_t_o_00000000000000000000000000000c02
schema_a=tenant_00000000000000000000000000000c01
schema_b=tenant_00000000000000000000000000000c02
check=dormant-tenant-role-attributes
assert_admin "SELECT count(*)=6 AND bool_and(NOT rolcanlogin AND NOT rolinherit AND NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolreplication AND NOT rolbypassrls AND rolpassword IS NULL) FROM pg_authid WHERE rolname IN ('$owner_a','$owner_b','$runtime_a','$runtime_b','$migration_a','$migration_b')"
pass
check=tenant-test-only-activation
fixtures_enabled=true
admin >> "$stage/setup.log" 2>&1 <<'SQL'
SET password_encryption='scram-sha-256';
\getenv runtime_a AUTHORITY_RUNTIME_A_PASSWORD
\getenv runtime_b AUTHORITY_RUNTIME_B_PASSWORD
\getenv migration_a AUTHORITY_MIGRATION_A_PASSWORD
\getenv migration_b AUTHORITY_MIGRATION_B_PASSWORD
ALTER ROLE hich_t_r_00000000000000000000000000000c01_g1 LOGIN PASSWORD :'runtime_a';
ALTER ROLE hich_t_r_00000000000000000000000000000c02_g1 LOGIN PASSWORD :'runtime_b';
ALTER ROLE hich_t_m_00000000000000000000000000000c01_g1 LOGIN PASSWORD :'migration_a';
ALTER ROLE hich_t_m_00000000000000000000000000000c02_g1 LOGIN PASSWORD :'migration_b';
SQL
for tenant in 01 02; do
    schema=tenant_00000000000000000000000000000c$tenant
    runtime=hich_t_r_00000000000000000000000000000c${tenant}_g1
    migration=hich_t_m_00000000000000000000000000000c${tenant}_g1
    owner=hich_t_o_00000000000000000000000000000c$tenant
    if [ "$tenant" = 01 ]; then password=$AUTHORITY_MIGRATION_A_PASSWORD; else password=$AUTHORITY_MIGRATION_B_PASSWORD; fi
    check=own-migration-and-manifest-$tenant
    login "$migration" "$password" -c "SET ROLE $owner; CREATE TABLE $schema.business_probe(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,value text); CREATE TABLE $schema.flyway_schema_history(version text); CREATE TABLE $schema.not_in_manifest(value text); CREATE SEQUENCE $schema.not_in_manifest_sequence; CREATE FUNCTION $schema.private_probe() RETURNS boolean LANGUAGE sql AS 'SELECT true'; CREATE TYPE $schema.private_type AS ENUM ('approved'); GRANT SELECT,INSERT,UPDATE,DELETE ON $schema.business_probe TO $runtime; GRANT USAGE ON SEQUENCE $schema.business_probe_id_seq TO $runtime" >> "$stage/migration.log" 2>&1
    pass
done
check=runtime-own-crud-and-sequence
login "$runtime_a" "$AUTHORITY_RUNTIME_A_PASSWORD" -c "INSERT INTO $schema_a.business_probe(value) VALUES('regression'); UPDATE $schema_a.business_probe SET value='verified'; DELETE FROM $schema_a.business_probe" > "$stage/crud.log" 2>&1
pass
deny qualified-cross-tenant-read "$runtime_a" "$AUTHORITY_RUNTIME_A_PASSWORD" 42501 "SELECT * FROM $schema_b.business_probe"
deny qualified-cross-tenant-write "$runtime_a" "$AUTHORITY_RUNTIME_A_PASSWORD" 42501 "INSERT INTO $schema_b.business_probe(value) VALUES('denied')"
deny reverse-cross-tenant-read "$runtime_b" "$AUTHORITY_RUNTIME_B_PASSWORD" 42501 "SELECT * FROM $schema_a.business_probe"
deny search-path-bypass-denial "$runtime_a" "$AUTHORITY_RUNTIME_A_PASSWORD" 42P01 "SET search_path=$schema_b,pg_catalog; SELECT * FROM business_probe"
for role in "$owner_a" "$owner_b" "$migration_a" hich_security_owner_test hich_security_migrator_test hich_issuer_test hich_runtime; do
    deny runtime-set-role-denial "$runtime_a" "$AUTHORITY_RUNTIME_A_PASSWORD" 42501 "SET ROLE $role"
done
deny migration-other-owner-denial "$migration_a" "$AUTHORITY_MIGRATION_A_PASSWORD" 42501 "SET ROLE $owner_b"
for sql in "CREATE ROLE authority_forbidden" "GRANT $owner_a TO $runtime_a" "CREATE SCHEMA authority_forbidden" "CREATE TABLE $schema_a.forbidden(value text)" "CREATE TEMP TABLE authority_forbidden(value text)" "TRUNCATE $schema_a.business_probe" "ALTER TABLE $schema_a.business_probe OWNER TO $runtime_a" "SELECT * FROM $schema_a.flyway_schema_history" "SELECT * FROM platform.flyway_schema_history" "SELECT * FROM billing.flyway_schema_history" "SELECT * FROM $schema_a.not_in_manifest" "SELECT $schema_a.private_probe()" "SELECT nextval('$schema_a.not_in_manifest_sequence')" "SELECT provisioning_security.prepare_tenant_authority('10000000-0000-0000-0000-000000000c01')"; do
    deny runtime-privilege-denial "$runtime_a" "$AUTHORITY_RUNTIME_A_PASSWORD" 42501 "$sql"
done
check=explicit-object-ownership
assert_admin "SELECT (SELECT pg_get_userbyid(nspowner)='$owner_a' FROM pg_namespace WHERE nspname='$schema_a') AND NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='$schema_a' AND pg_get_userbyid(c.relowner)<>'$owner_a')"
pass
check=central-runtime-private-and-tenant-denial
assert_admin "SELECT NOT has_schema_privilege('hich_runtime_test','provisioning_security','USAGE') AND NOT has_function_privilege('hich_runtime_test','provisioning_security.prepare_tenant_authority(uuid)','EXECUTE') AND NOT has_schema_privilege('hich_runtime_test','$schema_a','USAGE')"
pass
check=default-type-and-membership-denial
assert_admin "SELECT NOT has_type_privilege('$runtime_a','$schema_a.private_type','USAGE') AND NOT EXISTS(SELECT FROM pg_auth_members WHERE member=(SELECT oid FROM pg_roles WHERE rolname='$runtime_a'))"
pass
check=unchanged-central-history
history_after=$(admin -Atc "SELECT md5(string_agg(row_to_json(h)::text,'' ORDER BY schema_name,installed_rank)) FROM (SELECT 'platform' schema_name,* FROM platform.flyway_schema_history UNION ALL SELECT 'billing' schema_name,* FROM billing.flyway_schema_history) h" 2> "$stage/history.log")
[ "$history_before" = "$history_after" ]
pass

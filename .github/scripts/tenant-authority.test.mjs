import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {spawnSync} from 'node:child_process';
const bootstrap=readFileSync(new URL('../../infrastructure/postgres/05_configure_tenant_security.sql',import.meta.url),'utf8');
const capability=readFileSync(new URL('../../infrastructure/postgres/tenant_security_capabilities.sql',import.meta.url),'utf8');
const regression=readFileSync(new URL('../../infrastructure/postgres/tests/verify_tenant_authority.sh',import.meta.url),'utf8');

test('authority bootstrap is administrator-only, transactional and refuses adoption',()=>{
 assert.match(bootstrap,/BEGIN;[\s\S]*COMMIT;/);
 for(const invariant of ["session_user NOT IN ('hich_dev', 'postgres')",'current_user <> session_user','170000 AND 179999','refuses existing security objects or roles','NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD NULL'])assert.ok(bootstrap.includes(invariant));
 assert.doesNotMatch(bootstrap,/\bDROP\b|\bTRUNCATE\b|flyway_schema_history|GRANT\s+hich_runtime\s+TO/i);
});
test('private capability accepts only a protected job UUID, with bounded entry and no SQL input',()=>{
 assert.match(capability,/prepare_tenant_authority\(p_job uuid\)/);
 assert.equal((capability.match(/SECURITY DEFINER/g)||[]).length,1);
 assert.match(capability,/SECURITY DEFINER\nSET search_path = pg_catalog, pg_temp\nSET createrole_self_grant = ''/);
 for(const invariant of ['session_user <> expected_issuer','WHERE job_id = p_job FOR UPDATE NOWAIT',"operation_limit <= interval '0 seconds'",'operation_limit > request.expires_at - statement_timestamp()',"interval '45 seconds'",'pg_try_advisory_xact_lock','request.expires_at <= clock_timestamp()',"state = 'CLOSED'",'Unexpected private capability owner or execution/data grant'])assert.ok(capability.includes(invariant));
 assert.doesNotMatch(capability,/EXECUTE\s+p_|GRANT\s+EXECUTE[^;]+TO\s+PUBLIC|PASSWORD\s+[^N]|\bDROP\b/i);
});
test('identifier derivation, explicit default ACLs and PostgreSQL 17 grant provenance are pinned',()=>{
 for(const invariant of ["WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't'",'p_generation <= 0','octet_length(result) > 63',"^[a-z][a-z0-9_]*$","ARRAY['TABLES', 'SEQUENCES', 'FUNCTIONS', 'TYPES']",'ALTER DEFAULT PRIVILEGES FOR ROLE %I REVOKE ALL','IN SCHEMA %I REVOKE ALL','WITH ADMIN FALSE, INHERIT FALSE, SET TRUE','WITH ADMIN FALSE, INHERIT TRUE, SET TRUE','REVOKE %I FROM %I GRANTED BY %I','membership.grantor = 10','membership.grantor = (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = current_user)','has_database_privilege',"'platform', 'USAGE'","'billing', 'USAGE'","'provisioning_security', 'USAGE'"])assert.ok(capability.includes(invariant));
 assert.doesNotMatch(capability,/GRANT\s+hich_runtime|\bSET ROLE\s+%/i);
});
test('container-only regression uses real logins, denial SQLStates and fail-closed cleanup',()=>{
 const result=spawnSync('sh',['-n'],{input:regression,encoding:'utf8'});assert.equal(result.status,0,result.stderr);
 for(const invariant of ['set +x','umask 077','-U "$login_user"','-h "$expected_ip"','qualified-cross-tenant-read','qualified-cross-tenant-write','reverse-cross-tenant-read','search-path-bypass-denial','runtime-set-role-denial','migration-other-owner-denial','runtime-own-crud-and-sequence','default-type-and-membership-denial','unchanged-central-history','NOLOGIN PASSWORD NULL','trap finish EXIT'])assert.ok(regression.includes(invariant));
 assert.doesNotMatch(regression,/docker compose|\bDROP\b(?! objects\/data)|ALTER SYSTEM|pg_hba\.conf\s*=/i);
});

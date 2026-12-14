import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
const read=p=>readFileSync(p,'utf8');
test('provisioning bundle independently pins both tenant migration bytes',()=>{
 const file=readFileSync('Backend/src/main/resources/db/tenant-migration/foundation/V2__tenant_activation_contract.sql');
 assert.equal(createHash('sha256').update(file).digest('hex'),'07c12eb265d171a3f832d5355e3c633aa56ef97afab06caa56f51c515c0e6b3b');
 const manifest=read('Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantProvisioningManifest.java');
 assert.ok(manifest.includes('befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051'));
 assert.ok(manifest.includes('V1__tenant_resource_manifest.sql'));assert.ok(manifest.includes('V2__tenant_activation_contract.sql'));
});
test('fresh hosted bootstrap installs scoped test controls only after credential fixture setup',()=>{
 const ci=read('.github/workflows/backend-ci.yml');
 const block=ci.slice(ci.indexOf('bash ../infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh'),ci.indexOf('- name: Generate ephemeral administrator authenticator test certificates'));
 assert.deepEqual([...block.matchAll(/--file \.\.\/infrastructure\/postgres\/tests\/([^\s]+)/g)].map(m=>m[1]),['10_configure_provisioning_test_controls.sql','12_configure_provisioning_workload_fixture.sql','14_reconcile_provisioning_fixture_cleanup.sql','16_reconcile_provisioning_fixture_acl.sql']);
 for(const line of block.split('\n').filter(line=>line.includes('--file')))assert.ok(line.includes('-d hich_erp_test'));
 assert.ok(ci.includes('GRANT EXECUTE ON FUNCTION platform.start_tenant_migration_step(uuid,integer) TO hich_issuer_$suffix'));
});
test('worker launcher uses dedicated UID and an exact environment allowlist',()=>{
 const launcher=read('scripts/run-tenant-provisioner.sh');
 assert.ok(launcher.includes('$(id -u) == 10003'));
 assert.ok(launcher.includes('PATH|JAVA_HOME|HOME|PROVISIONER_CONFIG)'));
 assert.ok(launcher.includes('export -n "$key"'));assert.ok(launcher.includes('--loop'));
 const entry=read('Backend/src/main/java/com/saaserp/erp/config/TenantProvisioningCommand.java');
 assert.ok(entry.includes('requireExecutionUid(10003)'));assert.ok(entry.includes('"verify-full"'));assert.ok(entry.includes('runtime.sharesMaterial(migration)'));
 assert.doesNotMatch(entry,/DB_MIGRATION_PASSWORD|TEST_DB_MIGRATION_PASSWORD|SpringApplication\.run|@RestController/);
 const runtime=read('Backend/src/main/java/com/saaserp/erp/config/TenantRuntimeConfig.java');
 assert.ok(runtime.includes('havingValue="true"'));assert.doesNotMatch(runtime,/hich_issuer|hich_provisioner|MIGRATION_PASSWORD/);
});

test('isolated fixture cleanup revokes object ACLs as their issuer without impersonating a grantor',()=>{
 const sql=read('infrastructure/postgres/tests/16_reconcile_provisioning_fixture_acl.sql');
 assert.ok(sql.includes('ALTER FUNCTION tenant_admission.test_revoke_provisioning_acl(uuid) OWNER TO hich_security_owner_test'));
 assert.ok(sql.includes('REVOKE ALL ON FUNCTION tenant_admission.test_revoke_provisioning_acl(uuid) FROM PUBLIC'));
 assert.ok(sql.includes('REVOKE CONNECT ON DATABASE %I FROM %I GRANTED BY %I'));
 assert.ok(sql.includes('Unexpected fixture database ACL dependency'));
 assert.ok(sql.includes('GRANT SELECT(company_id,business_name) ON platform.company_profiles TO hich_security_owner_test'));
 assert.ok(sql.includes("dep.classid='pg_database'::regclass AND dep.objid=(SELECT oid FROM pg_database WHERE datname=current_database())"));
 assert.ok(sql.includes('DROP OWNED BY %I RESTRICT'));
 assert.ok(sql.includes('Owner role has unreviewed dependencies'));
 assert.ok(sql.includes('Non-owner fixture role has unreviewed dependencies'));
 assert.ok(sql.includes('IF EXISTS(SELECT FROM pg_roles owner WHERE owner.rolname=owner_role AND ('));
 assert.ok(sql.includes('Close active fixture worker before cleanup'));
 assert.ok(sql.includes('DELETE FROM platform.tenant_work_claims claim WHERE claim.event_id IN'));
 assert.ok(sql.includes("REVOKE %I FROM %I GRANTED BY %I',owner_role,acl_target.rolname,current_user"));
 assert.ok(sql.includes("session_user<>'hich_tenant_credential_test_control'"));
 assert.ok(sql.includes("current_user<>'hich_security_owner_test'"));
 assert.ok(sql.includes('PERFORM tenant_admission.test_revoke_provisioning_acl(p_company)'));
 assert.ok(sql.includes("p.business_name='Phase07 native fixture'"));
 assert.doesNotMatch(sql,/platform\.tenant_registry r JOIN platform\.auth_companies c ON c\.id=r\.company_id\s+WHERE r\.company_id=p_company/);
 assert.ok(sql.includes("company_id=p_company AND business_name='Phase07 native fixture'"));
 assert.doesNotMatch(sql,/EXECUTE format\('REVOKE (?:ALL|USAGE|EXECUTE)[^\n]+ GRANTED BY/);
 assert.doesNotMatch(sql.split('\n').filter(line=>!line.trim().startsWith('--')).join('\n'),/SET ROLE|GRANT EXECUTE ON FUNCTION tenant_admission\.test_revoke_provisioning_acl/);
 const provisioned=read('infrastructure/postgres/tests/20_reconcile_provisioned_fixture_cleanup.sql');
 assert.ok(provisioned.includes("IS DISTINCT FROM '2d524435ebe4ce727e8110b2d2dbc4d13817ba0d788dbf31211d2b24d4abbe45'"));
 assert.ok(provisioned.includes("c.relname='tenant_resource_manifest'"));
 assert.ok(provisioned.includes("a.privilege_type='SELECT' AND NOT a.is_grantable"));
 assert.ok(provisioned.includes("a.privilege_type='EXECUTE' AND NOT a.is_grantable"));
});

test('native fixture recovery handles unprovisioned companies and protects active claims',()=>{
 const fixture=read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningFixture.java');
 const cleanup=fixture.slice(fixture.indexOf('private void cleanupRetainedFixtures'),fixture.indexOf('private void cleanupFinancial'));
 assert.doesNotMatch(cleanup,/p\.created_at>=\?/);
 assert.ok(fixture.includes("p.business_name='Phase07 native fixture'"));
 assert.ok(fixture.includes('platform.tenant_work_claims claim ON claim.event_id=e.id AND claim.claim_token=e.lease_token'));
 assert.ok(fixture.includes("tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name)"));
 assert.doesNotMatch(cleanup,/r\.state='QUARANTINED'/);
});

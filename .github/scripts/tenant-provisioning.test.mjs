import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {dirname,join} from 'node:path';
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
 const sql=expandedInstaller('infrastructure/postgres/tests/16_reconcile_provisioning_fixture_acl.sql');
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
 const provisioned=expandedInstaller('infrastructure/postgres/tests/20_reconcile_provisioned_fixture_cleanup.sql');
 assert.match(provisioned,/NOT IN \('2d524435ebe4ce727e8110b2d2dbc4d13817ba0d788dbf31211d2b24d4abbe45',\s*'cf8ac3372a3747c556778b8f054e0c9e93d54603a2d5496ef10d8b2a0758637c'\), true\)/);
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

const bodyHash=body=>createHash('sha256').update(body).digest('hex');
function expandedInstaller(file){
 return read(file).replace(/^\\ir ([^\r\n]+)$/gm,(_,name)=>expandedInstaller(join(dirname(file),name)));
}
function installerBodies(file){
 return new Map([...expandedInstaller(file).matchAll(/CREATE (?:OR REPLACE )?FUNCTION\s+([a-z_.]+)\([^]*?\bAS (\$[a-z_]*\$)([^]*?)\2/g)].map(m=>[m[1],bodyHash(m[3])]));
}
test('fresh and historical cleanup converge on one exact final body without changing authority',()=>{
 const fresh='infrastructure/postgres/tests/16_reconcile_provisioning_fixture_acl.sql';
 const repair='infrastructure/postgres/tests/20_reconcile_provisioned_fixture_cleanup.sql';
 const final='cf8ac3372a3747c556778b8f054e0c9e93d54603a2d5496ef10d8b2a0758637c';
 const helper='2c4586c573b1305718f17238aabe0bc80b529da4cb762bf387e638fe086df6b4';
 assert.equal(installerBodies(fresh).get('tenant_admission.test_cleanup_provisioning_company'),final);
 assert.equal(installerBodies(repair).get('tenant_admission.test_cleanup_provisioning_company'),final);
 assert.equal(installerBodies(fresh).get('tenant_admission.test_revoke_provisioning_acl'),helper);
 const sql=read(repair),guard=sql.slice(0,sql.indexOf('CREATE OR REPLACE FUNCTION'));
 const accepted=guard.match(/NOT IN \(([^)]+)\), true\)/)?.[1];assert.ok(accepted);
 assert.deepEqual([...accepted.matchAll(/'([a-f0-9]{64})'/g)].map(m=>m[1]),[
  '2d524435ebe4ce727e8110b2d2dbc4d13817ba0d788dbf31211d2b24d4abbe45',
  'cf8ac3372a3747c556778b8f054e0c9e93d54603a2d5496ef10d8b2a0758637c',
 ]);
 assert.ok(guard.includes('OR COALESCE((SELECT encode('));assert.ok(guard.includes('current_user<>session_user'));
 for(const fn of ['test_cleanup_provisioning_company','test_revoke_provisioning_acl']){
  assert.ok(guard.includes(`OR NOT (SELECT prosecdef FROM pg_proc WHERE oid='tenant_admission.${fn}(uuid)'::regprocedure)`));
  assert.ok(guard.includes(`OR (SELECT proconfig FROM pg_proc WHERE oid='tenant_admission.${fn}(uuid)'::regprocedure) IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']`));
 }
 for(const invariant of ["session_user NOT IN ('hich_dev','postgres')","SELECT rolsuper","<>'hich_dev'","<>'hich_security_owner_test'",helper,"a.grantee<>f.proowner","NOT a.is_grantable","has_function_privilege('hich_provisioner_test'","RAISE EXCEPTION 'Installed native cleanup predecessor changed'","RAISE EXCEPTION 'Corrected native cleanup authority changed'"])assert.ok(sql.includes(invariant),invariant);
});

// Algorithm-qualified public source digests, independently pinned; never credential values.
const reviewedPredecessors=[
 [
  "11_configure_provisioning_backend_attestation",
  "sha256:19ff7057753071339776912a46e7aaaf2a9cfefeef8fdb4a595da5097f3783e8",
  "provisioning_security.prepare_tenant_attempt"
 ],
 [
  "11_configure_provisioning_backend_attestation",
  "sha256:58142fb9b76bd05b9b9a5095f266cf7cbb6d7c306ae2676740b6f4f0568c422f",
  "provisioning_security.reap_tenant_workers"
 ],
 [
  "11_configure_provisioning_backend_attestation",
  "sha256:2fdfc914c0eec799655479dd8c402f6958d260e14d83655e1eb4e8935239f9c0",
  "provisioning_security.prepare_runtime_renewal"
 ],
 [
  "11_configure_provisioning_backend_attestation",
  "sha256:58ba6f45a88d80e6cd5d6df0a87981f2f5fa74695863048ee7b4a02d446160d0",
  "provisioning_security.finalize_runtime_renewal"
 ],
 [
  "13_configure_provisioning_inspection",
  "sha256:fd50113e38e311e70107c0834d41edd13df15c7b9932539e6c0f0ae951f4e40b",
  "provisioning_security.inspect_tenant_attempt"
 ],
 [
  "13_configure_provisioning_inspection",
  "sha256:0da93986597efabc03eab88a084f34c3b4b97bda4fd3dfe73980982ef57f9256",
  "provisioning_security.finalize_runtime_renewal"
 ],
 [
  "13_configure_provisioning_inspection",
  "sha256:519ad466932cdfd00a264cfa34f8dd7cc54d4abe1184d39ee574e9d39c8129e5",
  "provisioning_security.attempt_jobs"
 ],
 [
  "13_configure_provisioning_inspection",
  "sha256:3b501f0b5eb5afb93b92904fbf22f6bb5715cb26606953f168b0809573843fdc",
  "provisioning_security.maintenance_jobs"
 ],
 [
  "13_configure_provisioning_inspection",
  "sha256:54e97a4d66d3bd967b06b8cdd16b57b5a5da66dba94f5434edef1f414fdd9be5",
  "provisioning_security.reap_tenant_workers"
 ],
 [
  "13_configure_provisioning_inspection",
  "sha256:3137742555bae2fdefff755410da0e7605c8e45891c0b256b12ca807acd99f15",
  "provisioning_security.prepare_runtime_renewal"
 ],
 [
  "17_correct_provisioning_history_fence",
  "sha256:70a70134270f638d12239956f20b6588bbcfe165717cd6c70e3f6cd9fdfe3e7d",
  "provisioning_security.install_migration_history_fence"
 ],
 [
  "18_allow_exact_flyway_history_key",
  "sha256:40aadf67aa02a8eefbb74ef0b31fb79112ef9d349bec00642b0df08a3c526930",
  "provisioning_security.fence_migration_ddl"
 ],
 [
  "18_allow_exact_flyway_history_key",
  "sha256:5f58e5abbb14e70ef1675066e41fb26ac98488af84cb2c5a8cd7dbf8acec7205",
  "provisioning_security.install_migration_history_fence"
 ],
 [
  "21_configure_tenant_resource_policy",
  "sha256:e1ba83c231211b964fc0ffc7e75a545174a2653e2140dad75c1d6ce4c31c2da3",
  "provisioning_security.manage_tenant_credential"
 ]
];
test('fresh central capability bootstrap satisfies every downstream predecessor including V49 role installation',()=>{
 const workflow=read('.github/workflows/backend-ci.yml');
 const block=workflow.slice(workflow.indexOf('- name: Install isolated tenant credential lifecycle test fixtures'),workflow.indexOf('bash ../infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh'));
 const names=['05_configure_tenant_security','06_configure_credential_lifecycle','07_configure_tenant_initialization','08_configure_tenant_initialization_bridge','09_configure_tenant_provisioning','11_configure_provisioning_backend_attestation','13_configure_provisioning_inspection','15_configure_provisioning_execution_fence','17_correct_provisioning_history_fence','18_allow_exact_flyway_history_key','19_allow_issuer_billing_finalization'];
 assert.deepEqual([...block.matchAll(/--file \.\.\/infrastructure\/postgres\/([^\s]+)\.sql/g)].map(m=>m[1]),names);
 const state=new Map();
 for(const name of names){
  const file='infrastructure/postgres/'+name+'.sql';
  for(const [installer,hash,fn] of reviewedPredecessors.filter(([installer])=>installer===name)){
   assert.match(hash,/^sha256:[a-f0-9]{64}$/);
   assert.ok(read(file).includes(hash.slice(7)),installer+' expected pin changed');
   assert.equal('sha256:'+state.get(fn),hash,installer+' cannot follow its fresh predecessor');
  }
  for(const [fn,hash] of installerBodies(file))state.set(fn,hash);
 }
 const [installer,hash,fn]=reviewedPredecessors.at(-1);
 assert.equal(installer,'21_configure_tenant_resource_policy');assert.ok(read('infrastructure/postgres/'+installer+'.sql').includes(hash.slice(7)));
 assert.equal('sha256:'+state.get(fn),hash,'Post-memory issuer policy predecessor must match fresh initialization');
 assert.equal((read('infrastructure/postgres/tenant_credential_capabilities.sql').match(/CASE job.purpose WHEN 'RUNTIME' THEN 2 ELSE 1 END/g)||[]).length,1);
 const cleanup=installerBodies('infrastructure/postgres/tests/14_reconcile_provisioning_fixture_cleanup.sql').get('tenant_admission.test_cleanup_provisioning_company');
 assert.equal(cleanup,'8abcc8ca673692bf24f3d8486c1b31d152a1a70edf4ce93a7d65c125985867e1');
 assert.ok(expandedInstaller('infrastructure/postgres/tests/16_reconcile_provisioning_fixture_acl.sql').includes(cleanup));
});

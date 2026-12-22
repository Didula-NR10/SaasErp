import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync,mkdtempSync,mkdirSync,writeFileSync,rmSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {spawnSync} from 'node:child_process';
const read=p=>readFileSync(p,'utf8');
const sha=s=>createHash('sha256').update(s).digest('hex');
const pins=[
 [
  "Backend/src/main/resources/db/migration/platform/V46__downstream_migration_execution_fence.sql",
  "platform.guard_tenant_migration_history",
  "acc348db22d86c44dc3b8e74cdd10f4dcd96eea5408f69b649589c5e3240cc19",
  "490d99a5ba55948c14622da0ace752af8218aa66586adfcf29d0b0d23e662d09"
 ],
 [
  "infrastructure/postgres/tenant_provisioning_execution_capabilities.sql",
  "provisioning_security.inspect_owned_tenant_schema",
  "861930112a1dca504f0392d71d968f04e3c21fbbe093c8b7aee1171997cc2112",
  "556e35c3e9edba7957df88f75a179b9d4a893d057f1c38eeb201924e7cecc939"
 ],
 [
  "infrastructure/postgres/tenant_provisioning_capabilities.sql",
  "provisioning_security.activate_tenant_attempt",
  "c80c84f720ff6858d1147beec560b25d4a0cbc84e9a330c52428d39bf04387e2",
  "9ac7d01d2b41cd68aa287f154006d648cf497ac7db503475bc08bf22e7420371"
 ],
 [
  "infrastructure/postgres/tenant_provisioning_inspection_capabilities.sql",
  "provisioning_security.finalize_runtime_renewal",
  "79913c8526085c223aacbe41c03a5460f16764f7a874f9126131d65b9349078f",
  "b0c76ae8cf7c924d06b48c561d02652ea57a10566b733e3e6ee3690be0058ba0"
 ],
 [
  "Backend/src/main/resources/db/migration/platform/V46__downstream_migration_execution_fence.sql",
  "tenant_admission.bind_provisioning_step",
  "d417472ec32afe6aad9a9808dc4a96ae150a78375b340920bd29e5e8c604e334",
  "c19b16dfe52c494d9d210137d41e1e2e9451e52ceee7573cf9d2b04ce90e605b"
 ],
 [
  "Backend/src/main/resources/db/migration/platform/V46__downstream_migration_execution_fence.sql",
  "platform.enforce_tenant_migration_session",
  "874aa8d4dc53c25361703b0f4e587a63cb74d35f7208d111fef6b677e7bc7189",
  "1220cbea239118de7e5125542f8be3064f429ed03f95296bedfd483304b029e8"
 ],
 [
  "infrastructure/postgres/tenant_provisioning_recovery_capabilities.sql",
  "provisioning_security.prepare_tenant_attempt",
  "f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5",
  "9f57b8c16b8e54b41efce670eeb5ec1b1c3e9f59c2860b9c60dc7bba67fa8e93"
 ],
 [
  "Backend/src/main/resources/db/migration/billing/V34__attested_worker_backend_identity.sql",
  "billing.claim_tenant_work",
  "615c94e948ac0aceb3f8bc04092a1f4814738c1bf92a99e1933a0683a3868cf9",
  "fecbcae1c7a73f658fc4c2f456eef15272dab2a3de5b2ce91b3a60c9d39e8e03"
 ]
];
test('core resources are closed and independent of inactive platform V49',()=>{
 assert.deepEqual(readdirSync('Backend/src/main/resources/db/core-control'),['V1__erp_core_control.sql','V2__independent_core_upgrades.sql']);
 assert.deepEqual(readdirSync('Backend/src/main/resources/db/tenant-migration/core'),['V3__erp_core_readiness.sql']);
 const code=read('Backend/src/main/java/com/saaserp/erp/config/CoreSchemaMigrations.java');
 assert.ok(code.includes('.table("erp_core_schema_history")'));assert.ok(code.includes('.outOfOrder(false)'));
 assert.ok(!code.includes('V49')||code.includes('inactive V49'));
 const main=read('Backend/src/main/java/com/saaserp/erp/config/CentralMigrations.java');
 assert.ok(main.includes('environment.getOrDefault("MIGRATION_ERP_CORE","false")'));
 assert.ok(main.includes('if(core.equals("true"))CoreSchemaMigrations.run(source)'));
 const launcher=read('scripts/run-central-migrations.sh');
 assert.ok(launcher.includes('case "${MIGRATION_ERP_CORE:-false}" in true|false) ;; *) exit 1;; esac'));
 assert.ok(launcher.includes('PATH|JAVA_HOME|HOME|MIGRATION_ERP_CORE|"${prefix}HOST"'));
 assert.equal(sha(readFileSync('infrastructure/phase07/pending/V49__bounded_physical_capacity.sql')),'0c685bdf20c2a95171ceca69725e3a277ecd150fe80018ba43a57e9004f40f66');
});
test('core tenant bundle has an independent immutable digest',()=>{
 const bytes=readFileSync('Backend/src/main/resources/db/tenant-migration/core/V3__erp_core_readiness.sql');
 assert.equal(sha(Buffer.concat([Buffer.from('V3__erp_core_readiness.sql\0'),bytes,Buffer.from('\0')])),'03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326');
 const code=read('Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantCoreManifest.java');
 assert.ok(code.includes('03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326'));
 assert.ok(code.includes('requirePrerequisites'));
});
test('additive installer preserves exact predecessors and all unrelated function bytes',()=>{
 const sql=read('infrastructure/postgres/21_configure_erp_core.sql');
 const blocks=[...sql.matchAll(/DO \$install\$([\s\S]*?)END;\$install\$;/g)];assert.equal(blocks.length,1);
 for(let i=0;i<pins.length;i++){
  const [path,name,before,after]=pins[i],source=read(path).replace(/\r\n/g,'\n'),start=source.indexOf('FUNCTION '+name+'('),end=source.indexOf('END;$$;',start);
  let body=source.slice(source.indexOf('AS $$',start)+5,end+4);
  assert.equal(sha(body),before);
  const block=blocks[0][1];assert.ok(block.includes(before));assert.ok(block.includes(after));
  assert.ok(block.includes('r.rolcreaterole=entry.security_owner'));assert.ok(block.includes('r.rolcanlogin=NOT entry.security_owner'));
  assert.ok(block.includes('p.proconfig=CASE'));assert.ok(block.includes('aclexplode'));assert.ok(block.includes('Core predecessor definition changed'));
  const selected=block.slice(block.indexOf(` WHEN '${name}(`));const target=selected.slice(0,selected.indexOf("\n WHEN '",1)<0?selected.length:selected.indexOf("\n WHEN '",1));
  const replacements=[...target.matchAll(/definition:=replace\(definition,\$old\$([\s\S]*?)\$old\$,\$new\$([\s\S]*?)\$new\$\);/g)];assert.ok(replacements.length>0);
  for(const[,from,to]of replacements){if(body.includes(from))body=body.split(from).join(to);}
  assert.equal(sha(body),after);
 }
 assert.ok(sql.includes('NOT (SELECT rolsuper FROM pg_roles'));
 assert.ok(!sql.includes('DISABLE TRIGGER'));assert.ok(!sql.includes('DROP '));
});
test('no paid feature, financial permission or quantity bypass is seeded',()=>{
 const sql=read('Backend/src/main/resources/db/core-control/V1__erp_core_control.sql');
 assert.ok(!sql.includes('INSERT INTO platform.erp_core_feature_bindings'));
 assert.ok(sql.includes('FOR SHARE NOWAIT'));assert.ok(sql.includes("feature->>'valueType'='BOOLEAN'"));
 assert.ok(sql.includes('transaction_id=pg_current_xact_id()'));
 assert.ok(sql.includes('platform.authorize_tenant_session(context.session_id'));
 assert.ok(sql.includes('generation=context.generation'));
 assert.ok(!sql.includes('platform.tenant_operation_context_current(context.token)'));
});
test('central launcher admits only an explicit core boolean and strips unrelated credentials',()=>{
 const dir=mkdtempSync(join(tmpdir(),'phase08-launcher-'));
 try{
  writeFileSync(join(dir,'mvn'),`#!/usr/bin/env bash
set -euo pipefail
test "$HICH_EXECUTION_MODE" = central-migrate
test "$MIGRATION_DATABASE" = hich_erp_test
case "\${MIGRATION_ERP_CORE:-false}" in true|false) ;; *) exit 71;; esac
for key in TEST_DB_RUNTIME_PASSWORD DB_MIGRATION_PASSWORD MAVEN_OPTS JAVA_TOOL_OPTIONS; do
 if [[ -v "$key" ]]; then exit 72; fi
done
printf 'PASS restricted central environment'
`,{mode:0o700});
  const env={PATH:dir+':/usr/bin:/bin',HOME:dir,TEST_DB_MIGRATION_PASSWORD:'fixture-only',TEST_DB_RUNTIME_PASSWORD:'fixture-only',DB_MIGRATION_PASSWORD:'fixture-only',MAVEN_OPTS:'fixture-only',JAVA_TOOL_OPTIONS:'fixture-only'};
  for(const selected of ['true','false','invalid']){
   const run=spawnSync('/usr/bin/bash',[resolve('scripts/run-central-migrations.sh'),'hich_erp_test'],{env:{...env,MIGRATION_ERP_CORE:selected},encoding:'utf8',timeout:5000});
   if(selected==='invalid'){assert.notEqual(run.status,0);assert.equal(run.stdout,'');}
   else {assert.equal(run.status,0,run.stderr);assert.equal(run.stdout,'PASS restricted central environment');}
  }
 }finally{rmSync(dir,{recursive:true,force:true});}
});

test('independent upgrade is bounded, no billing writes or new grant option',()=>{const sql=read('Backend/src/main/resources/db/core-control/V2__independent_core_upgrades.sql');assert.equal(sha(sql),'9cef1136e8d24aef7c3052f1039b9e65251d6997ab21dada19fbabb8b98a7d2c');assert.ok(read('Backend/src/main/java/com/saaserp/erp/config/CoreSchemaMigrations.java').includes('9cef1136e8d24aef7c3052f1039b9e65251d6997ab21dada19fbabb8b98a7d2c'));assert.ok(sql.includes("interval '45 seconds'"));assert.ok(sql.includes('BETWEEN 1 AND 15000'));assert.ok(sql.includes('attempts BETWEEN 1 AND 5'));assert.ok(sql.includes('FOR SHARE OF r,c,resource,product,period NOWAIT'));assert.ok(!/(?:INSERT INTO|UPDATE|DELETE FROM) billing\./.test(sql));const install=read('infrastructure/postgres/21_configure_erp_core.sql');assert.ok(!install.includes('WITH GRANT OPTION'));assert.ok(!/GRANT[^;]+TO PUBLIC/.test(install));assert.equal(sha(readFileSync('Backend/src/main/resources/db/core-control/V1__erp_core_control.sql')),'d82ab9a2b79556e2ba0f2c88907ec99ec474164a7131acdda71f2e24fd641736');});
test('native owner procedure requires separate approval and cleans only its copied SQL directory',()=>{
 const dir=mkdtempSync(join(tmpdir(),'phase08-owner-boundary-'));
 try {
  const log=join(dir,'calls.jsonl');
  writeFileSync(join(dir,'docker'),`#!/usr/bin/env node
const fs=require('fs');const a=process.argv.slice(2);fs.appendFileSync(process.env.PHASE08_MOCK_LOG,JSON.stringify(a)+'\\n');
if(a[0]==='cp'&&a[1].includes(':/workspace/'))fs.writeFileSync(a[2],'-- mock copied reviewed SQL\\n');
if(a.includes('psql')&&process.env.PHASE08_MOCK_FAIL==='true')process.exit(73);
`,{mode:0o700});
  const script=resolve('infrastructure/phase08/native/owner-verify.sh');
  const env={PATH:dir+':'+process.env.PATH,PHASE08_WORKSPACE_CONTAINER:'test-workspace',PHASE08_POSTGRES_CONTAINER:'test-postgres',PHASE08_TEST_ENV_FILE:'/private/test-env',PHASE08_ADMIN_SERVICE_FILE:'/private/pg-services',PHASE08_ADMIN_SERVICE:'isolated-test-admin',PHASE08_MOCK_LOG:log};
  const denied=spawnSync('/usr/bin/bash',[script],{env,encoding:'utf8'});assert.equal(denied.status,64);
  for(const failure of [false,true]) {
   writeFileSync(log,'');
   const run=spawnSync('/usr/bin/bash',[script,'--separately-authorized-test-install'],{env:{...env,PHASE08_MOCK_FAIL:String(failure)},encoding:'utf8',timeout:10000});
   assert.equal(run.status,failure?73:0,run.stderr);
   const calls=read(log).trim().split('\n').map(JSON.parse);
   assert.ok(calls[0].includes('--prepare'));
   const install=calls.findIndex(a=>a.includes('psql'));assert.ok(install>0);assert.ok(calls[install].includes('--dbname=hich_erp_test'));assert.ok(calls[install].includes('-w'));
   assert.equal(calls.some(a=>a.includes('--verify')),!failure);
   const cleanup=calls.at(-1);assert.deepEqual(cleanup.slice(0,5),['exec','test-postgres','rm','-rf','--']);assert.match(cleanup[5],/^\/tmp\/phase08-core-/);
   assert.ok(!calls.some(a=>a.includes('restart')||a.includes('run')||a.includes('compose')));
  }
 }finally{rmSync(dir,{recursive:true,force:true});}
});
test('core TEST cleanup extension preserves exact predecessor and closed ACL inventory',()=>{
 const sql=read('infrastructure/postgres/tests/21_configure_erp_core_fixture.sql');
 const source=read('infrastructure/postgres/tests/functions/cleanup_provisioning_company.sql');
 let body=source.slice(source.indexOf('AS $$')+5,source.lastIndexOf('$$;'));
 assert.equal(sha(body),'cf8ac3372a3747c556778b8f054e0c9e93d54603a2d5496ef10d8b2a0758637c');
 for(const[,from,to]of sql.matchAll(/definition:=replace\(definition,\$old\$([\s\S]*?)\$old\$,\$new\$([\s\S]*?)\$new\$\);/g)){assert.ok(body.includes(from));body=body.split(from).join(to);}
 assert.equal(sha(body),'047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7');
 assert.ok(sql.includes("current_database()<>'hich_erp_test'"));assert.ok(sql.includes('a.is_grantable'));assert.ok(sql.includes('GRANTED BY hich_migrator_test'));assert.ok(sql.includes('Close active core worker'));
 assert.ok(!sql.includes('DISABLE TRIGGER'));assert.ok(!sql.includes('GRANT EXECUTE'));
});

test('predecessor ACL contract preserves accepted09 activation and owner-only inspection',()=>{
 const sql=read('infrastructure/postgres/21_configure_erp_core.sql');
 const values=sql.slice(sql.indexOf(' FOR entry IN SELECT * FROM (VALUES'),sql.indexOf(' approved(signature,'));
 const actual=[...values.matchAll(/\('([^']+)','[0-9a-f]{64}','[0-9a-f]{64}',(?:true|false),(?:true|false),(?:true|false),(NULL|'[^']+')\)/g)].map(m=>[m[1],m[2]]);
 assert.deepEqual(actual,[
  ['platform.guard_tenant_migration_history()',"'hich_security_owner_'"],
  ['provisioning_security.inspect_owned_tenant_schema(uuid,text)','NULL'],
  ['provisioning_security.activate_tenant_attempt(uuid)',"'hich_migrator_'"],
  ['provisioning_security.finalize_runtime_renewal(uuid)',"'hich_issuer_'"],
  ['tenant_admission.bind_provisioning_step(uuid)',"'hich_security_owner_'"],
  ['platform.enforce_tenant_migration_session()',"'hich_security_owner_'"],
  ['provisioning_security.prepare_tenant_attempt(uuid,uuid)',"'hich_issuer_'"],
  ['billing.claim_tenant_work(uuid)',"'hich_provisioner_'"],
 ]);
 const canonical=read('infrastructure/postgres/09_configure_tenant_provisioning.sql');
 assert.ok(canonical.includes("IF f.proname<>'activate_tenant_attempt' THEN"));
 assert.ok(canonical.includes("GRANT EXECUTE ON FUNCTION provisioning_security.activate_tenant_attempt(uuid),provisioning_security.inspect_tenant_attempt(uuid) TO %I"));
 assert.ok(sql.includes('a.grantee<>p.proowner AND NOT EXISTS'));
 assert.ok(sql.includes('entry.executor_prefix IS NOT NULL AND NOT EXISTS'));
 assert.ok(sql.includes('a.is_grantable=entry.bind_function'));
 assert.ok(sql.includes("Core predecessor ACL rejected: %"));
 assert.ok(sql.includes("Core predecessor owner/configuration rejected: %"));
 assert.ok(!sql.includes('Core predecessor authority rejected'));
});

test('additive preparation repair retains the denial at the existing privileged boundary without grants',()=>{
 const sql=read('infrastructure/postgres/22_relocate_core_preparation_fence.sql');
 const prepareSource=read('infrastructure/postgres/tenant_provisioning_recovery_capabilities.sql');
 const start=prepareSource.indexOf('FUNCTION provisioning_security.prepare_tenant_attempt(');
 const prepare=prepareSource.slice(prepareSource.indexOf('AS $$',start)+5,prepareSource.indexOf('END;$$;',start)+4);
 assert.equal(sha(prepare),'f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5');
 const fence=" IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=c AND state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;";
 const installed=prepare.replace(' IF FOUND THEN RETURN NEXT a;RETURN;END IF;',' IF FOUND THEN RETURN NEXT a;RETURN;END IF;\n'+fence);
 assert.equal(sha(installed),'9f57b8c16b8e54b41efce670eeb5ec1b1c3e9f59c2860b9c60dc7bba67fa8e93');
 assert.ok(sql.includes('$old$\n'+fence+'$old$,\'\'') );
 assert.equal(sha(installed.replace('\n'+fence,'')),'f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5');
 const original=read('Backend/src/main/resources/db/migration/platform/V41__durable_provisioning_and_activation_metadata.sql');
 const begin=original.indexOf('FUNCTION platform.reserve_tenant_resource(');
 const reservation=original.slice(original.indexOf('AS $$',begin)+5,original.indexOf('END;$$;',begin)+4);
 assert.equal(sha(reservation),'24236c19153730a2b4e6d0bb1ee164eaf90bbc68336f9df2c1439ba8ca3b38f7');
 const [from,to]=[...sql.slice(sql.indexOf('  ELSE\n   definition')).matchAll(/definition:=replace\(definition,\$old\$([\s\S]*?)\$old\$,\$new\$([\s\S]*?)\$new\$\);/g)][0].slice(1);
 assert.ok(reservation.includes(from));
 const fixed=reservation.replace(from,to);
 assert.equal(sha(fixed),'091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe');
 assert.ok(fixed.indexOf('billing.provisioning_eligibility')<fixed.indexOf(fence));
 assert.ok(fixed.indexOf(fence)<fixed.indexOf('INSERT INTO platform.tenant_registry'));
 assert.ok(prepare.includes("hashtextextended('TENANT_EXECUTION|'||c,0)"));
 assert.ok(!/\b(?:GRANT|REVOKE|ALTER ROLE|CREATE ROLE)\b/.test(sql));
 assert.ok(sql.includes('installed.proacl IS NOT DISTINCT FROM p.proacl'));
 assert.ok(sql.includes("current_database()<>'hich_erp_test'"));
 const prerequisite=read('Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantCoreManifest.java');
 assert.ok(prerequisite.includes('count(*)=13'));
 assert.ok(prerequisite.includes('query.setString(7,"f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5")'));
 assert.ok(prerequisite.includes('query.setString(13,"cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde")'));
 assert.ok(read('Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantMigrationExecutorTest.java').includes('count(*)=13'));
 assert.equal(sha(readFileSync('infrastructure/postgres/21_configure_erp_core.sql')),'57c07d0a9b7c7fae2cd56eb58cac90414d19596bc1900e2850b290d61599d81b');
});

test('native verifier preserves prior evidence and records exact child exits without database execution',()=>{
 const dir=mkdtempSync(join(tmpdir(),'phase08-native-exit-'));
 try {
  const target=join(dir,'Backend/target/phase08-native');
  // The copied coordinator runs only fake Java in an isolated temporary repository.
  mkdirSync(target,{recursive:true});mkdirSync(join(dir,'bin'));
  writeFileSync(join(target,'classpath'),'');writeFileSync(join(target,'native.log'),'prior private failure');
  writeFileSync(join(target,'report.json'),'{"status":"FAIL","reason":"prior"}\n');
  const script=read('infrastructure/phase08/native/verify-core.sh').replace('cd /workspace',`cd '${dir}'`);
  writeFileSync(join(dir,'verify.sh'),script);
  writeFileSync(join(dir,'bin/java'),`#!/usr/bin/env bash
if [[ $PHASE08_MOCK_EXIT != 0 ]]; then printf 'mock child stderr\\n' >&2; exit "$PHASE08_MOCK_EXIT"; fi
printf '%s\\n' '{"status":"PASS","cases":["mock-only"]}' > target/phase08-native/report.json
`,{mode:0o700});
  writeFileSync(join(dir,'environment'),`export TEST_DB_NAME=hich_erp_test TEST_DB_HOST=saas2-sonar-verification-db TEST_DB_MIGRATION_USER=hich_migrator_test\nexport PATH='${dir}/bin:/usr/bin:/bin'\n`,{mode:0o600});
  const env={PATH:'/usr/bin:/bin',PHASE08_TEST_ENV_FILE:join(dir,'environment'),PHASE08_MOCK_EXIT:'73'};
  const denied=spawnSync('/usr/bin/bash',[join(dir,'verify.sh'),'--verify'],{env,encoding:'utf8'});
  assert.notEqual(denied.status,0);assert.equal(read(join(target,'native.log')),'prior private failure');
  const failed=spawnSync('/usr/bin/bash',[join(dir,'verify.sh'),'--verify'],{env:{...env,PHASE08_NATIVE_VERIFICATION_APPROVED:'true'},encoding:'utf8'});
  assert.equal(failed.status,73,failed.stderr);assert.equal(read(join(target,'native.exit')).trim(),'73');
  assert.match(failed.stderr,/FAIL native --verify exit=73/);
  const archives=readdirSync(target).filter(p=>p.startsWith('prior-verification.'));assert.equal(archives.length,1);
  assert.equal(read(join(target,archives[0],'native.log')),'prior private failure');
  const passed=spawnSync('/usr/bin/bash',[join(dir,'verify.sh'),'--verify'],{env:{...env,PHASE08_NATIVE_VERIFICATION_APPROVED:'true',PHASE08_MOCK_EXIT:'0'},encoding:'utf8'});
  assert.equal(passed.status,0,passed.stderr);assert.equal(read(join(target,'native.exit')).trim(),'0');
  assert.equal(JSON.parse(read(join(target,'report.json'))).status,'PASS');
 } finally {rmSync(dir,{recursive:true,force:true});}
});

test('stabilization keeps exact authority contracts and coherent installed checkpoints',()=>{
 const bytes=readFileSync('docs/erp/evidence/phase08-stage02/stabilization-contracts.json');
 assert.equal(sha(bytes),'d88d61d570f485d329b3d0134acd1f30c531451ef28038b1812a2baf48982250');
 const contracts=JSON.parse(bytes);assert.equal(contracts.length,33);
 const sql=read('infrastructure/postgres/23_stabilize_core_native_acceptance.sql');
 assert.ok(sql.includes('Split or unknown stabilization predecessor'));
 assert.ok(sql.includes('IF actual=entry.successor THEN CONTINUE;END IF;'));
 assert.ok(sql.includes('p.proconfig IS DISTINCT FROM (CASE'));
 assert.ok(sql.includes('installed.proacl IS NOT DISTINCT FROM p.proacl'));
 assert.ok(sql.includes('plpgsql_validator'));
 assert.ok(!/\b(?:GRANT|REVOKE|ALTER ROLE|CREATE ROLE)\b/.test(sql));
 const source=read('infrastructure/postgres/erp_core_upgrade_capabilities.sql');
 const start=source.indexOf('FUNCTION provisioning_security.inspect_core_upgrade(');
 let body=source.slice(source.indexOf('AS $$',start)+5,source.indexOf('END;$$;',start)+4);
 assert.equal(sha(body),'2e79fe13a1d60da05a8a49e5bb2db5cb0f95090e1ed9c0b4a60b31a27141c325');
 const section=sql.slice(sql.indexOf("IF entry.signature='provisioning_security.inspect_core_upgrade"),sql.indexOf('  ELSIF entry.security_owner'));
 const replacement=[...section.matchAll(/definition:=replace\(definition,\$old\$([\s\S]*?)\$old\$,\$new\$([\s\S]*?)\$new\$\);/g)];assert.equal(replacement.length,1);
 body=body.replace(replacement[0][1],replacement[0][2]);
 assert.equal(sha(body),'b0894f2008604d172026c061aa7f69092168f7cb38c5675b9956e9c25ca2cd1c');
 assert.ok(body.includes("state='APPROVED'"));assert.ok(body.includes('quiescence unknown'));
 assert.ok(body.indexOf('lock_erp_core_upgrade')<body.indexOf("SET state='REVOKED'"));
 for(const c of contracts){const preflight=read('infrastructure/phase08/native/stabilization-preflight.sql');assert.ok(preflight.includes(c.signature));for(const h of c.hashes)assert.ok(preflight.includes(h));}
});
test('all native cases require actual effects and durable scoped recovery',()=>{
 const s=read('infrastructure/phase08/native/Phase08CoreNativeAcceptance.java');
 assert.equal([...s.matchAll(/journal.passed\("/g)].length,9);
 for(const part of ['assertTrue(crossEntered.get()', 'assertEquals("42501",crossState.get())','assertTrue(rollbackEntered.get()', 'assertEquals(1,rowsWritten.get())','assertFalse(featureAllowed','assertFalse(forbiddenWork.get())','assertEquals(first+1,second)','State.REVOKED,f.f.control.state(abandonedCredential)','journal.companies()','ownedAbsent(journal'])assert.ok(s.includes(part),part);
 assert.ok(s.indexOf('old.close()')<s.indexOf('var upgrade=f.store(true)'));
 assert.ok(s.includes("has_table_privilege(?,(SELECT c.oid FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname='erp_core_readiness'),'SELECT')"));
 assert.ok(s.includes('java.sql.DriverManager.getConnection(f.f.url,role,new String(password))'));
 assert.ok(s.includes('assertFalse(rows.next())'));
 assert.ok(s.indexOf('journal.passed("exact-cleanup")')<s.indexOf('journal.state("COMPLETE")'));
 const journal=read('infrastructure/phase08/native/NativeAcceptanceJournal.java');
 for(const part of ['channel.tryLock()','sync.force(true)','StandardCopyOption.ATOMIC_MOVE','Original native process still alive','Unfinished owned native journal','04a00000-'])assert.ok(journal.includes(part));
});
test('container-side procedure retains rollback, exact authority and installed-state gates',()=>{
 const sql=read('infrastructure/phase08/native/postgres-acceptance.sh');
 for(const part of ['recovery-preflight.sql','stabilization-preflight.sql known','stabilization-preflight.sql stabilized','authority-fingerprint.sql','body-fingerprint.sql','ROLLBACK;','sql trial.sql','sql repair.sql'])assert.ok(sql.includes(part),part);
 assert.ok(sql.indexOf('sql trial.sql')<sql.indexOf('sql repair.sql'));
 assert.ok(sql.includes('[[ $state = pending ]]'));
 assert.ok(!sql.includes('21_configure'));
});
test('complete journal and report retain all nine exact cases and bundle equality',()=>{
 const s=read('infrastructure/phase08/native/finish-native.sh');
 for(const part of ['assert.equal(journal.bundle,bundle)','assert.equal(report.bundle,bundle)',"assert.equal(report?.status,'PASS')",'assert.deepEqual([...journal.completed].sort(),[...cases].sort())','assert.deepEqual([...report.cases].sort(),[...cases].sort())'])assert.ok(s.includes(part),part);
 assert.ok(s.includes("assert.equal(journal.state,'COMPLETE')"));
});
test('thin owner bridge reuses startup and gates receipt on independent cleanup',()=>{
 const s=read('infrastructure/phase08/native/accept-stabilized.ps1');
 assert.ok(!s.includes('Restore-IsolatedPostgres.ps1'));
 assert.ok(!s.includes('ProcessStartInfo'));assert.ok(!s.includes('Test-WorkspaceTransport'));
 assert.ok(!/docker (?:start|restart|run|compose)/.test(s));
 assert.ok(s.indexOf("'--postflight'")<s.indexOf("'rm','-rf','--',$remote"));
 assert.ok(s.indexOf('if ($cleanup.Count -gt 0)')<s.lastIndexOf("'--accept'"));
 assert.ok(s.includes('$failure.Exception.Message'));
});
test('additive24 qualifies only the actual RETURNS TABLE company_id ambiguity and preserves metadata',()=>{
 const sql=read('infrastructure/postgres/24_qualify_core_pending_upgrade.sql');
 const source=read('Backend/src/main/resources/db/migration/platform/V41__durable_provisioning_and_activation_metadata.sql');
 const start=source.indexOf('FUNCTION platform.reserve_tenant_resource(');
 let body=source.slice(source.indexOf('AS $$',start)+5,source.indexOf('END;$$;',start)+4);
 const fence=" IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=c AND state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;";
 body=body.replace("  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Verified tenant initialization eligibility rejected';END IF;","  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Verified tenant initialization eligibility rejected';END IF;\n"+fence);
 assert.equal(sha(body),'091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe');
 const match=sql.match(/\$old\$([\s\S]*?)\$old\$,\s*\$new\$([\s\S]*?)\$new\$/);assert.ok(match);
 assert.equal(body.split(match[1]).length-1,1);
 const fixed=body.split(match[1]).join(match[2]);
 assert.equal(sha(fixed),'cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde');
 assert.ok(fixed.includes('pending_upgrade.company_id=c AND pending_upgrade.state'));
 assert.ok(sql.includes("(to_jsonb(installed)-'prosrc') IS DISTINCT FROM (to_jsonb(prior)-'prosrc')"));
 assert.ok(!/\b(?:GRANT|REVOKE|ALTER ROLE|CREATE ROLE)\b/.test(sql));
 const contract=JSON.parse(read('docs/erp/evidence/phase08-stage02/stabilization-contracts.json')).find(c=>c.signature==='platform.reserve_tenant_resource(uuid,uuid,uuid)');
 assert.deepEqual(contract.hashes,['24236c19153730a2b4e6d0bb1ee164eaf90bbc68336f9df2c1439ba8ca3b38f7','091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe','cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde']);
});
test('additive TEST fixture correction preserves cleanup guards and exact scoped history assertion',()=>{
 const original=read('infrastructure/postgres/tests/functions/cleanup_provisioning_company.sql');
 let body=original.slice(original.indexOf('AS $$')+5,original.lastIndexOf('$$;'));
 for(const[,before,after]of read('infrastructure/postgres/tests/21_configure_erp_core_fixture.sql').matchAll(/definition:=replace\(definition,\$old\$([\s\S]*?)\$old\$,\$new\$([\s\S]*?)\$new\$\);/g))body=body.split(before).join(after);
 assert.equal(sha(body),'047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7');
 const sql=read('infrastructure/postgres/tests/25_correct_core_acceptance_fixture.sql');
 const replacement=sql.match(/\$old\$([\s\S]*?)\$old\$,\$new\$([\s\S]*?)\$new\$/);assert.ok(replacement);
 assert.equal(sha(body.split(replacement[1]).join(replacement[2])),'81b2266b7fea40f623fd178c29e9ac9d13d686eef4810b831a5a9e5954a59031');
 const history=sql.slice(sql.indexOf('AS $history$')+'AS $history$'.length,sql.indexOf('$history$;$ddl$;'));
 assert.equal(sha(history),'2925308ff70c8a08f0f3c897632616279d4e6aaff292bf5effdbfcddd9e780cd');
 for(const value of ["session_user<>'hich_tenant_credential_test_control'","'^04a00000-'","p_version NOT IN ('1','2','3')","business_name='Phase07 native fixture'","nspowner",'WHERE success AND version=$1'])assert.ok(history.includes(value),value);
 assert.ok(sql.includes('REVOKE ALL ON FUNCTION tenant_admission.test_erp_core_history_count(uuid,text) FROM PUBLIC'));
 assert.ok(sql.includes('TO hich_tenant_credential_test_control'));
 assert.ok(!sql.includes('TO hich_migrator_test'));assert.ok(!sql.includes('WITH GRANT OPTION'));
 const native=read('infrastructure/phase08/native/Phase08CoreNativeAcceptance.java');
 const version=native.slice(native.indexOf('private static int version('),native.indexOf('private static String financial('));
 assert.ok(version.includes('f.f.harness.getConnection()'));assert.ok(version.includes('test_erp_core_history_count(?,?)'));
 assert.ok(!version.includes('f.jdbc.queryForObject'));
});

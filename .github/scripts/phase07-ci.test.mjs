import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,mkdirSync,writeFileSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {spawnSync} from 'node:child_process';
import {sealMavenInstallation} from './provision-maven.mjs';
import {verificationArguments,verifyScope,executeVerification} from './verify-phase07-ci.mjs';
const read=p=>readFileSync(p,'utf8');
const only='Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantIdleReclamationPostgresTest.java';
function fixture(t){const root=mkdtempSync(join(tmpdir(),'phase07-scope-'));t.after(()=>rmSync(root,{recursive:true,force:true}));mkdirSync(join(root,only,'..'),{recursive:true});writeFileSync(join(root,only),'@org.junit.jupiter.api.Tag("phase07-expansion") class TenantIdleReclamationPostgresTest {}');return root;}
test('launch excludes only the explicitly deferred tag and expansion executes unfiltered integrated verification',()=>{
 assert.deepEqual(verificationArguments('launch'),['-B','-ntp','-DexcludedGroups=phase07-expansion','verify']);
 assert.deepEqual(verificationArguments('expansion'),['-B','-ntp','verify']);
 for(const scope of [undefined,'','other','launch -DskipTests'])assert.throws(()=>verificationArguments(scope));
});
test('source policy, native fixture flag and unique deferred class must agree',t=>{
 const root=fixture(t);assert.deepEqual(verifyScope(root,'launch',{HICH_TEST_BASELINE_POLICY:'true'}),verificationArguments('launch'));
 assert.throws(()=>verifyScope(root,'launch',{HICH_TEST_BASELINE_POLICY:'false'}));
 assert.throws(()=>verifyScope(root,'expansion',{HICH_TEST_BASELINE_POLICY:'false'}));
 const migration=join(root,'Backend/src/main/resources/db/migration/platform/V49__bounded_physical_capacity.sql');mkdirSync(join(migration,'..'),{recursive:true});writeFileSync(migration,'synthetic policy source marker');
 assert.deepEqual(verifyScope(root,'expansion',{HICH_TEST_BASELINE_POLICY:'false'}),verificationArguments('expansion'));
 assert.throws(()=>verifyScope(root,'launch',{HICH_TEST_BASELINE_POLICY:'true'}));
 writeFileSync(join(root,'Backend/src/test/java/OtherTest.java'),'@Tag( \n "phase07-expansion" ) class OtherTest {}');
 assert.throws(()=>verifyScope(root,'expansion',{HICH_TEST_BASELINE_POLICY:'false'}));
});
test('verification uses only sealed absolute Maven with fixed PATH and no implicit environment flags',t=>{
 const root=fixture(t),maven=join(root,'sealed-maven'),policy={anchor:root,owner:process.getuid()};
 for(const name of ['bin','boot','lib','conf'])mkdirSync(join(maven,name),{recursive:true});
 for(const name of ['bin/mvn','bin/m2.conf','boot/runtime.jar','lib/core.jar','conf/settings.xml'])writeFileSync(join(maven,name),'synthetic sealed tool',{mode:name==='bin/mvn'?0o755:0o644});
 sealMavenInstallation(maven,policy);
 const environment={HICH_TEST_BASELINE_POLICY:'true',PATH:'/untrusted',MAVEN_ARGS:'-DskipTests',MAVEN_OPTS:'-javaagent:untrusted',JAVA_TOOL_OPTIONS:'-DskipTests',DB_MIGRATION_PASSWORD:'synthetic-harness-value'};
 let calls=0;
 const execute=(file,args,options)=>{calls++;assert.equal(file,join(maven,'bin/mvn'));assert.deepEqual(args,verificationArguments('launch'));assert.equal(options.env.PATH,'/usr/bin:/bin');assert.equal(options.env.MAVEN_SKIP_RC,'1');assert.equal(options.env.MAVEN_ARGS,undefined);assert.equal(options.env.JAVA_TOOL_OPTIONS,undefined);assert.equal(options.env.MAVEN_OPTS,undefined);assert.equal(options.env.DB_MIGRATION_PASSWORD,environment.DB_MIGRATION_PASSWORD);assert.equal(options.shell,false);return{status:0};};
 assert.equal(executeVerification(root,'launch',environment,execute,{root:maven,policy}),0);assert.equal(calls,1);
 assert.equal(executeVerification(root,'launch',environment,()=>({status:7}),{root:maven,policy}),7);
 for(const result of [{signal:'SIGTERM'},{error:new Error('synthetic spawn failure')}])assert.throws(()=>executeVerification(root,'launch',environment,()=>result,{root:maven,policy}));
 writeFileSync(join(maven,'lib/core.jar'),'tampered');
 assert.throws(()=>executeVerification(root,'launch',environment,()=>assert.fail('tampered Maven executed'),{root:maven,policy}));
 const script=resolve('.github/scripts/verify-phase07-ci.mjs');
 assert.notEqual(spawnSync(process.execPath,[script,'--skipTests'],{encoding:'utf8'}).status,0);
});
test('implicit Maven project overrides cannot add exclusions or skip tests',t=>{
 const root=fixture(t);mkdirSync(join(root,'Backend/.mvn'),{recursive:true});writeFileSync(join(root,'Backend/.mvn/maven.config'),'-DskipTests');
 assert.throws(()=>verifyScope(root,'launch',{HICH_TEST_BASELINE_POLICY:'true'}));
});
const workflow=read('.github/workflows/backend-ci.yml');
function step(name){const start=workflow.indexOf('      - name: '+name+'\n');assert.ok(start>=0,name);const next=workflow.indexOf('      - name: ',start+10);return workflow.slice(start,next<0?undefined:next);}
test('push and PR verification select launch; expansion requires the explicit dispatch choice',()=>{
 assert.match(workflow,/options: \[launch, expansion\]\n        default: launch/);
 assert.ok(workflow.includes("HICH_PHASE07_CI_SCOPE: ${{ github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'expansion' && 'expansion' || 'launch' }}"));
 assert.ok(workflow.includes("HICH_TEST_BASELINE_POLICY: ${{ github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'expansion' && 'false' || 'true' }}"));
 for(const name of ['Verify memory before installing approved Phase 07 physical policy','Focused expansion regressions and smoke','Require complete approved 100-user expansion matrix'])assert.ok(step(name).includes("if: ${{ env.HICH_PHASE07_CI_SCOPE == 'expansion' }}"));
 assert.ok(step('Declare launch versus expansion acceptance scope').includes('mandatory OUTSTANDING expansion gates'));
 assert.ok(!step('Build and run tests').includes('if:'));assert.ok(step('Build and run tests').includes('verify-phase07-ci.mjs'));
});
test('expansion is fail-closed: memory then policy, native tests then smoke, matrix then final Maven',()=>{
 const memory=step('Verify memory before installing approved Phase 07 physical policy');
 assert.ok(memory.indexOf('memory.py --ci')<memory.indexOf('release_digest.py'));assert.ok(memory.indexOf('release_digest.py')<memory.indexOf('cp ../infrastructure/phase07/pending/V49'));
 const smoke=step('Focused expansion regressions and smoke');assert.ok(smoke.includes('TenantIdleReclamationPostgresTest'));
 assert.ok(smoke.indexOf("' test")<smoke.indexOf('Phase07Capacity smoke'));assert.ok(smoke.indexOf('Phase07Capacity smoke')<smoke.indexOf('Phase07Capacity diagnostic25'));
 assert.ok(workflow.indexOf('name: Focused expansion regressions')<workflow.indexOf('name: Require complete approved 100-user'));
 assert.ok(workflow.indexOf('name: Require complete approved 100-user')<workflow.indexOf('name: Build and run tests'));
 assert.doesNotMatch(workflow,/continue-on-error|maven\.test\.skip|--exclude|--skip/);
});
test('failure diagnostics retain only selected non-secret reports and secrets are always erased',()=>{
 for(const name of ['Retain expansion memory evidence on every outcome','Retain expansion capacity measurements on every outcome']){
  const block=step(name);assert.match(block,/if: \$\{\{ always\(\)/);assert.ok(block.includes('if-no-files-found: error'));assert.ok(block.includes('actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02'));
  assert.doesNotMatch(block,/path:.*(?:\.env|hich-tenant-fixture|hich-redis-fixture|\*\*\/\*)/);
 }
 assert.ok(step('Retain expansion memory evidence on every outcome').includes('phase07-memory/memory-report.json'));
 assert.match(step('Remove privileged test secrets on failure'),/if: always\(\)/);
 const memory=read('infrastructure/phase07/isolated/memory.py');assert.ok(memory.includes("isinstance(error,MemorySafetyFailure)"));assert.ok(memory.includes("isinstance(error,ConfigurationFailure)"));assert.ok(memory.includes('classify_failure(reasons'));assert.ok(memory.includes("'stage':result['stage']"));
 assert.ok(read('infrastructure/phase07/isolated/memory_budget.py').includes('512 * 1024**2'));
 const binding=read('infrastructure/phase07/isolated/release_digest.py');for(const file of ['.github/scripts/verify-phase07-ci.mjs','.github/scripts/phase07-ci.test.mjs'])assert.ok(binding.includes(file));
});
test('postflight is restricted, read-only and occurs before privileged secret removal',()=>{
 const audit=read('infrastructure/postgres/tests/22_assert_ci_postflight.sql');assert.match(audit,/BEGIN READ ONLY/);assert.ok(audit.includes("'hich_migrator_dev'"));assert.ok(audit.includes("'hich_migrator_test'"));
 assert.ok(audit.includes('expected NOT IN (48,49)'));assert.ok(audit.includes('remaining<>0'));assert.ok(audit.includes('platform.tenant_pool_physical'));
 assert.doesNotMatch(audit,/\b(?:DELETE|UPDATE|DROP|GRANT|TRUNCATE|ALTER)\b/);
 assert.ok(workflow.indexOf('name: Verify fixture cleanup')<workflow.indexOf('name: Verify restricted web process'));
 assert.match(step('Verify fixture cleanup and installed policy'),/if: \$\{\{ always\(\)/);
});

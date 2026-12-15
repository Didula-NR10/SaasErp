import test from 'node:test';
import assert from 'node:assert/strict';
import{chmodSync,existsSync,mkdirSync,mkdtempSync,readFileSync,rmSync,symlinkSync,writeFileSync}from'node:fs';
import{tmpdir}from'node:os';
import{join}from'node:path';
import{createHash}from'node:crypto';
import{spawnSync}from'node:child_process';
const root=new URL('../../',import.meta.url);
const read=p=>readFileSync(new URL(p,root),'utf8');
const base='Backend/src/main/java/com/saaserp/erp/shared/tenant/';
const migration=read('Backend/src/main/resources/db/migration/platform/V39__credential_nonce_and_tenant_connection_admission.sql');
const lifecycle=read('infrastructure/postgres/tenant_credential_capabilities.sql');
const capacityMigration=read('Backend/src/main/resources/db/migration/platform/V48__bounded_tenant_generation_capacity.sql');

test('credential encryption uses scoped AEAD and authenticates all authority fields',()=>{
 const code=read(base+'infrastructure/credential/TenantCredentialCipher.java');
 for(const text of ['AES/GCM/NoPadding','new GCMParameterSpec(128, nonce)','keys.reserveNonce(version)','cipher.updateAAD','b.database()','b.tenant()','b.purpose()','b.login()','b.generation()','b.expiresAt()','out.writeUTF(version)','encoded.length!=32'])assert.ok(code.includes(text));
 assert.doesNotMatch(code,/new SecureRandom|AES\/ECB|AES\/CBC/);
 for(const file of ['EncryptedCredential.java','CredentialSecret.java'])assert.ok(read(base+'application/credential/'+file).includes('[REDACTED]'));
});
test('nonce reservations are durable committed counters and never initialize a missing key',()=>{
 const nonce=migration.slice(migration.indexOf('CREATE FUNCTION platform.reserve_credential_nonce'),migration.indexOf('REVOKE ALL ON FUNCTION platform.reserve_credential_nonce'));
 assert.match(nonce,/UPDATE platform.tenant_credential_nonce SET counter=counter\+1/);
 assert.doesNotMatch(nonce.replace(/--[^\n]*/g,''),/INSERT|TRUNCATE|DELETE|counter\s*=\s*0/);
 assert.ok(nonce.includes('9223372036854775807'));
 const jdbc=read(base+'infrastructure/credential/JdbcCredentialKeys.java');
 for(const invariant of ['!c.getAutoCommit()','TransactionState.IDLE',"current_setting('fsync')='on'",'synchronous_commit'])assert.ok(jdbc.includes(invariant));
});
test('deployment admission pins independent global limits and server-owned physical identity',()=>{
 for(const invariant of ['central_used+p_central>8','worker_used+p_workers>4','control_used+p_control>2','capacity-reserved<50','count(*) FROM platform.tenant_pool_queue)>=64','other_generations>=2',' g)>=12','count(*) FROM platform.tenant_pool_physical)>=24','g.company=company_id)>=2','expected_login<>session_user','pg_backend_pid()','OR bound_pid IS NULL THEN RETURN false'])assert.ok(migration.includes(invariant));
 assert.doesNotMatch(migration,/p_backend_pid|p_username|expires.*DELETE.*tenant_pool|CREATE ROLE/);
 assert.ok(capacityMigration.includes('CREATE OR REPLACE FUNCTION platform.reserve_tenant_pool'));
 assert.ok(capacityMigration.includes(' g)>=25 THEN'));
 for(const invariant of ['other_generations>=2','rolconnlimit BETWEEN 1 AND 2','tenant_budget_guard','FOR UPDATE NOWAIT','Tenant generation capacity exhausted'])assert.ok(capacityMigration.includes(invariant));
 assert.doesNotMatch(capacityMigration,/reserve_tenant_physical|enter_tenant_pool_queue|CREATE ROLE|GRANT EXECUTE/);
});
test('runtime pools have no shared fallback or migration authority and enforce bounded waiting',()=>{
 const manager=read(base+'infrastructure/pool/BoundedTenantConnectionProvider.java');
 const pool=read(base+'infrastructure/persistence/HikariTenantRuntimePoolFactory.java');
 const queries=read('Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantResourceQueries.java');
 const capacity=read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java');
 assert.ok(queries.includes('MAX_IN_FLIGHT_PER_COMPANY=12'));
 assert.ok(queries.includes('used>=MAX_IN_FLIGHT_PER_COMPANY'));
 assert.ok(capacity.includes('physical<=56&&generations<=25&&queue<=64&&perCompany<=8'));
 for(const invariant of ['MAX_GENERATIONS=25','MAX_CONNECTIONS_PER_COMPANY=8','MAX_QUEUED=64','ACQUISITION=Duration.ofSeconds(2)','TenantContextHolder.requireCurrent()','authority.prepare(context)','!lease.activeAndCurrent()','releaseIfQuiescent()'])assert.ok(manager.includes(invariant));
 for(const invariant of ['this(cipher,connector,8)','maximum!=2&&maximum!=8','setMaximumPoolSize(maximum)','setMinimumIdle(0)','setConnectionTimeout(2000)','setInitializationFailTimeout(-1)','"sslmode","verify-full"','CredentialBinding.Purpose.RUNTIME','PostgresSessionState.reset','NOT EXISTS(SELECT FROM pg_catalog.pg_auth_members'])assert.ok(pool.includes(invariant));
 assert.doesNotMatch(pool,/\.setPassword\(/);
 assert.match(read('Backend/src/main/resources/application.properties'),/^spring.datasource.hikari.maximum-pool-size=8$/m);
});
test('credential control commits disable before termination and retains job-bound privilege checks',()=>{
 for(const invariant of ["p_action NOT IN ('STAGE','ACTIVATE','DISABLE','QUIESCE')",'NOT job.activation_permitted',"ALTER ROLE %I NOLOGIN PASSWORD NULL",'disabled_xid=pg_current_xact_id()','job.disabled_xid=pg_current_xact_id()','pg_terminate_backend(backend.pid,1000)','pg_stat_clear_snapshot()','REVOKE %I FROM %I GRANTED BY %I',"j.purpose='MIGRATION'",'Credential verifier installation rejected'])assert.ok(lifecycle.includes(invariant));
 assert.doesNotMatch(lifecycle,/GRANT\s+pg_signal_backend|GRANT\s+.*TO PUBLIC|EXECUTE\s+p_/);
});
test('new credential setup stays inside the privileged test harness and preserves existing Maven/CI policy',()=>{
 const workflow=read('.github/workflows/backend-ci.yml');
 const setup=workflow.slice(workflow.indexOf('- name: Install isolated tenant credential lifecycle test fixtures'),workflow.indexOf('- name: Generate ephemeral administrator authenticator test certificates'));
 for(const path of ['05_configure_tenant_security.sql','06_configure_credential_lifecycle.sql','07_configure_tenant_initialization.sql','08_configure_tenant_initialization_bridge.sql','setup_tenant_credential_fixtures.sh','create_tenant_fixture_keys.mjs'])assert.ok(setup.includes(path));
 assert.doesNotMatch(setup,/GITHUB_ENV|docker|apt-get|sonar|gitleaks|trivy/i);
 assert.match(workflow,/export HICH_TENANT_TEST_DIRECTORY="\$RUNNER_TEMP\/hich-tenant-fixture"\n          node \.\.\/\.github\/scripts\/verify-phase07-ci\.mjs/);
 assert.ok(workflow.includes("timeout-minutes: ${{ github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'expansion' && 90 || 25 }}"));assert.match(workflow,/Build and run tests\n        id: verification\n        timeout-minutes: 20/);
 assert.ok(workflow.includes('rm -rf "$RUNNER_TEMP/hich-tenant-fixture"'));
});
test('reviewed authority bootstrap and serialized database ACL source match pinned bytes',()=>{
 for(const [path,sha]of [['infrastructure/postgres/05_configure_tenant_security.sql','c7d2c1fb4c764e3540c350e362090a14032017af82178d2b9049922ab93f0805'],['infrastructure/postgres/tenant_security_capabilities.sql','71991922e96dcecb9bbf11822cfedfcae2107b00b1b3123615159086d400745e']])assert.equal(createHash('sha256').update(readFileSync(new URL(path,root))).digest('hex'),sha);
});
test('fixture key material is purpose-separated, private, non-overwriting and never exported',()=>{
 const generator=read('infrastructure/postgres/tests/create_tenant_fixture_keys.mjs');
 for(const invariant of ['randomBytes(32)','migration.equals(runtime)',"'runtime.key'","'migration.key'","flag:'wx',mode:0o600",'runtime.fill(0)','migration.fill(0)'])assert.ok(generator.includes(invariant));
 const setup=read('infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh');
 for(const invariant of ['set +x','umask 077','control.properties','chmod 0600','hich_erp_test','HICH_FIXTURE_CLUSTER_ID'])assert.ok(setup.includes(invariant));
 assert.doesNotMatch(generator,/console\.log\([^)]*(toString\('base64'\)|runtime\b|migration\b)/);
});


test('approved physical policy is staged behind memory verification with bounded fair reclamation',()=>{
 const sql=read('infrastructure/phase07/pending/V49__bounded_physical_capacity.sql');
 for(const invariant of ['capacity-reserved<83','control_used+p_control>3','physical)>=56','g.company=company_id)>=8','rolconnlimit BETWEEN 1 AND 8','CREATE TABLE platform.tenant_idle_reclaim_request','count(*) FROM platform.tenant_idle_reclaim_request)<64','ORDER BY ordinal LIMIT 1','RETURN NULL','OR first_company=company_id','last_idle_reclaim_probe','REVOKE EXECUTE ON FUNCTION platform.reserve_tenant_physical(uuid,uuid) FROM hich_runtime'])assert.ok(sql.includes(invariant),invariant);
 assert.doesNotMatch(sql,/pg_terminate_backend|GRANT.*pg_signal_backend|DELETE FROM platform.tenant_pool_physical[^;]*expires_at/);
 for(const invariant of ['CREATE TABLE platform.tenant_idle_physical_claim','physical uuid PRIMARY KEY REFERENCES platform.tenant_pool_physical(token) ON DELETE CASCADE','WHERE p.token=p_physical AND g.instance=p_instance AND p.backend_pid IS NOT NULL','<=2 THEN RETURN false','REVOKE ALL ON FUNCTION platform.claim_tenant_idle_physical(uuid,uuid) FROM PUBLIC'])assert.ok(sql.includes(invariant),invariant);
 const role=read('infrastructure/postgres/21_configure_tenant_resource_policy.sql');
 for(const invariant of ["THEN 8 ELSE 1 END",'Credential issuer predecessor changed','installed.proowner IS DISTINCT FROM prior.proowner','installed.proacl IS DISTINCT FROM prior.proacl','installed.proconfig IS DISTINCT FROM prior.proconfig','ALTER ROLE %I CONNECTION LIMIT 8','runtime.rolconnlimit NOT IN (2,8)','Issued runtime role is missing'])assert.ok(role.includes(invariant));
 const reclaim=read(base+'infrastructure/persistence/HikariTenantRuntimePoolFactory.java').slice(read(base+'infrastructure/persistence/HikariTenantRuntimePoolFactory.java').indexOf('reclaimIdle(int maximum)'));assert.ok(reclaim.indexOf('permit.claimIdle()')<reclaim.indexOf('pool.evictConnection(idle)'));
 const runtime=read('Backend/src/main/java/com/saaserp/erp/config/TenantRuntimeConfig.java');assert.ok(runtime.includes('setMaximumPoolSize(2)'));assert.ok(runtime.includes('control,instance,8,0,2'));
 const worker=read('Backend/src/main/java/com/saaserp/erp/config/TenantProvisioningCommand.java');assert.ok(worker.includes('setMaximumPoolSize(1)'));
 const workflow=read('.github/workflows/backend-ci.yml');const stage=workflow.slice(workflow.indexOf('- name: Verify memory before installing approved Phase 07 physical policy'),workflow.indexOf('- name: Build and run tests'));
 assert.ok(stage.indexOf('memory.py --ci')<stage.indexOf('cp ../infrastructure/phase07/pending/V49'));assert.ok(stage.includes('21_configure_tenant_resource_policy.sql'));assert.ok(stage.includes('set -euo pipefail'));
 const deploy=read('infrastructure/phase07/isolated/deploy.sh');assert.ok(deploy.indexOf('python3 memory.py')<deploy.indexOf('bash accept.sh'));
 const acceptance=read('infrastructure/phase07/isolated/accept.sh');assert.ok(acceptance.indexOf("r['status']=='PASS'")<acceptance.indexOf('cp ../pending/V49'));
 assert.ok(acceptance.indexOf('capacity smoke')<acceptance.indexOf('capacity acceptance'));assert.ok(acceptance.indexOf('capacity acceptance')<acceptance.indexOf('run verify'));
});


test('isolated verification preserves host boundaries and collects SQL-correlated cgroup evidence',()=>{
 const compose=read('infrastructure/phase07/isolated/compose.yml');
 assert.doesNotMatch(compose,/docker\.sock|privileged:|network_mode:|ports:/);
 for(const invariant of ['mem_limit: 4g','memswap_limit: 4g','mem_limit: 8g','memswap_limit: 8g','mem_limit: 384m','internal: true','saas2-sonar-verification-db'])assert.ok(compose.includes(invariant));
 const probe=read('infrastructure/postgres/tests/phase07-memory-probe.sh');assert.doesNotMatch(probe,/smaps|cmdline|\/proc\/\[0-9/);
 const capture=read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java');
 for(const invariant of ['bound_physical','active-resources.properties','StandardCopyOption.ATOMIC_MOVE','database-memory.properties'])assert.ok(capture.includes(invariant));
 const budget=read('infrastructure/phase07/isolated/memory_budget.py');
 for(const invariant of ['512 * 1024**2','71-min(','2*slope','swap_current','event_oom_kill','successful_writes','observed_writes'])assert.ok(budget.includes(invariant));
 const runner=read('infrastructure/phase07/isolated/memory.py');assert.ok(runner.includes('0<=age<=2500'));assert.ok(runner.includes("failure_kind"));
 const journal=read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningFixture.java');
 for(const invariant of ['saveCatalogJournal()','restoreOrphanedCatalog()','StandardOpenOption.CREATE_NEW','channel.force(true)','owner.get().isAlive()','phase07-catalog-before.properties'])assert.ok(journal.includes(invariant));
});


test('launch defaults match V48 and expansion regressions remain mandatory in expansion CI',()=>{
 const runtime=read('Backend/src/main/java/com/saaserp/erp/config/TenantRuntimeConfig.java');
 for(const invariant of ['app.tenant-runtime.expansion-approved:false','else cfg.setMaximumPoolSize(1)','control,instance,8,0,1','expanded?8:2','r.getBoolean(1)!=expanded'])assert.ok(runtime.includes(invariant),invariant);
 const fixture=read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialDatabaseFixture.java');
 for(const invariant of ['baselinePolicy()?2:8','baselinePolicy()?24:56','r.getBoolean(1)!=baselinePolicy()','},companyPhysicalLimit())'])assert.ok(fixture.includes(invariant),invariant);
 const native=read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialPostgresTest.java');
 for(const invariant of ['baselinePolicy()?12:7','assertEquals(TenantCredentialDatabaseFixture.companyPhysicalLimit(),counts[2])','assertEquals(TenantCredentialDatabaseFixture.globalPhysicalLimit(),counts[2])'])assert.ok(native.includes(invariant),invariant);
 assert.ok(read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantIdleReclamationPostgresTest.java').includes('@org.junit.jupiter.api.Tag("phase07-expansion")'));
 assert.doesNotMatch(read('.github/workflows/backend-ci.yml'),/excludedGroups|excludeTags/);
 assert.ok(read('Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java').includes('companies>Math.min(users,25)'), 'Launch fanout can reach twenty companies within the unchanged generation ceiling');
});

// Phase07: immutable bytes and exact-path whitespace policy. No patch is applied.
const whitespaceMigration='Backend/src/main/resources/db/migration/billing/V34__attested_worker_backend_identity.sql';
const whitespaceSnapshots=[
 'docs/tenant/evidence/phase07-local-capacity/instrumentation/Phase07Capacity-short.java.txt',
 'docs/tenant/evidence/phase07-local-capacity/instrumentation/Phase07Capacity-sustained.java.txt',
];
const whitespacePowerShell='infrastructure/postgres/tests/phase07-memory-gate.ps1';
function whitespacePatchFirst(path,change){
 const lines=read(path).split('\n');
 return `diff --git a/${path} b/${path}\n--- a/${path}\n+++ b/${path}\n@@ -1,3 +1,3 @@\n-${lines[0]}\n+${change(lines[0])}\n ${lines[1]}\n ${lines[2]}\n`;
}
function whitespacePatchEof(path){
 const lines=read(path).split('\n');assert.equal(lines.pop(),'');
 const start=lines.length-2;
 return `diff --git a/${path} b/${path}\n--- a/${path}\n+++ b/${path}\n@@ -${start},3 +${start},4 @@\n${lines.slice(-3).map(s=>' '+s+'\n').join('')}+\n`;
}
function whitespaceDryRun(patch){
 return spawnSync('git',['-c','core.whitespace=blank-at-eol,blank-at-eof,space-before-tab','apply','--check','--whitespace=error-all'],{cwd:root,input:patch,encoding:'utf8'});
}
test('Phase07 whitespace exceptions and byte-preservation attributes are exactly scoped',()=>{
 const rules=read('.gitattributes').split('\n').map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
 assert.deepEqual(rules,[
  '/Backend/src/main/resources/db/migration/billing/V34__attested_worker_backend_identity.sql -text whitespace=-blank-at-eol',
  '/docs/tenant/evidence/phase07-local-capacity/** -text',
  '/docs/tenant/evidence/phase07-launch-closure/** -text',
  '/docs/tenant/evidence/phase07-local-capacity/instrumentation/Phase07Capacity-short.java.txt whitespace=-blank-at-eol',
  '/docs/tenant/evidence/phase07-local-capacity/instrumentation/Phase07Capacity-sustained.java.txt whitespace=-blank-at-eol',
  '/infrastructure/postgres/tests/phase07-memory-gate.ps1 -text whitespace=cr-at-eol',
 ]);
 const attrs=spawnSync('git',['check-attr','text','whitespace','--',whitespaceMigration,...whitespaceSnapshots,whitespacePowerShell,'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java'],{cwd:root,encoding:'utf8'});
 assert.equal(attrs.status,0,attrs.stderr);
 for(const path of [whitespaceMigration,...whitespaceSnapshots]){
  assert.ok(attrs.stdout.includes(`${path}: text: unset`));
  assert.ok(attrs.stdout.includes(`${path}: whitespace: -blank-at-eol`));
 }
 assert.ok(attrs.stdout.includes(`${whitespacePowerShell}: text: unset`));
 assert.ok(attrs.stdout.includes(`${whitespacePowerShell}: whitespace: cr-at-eol`));
 assert.ok(attrs.stdout.includes('Phase07Capacity.java: whitespace: unspecified'));
});
test('immutable migration, measured source snapshots and preserved PowerShell retain reviewed bytes',()=>{
 for(const [path,sha]of [
  [whitespaceMigration,'188fcb7d27ea87a6b29894146484b0e89d111881dc2ee78ac9d121d6a5758b5c'],
  [whitespaceSnapshots[0],'bee06d627b9d6dbc0d200ba25b02c9ef3521c03395aeb17e7810d9946fd021b1'],
  [whitespaceSnapshots[1],'8935bd9c156a02eada5ca8920ee90d31eb88af3559598ee890b43b952a354614'],
  [whitespacePowerShell,'d464be8be7ace337c4d2234e3ac169eb6362c5d1cbc7114f93db6f5d03357ef4'],
 ])assert.equal(createHash('sha256').update(readFileSync(new URL(path,root))).digest('hex'),sha,path);
});
test('the existing PowerShell file stays ASCII with consistent CRLF',()=>{
 const bytes=readFileSync(new URL(whitespacePowerShell,root));
 assert.ok(bytes.every(b=>b<128));
 const source=bytes.toString('ascii');
 assert.equal((source.match(/\r\n/g)||[]).length,170);
 assert.equal((source.match(/\n/g)||[]).length,170);
 assert.doesNotMatch(source,/[\t ]+\r?$/m);
});
test('Git accepts only the preserved EOL blanks and valid PowerShell CRLF',()=>{
 for(const path of [whitespaceMigration,...whitespaceSnapshots]){
  const result=whitespaceDryRun(whitespacePatchFirst(path,s=>s+' '));
  assert.equal(result.status,0,result.stderr);
 }
 const result=whitespaceDryRun(whitespacePatchFirst(whitespacePowerShell,s=>s.replace(/\r$/,'')+' # whitespace-policy-fixture\r'));
 assert.equal(result.status,0,result.stderr);
});
test('Git still rejects mutable or neighboring trailing whitespace and spaces before PowerShell CR',()=>{
 for(const path of ['Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java','infrastructure/postgres/tenant_provisioning_execution_capabilities.sql','docs/tenant/evidence/phase07-local-capacity/report.json']){
  const result=whitespaceDryRun(whitespacePatchFirst(path,s=>s+' '));
  assert.notEqual(result.status,0);assert.match(result.stderr,/trailing whitespace/);
 }
 const powershell=whitespaceDryRun(whitespacePatchFirst(whitespacePowerShell,s=>s.replace(/\r$/,'')+' \r'));
 assert.notEqual(powershell.status,0);assert.match(powershell.stderr,/trailing whitespace/);
 const adjacent='infrastructure/postgres/tests/__phase07_whitespace_guard_probe.ps1';
 const neighbor=whitespaceDryRun(`diff --git a/${adjacent} b/${adjacent}\nnew file mode 100644\n--- /dev/null\n+++ b/${adjacent}\n@@ -0,0 +1 @@\n+param()\r\n`);
 assert.notEqual(neighbor.status,0);assert.match(neighbor.stderr,/trailing whitespace/);
});
test('immutable EOL allowances retain EOF and indentation whitespace checks',()=>{
 for(const path of [whitespaceMigration,...whitespaceSnapshots]){
  const eof=whitespaceDryRun(whitespacePatchEof(path));
  assert.notEqual(eof.status,0);assert.match(eof.stderr,/new blank line at EOF/);
  const indent=whitespaceDryRun(whitespacePatchFirst(path,s=>' \t'+s));
  assert.notEqual(indent.status,0);assert.match(indent.stderr,/space before tab/);
 }
});

test('isolated runner defaults to non-root and retains private owner-matched mounts',()=>{
 const docker=read('infrastructure/phase07/isolated/Dockerfile');
 assert.match(docker,/ARG RUNNER_UID=10001/);assert.match(docker,/ARG RUNNER_GID=10001/);
 assert.deepEqual(docker.match(/^USER .+$/gm),['USER root','USER ${RUNNER_UID}:${RUNNER_GID}']);
 for(const text of ['test "$RUNNER_UID" -gt 0','test "$RUNNER_UID" -ne 65534','test "$RUNNER_GID" -gt 0','usermod --home /home/hich','install -d -m 700','ENV HOME=/home/hich MAVEN_CONFIG=/home/hich/.m2','CMD ["sleep", "infinity"]'])assert.ok(docker.includes(text),text);
 assert.doesNotMatch(docker,/NOPASSWD|sudoers|chmod\s+(?:777|0777)/);
 const compose=read('infrastructure/phase07/isolated/compose.yml');
 for(const text of ['RUNNER_UID: "${PHASE07_RUNNER_UID:-10001}"','RUNNER_GID: "${PHASE07_RUNNER_GID:-10001}"','maven:/home/hich/.m2'])assert.ok(compose.includes(text));
 assert.doesNotMatch(compose,/user:|entrypoint:|\/root\/\.m2/);
 const deploy=read('infrastructure/phase07/isolated/deploy.sh');
 assert.ok(deploy.indexOf('PHASE07_RUNNER_UID="$(id -u)"')<deploy.indexOf('mkdir -m 700 state'));
 assert.ok(deploy.indexOf('runner-preflight.sh')<deploy.indexOf('for step in roles credentials'));
 const exec=read('infrastructure/phase07/isolated/exec.sh');
 assert.match(exec,/if \[\[ "\$\{1:-\}" == boundary \]\]; then\n \[\[ \$\(id -u\) == 0 \]\]\nelse\n \[\[ \$\(id -u\) -gt 0/);
});

test('only the separate-UID artifact verifier receives an explicit root Docker exec',()=>{
 const accept=read('infrastructure/phase07/isolated/accept.sh');
 const run=accept.match(/run\(\)\{[\s\S]*?\n\}/)?.[0];assert.ok(run);
 const result=spawnSync('bash',['-c',`dc=(echo)\n${run}\nrun focused\nrun capacity smoke /output\nrun verify\nrun boundary`],{encoding:'utf8'});
 assert.equal(result.status,0,result.stderr);
 assert.deepEqual(result.stdout.trim().split('\n'),[
  'exec -T runner bash /workspace/infrastructure/phase07/isolated/exec.sh focused',
  'exec -T runner bash /workspace/infrastructure/phase07/isolated/exec.sh capacity smoke /output',
  'exec -T runner bash /workspace/infrastructure/phase07/isolated/exec.sh verify',
  'exec -T --user 0:0 runner bash /workspace/infrastructure/phase07/isolated/exec.sh boundary',
 ]);
});

test('non-root runner permission preflight passes private mounts and rejects unsafe or unwritable ones',t=>{
 const dir=mkdtempSync(join(tmpdir(),'phase07-runner-permissions-'));t.after(()=>rmSync(dir,{recursive:true,force:true}));
 const workspace=join(dir,'workspace'),state=join(dir,'state'),home=join(dir,'home'),cache=join(home,'.m2');
 mkdirSync(join(workspace,'Backend'),{recursive:true});mkdirSync(state,{mode:0o700});mkdirSync(cache,{recursive:true,mode:0o700});
 const run=()=>spawnSync('bash',['-c',read('infrastructure/phase07/isolated/runner-preflight.sh'),'runner-preflight',workspace,state],{env:{...process.env,HOME:home},encoding:'utf8'});
 let result=run();assert.equal(result.status,0,result.stderr);assert.match(result.stdout,/PASS: non-root runner/);
 chmodSync(state,0o755);assert.notEqual(run().status,0);chmodSync(state,0o700);
 chmodSync(cache,0o500);assert.notEqual(run().status,0);chmodSync(cache,0o700);
 assert.equal(run().status,0);
});

test('runner account setup rejects privileged IDs and supports new or existing non-root accounts',t=>{
 const dir=mkdtempSync(join(tmpdir(),'phase07-runner-account-'));t.after(()=>rmSync(dir,{recursive:true,force:true}));
 const script=read('infrastructure/phase07/isolated/Dockerfile').match(/^RUN set -eu;[\s\S]*?(?=^ENV )/m)?.[0].replace(/^RUN /,'');assert.ok(script);
 const mock=join(dir,'mock'),log=join(dir,'calls');
 writeFileSync(mock,`#!/bin/sh
case "$(basename "$0")" in
 getent) if [ "$EXISTING_ACCOUNT" = yes ]; then
  case "$1" in group) printf 'existing:x:1000:\\n';; passwd) printf 'existing:x:1000:1000::/old:/bin/sh\\n';; esac
  else exit 2; fi;;
 *) printf '%s %s\\n' "$(basename "$0")" "$*" >> "$CALL_LOG";;
esac
`,{mode:0o755});
 for(const command of ['getent','groupadd','useradd','usermod','install'])symlinkSync(mock,join(dir,command));
 const run=(uid,gid,existing='no')=>spawnSync('sh',['-c',script],{env:{...process.env,PATH:dir+':'+process.env.PATH,RUNNER_UID:uid,RUNNER_GID:gid,EXISTING_ACCOUNT:existing,CALL_LOG:log},encoding:'utf8'});
 for(const [uid,gid] of [['0','10001'],['65534','10001'],['10001','0'],['bad','10001']])assert.notEqual(run(uid,gid).status,0);
 assert.equal(existsSync(log),false,'Rejected IDs must not reach account/filesystem mutation');
 let result=run('10001','10001');assert.equal(result.status,0,result.stderr);
 assert.match(readFileSync(log,'utf8'),/useradd --uid 10001 --gid 10001 --home-dir \/home\/hich/);
 writeFileSync(log,'');result=run('1000','1000','yes');assert.equal(result.status,0,result.stderr);
 const calls=readFileSync(log,'utf8');assert.match(calls,/usermod --home \/home\/hich --gid 1000 existing/);assert.doesNotMatch(calls,/useradd|groupadd/);
 assert.match(calls,/install -d -m 700 -o 1000 -g 1000 \/home\/hich\/\.m2/);
});

test('test key generator refuses path overrides, shared parents, symlinks and existing keys',()=>{
 const directory=mkdtempSync(join(tmpdir(),'phase07-key-input-'));
 try{
  const script=new URL('../../infrastructure/postgres/tests/create_tenant_fixture_keys.mjs',import.meta.url);
  const run=(parent,args=[])=>spawnSync(process.execPath,[script.pathname,...args],{env:{...process.env,HICH_FIXTURE_DIRECTORY:parent},encoding:'utf8'});
  assert.notEqual(run(directory,[join(directory,'override')]).status,0);
  chmodSync(directory,0o755);assert.notEqual(run(directory).status,0);
  chmodSync(directory,0o700);
  const link=join(directory,'alias');symlinkSync(directory,link);assert.notEqual(run(link).status,0);
  const first=run(directory);assert.equal(first.status,0,first.stderr);
  const runtime=readFileSync(join(directory,'keys/runtime.key'));
  const migration=readFileSync(join(directory,'keys/migration.key'));
  assert.equal(Buffer.from(runtime.toString(),'base64').length,32);
  assert.equal(Buffer.from(migration.toString(),'base64').length,32);
  assert.notDeepEqual(runtime,migration);
  assert.equal(first.stdout,'PASS purpose-separated private test key files generated\n');
  assert.notEqual(run(directory).status,0);assert.deepEqual(readFileSync(join(directory,'keys/runtime.key')),runtime);
 }finally{rmSync(directory,{recursive:true,force:true});}
});

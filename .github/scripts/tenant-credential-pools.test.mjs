import test from 'node:test';
import assert from 'node:assert/strict';
import{readFileSync}from'node:fs';
import{createHash}from'node:crypto';
const root=new URL('../../',import.meta.url);
const read=p=>readFileSync(new URL(p,root),'utf8');
const base='Backend/src/main/java/com/saaserp/erp/shared/tenant/';
const migration=read('Backend/src/main/resources/db/migration/platform/V39__credential_nonce_and_tenant_connection_admission.sql');
const lifecycle=read('infrastructure/postgres/tenant_credential_capabilities.sql');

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
});
test('runtime pools have no shared fallback or migration authority and enforce bounded waiting',()=>{
 const manager=read(base+'infrastructure/pool/BoundedTenantConnectionProvider.java');
 const pool=read(base+'infrastructure/persistence/HikariTenantRuntimePoolFactory.java');
 for(const invariant of ['MAX_GENERATIONS=12','MAX_CONNECTIONS_PER_COMPANY=2','MAX_QUEUED=64','ACQUISITION=Duration.ofSeconds(2)','TenantContextHolder.requireCurrent()','authority.prepare(context)','!lease.active()','releaseIfQuiescent()'])assert.ok(manager.includes(invariant));
 for(const invariant of ['setMaximumPoolSize(2)','setMinimumIdle(0)','setConnectionTimeout(2000)','setInitializationFailTimeout(-1)','"sslmode","verify-full"','CredentialBinding.Purpose.RUNTIME','PostgresSessionState.reset','NOT EXISTS(SELECT FROM pg_catalog.pg_auth_members'])assert.ok(pool.includes(invariant));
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
 assert.match(workflow,/export HICH_TENANT_TEST_DIRECTORY="\$RUNNER_TEMP\/hich-tenant-fixture"\n          mvn -B -ntp verify/);
 assert.match(workflow,/timeout-minutes: 25/);assert.match(workflow,/Build and run tests\n        timeout-minutes: 20/);
 assert.ok(workflow.includes('rm -rf "$RUNNER_TEMP/hich-tenant-fixture"'));
});
test('accepted Stage 02C authority source remains exactly unchanged',()=>{
 for(const [path,sha]of [['infrastructure/postgres/05_configure_tenant_security.sql','c7d2c1fb4c764e3540c350e362090a14032017af82178d2b9049922ab93f0805'],['infrastructure/postgres/tenant_security_capabilities.sql','65adb008708070a9f301af95f3abd2f62f62a2cc5c6ae5caa5cd8f0a02a617f0']])assert.equal(createHash('sha256').update(readFileSync(new URL(path,root))).digest('hex'),sha);
});
test('fixture key material is purpose-separated, private, non-overwriting and never exported',()=>{
 const generator=read('infrastructure/postgres/tests/create_tenant_fixture_keys.mjs');
 for(const invariant of ['randomBytes(32)','migration.equals(runtime)',"'runtime.key'","'migration.key'","flag:'wx',mode:0o600",'runtime.fill(0)','migration.fill(0)'])assert.ok(generator.includes(invariant));
 const setup=read('infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh');
 for(const invariant of ['set +x','umask 077','control.properties','chmod 0600','hich_erp_test','HICH_FIXTURE_CLUSTER_ID'])assert.ok(setup.includes(invariant));
 assert.doesNotMatch(generator,/console\.log\([^)]*(toString\('base64'\)|runtime\b|migration\b)/);
});

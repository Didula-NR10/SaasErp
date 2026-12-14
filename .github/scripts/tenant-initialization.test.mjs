import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync} from 'node:fs';
import {createHash} from 'node:crypto';
const read=p=>readFileSync(p,'utf8');
const central=read('Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql');
const capability=read('infrastructure/postgres/tenant_initialization_capabilities.sql');
test('Stage 03 manifest has an independently pinned exact file/hash/location set',()=>{
 assert.deepEqual(readdirSync('Backend/src/main/resources/db/tenant-migration/foundation'),['V1__tenant_resource_manifest.sql','V2__tenant_activation_contract.sql']);
 const digest=createHash('sha256').update(readFileSync('Backend/src/main/resources/db/tenant-migration/foundation/V1__tenant_resource_manifest.sql')).digest('hex');
 assert.equal(digest,'7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd');
 assert.equal((central.match(/'classpath:db\/tenant-migration\/foundation'/g)||[]).length,3);
 assert.equal((central.match(/'7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd'/g)||[]).length,2);
 const bootstrap=read('Backend/src/main/java/com/saaserp/erp/config/CentralMigrations.java');
 assert.doesNotMatch(bootstrap,/db\/tenant-migration/);
});
test('registry planning derives authority from the verified event and cannot activate paid time',()=>{
 for(const text of ['billing.provisioning_eligibility(p_event,p_token)',"session_user<>'hich_issuer_'||suffix",'pg_try_advisory_xact_lock',"interval '20 seconds'",'FOR UPDATE NOWAIT','UNRECOGNIZED_SCHEMA','HOST_CONFLICT','PRIMARY KEY(event_id,event_version)','PRIMARY KEY(company_id,product_code)'])assert.ok(central.includes(text));
 assert.doesNotMatch(central,/CREATE ROLE|CREATE SCHEMA|UPDATE billing\.|INSERT INTO billing\.|acknowledge_provisioning|p_schema|p_company|p_sql|p_location/);
});
test('separate fixed capability preserves Stage 02 authority, ownership and quarantine',()=>{
 for(const text of ['provisioning_security.prepare_tenant_authority(plan.foundation_job)',"SET createrole_self_grant=''",'pg_get_userbyid(n.nspowner)=owner_role',"failure_code='FOUNDATION_CHANGED'",'pg_default_acl','pg_auth_members','pg_trigger','pg_attribute','clock_timestamp()>=plan.lease_until',"RETURN 'BASE_READY'"])assert.ok(capability.includes(text));
 const header='-- Included once by the separate administrator installer; never loaded by central or tenant Flyway.\n';
 assert.ok(capability.startsWith(header));
 assert.equal(capability.split(header).length,2);
 assert.doesNotMatch(capability.slice(header.length),/SET LOCAL ROLE|SET ROLE|p_schema|p_company|p_sql|p_location|LOGIN PASSWORD|ALTER ROLE.*LOGIN|Flyway|billing\.acknowledge/);
 assert.doesNotMatch(read('infrastructure/postgres/07_configure_tenant_initialization.sql'),/DROP |PASSWORD |CREATE ROLE|ALTER ROLE|UPDATE billing\./);
});
test('fresh hosted installation keeps exact additive administrator steps and runtime remains dormant',()=>{
 const ci=read('.github/workflows/backend-ci.yml');
 const block=ci.slice(ci.indexOf('for database in hich_erp hich_erp_test; do',ci.indexOf('Install isolated tenant credential lifecycle test fixtures')),ci.indexOf('bash ../infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh'));
 const scripts=[...block.matchAll(/--file \.\.\/infrastructure\/postgres\/([^\s]+)/g)].map(m=>m[1]);
 assert.deepEqual(scripts,['05_configure_tenant_security.sql','06_configure_credential_lifecycle.sql','07_configure_tenant_initialization.sql','08_configure_tenant_initialization_bridge.sql','09_configure_tenant_provisioning.sql','11_configure_provisioning_backend_attestation.sql','13_configure_provisioning_inspection.sql','15_configure_provisioning_execution_fence.sql','17_correct_provisioning_history_fence.sql','18_allow_exact_flyway_history_key.sql','19_allow_issuer_billing_finalization.sql']);
 const authorityBootstrap=read('infrastructure/postgres/05_configure_tenant_security.sql');
 assert.equal((authorityBootstrap.match(/^\\ir tenant_security_capabilities\.sql$/gm)||[]).length,1);
 const authority=read('infrastructure/postgres/tenant_security_capabilities.sql');
 const prepare=authority.slice(authority.indexOf('CREATE FUNCTION provisioning_security.prepare_tenant_authority'),authority.indexOf('$prepare$;',authority.indexOf('CREATE FUNCTION provisioning_security.prepare_tenant_authority'))+'$prepare$;'.length);
 assert.match(prepare,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_DATABASE_ACL\|' \|\| current_database\(\), 0\)\);\s*EXECUTE pg_catalog\.format\('GRANT CONNECT ON DATABASE %I TO %I, %I'/);
 const credentialBootstrap=read('infrastructure/postgres/06_configure_credential_lifecycle.sql');
 assert.equal((credentialBootstrap.match(/^\\ir tenant_credential_capabilities\.sql$/gm)||[]).length,1);
 const credential=read('infrastructure/postgres/tenant_credential_capabilities.sql');
 assert.match(credential,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_DATABASE_ACL\|'\|\|current_database\(\),0\)\);\s*EXECUTE format\('GRANT CONNECT ON DATABASE %I TO %I'/);
 assert.match(credential,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_ADMISSION_ACL\|'\|\|current_database\(\),0\)\);\s*EXECUTE format\('GRANT USAGE ON SCHEMA tenant_admission TO %I',target_role\);\s*EXECUTE format\('GRANT EXECUTE ON FUNCTION tenant_admission\.bind_runtime_connection\(uuid\) TO %I'/);
 assert.match(credential,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_DATABASE_ACL\|'\|\|current_database\(\),0\)\);\s*EXECUTE format\('REVOKE ALL ON DATABASE %I FROM %I'/);
 assert.match(credential,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_ADMISSION_ACL\|'\|\|current_database\(\),0\)\);\s*EXECUTE format\('REVOKE USAGE ON SCHEMA tenant_admission FROM %I',target_role\);\s*EXECUTE format\('REVOKE EXECUTE ON FUNCTION tenant_admission\.bind_runtime_connection\(uuid\) FROM %I'/);
 const provisioningBootstrap=read('infrastructure/postgres/09_configure_tenant_provisioning.sql');
 assert.equal((provisioningBootstrap.match(/^\\ir tenant_provisioning_capabilities\.sql$/gm)||[]).length,1);
 const provisioning=read('infrastructure/postgres/tenant_provisioning_capabilities.sql');
 const migrationConfiguration=provisioning.slice(provisioning.indexOf('CREATE FUNCTION provisioning_security.configure_migration_step'),provisioning.indexOf('CREATE FUNCTION provisioning_security.activate_tenant_attempt'));
 assert.match(migrationConfiguration,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_ADMISSION_ACL\|'\|\|current_database\(\),0\)\);\s*EXECUTE format\('GRANT USAGE ON SCHEMA tenant_admission TO %I',r\);\s*EXECUTE format\('GRANT EXECUTE ON FUNCTION tenant_admission\.bind_provisioning_step\(uuid\) TO %I'/);
 const activation=provisioning.slice(provisioning.indexOf('CREATE FUNCTION provisioning_security.activate_tenant_attempt'),provisioning.indexOf('CREATE FUNCTION provisioning_security.maintenance_jobs'));
 assert.match(activation,/PERFORM pg_catalog\.pg_advisory_xact_lock\(\s*pg_catalog\.hashtextextended\('TENANT_ADMISSION_ACL\|'\|\|current_database\(\),0\)\);\s*EXECUTE format\('GRANT EXECUTE ON FUNCTION tenant_admission\.authorize_tenant_operation\(uuid\) TO %I'/);
 const renewal=provisioning.slice(provisioning.indexOf('CREATE FUNCTION provisioning_security.finalize_runtime_renewal'));
 assert.match(renewal,/PERFORM provisioning_security\.manage_tenant_credential\(p_job,'ACTIVATE'\);[\s\S]*?EXECUTE format\('GRANT EXECUTE ON FUNCTION tenant_admission\.authorize_tenant_operation\(uuid\) TO %I'/);
 const historyFence=read('infrastructure/postgres/17_correct_provisioning_history_fence.sql');
 assert.ok(historyFence.includes("IS DISTINCT FROM '70a70134270f638d12239956f20b6588bbcfe165717cd6c70e3f6cd9fdfe3e7d'"));
 assert.ok(historyFence.includes("c.oid=command.objid AND n.nspname=schema_name AND c.relname='flyway_schema_history'"));
 assert.doesNotMatch(historyFence,/to_regclass\(/);
 const historyKey=read('infrastructure/postgres/18_allow_exact_flyway_history_key.sql');
 assert.ok(historyKey.includes("IS DISTINCT FROM '40aadf67aa02a8eefbb74ef0b31fb79112ef9d349bec00642b0df08a3c526930'"));
 assert.ok(historyKey.includes('ADD CONSTRAINT "flyway_schema_history_pk" PRIMARY KEY ("installed_rank")'));
 assert.ok(historyKey.includes("IF TG_TAG='ALTER TABLE' THEN"));
 assert.ok(historyKey.includes("IF TG_TAG NOT IN ('CREATE TABLE','CREATE INDEX','CREATE FUNCTION','GRANT','REVOKE','CREATE TRIGGER') THEN"));
 const issuerBilling=read('infrastructure/postgres/19_allow_issuer_billing_finalization.sql');
 assert.ok(issuerBilling.includes("GRANT USAGE ON SCHEMA billing TO %I"));
 assert.ok(issuerBilling.includes("WHERE n.nspname='billing' AND has_function_privilege(issuer,p.oid,'EXECUTE'))<>2"));
 assert.ok(issuerBilling.includes("has_table_privilege(issuer,cl.oid,'INSERT')"));
 assert.doesNotMatch(issuerBilling,/GRANT (?:SELECT|INSERT|UPDATE|DELETE|ALL) ON/);
 const coverageCommand=ci.match(/node --test --experimental-test-coverage[^\n]+/)[0];
 assert.deepEqual([...coverageCommand.matchAll(/\.github\/scripts\/[a-z-]+\.test\.mjs/g)].map(m=>m[0]),[
  '.github/scripts/provision-ci-tools.test.mjs','.github/scripts/provision-gitleaks.test.mjs',
  '.github/scripts/devsecops-foundation.test.mjs','.github/scripts/tenant-authority.test.mjs',
  '.github/scripts/tenant-credential-pools.test.mjs','.github/scripts/tenant-initialization.test.mjs','.github/scripts/tenant-provisioning.test.mjs']);
 const adapter=read('Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantInitializationRepository.java');
 for(const text of ['getMaximumPoolSize()>2','getConnectionTimeout()>2000','Duration.ofSeconds(15)','transport.verify(c)','TenantMigrationManifest.verify()','getAutoCommit()','verify-full','org.postgresql.Driver.parseURL(url,p)','[REDACTED]'])assert.ok(adapter.includes(text));
 assert.doesNotMatch(adapter,/@Component|@Repository|@Service|@Scheduled/);
 assert.match(read('Backend/src/main/java/com/saaserp/erp/ErpApplication.java'),/case "provision" -> throw new IllegalStateException\(\)/);
});

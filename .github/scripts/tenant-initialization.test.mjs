import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync} from 'node:fs';
import {createHash} from 'node:crypto';
const read=p=>readFileSync(p,'utf8');
const central=read('Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql');
const capability=read('infrastructure/postgres/tenant_initialization_capabilities.sql');
test('Stage 03 manifest has an independently pinned exact file/hash/location set',()=>{
 assert.deepEqual(readdirSync('Backend/src/main/resources/db/tenant-migration/foundation'),['V1__tenant_resource_manifest.sql']);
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
 assert.deepEqual(scripts,['05_configure_tenant_security.sql','06_configure_credential_lifecycle.sql','07_configure_tenant_initialization.sql','08_configure_tenant_initialization_bridge.sql']);
 const coverageCommand=ci.match(/node --test --experimental-test-coverage[^\n]+/)[0];
 assert.deepEqual([...coverageCommand.matchAll(/\.github\/scripts\/[a-z-]+\.test\.mjs/g)].map(m=>m[0]),[
  '.github/scripts/provision-ci-tools.test.mjs','.github/scripts/provision-gitleaks.test.mjs',
  '.github/scripts/devsecops-foundation.test.mjs','.github/scripts/tenant-authority.test.mjs',
  '.github/scripts/tenant-credential-pools.test.mjs','.github/scripts/tenant-initialization.test.mjs']);
 const adapter=read('Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantInitializationRepository.java');
 for(const text of ['getMaximumPoolSize()>2','getConnectionTimeout()>2000','Duration.ofSeconds(15)','transport.verify(c)','TenantMigrationManifest.verify()','getAutoCommit()','verify-full','org.postgresql.Driver.parseURL(url,p)','[REDACTED]'])assert.ok(adapter.includes(text));
 assert.doesNotMatch(adapter,/@Component|@Repository|@Service|@Scheduled/);
 assert.match(read('Backend/src/main/java/com/saaserp/erp/ErpApplication.java'),/case "provision" -> throw new IllegalStateException\(\)/);
});

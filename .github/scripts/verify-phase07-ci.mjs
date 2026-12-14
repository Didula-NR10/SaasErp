import {existsSync,readFileSync,readdirSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawnSync} from 'node:child_process';

export function verificationArguments(scope) {
 if(scope==='launch')return ['-B','-ntp','-DexcludedGroups=phase07-expansion','verify'];
 if(scope==='expansion')return ['-B','-ntp','verify'];
 throw new Error('Expected explicit launch or expansion verification scope');
}
export function verifyScope(root,scope,environment) {
 const args=verificationArguments(scope),tagged=[];
 function visit(dir){for(const name of readdirSync(dir,{withFileTypes:true})){
  const path=join(dir,name.name);
  if(name.isDirectory())visit(path);
  else if(name.name.endsWith('.java')&&/@(?:org\.junit\.jupiter\.api\.)?Tag\s*\(\s*"phase07-expansion"\s*\)/.test(readFileSync(path,'utf8')))tagged.push(path.slice(root.length+1).replaceAll('\\','/'));
 }}
 visit(join(root,'Backend/src/test/java'));
 if(JSON.stringify(tagged.sort())!==JSON.stringify(['Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantIdleReclamationPostgresTest.java']))
  throw new Error('Only the owner-deferred TenantIdleReclamationPostgresTest may have the expansion tag');
 const expanded=existsSync(join(root,'Backend/src/main/resources/db/migration/platform/V49__bounded_physical_capacity.sql'));
 if(expanded!==(scope==='expansion'))throw new Error('Installed-source policy does not match selected CI scope');
 if(environment.HICH_TEST_BASELINE_POLICY!==(scope==='launch'?'true':'false'))throw new Error('Native fixture policy does not match selected CI scope');
 return args;
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 if(process.argv.length!==2)throw new Error('No CLI test-selection overrides are accepted');
 const root=resolve(fileURLToPath(new URL('../../',import.meta.url)));
 const args=verifyScope(root,process.env.HICH_PHASE07_CI_SCOPE,process.env);
 const result=spawnSync('mvn',args,{cwd:join(root,'Backend'),env:process.env,stdio:'inherit'});
 if(result.error||result.signal)throw new Error('Integrated Maven did not complete');
 process.exit(result.status??1);
}

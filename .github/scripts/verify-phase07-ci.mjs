import {existsSync,readFileSync,readdirSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawnSync} from 'node:child_process';
import {MAVEN_ROOT,validateMavenInstallation} from './provision-maven.mjs';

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
 if(tagged.length!==1||tagged[0]!=='Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantIdleReclamationPostgresTest.java')
  throw new Error('Only the owner-deferred TenantIdleReclamationPostgresTest may have the expansion tag');
 for(const prefix of ['', 'Backend/'])for(const config of ['maven.config','jvm.config'])
  if(existsSync(join(root,prefix+'.mvn',config)))throw new Error('Implicit Maven overrides are not accepted');
 const expanded=existsSync(join(root,'Backend/src/main/resources/db/migration/platform/V49__bounded_physical_capacity.sql'));
 if(expanded!==(scope==='expansion'))throw new Error('Installed-source policy does not match selected CI scope');
 if(environment.HICH_TEST_BASELINE_POLICY!==(scope==='launch'?'true':'false'))throw new Error('Native fixture policy does not match selected CI scope');
 return args;
}
const protectedMaven=Object.freeze({root:MAVEN_ROOT});
export function executeVerification(root,scope,environment,execute=spawnSync,installation=protectedMaven){
 const args=verifyScope(root,scope,environment);
 const executable=validateMavenInstallation(installation.root,installation.policy);
 const env={...environment,PATH:'/usr/bin:/bin',MAVEN_SKIP_RC:'1'};
 for(const name of ['MAVEN_ARGS','MAVEN_OPTS','JAVA_TOOL_OPTIONS','_JAVA_OPTIONS','JDK_JAVA_OPTIONS','BASH_ENV','ENV','LD_PRELOAD','LD_LIBRARY_PATH'])delete env[name];
 const result=execute(executable,args,{cwd:join(root,'Backend'),env,stdio:'inherit',shell:false});
 if(result.error||result.signal)throw new Error('Integrated Maven did not complete');
 return result.status??1;
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 if(process.argv.length!==2)throw new Error('No CLI test-selection overrides are accepted');
 const root=resolve(fileURLToPath(new URL('../../',import.meta.url)));
 process.exit(executeVerification(root,process.env.HICH_PHASE07_CI_SCOPE,process.env));
}

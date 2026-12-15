import './security-ci.test.mjs';
import './phase07-ci.test.mjs';
import './frontend-auth-coverage.test.mjs';
import test from 'node:test';
// Include browser-state regressions in the existing CI test/LCOV entrypoint.
import './frontend-email-validation.test.mjs';
import './frontend-storage.test.mjs';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync,mkdtempSync,writeFileSync,chmodSync,symlinkSync,mkdirSync,rmSync,existsSync,lstatSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {MAVEN_ROOT,MAVEN_VERSION,MAVEN_ARCHIVE_SHA512,verifyMavenArchive,provisionMaven,sealMavenInstallation,validateMavenInstallation as validateSealedMaven} from './provision-maven.mjs';
import {validateProtectedChain} from './provision-ci-tools.mjs';
import {validateSonarConfiguration,sonarAnalysisRequired} from './check-sonar-config.mjs';
import {historicalProofEnvironment,verifyHistoricalObjects} from './historical-exception-proof.mjs';
import {resolveDependencies,transientCentralThrottle,mavenDependencyRunner,validateMavenInstallation} from './resolve-maven-dependencies.mjs';
const read=path=>readFileSync(path,'utf8');
const workflows=['backend-ci.yml','frontend-ci.yml','security-ci.yml'];
const pins={
 'actions/checkout':'d23441a48e516b6c34aea4fa41551a30e30af803',
 'actions/setup-java':'b6effb05e454b25005698d916606bdc6ffcbf961',
 'actions/setup-node':'249970729cb0ef3589644e2896645e5dc5ba9c38',
 'actions/cache/restore':'0057852bfaa89a56745cba8c7296529d2fc39830',
 'actions/upload-artifact':'ea165f8d65b6e75b540449e92b4886f43607fa02',
 'actions/cache/save':'0057852bfaa89a56745cba8c7296529d2fc39830',
 'SonarSource/sonarqube-scan-action':'70bad232163b09d998ea0707ee80c0ec80798c16',
};
test('all and only reviewed CI workflows use independently verified immutable Actions',()=>{
 assert.deepEqual(readdirSync('.github/workflows').filter(p=>/\.ya?ml$/.test(p)).sort(),workflows);
 let total=0;
 for(const name of workflows)for(const match of read('.github/workflows/'+name).matchAll(/uses:\s*([^@\s]+)@([^\s]+)/g)){
  assert.match(match[2],/^[a-f0-9]{40}$/);assert.equal(match[2],pins[match[1]],match[1]);total++;
 }
 assert.equal(total,13);
});
test('CI remains read-only and has no production deployment or unsafe PR trigger',()=>{
 for(const name of workflows){const text=read('.github/workflows/'+name);
  assert.match(text,/permissions:\n  contents: read/);assert.match(text,/persist-credentials: false/);
  assert.match(text,/pull_request:/);assert.match(text,/workflow_dispatch:/);
  for(const branch of ['main','feat/**','fix/**','ci/**'])assert.ok(text.includes(branch));
  assert.doesNotMatch(text,/pull_request_target|repository_dispatch|workflow_run|id-token:\s*write|packages:\s*write|environment:\s*production|docker\s+push|kubectl|terraform\s+apply/);
 }
});
test('backend preserves bootstrap, clean certificates and full tests with bounded headroom',()=>{
 const text=read('.github/workflows/backend-ci.yml');
 // Preserve main's timed verify-step contract with Stage 02B's multiline secret sourcing.
 const buildStep=text.match(/- name: Build and run tests\n([\s\S]*?)(?=\n      - name:|$)/)?.[1];
 assert.ok(buildStep);assert.match(buildStep,/timeout-minutes: 20/);
 assert.ok(text.includes("name: Setup Node 22 for CI guards and LCOV"));assert.ok(text.includes("node-version: '22'"));
 assert.match(buildStep,/^\s+node \.\.\/\.github\/scripts\/verify-phase07-ci\.mjs$/m);
 assert.ok(text.includes("timeout-minutes: ${{ github.event_name == 'workflow_dispatch' && inputs.verification_scope == 'expansion' && 90 || 25 }}"));assert.ok(buildStep.includes('source "$RUNNER_TEMP/hich-migration.env"'));
 assert.ok(text.indexOf('mvn -B -ntp clean')<text.indexOf('generate-admin-test-authenticator-certificates.sh'));
 assert.ok(text.indexOf('generate-admin-test-authenticator-certificates.sh')<text.indexOf('          node ../.github/scripts/verify-phase07-ci.mjs'));
 for(const item of ['00_create_roles.sql','02_configure_hich_erp_test.sql','04_create_test_tenant_fixtures.sql','--baseline-central-v1'])assert.ok(text.includes(item));
 assert.doesNotMatch(text,/skipTests|maven\.test\.skip/);
});
test('frontend enforces locked optional dependencies, lint, build and honest test reporting',()=>{
 const text=read('.github/workflows/frontend-ci.yml');
 for(const item of ['node-version: \'22\'','Frontend/package-lock.json','npm ci --include=optional --ignore-scripts','npm run lint','npm run build','npm test','No frontend test script exists'])assert.ok(text.includes(item));
 assert.doesNotMatch(text,/continue-on-error|npm install|--no-optional|--omit=optional/);
});
test('Dependabot covers npm, Maven and Actions without ignore rules or automerge',()=>{
 const text=read('.github/dependabot.yml');
 assert.deepEqual([...text.matchAll(/package-ecosystem: (\S+)/g)].map(m=>m[1]),['npm','maven','github-actions']);
 assert.ok(text.includes('directory: /Frontend'));assert.ok(text.includes('directory: /Backend'));
 assert.equal([...text.matchAll(/interval: weekly/g)].length,3);assert.doesNotMatch(text,/ignore:|auto-merge|insecure-external-code-execution/);
});
test('Gitleaks CI uses verified protected binary and full redacted history scan',()=>{
 const text=read('.github/workflows/security-ci.yml');
 assert.match(text,/fetch-depth: 0/);assert.match(text,/sudo \/usr\/bin\/env -i \/usr\/local\/bin\/node \.github\/scripts\/provision-gitleaks\.mjs/);
 assert.match(text,/\/hich-secret-tools\/gitleaks git/);assert.match(text,/--redact/);assert.match(text,/--exit-code 1/);
 assert.doesNotMatch(text,/sudo install \/tmp\/gitleaks/);
 for(const script of ['security-ci.test.mjs','provision-ci-tools.test.mjs','provision-gitleaks.test.mjs','devsecops-foundation.test.mjs'])assert.ok(text.includes(script));
});
test('Trivy guard job independently checks out full history for immutable exception proofs',()=>{
 const text=read('.github/workflows/security-ci.yml');
 const job=text.split(/^  vulnerability-scan:\s*$/m)[1];
 assert.ok(job,'Trivy job must exist');
 const checkout=job.match(/      - name: Checkout repository\n([\s\S]*?)(?=\n      - name:)/)?.[1];
 assert.ok(checkout,'Trivy checkout must exist');
 assert.match(checkout,/^          fetch-depth: 0\s*$/m);
 assert.match(checkout,/^          persist-credentials: false\s*$/m);
});
test('Sonar reuses compiled Java, frontend source and exact existing settings with a blocking quality gate',()=>{
 const text=read('.github/workflows/backend-ci.yml');
 for(const item of ['sonar.test.inclusions=Backend/src/test/**,.github/scripts/*.test.mjs,infrastructure/phase07/isolated/test_*.py,infrastructure/phase07/isolated/check_memory_budget.py,infrastructure/phase07/isolated/coverage.py','sonar.java.binaries=Backend/target/classes','sonar.java.libraries=Backend/target/sonar-libraries/*.jar','project.settings=.sonarcloud.properties','sonar.qualitygate.wait=true','sonar.qualitygate.timeout=300'])assert.ok(text.includes(item));
 for(const property of ['sonar.scanner.autoconfig.enabled=false','sonar.sources=.','sonar.tests=Backend/src/test,.github/scripts,infrastructure/phase07/isolated'])
  assert.ok(text.split('\n').some(line=>line.trim()===`-D${property}`),`Missing exact Sonar property: ${property}`);
 assert.doesNotMatch(text,/sonar\.(?:exclusions|cpd.exclusions|coverage.exclusions)=|continue-on-error/);
 assert.ok(text.indexOf('node ../.github/scripts/verify-phase07-ci.mjs')<text.indexOf('SonarCloud and enforce quality gate'));
});
test('Sonar missing config and untrusted forks fail closed without exposing tokens',()=>{
 const good={SONAR_TRUSTED_CONTEXT:'true',SONAR_PROJECT_KEY:'hich_project',SONAR_ORGANIZATION:'hich',SONAR_TOKEN:'unit-test'};
 assert.doesNotThrow(()=>validateSonarConfiguration(good));
 for(const key of Object.keys(good))assert.throws(()=>validateSonarConfiguration({...good,[key]:''}),error=>!error.message.includes(good.SONAR_TOKEN));
 assert.throws(()=>validateSonarConfiguration({...good,SONAR_TRUSTED_CONTEXT:'false'}),/untrusted fork/);
 assert.throws(()=>validateSonarConfiguration({...good,SONAR_PROJECT_KEY:'project -Dsonar.exclusions=**'}),/invalid SONAR_PROJECT_KEY/);
});

test('Maven records forked unit and integration tests and CI requires the imported XML report',()=>{
 const pom=read('Backend/pom.xml');
 for(const value of ['<artifactId>jacoco-maven-plugin</artifactId>','<version>0.8.16</version>',
  '<goal>prepare-agent</goal>','<phase>verify</phase><goals><goal>report</goal>',
  '<forkCount>1</forkCount>','<argLine>@{jacoco.agent.argLine}'])assert.ok(pom.includes(value));
 assert.doesNotMatch(pom,/<(?:excludes|exclusions)>|<forkCount>0<\/forkCount>/);
 const workflow=read('.github/workflows/backend-ci.yml');
 assert.match(workflow,/run: test -s target\/site\/jacoco\/jacoco.xml/);
 assert.match(workflow,/-Dsonar.coverage.jacoco.xmlReportPaths=Backend\/target\/site\/jacoco\/jacoco.xml/);
});

test('approved exceptions bind only reviewed immutable synthetic or public source lines',async()=>{
 const {createHash}=await import('node:crypto');const {spawnSync}=await import('node:child_process');
 const review=JSON.parse(read('.github/gitleaks-reviewed-findings.json'));
 assert.equal(review.findings.length,31);
 const proof=historicalProofEnvironment();
 try {for(const f of review.findings){
  const [commit,path,rule,line]=f.fingerprint.split(':');assert.equal(rule,'generic-api-key');assert.equal(path,f.file);assert.equal(Number(line),f.line);
  assert.match(commit,/^[a-f0-9]{40}$/);assert.match(f.lineSha256,/^[a-f0-9]{64}$/);
  if(f.approvalReference==='phase07-ci-stabilization-source-digest'){
   assert.equal(f.fingerprint,'1fe42764d9a21ba2f3ceecaf348c8045466f1b6c:.github/scripts/tenant-provisioning.test.mjs:generic-api-key:171');
   assert.equal(f.lineSha256,'e424a607b43c3a30f1b4397af8f3098d170ebcf52a0070812a63cd1ed6597fac');
  } else assert.ok(path.startsWith('Backend/src/test/')||['docs/security/phase04-authentication-foundation.md','docs/security/security-acceptance-criteria.md'].includes(path));
  const result=spawnSync('git',['show',commit+':'+path],{encoding:'utf8',maxBuffer:4*1024*1024,env:proof.env});assert.equal(result.status,0,'Full Git history and verified historical proofs are required to verify exceptions');
  const source=result.stdout.split('\n')[f.line-1];assert.equal(createHash('sha256').update(source).digest('hex'),f.lineSha256);
  if(f.approvalReference==='phase07-ci-stabilization-source-digest'){
   assert.equal(f.classification,'cryptographic source fingerprint, not an authentication credential');
   const sql=spawnSync('git',['show',commit+':infrastructure/postgres/tenant_credential_capabilities.sql'],{env:proof.env,encoding:'utf8'});assert.equal(sql.status,0);
   const body=sql.stdout.match(/AS \$credential\$([\s\S]*?)\$credential\$/)?.[1];assert.ok(body);
   const digest=createHash('sha256').update(body).digest('hex');
   assert.ok(result.stdout.split('\n')[f.line].includes(digest),'SQL digest provenance differs; source withheld');
   assert.deepEqual(review.phase07DigestApproval.fingerprints,[f.fingerprint]);
  } else if(f.classification.startsWith('public idempotency'))assert.ok(/^\s*\.header\("Idempotency-Key",/.test(source),'Idempotency classification failed; source withheld');
  else if(f.classification.startsWith('explicit synthetic'))assert.ok(/synthetic|stage0|test|example|fixture|placeholder/i.test(source),'Synthetic classification failed; source withheld');
  else {
   assert.equal(f.classification,'identical to existing owner-reviewed documentation example');
   const known=spawnSync('git',['show','c37dab57a60697d5a2c32065200481cbafec813e:'+path],{encoding:'utf8',maxBuffer:4*1024*1024,env:proof.env});assert.equal(known.status,0);
   assert.equal(createHash('sha256').update(known.stdout.split('\n')[f.line-1]).digest('hex'),f.lineSha256);
  }
 }} finally {proof.cleanup();}
});

test('historical proof archive fails closed on corruption',()=>{
 const bytes=readFileSync('.github/historical-exception-objects.json');
 assert.equal(verifyHistoricalObjects(bytes).length,48);
 const changed=Buffer.from(bytes);changed[changed.length-2]^=1;
 assert.throws(()=>verifyHistoricalObjects(changed),/checksum mismatch/);
});

test('Sonar Free-plan scope retains main and PR gates and skips only unsupported branch analysis',()=>{
 for(const event of ['push','workflow_dispatch']) {
  assert.equal(sonarAnalysisRequired({GITHUB_EVENT_NAME:event,GITHUB_REF:'refs/heads/main'}),true);
  for(const branch of ['feat/example','fix/example','ci/example'])assert.equal(sonarAnalysisRequired({GITHUB_EVENT_NAME:event,GITHUB_REF:'refs/heads/'+branch}),false);
 }
 assert.equal(sonarAnalysisRequired({GITHUB_EVENT_NAME:'pull_request',GITHUB_REF:'refs/pull/1/merge',GITHUB_BASE_REF:'main'}),true);
 assert.throws(()=>sonarAnalysisRequired({GITHUB_EVENT_NAME:'pull_request',GITHUB_BASE_REF:'other'}),/Unsupported/);
 assert.throws(()=>sonarAnalysisRequired({GITHUB_EVENT_NAME:'pull_request_target',GITHUB_BASE_REF:'main'}),/Unsupported/);
 const workflow=read('.github/workflows/backend-ci.yml');
 assert.equal([...workflow.matchAll(/if: \$\{\{ steps.sonar-scope.outputs.required == 'true' \}\}/g)].length,3);
 assert.match(workflow,/id: sonar-scope\n        run: node .*check-sonar-config.mjs --scope/);
 assert.match(read('.github/scripts/check-sonar-config.mjs'),/analysis SKIPPED.*not a successful analysis or quality gate/);
});

test('Maven retries only explicit Central throttling and never integrity or authentication failures',()=>{
 const throttle={status:1,stdout:'repo.maven.apache.org returned status code: 429 Too Many Requests'};
 assert.equal(transientCentralThrottle(throttle),true);
 for(const output of ['repo.maven.apache.org returned status code: 503','other.example returned status code: 429',
  'repo.maven.apache.org HTTP 429; checksum validation failed','repo.maven.apache.org HTTP 429; 401 Unauthorized',
  'repo.maven.apache.org HTTP 429; PKIX validation failed'])assert.equal(transientCentralThrottle({status:1,stdout:output}),false);
 assert.equal(transientCentralThrottle({...throttle,status:0}),false);
 assert.equal(transientCentralThrottle({...throttle,signal:'SIGTERM'}),false);
 assert.equal(transientCentralThrottle({...throttle,error:new Error('spawn failed')}),false);
});
test('Maven retry is bounded with fixed backoff, cached first attempt and strict checksums',async()=>{
 const calls=[],delays=[];
 await resolveDependencies({run:args=>{calls.push(args);return calls.length<3?{status:1,stderr:'https://repo.maven.apache.org HTTP 429 Too Many Requests'}:{status:0};},wait:async delay=>delays.push(delay)});
 assert.equal(calls.length,3);assert.deepEqual(delays,[10000,30000]);
 assert.deepEqual(calls,[['-B','-ntp','-C','dependency:resolve'],['-B','-ntp','-C','-U','dependency:resolve'],['-B','-ntp','-C','-U','dependency:resolve']]);
});
test('Maven throttle exhaustion and permanent failures stop the scan prerequisite',async()=>{
 let calls=0;const delays=[];
 await assert.rejects(resolveDependencies({run:()=>{calls++;return{status:1,stdout:'repo.maven.apache.org status: 429'};},wait:async d=>delays.push(d)}),/cannot proceed/);
 assert.equal(calls,3);assert.deepEqual(delays,[10000,30000]);
 calls=0;
 await assert.rejects(resolveDependencies({run:()=>{calls++;return{status:1,stdout:'Checksum validation failed'};},wait:async()=>assert.fail('Permanent errors must not sleep')}),/cannot proceed/);
 assert.equal(calls,1);
});
test('CI retains Maven cache and bounded prerequisite retry and imports genuine Node coverage',()=>{
 const security=read('.github/workflows/security-ci.yml');
 assert.match(security,/cache: maven/);
 assert.match(security,/id: provision-maven\n        if: \$\{\{ steps\.provision-tools\.outcome == 'success' \}\}/);
 assert.ok(security.includes('/usr/bin/sudo /usr/bin/env -i /usr/local/bin/node .github/scripts/provision-maven.mjs'));
 assert.ok(security.indexOf('id: provision-maven')<security.indexOf('name: Verify packaged scan security guards'));
 assert.ok(security.includes("id: resolve-dependencies\n        if: ${{ steps.provision-tools.outcome == 'success' && steps.provision-maven.outcome == 'success' }}"));

 const resolverStep=security.match(/      - name: Resolve Maven dependencies\n[\s\S]*?(?=\n      # Cache only databases)/)?.[0];
 assert.ok(resolverStep,'Maven dependency prerequisite must exist');
 assert.match(resolverStep,/timeout-minutes: 8\n        working-directory: Backend\n        run: \|/);
 assert.ok(resolverStep.includes('          set -euo pipefail\n'
  +'          node ../.github/scripts/resolve-maven-dependencies.mjs'));
 assert.doesNotMatch(resolverStep,/continue-on-error|\|\| true|command -v|CI_MAVEN_EXECUTABLE/);
 const backend=read('.github/workflows/backend-ci.yml');
 for(const value of ['--experimental-test-coverage','--test-reporter=lcov','--test-reporter-destination=Backend/target/site/node/lcov.info',
  '-Dsonar.javascript.lcov.reportPaths=Backend/target/site/node/lcov.info','-Dsonar.junit.reportPaths=Backend/target/surefire-reports'])assert.ok(backend.includes(value));
 assert.doesNotMatch(backend,/--test-coverage-exclude|continue-on-error/);
});


function mavenFixture(t) {
 const anchor=mkdtempSync(join(tmpdir(),'maven-security-'));
 t.after(()=>rmSync(anchor,{recursive:true,force:true}));
 const root=join(anchor,'hich-maven-tools'),home=join(anchor,'home'),javaHome=join(anchor,'jdk');
 for(const path of [home,join(javaHome,'bin'),...['bin','boot','lib','conf'].map(p=>join(root,p))])mkdirSync(path,{recursive:true,mode:0o755});
 for(const path of [join(root,'bin/mvn'),join(javaHome,'bin/java')])writeFileSync(path,'fixture; never executed',{mode:0o755});
 for(const path of ['bin/m2.conf','boot/launcher.jar','lib/core.jar','conf/settings.xml'])writeFileSync(join(root,path),'fixture',{mode:0o644});
 const policy={anchor,owner:process.getuid()};
 sealMavenInstallation(root,policy);
 return {root,home,javaHome,policy};
}

test('Maven validation accepts only a complete sealed installation',t=>{
 const f=mavenFixture(t);
 assert.equal(validateMavenInstallation(f),join(f.root,'bin/mvn'));
 rmSync(join(f.root,'installation.json'));
 assert.throws(()=>validateMavenInstallation(f),/ENOENT/);
});

test('Maven validation rejects writable ancestors, installation directories and library files',t=>{
 for(const relativePath of ['', 'hich-maven-tools', 'hich-maven-tools/bin', 'hich-maven-tools/lib/core.jar']) {
  const f=mavenFixture(t),path=join(f.policy.anchor,relativePath);
  chmodSync(path,0o777);
  assert.throws(()=>validateMavenInstallation(f),/writ(?:e|able)|permissions/i);
 }
});

test('Maven ownership checks reject a different owner without normalizing permissions',t=>{
 const f=mavenFixture(t);
 assert.throws(()=>validateMavenInstallation({...f,policy:{...f.policy,owner:process.getuid()+1}}),/expected UID/);
});

test('Maven executable validation rejects missing, empty, nonexecutable and linked targets',t=>{
 for(const mutation of ['missing','empty','nonexecutable','directory','symlink']) {
  const f=mavenFixture(t),path=join(f.root,'bin/mvn');
  if(mutation==='missing')rmSync(path);
  if(mutation==='empty')writeFileSync(path,'');
  if(mutation==='nonexecutable')chmodSync(path,0o644);
  if(mutation==='directory'){rmSync(path);mkdirSync(path);}
  if(mutation==='symlink'){rmSync(path);symlinkSync(join(f.root,'bin/m2.conf'),path);}
  assert.throws(()=>validateMavenInstallation(f),/ENOENT|nonempty regular executable|execute permission|Writable Maven installation entry|Unexpected Maven installation entry type/);
 }
});

test('Maven distribution rejects symlinked libraries and incomplete configuration',t=>{
 for(const mutation of ['link','missing-conf']) {
  const f=mavenFixture(t);
  if(mutation==='link')symlinkSync(join(f.root,'lib/core.jar'),join(f.root,'lib/alias.jar'));
  else rmSync(join(f.root,'bin/m2.conf'));
  assert.throws(()=>validateMavenInstallation(f),/Writable Maven installation entry|Unexpected Maven installation entry type|ENOENT/);
 }
});

test('Maven runner allowlists environment, protects Java and retains the account cache home',t=>{
 const f=mavenFixture(t),calls=[];
 const injected={CI_MAVEN_EXECUTABLE:'/attacker/mvn',HOME:'/attacker/home',JAVA_HOME:'/attacker/jdk',
  PATH:'/attacker/bin',MAVEN_OPTS:'-javaagent:/attacker.jar',MAVEN_ARGS:'-DskipTests',MAVEN_SKIP_RC:'',
  JAVA_TOOL_OPTIONS:'-javaagent:/attacker.jar',JDK_JAVA_OPTIONS:'-javaagent:/attacker.jar',
  LD_PRELOAD:'/attacker.so',BASH_ENV:'/attacker/rc',NODE_OPTIONS:'--inspect',SECRET_TOKEN:'synthetic'};
 const previous=Object.fromEntries(Object.keys(injected).map(key=>[key,process.env[key]]));
 try {
  Object.assign(process.env,injected);
  const runner=mavenDependencyRunner((file,args,options)=>{calls.push({file,args,options});return {status:0};},f);
  const args=['-B','-ntp','-C','dependency:resolve'];
  assert.deepEqual(runner(args),{status:0});
  assert.deepEqual(calls,[{file:join(f.root,'bin/mvn'),args,options:{encoding:'utf8',maxBuffer:8*1024*1024,
   shell:false,env:{HOME:f.home,JAVA_HOME:f.javaHome,PATH:'/usr/bin:/bin',LANG:'C.UTF-8',LC_ALL:'C.UTF-8',MAVEN_SKIP_RC:'1'}}}]);
 } finally {for(const [key,value] of Object.entries(previous)){if(value===undefined)delete process.env[key];else process.env[key]=value;}}
 chmodSync(join(f.javaHome,'bin/java'),0o777);
 assert.throws(()=>mavenDependencyRunner(()=>assert.fail('Must not execute'),f),/write permissions/);
});

test('Maven runner rejects unsafe cache home and fails before any execution',t=>{
 const f=mavenFixture(t);chmodSync(f.home,0o777);
 assert.throws(()=>mavenDependencyRunner(()=>assert.fail('Must not execute'),f),/Unsafe Maven account home/);
});

test('Maven reported success cannot hide a spawn error or signal',async()=>{
 for(const result of [{status:0,error:new Error('spawn failed')},{status:0,signal:'SIGTERM'}]) {
  await assert.rejects(resolveDependencies({run:()=>result,wait:()=>assert.fail('Must not retry')}),/cannot proceed/);
 }
});

function fixture(t){
 const anchor=mkdtempSync(join(tmpdir(),'maven-permission-'));
 t.after(()=>rmSync(anchor,{recursive:true,force:true}));
 return {anchor,root:join(anchor,'hich-maven-tools'),policy:{anchor,owner:process.getuid()}};
}
function install(f){
 for(const name of ['bin','boot','lib','conf'])mkdirSync(join(f.root,name),{recursive:true,mode:0o755});
 writeFileSync(join(f.root,'bin/mvn'),'fixture; never executed',{mode:0o755});
 for(const name of ['bin/m2.conf','boot/launcher.jar','lib/core.jar','conf/settings.xml'])writeFileSync(join(f.root,name),'fixture',{mode:0o644});
 return sealMavenInstallation(f.root,f.policy);
}
test('Maven independent release identity and protected root are exact reviewed constants',()=>{
 assert.equal(MAVEN_ROOT,'/hich-maven-tools');assert.equal(MAVEN_VERSION,'3.10.2');
 assert.equal(MAVEN_ARCHIVE_SHA512,'57d2db6b37e7582119137ade544557bba741b29e62109ef81539a2bdfd6d0e641fdd5d8edb014af1816d0510deac6fac8f347433b3a1aa36316ba85aa77b8119');
 assert.throws(()=>verifyMavenArchive(Buffer.from('corrupt archive')),/independently pinned SHA-512/);
});
test('previously failing writable usr/share stays writable while the separate protected Maven validates',t=>{
 const f=fixture(t),share=join(f.anchor,'usr/share');mkdirSync(share,{recursive:true});chmodSync(share,0o777);
 assert.throws(()=>validateProtectedChain(share,f.policy),/unsafe ownership or write permissions/);
 assert.equal(install(f),join(f.root,'bin/mvn'));
 assert.equal(validateSealedMaven(f.root,f.policy),join(f.root,'bin/mvn'));
 assert.equal(lstatSync(share).mode&0o777,0o777);
});
test('corrupt Maven archive fails before extraction and leaves no installation',t=>{
 const f=fixture(t);
 assert.throws(()=>provisionMaven(f.root,f.policy,path=>writeFileSync(path,'corrupt archive')),/SHA-512/);
 assert.equal(existsSync(f.root),false);assert.deepEqual(readdirSync(f.anchor),[]);
});
test('Maven provisioning rejects writable parents and existing or symlink destinations',t=>{
 const f=fixture(t);
 chmodSync(f.anchor,0o777);assert.throws(()=>provisionMaven(f.root,f.policy),/write permissions/);chmodSync(f.anchor,0o700);
 symlinkSync(join(f.anchor,'missing'),f.root);assert.throws(()=>provisionMaven(f.root,f.policy),/refusing replacement/);rmSync(f.root);
 install(f);assert.throws(()=>provisionMaven(f.root,f.policy),/refusing replacement/);
});
test('protected Maven rejects library substitution, added files and manifest identity changes',t=>{
 for(const mutation of ['digest','added','identity']){
  const f=fixture(t);install(f);
  if(mutation==='digest')writeFileSync(join(f.root,'lib/core.jar'),'substituted');
  if(mutation==='added')writeFileSync(join(f.root,'lib/additional.jar'),'unexpected');
  if(mutation==='identity')writeFileSync(join(f.root,'installation.json'),'{}');
  assert.throws(()=>validateSealedMaven(f.root,f.policy),/digest changed|file set changed|installation identity/);
 }
});

test('central migration secrets stay out of ordinary step exports and web container mounts',()=>{
 const text=read('.github/workflows/backend-ci.yml');
 const exports=text.match(/\{\n([\s\S]*?)\} >> "\$GITHUB_ENV"/)?.[1];
 assert.ok(exports);assert.doesNotMatch(exports,/MIGRATION_PASSWORD/);
 assert.match(exports,/DB_RUNTIME_PASSWORD/);assert.match(exports,/TEST_DB_RUNTIME_PASSWORD/);
 assert.match(text,/umask 077/);assert.match(text,/run-central-migrations\.sh/);
 assert.match(text,/verify-execution-boundary\.sh/);assert.match(text,/if: always\(\)/);
 const compose=read('compose.yml').replaceAll('\r','');
 const web=compose.split('  web-runtime:')[1]?.split('  central-migration:')[0];
 assert.ok(web);assert.match(web,/user: "10001:10001"/);
 assert.match(web,/read_only: true/);assert.match(web,/no-new-privileges:true/);
 assert.doesNotMatch(web,/MIGRATION|docker\.sock|env_file|\.:\/workspace|\.env/);
 assert.match(web,/erp-0\.0\.1-SNAPSHOT\.jar:\/app\/erp\.jar:ro/);
 const migration=compose.split('  central-migration:')[1]?.split('# POSTGRESQL DATABASE')[0];
 assert.ok(migration);assert.doesNotMatch(migration,/RUNTIME_PASSWORD|docker\.sock|env_file|\.:\/workspace/);
});


test('all 35 Gitleaks exceptions have an explicit reviewed approval mechanism',async()=>{
 const {createHash}=await import('node:crypto');const {spawnSync}=await import('node:child_process');
 const review=JSON.parse(read('.github/gitleaks-reviewed-findings.json'));
 const originalDocumentation=[
  ['f8732921a9b1127064990557c2eb407c9efbc901:docs/security/phase04-authentication-foundation.md:generic-api-key:107','aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f'],
  ['f8732921a9b1127064990557c2eb407c9efbc901:docs/security/security-acceptance-criteria.md:generic-api-key:191','af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad'],
  ['c37dab57a60697d5a2c32065200481cbafec813e:docs/security/phase04-authentication-foundation.md:generic-api-key:107','aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f'],
  ['c37dab57a60697d5a2c32065200481cbafec813e:docs/security/security-acceptance-criteria.md:generic-api-key:191','af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad'],
 ];
 assert.equal(review.findings.length,31);
 const mechanisms=[...originalDocumentation.map(([fingerprint])=>fingerprint),...review.findings.map(f=>f.fingerprint)];
 assert.equal(mechanisms.length,35);assert.equal(new Set(mechanisms).size,35);
 assert.deepEqual(mechanisms.sort(),read('.gitleaksignore').trim().split('\n').sort());
 assert.equal(review.postSquashApproval.id,'main-ci-recovery-task01-post-squash');
 assert.equal(review.postSquashApproval.commit,'414ec640936e187b62f94078392911fb755500ce');
 assert.equal(review.postSquashApproval.fingerprints.length,9);
 const postSquash=review.findings.filter(f=>f.approvalReference==='main-ci-recovery-task01-post-squash');
 assert.equal(postSquash.length,9);
 assert.deepEqual(postSquash.map(f=>f.fingerprint).sort(),[...review.postSquashApproval.fingerprints].sort());
 assert.ok(postSquash.every(f=>f.fingerprint.startsWith('414ec640936e187b62f94078392911fb755500ce:')));
 assert.equal(postSquash.filter(f=>f.classification==='explicit synthetic/test literal').length,6);
 assert.equal(postSquash.filter(f=>f.classification==='public idempotency identifier, not an authentication credential').length,3);
 assert.equal(review.findings.filter(f=>!f.approvalReference).length,21);
 const proof=historicalProofEnvironment();
 try {for(const [fingerprint,sha] of originalDocumentation){
  const [commit,path,,line]=fingerprint.split(':');
  const result=spawnSync('git',['show',commit+':'+path],{env:proof.env,encoding:'utf8',maxBuffer:4*1024*1024});
  assert.equal(result.status,0,'Original documentation proof missing; source withheld');
  assert.equal(createHash('sha256').update(result.stdout.split('\n')[Number(line)-1]).digest('hex'),sha);
 }}finally{proof.cleanup();}
});

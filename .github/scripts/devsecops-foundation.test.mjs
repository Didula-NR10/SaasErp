import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync} from 'node:fs';
import {validateSonarConfiguration,sonarAnalysisRequired} from './check-sonar-config.mjs';
import {historicalProofEnvironment,verifyHistoricalObjects} from './historical-exception-proof.mjs';
const read=path=>readFileSync(path,'utf8');
const workflows=['backend-ci.yml','frontend-ci.yml','security-ci.yml'];
const pins={
 'actions/checkout':'d23441a48e516b6c34aea4fa41551a30e30af803',
 'actions/setup-java':'b6effb05e454b25005698d916606bdc6ffcbf961',
 'actions/setup-node':'249970729cb0ef3589644e2896645e5dc5ba9c38',
 'actions/cache/restore':'0057852bfaa89a56745cba8c7296529d2fc39830',
 'actions/cache/save':'0057852bfaa89a56745cba8c7296529d2fc39830',
 'SonarSource/sonarqube-scan-action':'70bad232163b09d998ea0707ee80c0ec80798c16',
};
test('all and only reviewed CI workflows use independently verified immutable Actions',()=>{
 assert.deepEqual(readdirSync('.github/workflows').filter(p=>/\.ya?ml$/.test(p)).sort(),workflows);
 let total=0;
 for(const name of workflows)for(const match of read('.github/workflows/'+name).matchAll(/uses:\s*([^@\s]+)@([^\s]+)/g)){
  assert.match(match[2],/^[a-f0-9]{40}$/);assert.equal(match[2],pins[match[1]],match[1]);total++;
 }
 assert.equal(total,10);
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
 assert.match(text,/timeout-minutes: 25/);assert.match(text,/Build and run tests\n        timeout-minutes: 20\n        run: mvn -B -ntp verify/);
 assert.ok(text.indexOf('mvn -B -ntp clean')<text.indexOf('generate-admin-test-authenticator-certificates.sh'));
 assert.ok(text.indexOf('generate-admin-test-authenticator-certificates.sh')<text.indexOf('run: mvn -B -ntp verify'));
 for(const item of ['00_create_roles.sql','02_configure_hich_erp_test.sql','04_create_test_tenant_fixtures.sql','--baseline-central-v1'])assert.ok(text.includes(item));
 assert.doesNotMatch(text,/skipTests|maven\.test\.skip/);
});
test('frontend enforces locked optional dependencies, lint, build and honest test reporting',()=>{
 const text=read('.github/workflows/frontend-ci.yml');
 for(const item of ['node-version: \'22\'','Frontend/package-lock.json','npm ci --include=optional','npm run lint','npm run build','npm test','No frontend test script exists'])assert.ok(text.includes(item));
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
 for(const item of ['sonar.sources=Backend/src/main,Frontend/src','sonar.java.binaries=Backend/target/classes','sonar.java.libraries=Backend/target/sonar-libraries/*.jar','project.settings=.sonarcloud.properties','sonar.qualitygate.wait=true','sonar.qualitygate.timeout=300'])assert.ok(text.includes(item));
 assert.doesNotMatch(text,/sonar\.(?:exclusions|cpd.exclusions|coverage.exclusions)=|continue-on-error/);
 assert.ok(text.indexOf('mvn -B -ntp verify')<text.indexOf('SonarCloud and enforce quality gate'));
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
 assert.equal(review.findings.length,21);
 const proof=historicalProofEnvironment();
 try {for(const f of review.findings){
  const [commit,path,rule,line]=f.fingerprint.split(':');assert.equal(rule,'generic-api-key');assert.equal(path,f.file);assert.equal(Number(line),f.line);
  assert.match(commit,/^[a-f0-9]{40}$/);assert.match(f.lineSha256,/^[a-f0-9]{64}$/);
  assert.ok(path.startsWith('Backend/src/test/')||['docs/security/phase04-authentication-foundation.md','docs/security/security-acceptance-criteria.md'].includes(path));
  const result=spawnSync('git',['show',commit+':'+path],{encoding:'utf8',maxBuffer:4*1024*1024,env:proof.env});assert.equal(result.status,0,'Full Git history and verified historical proofs are required to verify exceptions');
  const source=result.stdout.split('\n')[f.line-1];assert.equal(createHash('sha256').update(source).digest('hex'),f.lineSha256);
  if(f.classification.startsWith('public idempotency'))assert.ok(/^\s*\.header\("Idempotency-Key",/.test(source),'Idempotency classification failed; source withheld');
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

import test, {before, after} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,mkdirSync,writeFileSync,readFileSync,copyFileSync,chmodSync,symlinkSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {spawnSync} from 'node:child_process';
const root=mkdtempSync(join(tmpdir(),'boundary-regression-'));
const jdk=process.env.JAVA_HOME;
const verifier=resolve('scripts/verify-execution-boundary.sh');
const launcher=resolve('scripts/launch-restricted-web.sh');
function command(executable,args,options={}){const result=spawnSync(executable,args,{encoding:'utf8',timeout:90000,...options});assert.equal(result.status,0,result.stderr);return result;}
before(()=>{
 chmodSync(root,0o755);
 mkdirSync(join(root,'bin'));
 symlinkSync(jdk,join(root,'image-default-jdk'));
 // Model PAM replacing JAVA_HOME even when sudo was asked to preserve it.
 writeFileSync(join(root,'bin/sudo'),`#!/usr/bin/env bash
set -euo pipefail
if [[ "\${3:-}" == bash && "\${4:-}" == */scripts/launch-restricted-web.sh ]]; then
 exec /usr/bin/sudo "$1" "$2" env JAVA_HOME="\${HOSTED_DEFAULT_JAVA_HOME:?}" "\${@:3}"
fi
exec /usr/bin/sudo "$@"
`,{mode:0o755});
 mkdirSync(join(root,'classes'));
 writeFileSync(join(root,'BoundaryFixture.java'),`public class BoundaryFixture {
 public static void main(String[] args) throws Exception {
  if (!"web".equals(System.getenv("HICH_EXECUTION_MODE")) || args.length!=0) {
   System.err.println("Execution rejected or failed; privileged diagnostics suppressed");System.exit(1);
  }
  var leak=BoundaryFixture.class.getResourceAsStream("/leak.txt");
  if(leak!=null)try(leak){System.out.print(new String(leak.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  System.out.println("Started ErpApplication");Thread.sleep(60000);
 }
}`);
 command(join(jdk,'bin/javac'),['-d',join(root,'classes'),join(root,'BoundaryFixture.java')]);
 command(join(jdk,'bin/jar'),['--create','--file',join(root,'fixture.jar'),'--main-class','BoundaryFixture','-C',join(root,'classes'),'.']);
});
after(()=>rmSync(root,{recursive:true,force:true}));
function run({blockedJdk=false,leak=false,scopedRedis=false}={}){
 const dir=mkdtempSync(join(root,'case-'));mkdirSync(join(dir,'Backend/target'),{recursive:true});mkdirSync(join(dir,'scripts'));
 copyFileSync(launcher,join(dir,'scripts/launch-restricted-web.sh'));
 const artifact=join(dir,'Backend/target/erp-0.0.1-SNAPSHOT.jar');copyFileSync(join(root,'fixture.jar'),artifact);
 const canary='synthetic-migration-canary';
 if(leak){writeFileSync(join(dir,'leak.txt'),canary+'\n');command(join(jdk,'bin/jar'),['--update','--file',artifact,'-C',dir,'leak.txt']);}
 let selected=jdk;
 if(blockedJdk){const parent=join(dir,'private-jdk');mkdirSync(parent,{mode:0o700});symlinkSync(jdk,join(parent,'jdk'));selected=join(parent,'jdk');}
 const env={PATH:join(root,'bin')+':'+process.env.PATH,JAVA_HOME:selected,HOSTED_DEFAULT_JAVA_HOME:join(root,'image-default-jdk'),DB_MIGRATION_PASSWORD:canary};
 if(scopedRedis){
  const runtime=join(dir,'redis-runtime');mkdirSync(runtime,{mode:0o700});
  for(const name of ['auth.properties','limiter.properties','session-keyring.properties'])writeFileSync(join(runtime,name),'fixture=true\n',{mode:0o600});
  const ca=join(dir,'public-ca.crt');writeFileSync(ca,'public-fixture\n');
  Object.assign(env,{REDIS_RUNTIME_DIRECTORY:runtime,REDIS_CA_FILE:ca,SESSION_KEYRING_FILE:join(runtime,'session-keyring.properties')});
 }
 const start=Date.now();const result=spawnSync('bash',[verifier],{cwd:join(dir,'Backend'),env,encoding:'utf8',timeout:90000});
 assert.ok(!result.stdout.includes(canary)&&!result.stderr.includes(canary),'Canary leaked to verifier diagnostics');
 return {...result,elapsed:Date.now()-start};
}
test('hosted default JDK cannot replace selected JDK; real nobody process checks and shutdown pass',()=>{
 const result=run();assert.equal(result.status,0,result.stderr);assert.match(result.stdout,/PASS: separate uid/);assert.ok(result.elapsed<30000,'Fixture sleeps 60s: prompt exit proves actual child termination');
});
test('restricted JDK parent traversal denial fails closed with a named diagnostic',()=>{
 const result=run({blockedJdk:true});assert.notEqual(result.status,0);assert.match(result.stderr,/check=selected-jdk-access/);
});
test('credential canary in private web log fails without exposing it in diagnostics',()=>{
 const result=run({leak:true});assert.notEqual(result.status,0);assert.match(result.stderr,/check=credential-log-denial/);assert.ok(result.elapsed<30000);
});

test('private nobody-owned Redis delivery is cleaned without loosening its permissions',()=>{
 const result=run({scopedRedis:true});assert.equal(result.status,0,result.stderr);assert.match(result.stdout,/PASS: separate uid/);
});

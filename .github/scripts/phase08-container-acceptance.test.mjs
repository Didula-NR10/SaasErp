import test from 'node:test';
import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import {join,resolve} from 'node:path';
import {tmpdir} from 'node:os';
import {spawnSync} from 'node:child_process';
function fixture(run){
 const root=fs.mkdtempSync(join(tmpdir(),'phase08-container-'));
 try{
  fs.mkdirSync(join(root,'bin'));
  // BusyBox-compatible argv contract, using cached GNU applets only as the executor.
  // This is a targeted compatibility stub, not a claim of executing real Alpine.
  fs.writeFileSync(join(root,'bin/mktemp'),'#!/bin/sh\ncase "$1" in *XXXXXX) exec /usr/bin/mktemp "$@";; *) echo "template must end in XXXXXX" >&2; exit 64;; esac\n',{mode:0o700});
  fs.writeFileSync(join(root,'bin/dirname'),'#!/bin/sh\n[ "$#" = 1 ] && [ "$1" != -- ] || exit 64\nexec /usr/bin/dirname "$1"\n',{mode:0o700});
  fs.writeFileSync(join(root,'bin/id'),'#!/bin/sh\nprintf "%s\\n" postgres\n',{mode:0o700});
  fs.writeFileSync(join(root,'job.sh'),fs.readFileSync('infrastructure/phase08/native/postgres-acceptance.sh','utf8').replace('receipt=/tmp/phase08-stage02-evidence','receipt='+root+'/evidence'));
  fs.writeFileSync(join(root,'repair.sql'),'BEGIN;\nSELECT 1;\nCOMMIT;\n');
  fs.writeFileSync(join(root,'state.json'),JSON.stringify({repaired:false,applied:0,trial:false}));
  fs.writeFileSync(join(root,'bin/psql'),`#!/usr/bin/env node
const fs=require('fs'),root=process.env.MOCK_ROOT,p=root+'/state.json',s=JSON.parse(fs.readFileSync(p)),args=process.argv.slice(2);
fs.appendFileSync(root+'/calls.jsonl',JSON.stringify(args)+'\\n');
const file=args[args.indexOf('-f')+1],fault=process.env.MOCK_FAULT;
if(!args.includes('--dbname=hich_erp_test')||!args.includes('ON_ERROR_STOP=1'))process.exit(89);
if(file==='recovery-preflight.sql')process.exit(0);
if(file==='stabilization-preflight.sql'){if(args.includes('required_state=stabilized')&&!s.repaired)process.exit(90);console.log('known\\n'+(s.repaired?'stabilized':'pending'));}
else if(file==='authority-fingerprint.sql')console.log(((fault==='authority'||fault==='known-transition')&&s.repaired&&!args.includes('required_state=predecessor')?'c':'a').repeat(64));
else if(file==='body-fingerprint.sql')console.log((fault==='rollback'&&s.trial?'d':s.repaired&&!args.includes('required_state=predecessor')?'c':'b').repeat(64));
else if(file==='trial.sql'){s.trial=true;if(!fs.readFileSync(root+'/trial.sql','utf8').endsWith('ROLLBACK;\\n'))process.exit(91);}
else if(file==='repair.sql'){if(fault==='sql')process.exit(73);s.repaired=true;s.applied++;}
else process.exit(92);
fs.writeFileSync(p,JSON.stringify(s));
`,{mode:0o700});
  const env={...process.env,PATH:join(root,'bin')+':'+process.env.PATH,MOCK_ROOT:root};
  const exec=(mode,fault='')=>spawnSync('bash',[join(root,'job.sh'),mode],{env:{...env,MOCK_FAULT:fault},encoding:'utf8'});
  run({root,exec,state:()=>JSON.parse(fs.readFileSync(join(root,'state.json')))});
 }finally{fs.rmSync(root,{recursive:true,force:true});}
}
test('container repair rehearses full rollback, installs once, reuses success and checks postflight',()=>fixture(({root,exec,state})=>{
 assert.equal(exec('--scope').status,0);
 let run=exec('--repair');assert.equal(run.status,0,run.stderr+run.stdout);assert.equal(state().applied,1);
 assert.equal(exec('--repair').status,0);assert.equal(state().applied,1);
 assert.equal(exec('--postflight').status,0);
 assert.equal(fs.statSync(join(root,'evidence/authority.sha256')).mode&0o777,0o600);
}));
test('rollback drift prevents installation',()=>fixture(({exec,state})=>{
 assert.notEqual(exec('--repair','rollback').status,0);assert.equal(state().applied,0);assert.equal(state().trial,true);
}));
test('authority drift prevents success and subsequent acceptance',()=>fixture(({exec,state})=>{
 assert.notEqual(exec('--repair','authority').status,0);assert.equal(state().repaired,true);
 assert.notEqual(exec('--postflight','authority').status,0);
}));
test('SQL exit73 propagates and private diagnostic survives',()=>fixture(({exec,root})=>{
 const run=exec('--repair','sql');assert.equal(run.status,73);assert.match(run.stdout,/exit=73/);
 assert.ok(fs.readdirSync(join(root,'evidence')).some(n=>/^privileged\.log\.[A-Za-z0-9]{6}$/.test(n)));
}));
test('native receipt validator refuses missing cases, wrong bundle and incomplete cleanup',()=>{
 const root=fs.mkdtempSync(join(tmpdir(),'phase08-receipt-'));
 try{
  const dir=join(root,'Backend/target/phase08-native');fs.mkdirSync(dir,{recursive:true});
  const helper=join(root,'workspace-transport.cjs');fs.writeFileSync(helper,fs.readFileSync('infrastructure/phase08/native/workspace-transport.cjs','utf8').replace("const ROOT = '/workspace/Backend/target/phase08-native';",'const ROOT = '+JSON.stringify(dir)+';'));
  const source=fs.readFileSync('infrastructure/phase08/native/finish-native.sh','utf8');
  const block=source.match(/node - "\$1" <<'JS'\n([\s\S]*?)\nJS/)[1].replace('/workspace/infrastructure/phase08/native/workspace-transport.cjs',helper);
  const cases=['legacy-upgrade-no-billing-effects','committed-migration-recovery','stale-token-and-wrong-identity-denial','fresh-v3-activation','renewal','cross-tenant-denial','rollback','feature-fail-closed','exact-cleanup'];
  const bundle='a'.repeat(64),report={status:'PASS',protocol:'phase08-native-stabilized-v1',bundle,cases};
  const journal=state=>fs.writeFileSync(join(dir,'run.properties'),'protocol=phase08-native-stabilized-v1\nstate='+state+'\nbundle='+bundle+'\ncompleted='+cases.join(',')+'\n',{mode:0o600});
  const execute=()=>spawnSync(process.execPath,['-','accept'],{input:block,env:{...process.env,PHASE08_NATIVE_BUNDLE_SHA:bundle},encoding:'utf8'});
  fs.writeFileSync(join(dir,'report.json'),JSON.stringify(report),{mode:0o600});journal('COMPLETE');assert.equal(execute().status,0);
  report.cases=cases.slice(0,-1);fs.writeFileSync(join(dir,'report.json'),JSON.stringify(report));assert.notEqual(execute().status,0);
  report.cases=cases;report.bundle='b'.repeat(64);fs.writeFileSync(join(dir,'report.json'),JSON.stringify(report));assert.notEqual(execute().status,0);
  report.bundle=bundle;fs.writeFileSync(join(dir,'report.json'),JSON.stringify(report));journal('RUNNING');assert.notEqual(execute().status,0);
 }finally{fs.rmSync(root,{recursive:true,force:true});}
});
test('owner bundle has the independent exact six-file closure and pinned container scripts',async()=>{
 const {createHash}=await import('node:crypto');const sha=bytes=>createHash('sha256').update(bytes).digest('hex');
 const path='docs/erp/evidence/phase08-stage02/owner-sql-files.sha256',bytes=fs.readFileSync(path),rows=bytes.toString().trim().split('\n').map(line=>line.split('  '));
 assert.deepEqual(rows.map(row=>row[1]),['postgres-acceptance.sh','recovery-preflight.sql','stabilization-preflight.sql','authority-fingerprint.sql','body-fingerprint.sql','repair.sql']);
 for(const [hash,name]of rows){const source=name==='repair.sql'?'infrastructure/postgres/tests/25_correct_core_acceptance_fixture.sql':'infrastructure/phase08/native/'+name;assert.equal(sha(fs.readFileSync(source)),hash);}
 const host=fs.readFileSync('infrastructure/phase08/native/accept-stabilized.ps1','utf8');
 assert.equal(host.split(sha(bytes)).length-1,2);
 assert.ok(host.includes(sha(fs.readFileSync('infrastructure/phase08/native/finish-native.sh'))));
 const check=host.indexOf("'sha256sum','-c','bundle.sha256'");
 assert.ok(check>host.indexOf("throw 'Copied SQL bundle changed'"));
 assert.ok(check<host.indexOf("'--scope'"));
 assert.ok(!host.includes("'--strict'"));assert.ok(!host.includes("'--quiet'"));
});
test('portable checksum verification still rejects modified or missing owner SQL files',async()=>{
 const {createHash}=await import('node:crypto');
 const root=fs.mkdtempSync(join(tmpdir(),'phase08-busybox-checksum-'));
 try{
  const contents='reviewed SQL bytes\n',digest=createHash('sha256').update(contents).digest('hex');
  fs.writeFileSync(join(root,'repair.sql'),contents);
  fs.writeFileSync(join(root,'bundle.sha256'),digest+'  repair.sql\n');
  const check=()=>spawnSync('sha256sum',['-c','bundle.sha256'],{cwd:root,encoding:'utf8'});
  assert.equal(check().status,0);
  fs.appendFileSync(join(root,'repair.sql'),'unreviewed bytes\n');assert.notEqual(check().status,0);
  fs.unlinkSync(join(root,'repair.sql'));assert.notEqual(check().status,0);
 }finally{fs.rmSync(root,{recursive:true,force:true});}
});
test('known additive transition advances full fingerprints only from the exact predecessor, retaining old evidence',()=>fixture(({exec,root,state})=>{
 const d=join(root,'evidence');fs.mkdirSync(d,{mode:0o700});
 fs.writeFileSync(join(root,'state.json'),JSON.stringify({repaired:true,applied:0,trial:false}));
 fs.writeFileSync(join(d,'authority.sha256'),'a'.repeat(64)+'\n',{mode:0o600});
 fs.writeFileSync(join(d,'bodies.sha256'),'b'.repeat(64)+'\n',{mode:0o600});
 assert.equal(exec('--repair','known-transition').status,0);assert.equal(state().applied,0);
 assert.equal(fs.readFileSync(join(d,'authority.before-additive24-25.sha256'),'utf8'),'a'.repeat(64)+'\n');
 assert.equal(fs.readFileSync(join(d,'bodies.before-additive24-25.sha256'),'utf8'),'b'.repeat(64)+'\n');
 assert.equal(fs.readFileSync(join(d,'authority.sha256'),'utf8'),'c'.repeat(64)+'\n');
 assert.equal(exec('--postflight','known-transition').status,0);
 fs.writeFileSync(join(d,'bodies.sha256'),'e'.repeat(64)+'\n');
 assert.notEqual(exec('--repair','known-transition').status,0);
 assert.equal(fs.readFileSync(join(d,'bodies.sha256'),'utf8'),'e'.repeat(64)+'\n');
}));
test('owner TEST fixture correction rehearses rollback before commit and rejects any rollback drift',()=>fixture(({exec,state,root})=>{
 const result=exec('--fixture');assert.equal(result.status,0,result.stdout+result.stderr);assert.equal(state().applied,1);
 const files=fs.readFileSync(join(root,'calls.jsonl'),'utf8').trim().split('\n').map(JSON.parse).map(a=>a[a.indexOf('-f')+1]);
 assert.ok(files.indexOf('trial.sql')<files.indexOf('repair.sql'));
}));

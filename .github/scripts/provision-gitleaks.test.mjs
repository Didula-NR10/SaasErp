import test from 'node:test';
import assert from 'node:assert/strict';
import {chmodSync,existsSync,mkdtempSync,readdirSync,rmSync,symlinkSync,writeFileSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {GITLEAKS_VERSION,GITLEAKS_ARCHIVE_SHA256,verifyGitleaksArchive,provisionGitleaks} from './provision-gitleaks.mjs';
test('Gitleaks version and independent digest are exact reviewed constants',()=>{
 assert.equal(GITLEAKS_VERSION,'8.30.1');
 assert.equal(GITLEAKS_ARCHIVE_SHA256,'551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb');
 assert.throws(()=>verifyGitleaksArchive(Buffer.from('tampered release')),/independently pinned SHA-256/);
});
test('corrupt download fails before extraction or execution and leaves no installation',()=>{
 const root=mkdtempSync(join(tmpdir(),'gitleaks-guard-'));chmodSync(root,0o700);
 try {
  const destination=join(root,'tools');
  assert.throws(()=>provisionGitleaks(destination,{anchor:root,owner:process.getuid()},path=>writeFileSync(path,'corrupt archive')),/SHA-256/);
  assert.equal(existsSync(destination),false);assert.deepEqual(readdirSync(root),[]);
 }finally{rmSync(root,{recursive:true,force:true});}
});
test('writable parents, symlink destinations and existing installs fail closed',()=>{
 const root=mkdtempSync(join(tmpdir(),'gitleaks-path-'));chmodSync(root,0o700);
 try {
  const destination=join(root,'tools'),policy={anchor:root,owner:process.getuid()};
  chmodSync(root,0o777);assert.throws(()=>provisionGitleaks(destination,policy),/write permissions/);chmodSync(root,0o700);
  symlinkSync(join(root,'missing'),destination);assert.throws(()=>provisionGitleaks(destination,policy),/destination exists/);rmSync(destination);
  writeFileSync(destination,'existing');assert.throws(()=>provisionGitleaks(destination,policy),/refusing replacement/);
 }finally{rmSync(root,{recursive:true,force:true});}
});

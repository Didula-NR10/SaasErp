import { createHash } from 'node:crypto';
import { chmodSync, closeSync, existsSync, lstatSync, mkdirSync, mkdtempSync, openSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { PRODUCTION_POLICY, validateProtectedChain, validateExecutable } from './provision-ci-tools.mjs';

export const GITLEAKS_VERSION = '8.30.1';
// Independently verified against GitHub release asset 378332058's immutable digest
// and the release checksums file (asset 378333193), not learned from the download.
export const GITLEAKS_ARCHIVE_SHA256 = '551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb';
export const GITLEAKS_ROOT = '/hich-secret-tools';
const URL = `https://github.com/gitleaks/gitleaks/releases/download/v${GITLEAKS_VERSION}/gitleaks_${GITLEAKS_VERSION}_linux_x64.tar.gz`;
export function verifyGitleaksArchive(bytes) {
  if(createHash('sha256').update(bytes).digest('hex') !== GITLEAKS_ARCHIVE_SHA256)
    throw new Error('Gitleaks archive does not match the independently pinned SHA-256');
}
function run(command,args,options={}) {
  const result=spawnSync(command,args,{encoding:'utf8',timeout:120000,...options});
  if(result.error || result.signal || result.status!==0)throw new Error(`Gitleaks provisioning command failed: ${command}`);
  return result;
}
function download(path) {
  run('/usr/bin/curl',['-q','--fail','--silent','--show-error','--location','--proto','=https','--proto-redir','=https','--tlsv1.2',URL,'--output',path]);
}
// Policy/download overrides are in-process test/local-verification seams only;
// production CLI accepts no destination, expected digest, URL or environment override.
export function provisionGitleaks(root=GITLEAKS_ROOT,policy=PRODUCTION_POLICY,fetchArchive=download) {
  validateProtectedChain(dirname(root),policy);
  if(existsSync(root))throw new Error('Gitleaks installation already exists; refusing replacement');
  // lstat also rejects dangling links that existsSync does not follow.
  try {lstatSync(root);throw new Error('Gitleaks installation destination exists');}
  catch(error){if(error.code!=='ENOENT')throw error;}
  const staging=mkdtempSync(join(dirname(root),'.gitleaks-stage-'));
  chmodSync(staging,0o700);
  try {
    const archive=join(staging,'archive.tar.gz');
    fetchArchive(archive);verifyGitleaksArchive(readFileSync(archive));
    const binary=join(staging,'gitleaks');const fd=openSync(binary,'wx',0o755);
    try {run('/usr/bin/tar',['-xOzf',archive,'--','gitleaks'],{stdio:['ignore',fd,'pipe']});}
    finally {closeSync(fd);}
    chmodSync(binary,0o755);rmSync(archive);
    validateExecutable(binary,staging,policy);
    const binarySha256=createHash('sha256').update(readFileSync(binary)).digest('hex');
    writeFileSync(join(staging,'installation.json'),JSON.stringify({version:GITLEAKS_VERSION,archiveSha256:GITLEAKS_ARCHIVE_SHA256,binarySha256})+'\n',{flag:'wx',mode:0o644});
    if(run(binary,['version']).stdout.trim()!==GITLEAKS_VERSION)throw new Error('Unexpected Gitleaks executable version');
    chmodSync(staging,0o755);renameSync(staging,root);
    return validateExecutable(join(root,'gitleaks'),root,policy);
  } catch(error){rmSync(staging,{recursive:true,force:true});throw error;}
}
if(process.argv[1] && resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  if(process.argv.length!==2)throw new Error('Gitleaks provisioner accepts no CLI overrides');
  console.log('Verified Gitleaks executable: '+provisionGitleaks());
}

import {createHash} from 'node:crypto';
import {chmodSync,lstatSync,mkdirSync,mkdtempSync,readdirSync,readFileSync,renameSync,rmSync,writeFileSync} from 'node:fs';
import {dirname,join,relative,resolve} from 'node:path';
import {spawnSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {canonicalPath,PRODUCTION_POLICY,validateProtectedChain,validateExecutable} from './provision-ci-tools.mjs';

export const MAVEN_ROOT='/hich-maven-tools';
export const MAVEN_VERSION='3.10.2';
// Independently retrieved from Apache's archived release checksum, then checked
// against the Maven Central archive. Never learn the expected digest at runtime.
// https://archive.apache.org/dist/maven/maven-3/3.10.2/binaries/apache-maven-3.10.2-bin.tar.gz.sha512
export const MAVEN_ARCHIVE_SHA512='57d2db6b37e7582119137ade544557bba741b29e62109ef81539a2bdfd6d0e641fdd5d8edb014af1816d0510deac6fac8f347433b3a1aa36316ba85aa77b8119';
const URL=`https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${MAVEN_VERSION}/apache-maven-${MAVEN_VERSION}-bin.tar.gz`;
function requireValue(ok,message){if(!ok)throw new Error(message);}
function digest(bytes){return createHash('sha256').update(bytes).digest('hex');}
export function verifyMavenArchive(bytes){
  requireValue(createHash('sha512').update(bytes).digest('hex')===MAVEN_ARCHIVE_SHA512,
    'Maven archive does not match the independently pinned SHA-512');
}
function run(executable,args){
  const child=spawnSync(executable,args,{encoding:'utf8',timeout:120000,shell:false,
    env:{PATH:'/usr/bin:/bin',LANG:'C.UTF-8',LC_ALL:'C.UTF-8'}});
  if(child.error||child.signal||child.status!==0)throw new Error(`Maven provisioning failed: ${executable}`);
  return child;
}
function download(path){
  run('/usr/bin/curl',['-q','--fail','--silent','--show-error','--location','--proto','=https','--proto-redir','=https','--tlsv1.2',URL,'--output',path]);
}
function installationFiles(root,policy){
  validateProtectedChain(root,policy);
  const files={};
  function inspect(path){
    const info=lstatSync(path);
    requireValue(info.uid===policy.owner,'Unexpected Maven installation ownership');
    requireValue((info.mode&0o022)===0,'Writable Maven installation entry');
    requireValue(info.isDirectory()||info.isFile(),'Unexpected Maven installation entry type');
    if(info.isDirectory())for(const name of readdirSync(path))inspect(join(path,name));
    else if(path!==join(root,'installation.json'))files[relative(root,path)]=digest(readFileSync(path));
  }
  inspect(root);
  validateExecutable(join(root,'bin/mvn'),root,policy);
  for(const name of ['boot','lib','conf'])requireValue(lstatSync(join(root,name)).isDirectory(),'Incomplete Maven distribution');
  requireValue(lstatSync(join(root,'bin/m2.conf')).isFile(),'Missing Maven launcher configuration');
  return files;
}
// Called only after authenticated extraction; exported for in-process fixtures.
export function sealMavenInstallation(root,policy=PRODUCTION_POLICY){
  const files=installationFiles(root,policy);
  writeFileSync(join(root,'installation.json'),JSON.stringify({version:MAVEN_VERSION,archiveSha512:MAVEN_ARCHIVE_SHA512,files})+'\n',
    {flag:'wx',mode:0o644});
  chmodSync(join(root,'installation.json'),0o644);
  return validateMavenInstallation(root,policy);
}
export function validateMavenInstallation(root=MAVEN_ROOT,policy=PRODUCTION_POLICY){
  const files=installationFiles(root,policy),manifestPath=canonicalPath(join(root,'installation.json'));
  requireValue(lstatSync(manifestPath).isFile(),'Expected regular Maven installation manifest');
  const manifest=JSON.parse(readFileSync(manifestPath,'utf8'));
  requireValue(manifest?.version===MAVEN_VERSION&&manifest.archiveSha512===MAVEN_ARCHIVE_SHA512,'Unexpected Maven installation identity');
  requireValue(manifest.files&&typeof manifest.files==='object'&&!Array.isArray(manifest.files), 'Invalid Maven file manifest');
  requireValue(JSON.stringify(Object.keys(files).sort())===JSON.stringify(Object.keys(manifest.files).sort()),'Maven installation file set changed');
  for(const [name,hash] of Object.entries(files))requireValue(manifest.files[name]===hash,'Maven installation digest changed');
  return join(root,'bin/mvn');
}
// Production accepts no URL, checksum, destination or provider-path override.
// Explicit arguments are in-process test/local-verification seams only.
export function provisionMaven(root=MAVEN_ROOT,policy=PRODUCTION_POLICY,fetchArchive=download){
  validateProtectedChain(dirname(root),policy);
  try{lstatSync(root);throw new Error('Maven installation destination exists; refusing replacement');}
  catch(error){if(error.code!=='ENOENT')throw error;}
  const staging=mkdtempSync(join(dirname(root),'.maven-stage-'));
  chmodSync(staging,0o700);
  try{
    const archive=join(staging,'archive.tar.gz');
    fetchArchive(archive);verifyMavenArchive(readFileSync(archive));
    const installation=join(staging,'installation');mkdirSync(installation,{mode:0o700});
    // Only the independently authenticated, fixed Apache release is extracted
    // into a new private staging directory, never into the hosted provider tree.
    run('/usr/bin/tar',['--extract','--gzip','--file',archive,'--directory',installation,
      '--strip-components=1','--no-same-owner','--no-same-permissions']);
    function normalize(path){
      const info=lstatSync(path);
      requireValue(info.isDirectory()||info.isFile(),'Unexpected Maven archive entry type');
      chmodSync(path,info.isDirectory()||(info.mode&0o111)?0o755:0o644);
      if(info.isDirectory())for(const name of readdirSync(path))normalize(join(path,name));
    }
    normalize(installation);sealMavenInstallation(installation,policy);
    renameSync(installation,root);
    return validateMavenInstallation(root,policy);
  }finally{rmSync(staging,{recursive:true,force:true});}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  requireValue(process.argv.length===2,'Maven provisioner accepts no CLI overrides');
  console.log('Verified protected Maven executable: '+provisionMaven());
}

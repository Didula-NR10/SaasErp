import {createHash} from 'node:crypto';
import {readFileSync,mkdtempSync,mkdirSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {inflateSync} from 'node:zlib';

// Independently pinned extraction of the original local Git objects. Each object
// must also hash to its exact Git object ID; existing commit/path/line assertions
// remain the authority for the reviewed findings. No refs or .git files are changed.
const proofSha256='b6a2de76685201f221fe7b60d10ca4d49a7070bb9d20817ad5c1a7ea82f033cf';
export function verifyHistoricalObjects(bytes) {
  if(createHash('sha256').update(bytes).digest('hex')!==proofSha256)throw new Error('Historical proof archive checksum mismatch');
  const objects=JSON.parse(bytes).objects;
  if(Object.keys(objects).length!==48)throw new Error('Unexpected historical proof object count');
  return Object.entries(objects).map(([id,encoded])=>{
    if(!/^[a-f0-9]{40}$/.test(id))throw new Error('Invalid historical object ID');
    const compressed=Buffer.from(encoded,'base64');
    const raw=inflateSync(compressed,{maxOutputLength:4*1024*1024});
    const end=raw.indexOf(0);
    const header=raw.subarray(0,end).toString();
    if(!/^(commit|tree|blob) [0-9]+$/.test(header)||Number(header.split(' ')[1])!==raw.length-end-1||createHash('sha1').update(raw).digest('hex')!==id)
      throw new Error('Historical Git object integrity failure');
    return [id,compressed];
  });
}
export function historicalProofEnvironment() {
  const objects=verifyHistoricalObjects(readFileSync(new URL('../historical-exception-objects.json',import.meta.url)));
  const root=mkdtempSync(join(tmpdir(),'hich-historical-proofs-'));
  try {
    for(const [id,compressed] of objects) {
      mkdirSync(join(root,id.slice(0,2)),{recursive:true,mode:0o700});
      writeFileSync(join(root,id.slice(0,2),id.slice(2)),compressed,{flag:'wx',mode:0o600});
    }
    return {env:{...process.env,GIT_ALTERNATE_OBJECT_DIRECTORIES:root},cleanup:()=>rmSync(root,{recursive:true,force:true})};
  } catch(error) {rmSync(root,{recursive:true,force:true});throw error;}
}

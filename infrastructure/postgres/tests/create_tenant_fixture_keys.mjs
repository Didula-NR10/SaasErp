// Isolated/CI TEST KEYS ONLY. No production key source, fallback, or environment export.
import {randomBytes,randomUUID} from 'node:crypto';
import {lstatSync,mkdirSync,realpathSync,writeFileSync} from 'node:fs';
import {isAbsolute,join,resolve} from 'node:path';
if(process.argv.length!==2)throw new Error('Fixture destination overrides are not accepted');
const parent=process.env.HICH_FIXTURE_DIRECTORY;
if(!parent||!isAbsolute(parent)||resolve(parent)!==realpathSync(parent))throw new Error('Canonical private fixture directory required');
const info=lstatSync(parent);
if(!info.isDirectory()||info.uid!==process.getuid()||(info.mode&0o077)!==0)throw new Error('Private owned fixture directory required');
const directory=join(parent,'keys');
mkdirSync(directory,{mode:0o700}); // Refuse to reset existing key material/counters.
const runtime=randomBytes(32);let migration=randomBytes(32);
while(migration.equals(runtime))migration=randomBytes(32);
try{
 writeFileSync(join(directory,'runtime.key'),runtime.toString('base64'),{flag:'wx',mode:0o600});
 writeFileSync(join(directory,'migration.key'),migration.toString('base64'),{flag:'wx',mode:0o600});
 writeFileSync(join(directory,'key-version'),'test_'+randomUUID().replaceAll('-',''),{flag:'wx',mode:0o600});
 console.log('PASS purpose-separated private test key files generated');
}finally{runtime.fill(0);migration.fill(0);}

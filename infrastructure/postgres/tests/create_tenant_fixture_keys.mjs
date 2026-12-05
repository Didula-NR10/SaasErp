// Isolated/CI TEST KEYS ONLY. No production key source, fallback, or environment export.
import {randomBytes,randomUUID} from 'node:crypto';
import {mkdirSync,writeFileSync} from 'node:fs';
import {isAbsolute,join} from 'node:path';
const directory=process.argv[2];
if(!directory||!isAbsolute(directory))throw new Error('Absolute private fixture directory required');
mkdirSync(directory,{mode:0o700}); // Refuse to reset existing key material/counters.
const runtime=randomBytes(32);let migration=randomBytes(32);
while(migration.equals(runtime))migration=randomBytes(32);
try{
 writeFileSync(join(directory,'runtime.key'),runtime.toString('base64'),{flag:'wx',mode:0o600});
 writeFileSync(join(directory,'migration.key'),migration.toString('base64'),{flag:'wx',mode:0o600});
 writeFileSync(join(directory,'key-version'),'test_'+randomUUID().replaceAll('-',''),{flag:'wx',mode:0o600});
 console.log('PASS purpose-separated private test key files generated');
}finally{runtime.fill(0);migration.fill(0);}

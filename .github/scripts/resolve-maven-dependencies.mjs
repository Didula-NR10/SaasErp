import {spawnSync} from 'node:child_process';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';

export function transientCentralThrottle(result) {
  const output=(result.stdout??'')+(result.stderr??'');
  return Number.isInteger(result.status) && result.status!==0 && !result.error && !result.signal
    && /(?:repo\.maven\.apache\.org|repo1\.maven\.org)/i.test(output)
    && /(?:status(?: code)?[:= ]+429|HTTP[^\n]*429|429[^\n]*Too Many Requests)/i.test(output)
    && !/checksum[^\n]*(?:fail|mismatch)|(?:401|403)[^\n]*(?:Unauthorized|Forbidden)|PKIX/i.test(output);
}
export async function resolveDependencies({run,wait,log=()=>{}}) {
  for(let attempt=0;attempt<3;attempt++) {
    const args=['-B','-ntp','-C',...(attempt?['-U']:[]),'dependency:resolve'];
    const result=run(args);
    if(result.stdout)log(result.stdout);
    if(result.stderr)log(result.stderr);
    if(result.status===0)return;
    if(!transientCentralThrottle(result)||attempt===2)throw new Error('Maven dependency resolution failed; security scanning cannot proceed.');
    const delay=[10_000,30_000][attempt];
    log(`Maven Central HTTP 429; bounded retry ${attempt+2}/3 after ${delay/1000}s. Strict checksum validation remains enabled.\n`);
    await wait(delay);
  }
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  await resolveDependencies({
    run:args=>spawnSync('mvn',args,{encoding:'utf8',maxBuffer:8*1024*1024}),
    wait:delay=>new Promise(done=>setTimeout(done,delay)),
    log:text=>process.stdout.write(text),
  });
}

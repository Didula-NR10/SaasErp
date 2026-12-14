import fs from 'node:fs';import {spawn} from 'node:child_process';
const base='/tmp/phase07-discovery';
const read=p=>Object.fromEntries(fs.readFileSync(p,'utf8').trim().split('\n').map(s=>{const i=s.indexOf('=');return [s.slice(0,i),s.slice(i+1)]}));
try{
 for(const n of [50,40,30,25,20,15,10,5]){
  const c=Math.min(n,10),dir=`${base}/distributed-${n}-sustained`;
  if(fs.existsSync(dir))throw Error('Existing directory requires review: '+dir);
  const out=fs.openSync(`${dir}.log`,'wx');const child=spawn('bash',[`${base}/run-case-v2.sh`,`${n}`,`${c}`,'120','600',dir],{stdio:['ignore',out,out]});
  const code=await new Promise((resolve,reject)=>{child.on('exit',resolve);child.on('error',reject)});fs.closeSync(out);
  if(!fs.existsSync(`${dir}/cleanup.marker`))throw Error('Missing exact cleanup: '+dir);
  const r=read(`${dir}/companies-${c}.txt`);console.log(JSON.stringify({users:n,code,...r}));
  if(r.status==='INCOMPLETE'||r.resource_safety_stop==='true')throw Error('Safety or infrastructure failure; stop: '+dir);
  if(r.status==='PASS'){fs.writeFileSync(`${base}/distributed-verified.json`,JSON.stringify({users:n,result:r},null,2));break;}
 }
 console.log('DISTRIBUTED_CONFIRMATION_COMPLETE');
}catch(e){fs.writeFileSync(`${base}/confirmation-blocker.txt`,String(e));console.error(e);process.exitCode=1;}

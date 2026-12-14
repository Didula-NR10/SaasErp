import {spawn} from 'node:child_process';import fs from 'node:fs';
const base='/tmp/phase07-discovery';
const levels=[5,10,15,20,25,30,40,50,75,100];
const profiles={single:{active:true,passed:[],failures:[]},distributed:{active:true,passed:[],failures:[]}};
const parse=p=>Object.fromEntries(fs.readFileSync(p,'utf8').trim().split('\n').map(s=>{const i=s.indexOf('=');return [s.slice(0,i),s.slice(i+1)]}));
async function run(profile,n,warm=5,seconds=30,suffix=''){
 const c=profile==='single'?1:Math.min(n,10),dir=`${base}/${profile}-${n}${suffix}`,log=`${dir}.log`;
 if(fs.existsSync(dir)){
  const report=parse(`${dir}/companies-${c}.txt`);if(!fs.existsSync(`${dir}/cleanup.marker`))throw Error('Existing result lacks cleanup');return report;
 }
 const out=fs.openSync(log,'wx');const p=spawn('bash',[`${base}/run-case.sh`,`${n}`,`${c}`,`${warm}`,`${seconds}`,dir],{stdio:['ignore',out,out]});
 const code=await new Promise((resolve,reject)=>{p.on('error',reject);p.on('exit',resolve)});fs.closeSync(out);
 if(!fs.existsSync(`${dir}/companies-${c}.txt`))throw Error(`No report: ${log}`);
 const r=parse(`${dir}/companies-${c}.txt`);
 if(!fs.existsSync(`${dir}/cleanup.marker`)||r.status==='INCOMPLETE')throw Error(`Unconfirmed cleanup or incomplete case: ${log}`);
 console.log(JSON.stringify({profile,users:n,companies:c,code,status:r.status,errors:r.errors,rate:r.successful_ops_per_second,r95:r.read_p95_ms,w95:r.write_p95_ms,p99:r.overall_p99_ms,minimumMemory:r.min_host_available,seconds}));
 return r;
}
try{
 for(const n of levels){
  for(const [name,p]of Object.entries(profiles)){
   if(!p.active)continue;
   const r=await run(name,n);p.last=r;
   if(r.resource_safety_stop==='true'){p.active=false;p.failures.push({users:n,reason:'resource_safety'});throw Error('Unsafe resource pressure; escalation stopped');}
   if(r.status==='PASS')p.passed.push(n);
   else{
    p.active=false;
    const confirmation=await run(name,n,10,60,'-failure-confirm');
    p.failures.push({users:n,first:r,confirmation});
   }
   fs.writeFileSync(`${base}/progress.json`,JSON.stringify(profiles,null,2));
  }
  if(!Object.values(profiles).some(p=>p.active))break;
 }
 console.log('DISCOVERY_COMPLETE');
}catch(e){fs.writeFileSync(`${base}/progress-blocker.txt`,String(e));console.error(e);process.exitCode=1;}

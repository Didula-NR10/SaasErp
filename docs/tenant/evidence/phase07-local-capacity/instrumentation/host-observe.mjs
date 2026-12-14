import fs from 'node:fs';
const root='/tmp/phase07-discovery',started=Date.now(),out=fs.openSync(`${root}/host-safety.jsonl`,'wx');
const kv=p=>Object.fromEntries(fs.readFileSync(p,'utf8').trim().split('\n').map(s=>s.trim().split(/\s+/)).map(([k,v])=>[k.replace(':',''),Number(v)]));
function sample(){const m=kv('/proc/meminfo'),vm=kv('/proc/vmstat'),events=kv('/sys/fs/cgroup/memory.events');fs.writeSync(out,JSON.stringify({epoch_ms:Date.now(),host_available_bytes:m.MemAvailable*1024,host_swap_used_bytes:(m.SwapTotal-m.SwapFree)*1024,swap_in_pages:vm.pswpin,swap_out_pages:vm.pswpout,workspace_bytes:Number(fs.readFileSync('/sys/fs/cgroup/memory.current','utf8')),workspace_swap_bytes:Number(fs.readFileSync('/sys/fs/cgroup/memory.swap.current','utf8')),workspace_events:events})+'\n');if(Date.now()-started>850000||fs.existsSync(`${root}/distributed-50-sustained/cleanup.marker`)){clearInterval(timer);fs.closeSync(out);}}
let timer=setInterval(sample,5000);sample();

#!/usr/bin/env python3
# No Docker, database, optional Python packages or workloads are used here.
from memory_budget import assess, RESERVE
M=1024**2

def sample(phase, count, backends, memory, available=4*1024*M, swap=0, oom=0):
    return dict(phase=phase,companies=count,tenant_backends=backends,
                available_bytes=available,postgres=dict(cgroup_current=memory,
                swap_current=swap,event_oom=oom,event_oom_kill=0))

def rows():
    return [sample('baseline',0,0,128*M),sample('active',1,2,144*M),
            sample('active',1,2,144*M),sample('active',25,24,256*M),
            sample('active',25,24,256*M)]

reports={c:dict(samples='1000',users='100',scheduled_throughput='100.0',
              successful_writes='20',observed_writes='20',leakage_or_corruption='0',deadlocks='0',peak_physical='24') for c in ('1','25')}
passed=assess(rows(),reports,4*1024*M)
assert not passed['reasons']
assert passed['projected_additional_backends']==47  # Includes unused central/worker slots.
threshold=passed['projected_additional_bytes']+RESERVE
exact=rows()
for s in exact: s['available_bytes']=threshold
assert not assess(exact,reports,4*1024*M)['reasons']
exact[2]['available_bytes']-=1
assert any('headroom' in r for r in assess(exact,reports,4*1024*M)['reasons'])
assert any('container' in r for r in assess(rows(),reports,256*M+threshold-1)['reasons'])
for key in ('swap_current','event_oom_kill'):
    changed=rows();changed[-1]['postgres'][key]=1
    assert assess(changed,reports,4*1024*M)['reasons']
try:
    assess(rows()[:3],reports,4*1024*M)
    raise AssertionError('Missing active plateau accepted')
except ValueError:
    pass
bad={k:dict(v) for k,v in reports.items()};bad['25']['observed_writes']='19'
assert any('Reconciliation' in r for r in assess(rows(),bad,4*1024*M)['reasons'])
flat=rows()
for s in flat: s['postgres']['cgroup_current']=128*M
assert any('not measurable' in r for r in assess(flat,reports,4*1024*M)['reasons'])
print('PASS 8 memory budget cases: full slot count, reserve boundary, container cap, swap/OOM, missing plateau, reconciliation and flat growth')

from memory_budget import classify_failure
assert classify_failure([]) == 'none'
assert classify_failure(['Host available memory below mandatory 512 MiB reserve'], safety_failure=True) == 'memory_safety'
assert classify_failure(['Docker memory limit is not enforced'], configuration_failure=True) == 'configuration'
assert classify_failure(['Cannot read cgroup accounting'], execution_failure=True) == 'execution_or_measurement'
assert classify_failure(['Insufficient correlated backend-count plateaus']) == 'measurement_or_workload'
assert classify_failure(['PostgreSQL cannot retain 12 maintenance slots']) == 'configuration'
print('PASS 6 failure classifications: success, reserve deficit, configuration, execution, missing telemetry and connection budget')

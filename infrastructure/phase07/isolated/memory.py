#!/usr/bin/env python3
"""Linux host orchestrator. Aggregate cgroup memory; no smaps or container privilege expansion."""
import json
import os
import pathlib
import subprocess
import sys
import time
from private_state import state_directory, read_private, write_report, container_id, validated_classpath

class MemorySafetyFailure(RuntimeError):
    pass

class ConfigurationFailure(RuntimeError):
    pass

def main():
    base = pathlib.Path(__file__).resolve().parent
    ci = sys.argv[1:] == ['--ci']
    if sys.argv[1:] and not ci:
        raise SystemExit('Expected no arguments or --ci')
    if ci and os.environ.get('GITHUB_ACTIONS') != 'true':
        raise SystemExit('CI service mode requires the trusted CI environment')
    state = state_directory(ci, os.environ, create=True)
    DOCKER = '/usr/bin/docker'
    probe_source = (base.parent.parent / 'postgres/tests/phase07-memory-probe.sh').read_text()
    dc = [DOCKER, 'compose', '-p', 'phase07isolated', '-f', str(base / 'compose.yml')]

    def command(args, timeout=30):
        return subprocess.check_output(args, text=True, timeout=timeout).strip()

    pg = None
    runner = None
    samples = []
    reasons = []
    reserve = 512 * 1024**2
    process = None
    log = None
    from release_digest import digest
    result = {'source_sha256':digest(),'schema':'phase07.linux.memory.v1','status':'FAIL','samples':samples,'memory_method':'aggregate_cgroup_and_attested_sql_counts','private_memory_measured':False,'stage':'initialization'}

    def sample(phase, companies=0, resources=None):
        values = {}
        tenants = int(resources["bound"]) if resources else 0
        for line in subprocess.check_output([DOCKER, 'exec', '-i', pg, 'sh', '-s'], input=probe_source, text=True, timeout=30).splitlines():
            key, value = line.split('=', 1)
            values[key] = None if key=="cgroup_limit" and value=="max" else int(value)
        available = int(next(line.split()[1] for line in pathlib.Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemAvailable:'))) * 1024
        workspace = int(pathlib.Path('/sys/fs/cgroup/memory.current').read_text()) if ci else int(command([DOCKER, 'exec', runner, 'cat', '/sys/fs/cgroup/memory.current']))
        row = dict(epoch_ms=int(time.time()*1000), phase=phase, companies=companies,
                   tenant_backends=tenants, postgres=values, available_bytes=available,
                   workspace_bytes=workspace, workload_resources=resources)
        if pg_limit and values.get('cgroup_limit') != pg_limit:
            raise ConfigurationFailure('Docker PostgreSQL memory limit is not enforced in its cgroup')
        samples.append(row)
        if available < reserve:
            raise MemorySafetyFailure('Host available memory below mandatory 512 MiB reserve')

    try:
        result['stage']='container_identity'
        pg = container_id(os.environ['HICH_PHASE07_POSTGRES_CONTAINER'] if ci else command(dc + ['ps', '-q', 'postgres']))
        runner = None if ci else container_id(command(dc + ['ps', '-q', 'runner']))
        pg_limit = int(command([DOCKER, 'inspect', '--format', '{{.HostConfig.Memory}}', pg]))
        host_boot=pathlib.Path('/proc/sys/kernel/random/boot_id').read_text().strip()
        if command([DOCKER,'exec',pg,'cat','/proc/sys/kernel/random/boot_id']) != host_boot:
            raise ConfigurationFailure('Collector and PostgreSQL are not on the same Linux kernel')
        helper = '/workspace/infrastructure/phase07/isolated/exec.sh'
        output = str(state / 'phase07-memory-gate') if ci else '/workspace/infrastructure/phase07/isolated/state/phase07-memory-gate'
        result['stage']='baseline_sampling'
        sample('baseline')
        log = (state / 'memory-workload.log').open('w')
        if ci:
            cp = validated_classpath(read_private(pathlib.Path(os.environ['HICH_REDIS_FIXTURE_DIRECTORY'], 'classpath')), pathlib.Path.home()/'.m2/repository', base.parents[2]/'Backend/target')
            workload = ['timeout','--signal=TERM','--kill-after=5s','240s','java','-cp',cp,'com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07Capacity','memory',output]
        else:
            workload = [DOCKER,'exec',runner,'timeout','--signal=TERM','--kill-after=5s','240s','bash',helper,'capacity','memory',output]
        environment = dict(os.environ, HICH_TEST_BASELINE_POLICY='true')
        result['stage']='representative_workload'
        process = subprocess.Popen(workload, env=environment, stdout=log, stderr=subprocess.STDOUT)
        deadline = time.monotonic() + 270
        while process.poll() is None:
            if time.monotonic() > deadline:
                raise RuntimeError('Bounded TEST workload exceeded deadline')
            marker = subprocess.run((['cat',output+'/active.marker'] if ci else [DOCKER,'exec',runner,'cat',output+'/active.marker']), text=True, capture_output=True, timeout=15)
            if marker.returncode == 0:
                fields = dict(line.split('=', 1) for line in marker.stdout.splitlines())
                fresh = subprocess.run((['cat',output+'/active-resources.properties'] if ci else [DOCKER,'exec',runner,'cat',output+'/active-resources.properties']),text=True,capture_output=True,timeout=15)
                if fresh.returncode == 0:
                    counters=dict(line.split('=',1) for line in fresh.stdout.splitlines())
                    age=int(time.time()*1000)-int(counters['epoch_ms'])
                    if counters['companies']==fields['companies'] and 0<=age<=2500:
                        sample('active',int(fields['companies']),counters)
            time.sleep(1)
        log.close()
        if process.returncode not in (0, 1):
            reasons.append('Workload execution failed: ' + str(process.returncode))
        sample('after')
        cleanup = command(['cat',output+'/cleanup.marker'] if ci else [DOCKER,'exec',runner,'cat',output+'/cleanup.marker'])
        if cleanup != 'fixture_close_completed=true':
            reasons.append('Exact fixture cleanup not confirmed')
        settings_text=command(['cat',output+'/database-memory.properties'] if ci else [DOCKER,'exec',runner,'cat',output+'/database-memory.properties'])
        database_settings={key:int(value) for key,value in (line.split('=',1) for line in settings_text.splitlines())}
        result['database_settings']=database_settings
        if database_settings['max_connections']-database_settings['super_reserved']-database_settings['reserved'] < 83:
            reasons.append('PostgreSQL cannot retain 12 maintenance slots with the 71-slot application budget')
        reports = {}
        for count in (1, 25):
            text = command(['cat',output+'/companies-'+str(count)+'.txt'] if ci else [DOCKER,'exec',runner,'cat',output+'/companies-'+str(count)+'.txt'])
            row = dict(line.split('=', 1) for line in text.splitlines())
            reports[str(count)] = row
            if row.get('samples') != '1000' or row.get('users') != '100' or row.get('scheduled_throughput') != '100.0':
                reasons.append('Incomplete representative workload: ' + str(count))
            if row.get('successful_writes') != row.get('observed_writes') or int(row.get('successful_writes', '0')) == 0 or row.get('leakage_or_corruption') != '0' or row.get('deadlocks') != '0':
                reasons.append('Reconciliation/isolation failed: ' + str(count))
        result['stage']='memory_assessment'
        from memory_budget import assess
        budget = assess(samples, reports, pg_limit, require_container_limit=not ci)
        reasons.extend(budget.pop('reasons'))
        result.update(reports=reports, **budget)
        host_total=int(next(line.split()[1] for line in pathlib.Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemTotal:')))*1024
        result['host_total_bytes']=host_total
        result['estimated_minimum_host_ram_bytes']=host_total+budget['required_additional_ram_bytes']
    except Exception as error:
        result['execution_failure']=not isinstance(error,(MemorySafetyFailure,ConfigurationFailure))
        result['safety_failure']=isinstance(error,MemorySafetyFailure)
        result['configuration_failure']=isinstance(error,ConfigurationFailure)
        category='Memory safety failure: ' if result['safety_failure'] else 'Configuration failure: ' if result['configuration_failure'] else 'Execution or measurement failure: '
        reasons.append(category + str(error))
    finally:
        # The in-container timeout outlives docker exec; do not kill it and assume cleanup.
        if process is not None and process.poll() is None:
            try:
                process.wait(timeout=250)
            except subprocess.TimeoutExpired:
                reasons.append('Workload termination unconfirmed; environment retained for inspection')
        if process is not None and process.poll() is not None:
            try:
                cleanup_marker = command(['cat',output+'/cleanup.marker'] if ci else [DOCKER,'exec',runner,'cat',output+'/cleanup.marker'])
            except Exception:
                cleanup_marker = ''
            journal=(str(pathlib.Path(os.environ['HICH_TENANT_TEST_DIRECTORY'])/'phase07-catalog-before.properties') if ci else '/workspace/infrastructure/phase07/isolated/state/hich-tenant-fixture/phase07-catalog-before.properties')
            journal_exists=(pathlib.Path(journal).exists() if ci else subprocess.run([DOCKER,'exec',runner,'test','-e',journal],timeout=15).returncode==0)
            if cleanup_marker != 'fixture_close_completed=true' and journal_exists:
                cleanup_command = (['timeout','--signal=TERM','--kill-after=5s','90s','java','-cp',cp,'com.saaserp.erp.shared.tenant.infrastructure.credential.Phase07CapacityCleanup'] if ci else [DOCKER,'exec',runner,'timeout','--signal=TERM','--kill-after=5s','90s','bash',helper,'cleanup'])
                try:
                    with (state/'failure-cleanup.log').open('w') as cleanup_log:
                        cleanup_result=subprocess.run(cleanup_command,env=dict(os.environ,HICH_TEST_BASELINE_POLICY='true'),stdout=cleanup_log,stderr=subprocess.STDOUT,timeout=100)
                    result['failure_cleanup_exit']=cleanup_result.returncode
                    if cleanup_result.returncode: reasons.append('Exact synthetic cleanup failed; retain environment')
                except Exception as error:
                    reasons.append('Exact synthetic cleanup could not complete: '+str(error))
        result['reasons'] = sorted(set(reasons))
        result['status'] = 'PASS' if not reasons else 'FAIL'
        from memory_budget import classify_failure
        result['failure_kind'] = classify_failure(reasons,result.get('execution_failure',False),result.get('configuration_failure',False),result.get('safety_failure',False))
        if log is not None:
            log.close()
        write_report(state, json.dumps(result, indent=2) + '\n')
    print(result['status'], str(state / 'memory-report.json'))
    if reasons:
        print(json.dumps({'stage':result['stage'],'failure_kind':result['failure_kind'],'reasons':result['reasons']}),file=sys.stderr)
    return 0 if result['status'] == 'PASS' else 1


if __name__ == '__main__':
    sys.exit(main())

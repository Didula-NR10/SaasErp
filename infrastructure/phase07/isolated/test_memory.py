"""Exercise orchestration and fail-closed reports; these mocks are not memory acceptance evidence."""
import json
import os
import pathlib
import tempfile
import types
import unittest
from contextlib import ExitStack
import memory
import release_digest
from test_private_state import replaced

M = 1024**2


class MemoryOrchestrationTest(unittest.TestCase):
    def run_collector(self, *, available=4096*M, workload_error=False, malformed=False, scenario=None):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary).resolve()
            fixture = root/'fixture'
            fixture.mkdir(mode=0o700)
            repository = root/'.m2/repository'
            repository.mkdir(parents=True)
            jar = repository/'dependency.jar'
            jar.write_bytes(b'test dependency')
            classpath = fixture/'classpath'
            classpath.write_text(str(jar))
            classpath.chmod(0o600)
            environment = {'GITHUB_ACTIONS':'true', 'RUNNER_TEMP':str(root),
                           'HICH_PHASE07_POSTGRES_CONTAINER':'a'*64,
                           'HICH_REDIS_FIXTURE_DIRECTORY':str(fixture),
                           'HICH_TENANT_TEST_DIRECTORY':str(fixture)}
            if scenario in ('cleanup_failure','cleanup_error'):
                (fixture/'phase07-catalog-before.properties').write_text('synthetic journal')
            original_read = pathlib.Path.read_text
            iterations = {'count':0, 'samples':0}
            def read(path, *args, **kwargs):
                if str(path)=='/proc/meminfo':
                    return 'MemAvailable: '+str(available//1024)+' kB\nMemTotal: 8388608 kB\n'
                if str(path)=='/proc/sys/kernel/random/boot_id':
                    return 'different-kernel' if scenario=='kernel_mismatch' else 'same-kernel'
                if str(path)=='/sys/fs/cgroup/memory.current':
                    return str(512*M)
                return original_read(path, *args, **kwargs)
            def output(args, **kwargs):
                if args[1:3]==['inspect','--format']:
                    return str(2048*M)
                if args[-1]=='/proc/sys/kernel/random/boot_id':
                    return 'same-kernel'
                if args[-2:]==['sh','-s']:
                    self.assertIn('cgroup_current',kwargs['input'])
                    self.assertTrue(kwargs['text'])
                    iterations['samples']+=1
                    if malformed:
                        return 'bad sample'
                    size=128 if iterations['count']==0 else 144 if iterations['count']<=2 else 256
                    return '\n'.join(f'{k}={v}' for k,v in dict(cgroup_limit=(1024 if scenario=='limit_mismatch' else 2048)*M,cgroup_current=size*M,swap_current=0,event_oom=0,event_oom_kill=0).items())
                path=args[-1]
                if path.endswith('/cleanup.marker'):
                    if scenario=='cleanup_error':
                        raise OSError('synthetic cleanup marker unavailable')
                    return '' if scenario=='cleanup_failure' else 'fixture_close_completed=true'
                if path.endswith('/database-memory.properties'):
                    return 'max_connections='+('70' if scenario=='connection_budget' else '100')+'\nsuper_reserved=3\nreserved=0'
                if '/companies-' in path:
                    return ('samples=999' if scenario=='bad_report' else 'samples=1000')+'\nusers=100\nscheduled_throughput=100.0\nsuccessful_writes=20\nobserved_writes=20\nleakage_or_corruption=0\ndeadlocks=0\npeak_physical=24'
                raise AssertionError(f'Unexpected subprocess {args}')
            def run(args, **kwargs):
                if args[0]=='timeout':
                    self.assertIn('Phase07CapacityCleanup',args[-1])
                    self.assertEqual(kwargs['timeout'],100)
                    if scenario=='cleanup_error':
                        raise OSError('synthetic exact cleanup launch failure')
                    return types.SimpleNamespace(returncode=1)
                count=1 if iterations['count']<=2 else 25
                if args[-1].endswith('/active.marker'):
                    text=f'companies={count}'
                elif args[-1].endswith('/active-resources.properties'):
                    text=f'companies={count}\nbound={2 if count==1 else 24}\nepoch_ms={int(memory.time.time()*1000)}'
                else:
                    raise AssertionError('Unexpected child command')
                return types.SimpleNamespace(returncode=0,stdout=text)
            class Workload:
                returncode=2 if scenario=='bad_exit' else 0
                def poll(self):
                    iterations['count']+=1
                    return None if scenario=='deadline' or iterations['count']<=4 else self.returncode
                def wait(self, **kwargs):
                    raise memory.subprocess.TimeoutExpired('synthetic workload',kwargs['timeout'])
            def popen(args, **kwargs):
                self.assertEqual(args[0],'timeout')
                self.assertEqual(kwargs['env']['HICH_TEST_BASELINE_POLICY'],'true')
                if workload_error:
                    raise OSError('synthetic workload launch failure')
                return Workload()
            clock_calls={'count':0}
            def monotonic():
                clock_calls['count']+=1
                return 0 if clock_calls['count']==1 else 1000
            with ExitStack() as stack:
                if scenario=='deadline':
                    stack.enter_context(replaced(memory.time,'monotonic',monotonic))
                for target, name, value in (
                    (memory.sys,'argv',['memory.py','--ci']),
                    (memory.os,'environ',environment),
                    (pathlib.Path,'home',classmethod(lambda cls:root)),
                    (pathlib.Path,'read_text',read),
                    (memory.subprocess,'check_output',output),
                    (memory.subprocess,'run',run),
                    (memory.subprocess,'Popen',popen),
                    (memory.time,'sleep',lambda seconds:None),
                    (release_digest,'digest',lambda:'attested-test-source')):
                    stack.enter_context(replaced(target,name,value))
                status=memory.main()
            report=json.loads((root/'phase07-memory/memory-report.json').read_text())
            return status, report

    def test_correlated_two_plateaus_pass_with_full_budget_and_reserve(self):
        status, report=self.run_collector()
        self.assertEqual(status,0)
        self.assertEqual(report['status'],'PASS')
        self.assertEqual(len(report['samples']),6)
        self.assertEqual(report['projected_additional_backends'],47)
        self.assertEqual(report['reserve_bytes'],512*M)
        self.assertEqual(report['failure_kind'],'none')
        self.assertFalse(report['private_memory_measured'])

    def test_insufficient_reserve_is_memory_failure_without_starting_workload(self):
        status, report=self.run_collector(available=511*M)
        self.assertEqual(status,1)
        self.assertEqual(report['failure_kind'],'memory_safety')
        self.assertEqual(report['stage'],'baseline_sampling')

    def test_launch_error_is_execution_failure_not_memory_insufficiency(self):
        status, report=self.run_collector(workload_error=True)
        self.assertEqual(status,1)
        self.assertEqual(report['failure_kind'],'execution_or_measurement')
        self.assertEqual(report['stage'],'representative_workload')

    def test_malformed_samples_cannot_be_interpreted_as_safe(self):
        status, report=self.run_collector(malformed=True)
        self.assertEqual(status,1)
        self.assertEqual(report['failure_kind'],'execution_or_measurement')
        self.assertEqual(report['samples'],[])

    def test_configuration_mismatches_and_insufficient_maintenance_slots_are_not_memory_failures(self):
        for scenario in ('limit_mismatch','kernel_mismatch','connection_budget'):
            status, report=self.run_collector(scenario=scenario)
            self.assertEqual(status,1)
            self.assertEqual(report['failure_kind'],'configuration')

    def test_bad_workload_exit_or_incomplete_report_cannot_pass_the_memory_gate(self):
        for scenario in ('bad_exit','bad_report'):
            status, report=self.run_collector(scenario=scenario)
            self.assertEqual(status,1)
            self.assertTrue(report['reasons'])

    def test_failed_marker_triggers_only_bounded_exact_cleanup_and_preserves_failure(self):
        status, report=self.run_collector(scenario='cleanup_failure')
        self.assertEqual(status,1)
        self.assertEqual(report['failure_cleanup_exit'],1)
        self.assertIn('Exact fixture cleanup not confirmed',report['reasons'])
        self.assertIn('Exact synthetic cleanup failed; retain environment',report['reasons'])
        status, report=self.run_collector(scenario='cleanup_error')
        self.assertEqual(status,1)
        self.assertTrue(any('Exact synthetic cleanup could not complete' in reason for reason in report['reasons']))

    def test_unconfirmed_workload_termination_never_claims_cleanup_or_safety(self):
        status, report=self.run_collector(scenario='deadline')
        self.assertEqual(status,1)
        self.assertIn('Workload termination unconfirmed; environment retained for inspection',report['reasons'])
        self.assertEqual(report['failure_kind'],'execution_or_measurement')

    def test_cli_rejects_unknown_modes_and_untrusted_ci_before_docker_execution(self):
        import runpy
        for arguments, environment in ((['memory.py','--unsafe'],{}),(['memory.py','--ci'],{'GITHUB_ACTIONS':'false'})):
            with replaced(memory.sys,'argv',arguments), replaced(memory.os,'environ',environment):
                with self.assertRaises(SystemExit):
                    runpy.run_path(memory.__file__,run_name='__main__')


if __name__=='__main__':
    unittest.main()

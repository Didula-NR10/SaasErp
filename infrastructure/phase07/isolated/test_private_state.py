"""Filesystem and executable-input attacks against the isolated verifier."""
import os
import pathlib
import tempfile
import unittest
from contextlib import contextmanager
import private_state


@contextmanager
def replaced(target, name, value):
    previous = getattr(target, name)
    setattr(target, name, value)
    try:
        yield
    finally:
        setattr(target, name, previous)
from private_state import (private_directory, state_directory, read_private,
                           write_report, report_path, container_id, validated_classpath)


class PrivateStateTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = pathlib.Path(self.temporary.name).resolve()
        self.environment = {'RUNNER_TEMP': str(self.root)}

    def test_report_is_private_exclusive_and_bound_to_current_run(self):
        state = state_directory(True, self.environment, create=True)
        self.assertEqual(state.stat().st_mode & 0o777, 0o700)
        write_report(state, 'measured report')
        report = report_path(str(state/'memory-report.json'), True, self.environment)
        self.assertEqual(read_private(report), 'measured report')
        self.assertEqual(report.stat().st_mode & 0o777, 0o600)
        with self.assertRaises(FileExistsError):
            write_report(state, 'replacement')
        with self.assertRaises(FileExistsError):
            state_directory(True, self.environment, create=True)
        with self.assertRaises(ValueError):
            report_path(str(self.root/'other'), True, self.environment)
        with replaced(private_state, 'BASE', self.root):
            (self.root/'state').mkdir(mode=0o700)
            write_report(self.root/'state', 'previous evidence')
            with self.assertRaises(ValueError):
                state_directory(False, {}, create=True)

    def test_rejects_shared_foreign_symlink_and_noncanonical_state(self):
        shared = self.root/'shared'
        shared.mkdir(mode=0o755)
        with self.assertRaises(ValueError):
            private_directory(shared)
        link = self.root/'link'
        link.symlink_to(shared, target_is_directory=True)
        for path in (link, pathlib.Path('relative'), self.root/'..'/self.root.name):
            with self.assertRaises(ValueError):
                private_directory(path)
        shared.chmod(0o700)
        with replaced(private_state.os, 'geteuid', lambda: os.stat(self.root).st_uid+100):
            with self.assertRaises(ValueError):
                private_directory(shared)
        shared.chmod(0o777)
        with self.assertRaises(ValueError):
            private_directory(shared/'new', create=True)

    def test_private_file_rejects_links_shared_permissions_and_oversized_input(self):
        file = self.root/'input'
        file.write_text('secret fixture')
        file.chmod(0o644)
        with self.assertRaises(ValueError):
            read_private(file)
        file.chmod(0o600)
        self.assertEqual(read_private(file), 'secret fixture')
        link = self.root/'link'
        link.symlink_to(file)
        with self.assertRaises(OSError):
            read_private(link)
        file.write_text('x'*131073)
        with self.assertRaises(ValueError):
            read_private(file)
        file.unlink()
        file.mkdir(mode=0o700)
        with self.assertRaises(IsADirectoryError):
            read_private(file)

    def test_docker_id_cannot_be_an_option_or_shell_command(self):
        for value in ('a'*12, '0'*64):
            self.assertEqual(container_id(value), value)
        for value in ('--privileged', 'postgres', 'a'*11, 'a'*65, 'a'*12+';id', 'A'*12):
            with self.assertRaises(ValueError):
                container_id(value)

    def test_classpath_accepts_only_owned_repository_jars_and_fixed_build_roots(self):
        repo = self.root/'repository'
        build = self.root/'target'
        repo.mkdir()
        build.mkdir()
        jar = repo/'dependency.jar'
        jar.write_bytes(b'fixture')
        jar.chmod(0o644)
        expected = ':'.join(map(str, (build/'test-classes', build/'classes', jar)))
        self.assertEqual(validated_classpath(str(jar)+'\n', repo, build), expected)
        outside = self.root/'outside.jar'
        outside.write_bytes(b'fixture')
        link = repo/'link.jar'
        link.symlink_to(outside)
        for value in ('', '-Xbootclasspath/p:/evil.jar', str(outside), str(link), str(jar)+':', str(repo/'..'/'outside.jar')):
            with self.assertRaises(ValueError):
                validated_classpath(value, repo, build)
        jar.chmod(0o666)
        with self.assertRaises(ValueError):
            validated_classpath(str(jar), repo, build)
        alias = self.root/'alias'
        alias.symlink_to(repo, target_is_directory=True)
        with self.assertRaises(ValueError):
            validated_classpath(str(jar), alias, build)


if __name__ == '__main__':
    unittest.main()

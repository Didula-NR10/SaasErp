"""Private verification inputs; no arbitrary command, report, or classpath destinations."""
import os
import pathlib
import re
import stat

BASE = pathlib.Path(__file__).resolve().parent


def private_directory(path, create=False):
    path = pathlib.Path(path)
    if not path.is_absolute() or path != path.resolve():
        raise ValueError('Canonical private directory required')
    if create:
        parent = path.parent.stat()
        if parent.st_uid not in (0, os.geteuid()) or parent.st_mode & 0o022:
            raise ValueError('Unsafe verification parent')
        path.mkdir(mode=0o700)  # Never reuse another run or follow an existing link.
    info = path.lstat()
    if not stat.S_ISDIR(info.st_mode) or info.st_uid != os.geteuid() or info.st_mode & 0o077:
        raise ValueError('Private verification directory rejected')
    return path


def state_directory(ci, environment, create=False):
    path = pathlib.Path(environment['RUNNER_TEMP']) / 'phase07-memory' if ci else BASE / 'state'
    state = private_directory(path, create=ci and create)
    if create and (state / 'memory-report.json').exists():
        raise ValueError('Existing memory evidence must not be overwritten')
    return state


def read_private(path):
    path = pathlib.Path(path)
    private_directory(path.parent)
    descriptor = os.open(path, os.O_RDONLY | os.O_NOFOLLOW)
    with os.fdopen(descriptor, 'r') as stream:
        info = os.fstat(stream.fileno())
        if not stat.S_ISREG(info.st_mode) or info.st_uid != os.geteuid() or info.st_mode & 0o077 or info.st_size > 131072:
            raise ValueError('Private verification file rejected')
        return stream.read()


def write_report(state, content):
    private_directory(state)
    descriptor = os.open(state / 'memory-report.json', os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(descriptor, 'w') as stream:
        stream.write(content)


def report_path(argument, ci, environment):
    expected = state_directory(ci, environment) / 'memory-report.json'
    if pathlib.Path(argument).absolute() != expected:
        raise ValueError('Only the current private memory report is accepted')
    return expected


def container_id(value):
    if not re.fullmatch(r'[0-9a-f]{12,64}', value):
        raise ValueError('Docker container identity rejected')
    return value


def validated_classpath(text, repository, build):
    repository = pathlib.Path(repository)
    build = pathlib.Path(build)
    if repository != repository.resolve() or build != build.resolve():
        raise ValueError('Canonical Java dependency roots required')
    entries = []
    for value in text.strip().split(':'):
        if not re.fullmatch(r'/[A-Za-z0-9_./+\-]+\.jar', value) or '..' in pathlib.Path(value).parts:
            raise ValueError('Java dependency path rejected')
        path = pathlib.Path(value)
        if path != path.resolve() or not path.is_relative_to(repository):
            raise ValueError('Java dependency escaped the Maven repository')
        info = path.stat()
        if not stat.S_ISREG(info.st_mode) or info.st_uid not in (0, os.geteuid()) or info.st_mode & 0o022:
            raise ValueError('Unsafe Java dependency')
        entries.append(str(path))
    return ':'.join([str(build / 'test-classes'), str(build / 'classes'), *entries])


if __name__ == '__main__':
    # No user-controlled destination or executable selection.
    fixture = BASE / 'state'
    print(validated_classpath(read_private(fixture / 'classpath'), pathlib.Path.home() / '.m2/repository', BASE.parents[2] / 'Backend/target'))

#!/usr/bin/env python3
"""Reuse selected reviewed CI bootstrap bodies; never execute workflow actions."""
import pathlib
import re
import sys

root = pathlib.Path('/workspace')
names = {
    'roles': 'Initialize isolated PostgreSQL roles and databases',
    'credentials': 'Configure ephemeral restricted database credentials',
    'routing': 'Install isolated tenant routing test fixtures',
    'baseline': 'Explicitly baseline administrator-provisioned central V1 schemas',
    'migrations': 'Apply and attest central migrations without HTTP',
    'tenant-security': 'Install isolated tenant credential lifecycle test fixtures',
    'certificates': 'Generate ephemeral administrator authenticator test certificates',
}
def render(root, selection):
    if selection not in names:
        raise SystemExit('Unknown reviewed CI bootstrap step')
    name = names[selection]
    workflow = (root / '.github/workflows/backend-ci.yml').read_text()
    steps = re.split(r'^      - name: ', workflow, flags=re.M)[1:]
    matches = [s for s in steps if s.splitlines()[0] == name]
    if len(matches) != 1:
        raise SystemExit('Expected exactly one reviewed CI bootstrap step: ' + name)
    body = matches[0].split('        run: |\n', 1)[1]
    lines = []
    for line in body.splitlines():
        if line and not line.startswith('          '):
            break
        lines.append(line[10:] if line else '')
    # GitHub consumes these directives; a plain Linux log would expose the secret.
    lines = [line for line in lines if not line.strip().startswith('echo "::add-mask::')]
    text = '\n'.join(lines) + '\n'
    if '${{' in text:
        raise SystemExit('Unresolved workflow expression')
    text = text.replace('--host localhost', '--host saas2-sonar-verification-db')
    text = text.replace('-h localhost', '-h saas2-sonar-verification-db')
    text = text.replace('HICH_FIXTURE_ADMIN_HOST=localhost HICH_FIXTURE_HOST=localhost',
                        'HICH_FIXTURE_ADMIN_HOST=saas2-sonar-verification-db HICH_FIXTURE_HOST=saas2-sonar-verification-db')
    return text


if __name__ == '__main__':
    if len(sys.argv)!=2:
        raise SystemExit('Exactly one reviewed CI bootstrap step required')
    print(render(root,sys.argv[1]),end='')

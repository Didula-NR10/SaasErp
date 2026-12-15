"""Bind the memory approval to source and installation bytes, excluding secrets/build output."""
import hashlib
import pathlib

ROOT = pathlib.Path(__file__).resolve().parents[3]

def digest():
    paths = list((ROOT/'Backend/src/main').rglob('*.java'))
    paths += list((ROOT/'Backend/src/test').rglob('*.java'))
    paths += list((ROOT/'Backend/src/main/resources/db/migration').rglob('*.sql'))
    paths += list((ROOT/'Backend/src/main/resources').rglob('*.properties'))
    paths += list((ROOT/'Backend/src/main/resources').rglob('*.yml'))
    paths += list((ROOT/'infrastructure/postgres').rglob('*.sql'))
    paths += list((ROOT/'infrastructure/phase07/isolated').glob('*.py'))
    paths += list((ROOT/'infrastructure/phase07/isolated').glob('*.sh'))
    paths += list((ROOT/'infrastructure/phase07/isolated').glob('*.yml'))
    paths += [ROOT/'Backend/pom.xml',ROOT/'infrastructure/phase07/isolated/Dockerfile',ROOT/'.github/workflows/backend-ci.yml']
    paths += [ROOT/p for p in (
        '.github/scripts/verify-phase07-ci.mjs',
        '.github/scripts/phase07-ci.test.mjs',
        'infrastructure/phase07/pending/V49__bounded_physical_capacity.sql',
        'infrastructure/postgres/21_configure_tenant_resource_policy.sql',
        'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java',
        'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningFixture.java')]
    result=hashlib.sha256()
    for path in sorted(set(paths)):
        result.update(str(path.relative_to(ROOT)).encode()+b'\0'+path.read_bytes()+b'\0')
    return result.hexdigest()

def main():
    import json
    import sys
    import os
    from private_state import report_path, read_private
    if len(sys.argv)!=2:
        raise SystemExit('Exactly the approved memory report path is required')
    approved=report_path(sys.argv[1], os.environ.get('GITHUB_ACTIONS')=='true', os.environ)
    report=json.loads(read_private(approved))
    if report.get('source_sha256')!=digest():
        raise SystemExit('Source changed after memory verification; policy installation rejected')


if __name__=='__main__':
    main()

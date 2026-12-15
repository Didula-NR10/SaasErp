#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077
base=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
cd "$base"
python3 release_digest.py "$base/state/memory-report.json"
python3 - <<'PY'
import json,pathlib,time
r=json.loads(pathlib.Path('state/memory-report.json').read_text())
assert r['status']=='PASS', 'Memory safety gate has not passed'
assert r['samples'] and time.time()*1000-r['samples'][-1]['epoch_ms']<3600000, 'Memory evidence is stale'
root=pathlib.Path('../../..')
manager=(root/'Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProvider.java').read_text()
assert 'MAX_CONNECTIONS_PER_COMPANY=8' in manager, 'Policy preparation is incomplete: runtime pool still at 2'
assert not (root/'Backend/src/main/resources/db/migration/platform/V49__bounded_physical_capacity.sql').exists(), 'Do not include V49 during pre-gate bootstrap'
assert (root/'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantIdleReclamationPostgresTest.java').exists(), 'Cross-process reclamation implementation and regressions are incomplete'
PY
dc=(docker compose -p phase07isolated -f "$base/compose.yml")
run(){
 # Only the existing separate-UID boundary verifier needs a trusted root caller.
 if [[ "$1" == boundary ]]; then
  "${dc[@]}" exec -T --user 0:0 runner bash /workspace/infrastructure/phase07/isolated/exec.sh "$@"
 else
  "${dc[@]}" exec -T runner bash /workspace/infrastructure/phase07/isolated/exec.sh "$@"
 fi
}
# Activate the additive migration in this disposable source copy only, after memory PASS.
cp ../pending/V49__bounded_physical_capacity.sql ../../../Backend/src/main/resources/db/migration/platform/V49__bounded_physical_capacity.sql
run step migrations > state/policy-installation.log 2>&1
run policy-roles > state/policy-role-installation.log 2>&1
run compile > state/policy-compile.log 2>&1
run focused > state/focused.log 2>&1
run guards > state/guards.log 2>&1
run capacity smoke /workspace/infrastructure/phase07/isolated/state/smoke > state/smoke.log 2>&1
run capacity diagnostic25 /workspace/infrastructure/phase07/isolated/state/smoke25 > state/smoke25.log 2>&1
run capacity acceptance /workspace/infrastructure/phase07/isolated/state/acceptance > state/acceptance.log 2>&1
run verify > state/integrated-maven.log 2>&1
run boundary > state/execution-boundary.log 2>&1
sha256sum --check state/migrations-before.sha256 > state/migration-integrity.log
printf '{"status":"PASS","scope":"isolated-local-acceptance"}\n' > state/acceptance-result.json

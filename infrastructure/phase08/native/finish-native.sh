#!/usr/bin/env bash
# Workspace only: reuse the existing restricted verifier, never administrator credentials.
set -euo pipefail
set +x
umask 077
cd /workspace
case ${1:-} in --recover|--verify|--accept) mode=$1;; *) exit 64;; esac
export PHASE08_TEST_ENV_FILE=/tmp/stage02fg/environment PHASE08_NATIVE_VERIFICATION_APPROVED=true
export PHASE08_NATIVE_BUNDLE_SHA=1a5fdb2357a15f64647ca94bcfb1b217dc4f90dcf220e9c107d8ce3c6c2a2c23
for name in JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS CLASSPATH; do unset "$name"; done
# Existing accepted sources/classes and fixed private-file reader remain pinned.
printf '%s  %s\n' "$PHASE08_NATIVE_BUNDLE_SHA" docs/erp/evidence/phase08-stage02/stabilization-files.sha256 | sha256sum --strict --quiet -c -
sha256sum --strict --quiet -c docs/erp/evidence/phase08-stage02/stabilization-files.sha256
printf '%s  %s\n' 4660983e1c358d3c8f438208e52ced68a137b13133b82bcd8c71f907a59a6304 infrastructure/phase08/native/workspace-transport.cjs | sha256sum --strict --quiet -c -
receipt() {
node - "$1" <<'JS'
const assert=require('node:assert/strict');
const {EvidenceStore}=require('/workspace/infrastructure/phase08/native/workspace-transport.cjs');
const store=new EvidenceStore(), journal=store.journal(), bundle=process.env.PHASE08_NATIVE_BUNDLE_SHA;
const cases=['legacy-upgrade-no-billing-effects','committed-migration-recovery','stale-token-and-wrong-identity-denial','fresh-v3-activation','renewal','cross-tenant-denial','rollback','feature-fail-closed','exact-cleanup'];
if(journal.state==='COMPLETE') {
  const report=store.report();
  assert.equal(journal.bundle,bundle);assert.equal(report?.status,'PASS');
  assert.equal(report.protocol,'phase08-native-stabilized-v1');assert.equal(report.bundle,bundle);
  assert.deepEqual([...journal.completed].sort(),[...cases].sort());assert.deepEqual([...report.cases].sort(),[...cases].sort());
}
if(process.argv[2]==='accept') {
  assert.equal(journal.state,'COMPLETE');
  store.save('acceptance.json',JSON.stringify({status:'PASS',protocol:'phase08-native-stabilized-v1',bundle,cases:9,nativeCleanup:true,authorityPreserved:true,hostCleanup:'PASS'})+'\n',false);
} else process.stdout.write(journal.state+'\n');
JS
}
if [[ $mode = --accept ]]; then
  receipt accept
  printf 'PASS native acceptance and owner postflight/temporary cleanup; stage-completion regression review still required\n'
  exit 0
fi
state=$(receipt state)
if [[ $state = RUNNING ]]; then
  bash infrastructure/phase08/native/verify-core.sh --recover
  [[ $(receipt state) = RECOVERED ]]
fi
[[ $mode != --recover ]] || exit 0
bash infrastructure/phase08/native/host-workspace-preflight.sh --pre
if [[ $(receipt state) != COMPLETE ]]; then
  if bash infrastructure/phase08/native/verify-core.sh --verify; then :; else
    code=$?
    # Native Java/timeout has exited. Existing recovery refuses a live original process.
    if [[ $(receipt state) = RUNNING ]]; then bash infrastructure/phase08/native/verify-core.sh --recover || printf 'BLOCKED owned cleanup; retain private journal\n' >&2; fi
    exit "$code"
  fi
fi
[[ $(receipt state) = COMPLETE ]]
bash infrastructure/phase08/native/host-workspace-preflight.sh --post

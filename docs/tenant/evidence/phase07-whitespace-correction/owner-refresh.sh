#!/usr/bin/env bash
# OWNER ONLY. Refresh the existing staged feature; never reset the index.
# Codex writes/syntax-checks this file but must never execute it.
set -euo pipefail
cd /workspace
[[ "$(git branch --show-current)" == "feat/tenant-provisioning" ]]

git add -- \
  .gitattributes \
  .github/scripts/tenant-credential-pools.test.mjs \
  Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java \
  infrastructure/postgres/tenant_provisioning_execution_capabilities.sql \
  docs/tenant/phase07-stage01-security-design.md \
  docs/tenant/evidence/phase07-whitespace-correction/

# Validate staged AND working immutable bytes, including the PowerShell CRLF blob.
node <<'NODE'
const fs=require('fs'),crypto=require('crypto'),assert=require('node:assert/strict'),cp=require('child_process');
const entries=JSON.parse(fs.readFileSync('docs/tenant/evidence/phase07-whitespace-correction/preserved-bytes.json','utf8'));
entries.push({path:'infrastructure/postgres/tests/phase07-memory-gate.ps1',sha256:'d464be8be7ace337c4d2234e3ac169eb6362c5d1cbc7114f93db6f5d03357ef4'});
for(const {path,sha256}of entries){
 for(const bytes of [fs.readFileSync(path),cp.execFileSync('git',['show',':'+path])]){
  assert.equal(crypto.createHash('sha256').update(bytes).digest('hex'),sha256,path);
 }
}
console.log('PASS staged and working immutable migration/evidence/PowerShell bytes');
NODE

git diff --cached --check
git commit -m "feat(tenant): close Phase 07 local launch acceptance for 20 users"
git push --set-upstream origin feat/tenant-provisioning

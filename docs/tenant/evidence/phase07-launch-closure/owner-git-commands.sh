#!/usr/bin/env bash
# OWNER ONLY. Codex prepared and syntax-checked this file; never executed it.
set -euo pipefail
cd /workspace
node -e 'if(require("./docs/tenant/evidence/phase07-launch-closure/report.json").status!=="PASS")process.exit(1)'
[[ "$(git branch --show-current)" == "feat/tenant-provisioning" ]]
git diff --cached --quiet
mapfile -t phase07_paths < docs/tenant/evidence/phase07-launch-closure/owner-stage-paths.txt
[[ ${#phase07_paths[@]} -gt 0 ]]
git add -- "${phase07_paths[@]}"
git diff --cached --check
git commit -m "feat(tenant): close Phase 07 local launch acceptance for 20 users"
git push --set-upstream origin feat/tenant-provisioning

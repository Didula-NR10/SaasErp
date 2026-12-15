# Owner-only Git commands

Run only after the final local receipt says PASS. Review the issue matrix and exact CPD dispositions first. These commands publish only the feature branch; they do not approve production or the outstanding 100-user expansion gate. Codex has not staged, committed or pushed anything.

From `/workspace`, in Bash:

```bash
set -euo pipefail

node --input-type=module - <<'JS'
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
const receipt=JSON.parse(readFileSync('docs/tenant/evidence/phase07-sonar25/verification.json'));
if(receipt.local_final_status!=='PASS')throw new Error('Final local verification has not passed; do not publish');
for(const item of [...receipt.tested_source_files,...JSON.parse(readFileSync('docs/tenant/evidence/phase07-whitespace-correction/preserved-bytes.json'))]){
  if(createHash('sha256').update(readFileSync(item.path)).digest('hex')!==item.sha256)
    throw new Error('Source changed after verification: '+item.path);
}
JS

test "$(git branch --show-current)" = 'feat/tenant-provisioning'
git diff --check
git add --pathspec-from-file=docs/tenant/evidence/phase07-sonar25/staging-paths.txt
git diff --cached --check
git diff --cached --stat
git commit -m "fix(quality): address phase07 SonarCloud findings"
git push --set-upstream origin feat/tenant-provisioning
```

SonarCloud must then reanalyze PR25 and verify coverage >=80%, duplication <=3%, reliability A and security A. The ten documented individual dispositions require owner review and authorized Sonar issue administration; no remote issue state has been changed by this task. Do not merge while required hosted checks or the quality gate fail. BR-LAUNCH-STAFF-10, V49 memory/installation and 100-user expansion remain outstanding.

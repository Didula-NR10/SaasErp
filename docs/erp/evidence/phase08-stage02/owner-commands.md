# Owner-only review commands

Stage02 native acceptance and the owner-host administrator postflight/cleanup receipt are PASS. TEST25 is installed and scoped recovery passed. Do not rerun the [completed owner invocation](../../phase08-stage02-grants-and-native-verification.md#consolidated-stabilization-checkpoint--owner-command-executed) or native cases. The full Maven run launched without protected fresh-database fixture configuration failed. No separate fresh local fixture or Docker access is available in this workspace. The owner can use the reviewed `.github/workflows/backend-ci.yml` launch bootstrap on a feature branch to run the mandatory Maven gate against fresh PostgreSQL/Redis services. Inspect its full test, cleanup and quality results before Stage02 closure.

The workspace remains on main with an empty index. After reviewing the exact manifest, the project owner alone may create a feature branch and publish this source to trigger the fresh CI gate:

```bash
cd /workspace
git diff --check
git switch -c feat/phase08-stage02
git add --pathspec-from-file=docs/erp/evidence/phase08-stage02/staging-paths.txt
git diff --cached --check
git diff --cached --stat
git commit -m "feat(erp): stabilize fenced core upgrades and native acceptance"
git push --set-upstream origin HEAD
```

Wait for the feature-branch backend CI launch job and inspect the complete Maven result and fixture postflight. A commit or push alone does not close Stage02. Codex executed no Git mutation or branch switch. Do not stage .phase07-memory-gate, private environment/key/recovery files or Backend/target outputs. The tracked checksum manifest references local artifacts for verification; the artifacts themselves are excluded.

# Owner-only review commands

Stage02 native acceptance, owner-host postflight and fresh-fixture Backend CI are PASS. Security CI run `50990109896` failed only its dependency and packaged-JAR vulnerability scans. The scoped Tomcat 11.0.29 patch clears both scans locally; a fresh remote Security CI run remains pending. Do not rerun the [completed owner invocation](../../phase08-stage02-grants-and-native-verification.md#consolidated-stabilization-checkpoint--owner-command-executed) or native cases.

The workspace is already on `feat/phase08-stage02` with an empty index. The unrelated pre-existing edit to `JdbcTenantProvisioningStoreTest.java` stays unstaged. After reviewing this security patch, the project owner alone may run:

```bash
cd /workspace
git diff --check
git add Backend/pom.xml docs/erp/phase08-stage02-execution.md docs/erp/evidence/phase08-stage02/owner-commands.md
git diff --cached --check
git diff --cached --stat
git commit -m "fix(security): patch embedded Tomcat CVE-2026-118028"
git push --set-upstream origin HEAD
```

Wait for the feature-branch Security CI rerun and inspect both vulnerability scans and its complete JAR inventory gate. A commit or push alone does not establish scanner PASS. Codex executed no Git mutation or branch switch. Do not stage `.phase07-memory-gate`, the unrelated test edit, private environment/key/recovery files or `Backend/target` outputs. The prior tracked checksum manifest references local native artifacts for verification; those artifacts remain excluded.

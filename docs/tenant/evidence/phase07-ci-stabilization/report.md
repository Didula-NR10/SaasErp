# Phase 07 comprehensive CI stabilization

Updated 2026-12-14 UTC. Base commit: `1fe42764d9a21ba2f3ceecaf348c8045466f1b6c`.

**Local scoped preflight PASS; final hosted launch PENDING; expansion and production remain OUTSTANDING.** No Git mutations or external workflow dispatch were performed. No new capacity run or full Maven run was performed.

## Root causes and corrections

1. **Lost memory failure evidence.** [Backend run49217220335/job151410350415](https://github.com/Didula-NR10/SaasErp/actions/runs/49217220335/job/151410350415) completed fresh central migrations, native cleanup reconciliation and Redis setup. Cleanup COMMIT is logged at05:10:08.489 UTC; collector FAIL at05:10:08.749 UTC. It printed only a report path. GitHub's artifact API returns total_count=0. The actual report is unrecoverable from this completed runner. Baseline reserve insufficiency, engine/configuration mismatch and execution/measurement failure cannot be distinguished retrospectively. Timing alone proves none of them. Memory safety is NOT approved. The failed command stopped before V49 copy/installation.
2. **Launch incorrectly required expansion.** Every push previously entered the expanded-policy memory gate and would activate V49 after PASS, then ran unfiltered expanded native expectations. Push/PR/default dispatch now select launch V48 and explicit baseline-native fixtures. Only the already owner-deferred TenantIdleReclamationPostgresTest tag is excluded in launch; a source/argv verifier rejects any additional tagged class, unexpected policy source, wrong native flag or CLI override. Explicit expansion dispatch still requires all original gates. The job summary distinguishes scopes and does not imply100-user acceptance. Launch timeout stays25min; expansion90min permits its unchanged36-minute matrix plus focused/native/integrated checks.
3. **Diagnostic classification needed specificity.** Typed safety/configuration failures prevent a measured512MiB reserve deficit being mislabeled as telemetry failure. Stages, reasons and failure kind are printed and retained in the selected memory JSON on success/failure. Six pure classification checks complement the eight unchanged numerical budget checks. No reserve, backend budget, workload or SLO was relaxed. Source binding includes the new scope selector and its guards.
4. **Historical Gitleaks false positive.** [Security run49217220333](https://github.com/Didula-NR10/SaasErp/actions/runs/49217220333), rule generic-api-key, immutable fingerprint `1fe42764d9a21ba2f3ceecaf348c8045466f1b6c:.github/scripts/tenant-provisioning.test.mjs:generic-api-key:171` spans lines171-172. Private inspection proves its matched value equals the SHA-256 of the reviewed SQL function body at that commit; it was never a credential. The exact fingerprint, immutable line hash and function provenance were added to the existing disposition ledger and both independent strict assertions. No secret value is printed; no rotation is needed. Current test-data checksums are explicitly algorithm-qualified, preserving all14 independently reviewed pins and avoiding a new false positive at the next commit. No blanket path/rule exception was added.
5. **Downstream readiness made explicit.** Node22 is pinned with the existing reviewed action for reproducible LCOV. New restricted READ ONLY postflight checks validate V48/V49 selection, both migration versions, scoped native companies/schemas/roles, contexts, generations, physical reservations, queues, budgets and catalog-journal closure. They retain unrelated historical identities instead of deleting them. Failure cleanup remains always-on. Only non-secret measurement files are eligible for diagnostic artifacts.

## Scope and unchanged acceptance

Launch is20 concurrent users globally, assuming at most10 staff/company. The accepted sustained2x10 and20x1 cohorts,40-user distributed PASS and840-test historical Maven PASS are reused at their original verification point. BR-LAUNCH-STAFF-10 enforcement remains a separate unmet production requirement.

V48 remains2 physical/company,24 global tenant physical, runtime control1 + worker control1, in-flight12/company, generations25, queue64 and deadline2s. Schema-per-tenant PostgreSQL, Spring Boot monolith, authenticated tenant authority, Redis TLS/ACL and credential isolation are unchanged.

V49 remains inactive locally. Future8/company,56 physical, runtime control2 + worker1 still require actual memory/source approval. Expansion native reclamation, original100-user1/10/25-company matrix, exact operation rate/read-write mix, durations, latency/error/isolation/reconciliation thresholds and final unfiltered Maven are mandatory; none is certified PASS here.

## Backend workflow matrix

Statuses describe actual evidence, not presumed execution. Hosted reuse refers to the complete cited failure log and unchanged upstream initialization. Component PASS does not mean the whole fresh job has run.

| Step | Verification | Evidence / remaining execution |
| --- | --- | --- |
| Checkout source code | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Setup Node 22 for CI guards and LCOV | LOCAL PASS / HOSTED PENDING | Pinned existing reviewed Node22 action; local Node22 + genuine LCOV validated. |
| Setup Java 21 | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Verify Java and Maven | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Declare launch versus expansion acceptance scope | LOCAL PASS | Actual Bash execution of launch, expansion and invalid modes; explicit outstanding-gate summary. |
| Initialize isolated PostgreSQL roles and databases | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Configure ephemeral restricted database credentials | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Install isolated tenant routing test fixtures | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Explicitly baseline administrator-provisioned central V1 schemas | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Apply and attest central migrations without HTTP | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Install isolated tenant credential lifecycle test fixtures | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Generate ephemeral administrator authenticator test certificates | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Install isolated Redis ACL and TLS fixtures | HOSTED PASS (reused) | Complete latest hosted log; same bootstrap/helper inputs; static/shell and security guards checked. |
| Attest native cleanup bootstrap before verification | HOSTED PASS (reused) | Same script20 committed in this base: DO/CREATE/DO/COMMIT succeeded before memory; relocated unchanged for both scopes. |
| Verify memory before installing approved Phase 07 physical policy | EXPANSION OUTSTANDING | Past FAIL reason lost; no artifact exists. New diagnostics, classification and unchanged budget checked; full collector unavailable locally. V49 remains gated. |
| Retain expansion memory evidence on every outcome | LOCAL CONFIG PASS / HOSTED PENDING | Pinned upload action; always-on-attempt; exact JSON only, missing report fails; no key directories uploaded. |
| Focused expansion regressions and smoke | EXPANSION OUTSTANDING | Native reclamation explicitly selected; unchanged smoke and 25-company diagnostics precede matrix; no local workload rerun. |
| Require complete approved 100-user expansion matrix | EXPANSION OUTSTANDING | Original 1/10/25-company, 100 ops/s, 120s warmup + 600s measurement and SLOs retained. |
| Retain expansion capacity measurements on every outcome | LOCAL CONFIG PASS / HOSTED PENDING | Selected metric reports and cleanup markers only; always-on-attempt; no private fixtures uploaded. |
| Build and run tests | LOCAL SELECTOR PASS / HOSTED PENDING | Real CLI forwards fixed Maven argv and child failures. Launch defers only the unique approved tag; expansion has no exclusions. Historical 840 tests and prior42 focused tests reused. |
| Verify fixture cleanup and installed policy | LOCAL NATIVE PASS / HOSTED PENDING | Both V48 databases pass new restricted read-only SQL; both reject wrong policy and runtime identity. Journal absence + exact Native fixture scope; unrelated historical roles retained. |
| Verify restricted web process and erase privileged test secrets | LOCAL/PRIOR EVIDENCE / HOSTED PENDING | Four actual separate-UID verifier regressions PASS; historical accepted artifact boundary PASS reused. New hosted artifact boundary not yet reached. |
| Remove privileged test secrets on failure | HOSTED PASS (reused) | Always-cleanup executed in failed run; private file paths unchanged; postflight precedes erasure. |
| Require generated JaCoCo XML coverage | PRIOR EVIDENCE / HOSTED PENDING | Historical integrated XML/840-test acceptance retained. Fresh launch Maven/JaCoCo generation is not rerun here. |
| Record genuine CI guard coverage | LOCAL PASS | Exact CI instrumented command:142/142, nonempty LCOV; nine additional Redis/execution guards pass. |
| Determine supported SonarCloud Free-plan analysis scope | LOCAL PASS / REMOTE PENDING | Actual feature-branch scope command returns required=false and explicitly does not claim quality-gate PASS; main/PR rules tested. |
| Require trusted SonarCloud analysis configuration | LOCAL GUARDS PASS / REMOTE GATE | Missing configuration/untrusted fork rejected without token exposure. Actual repo credentials and trusted main/PR analysis remain external. |
| Prepare Java analysis libraries from resolved dependencies | CONFIG AUDITED / HOSTED PENDING | Existing dependency copy, timeout and exact compiled/library paths preserved; dependencies already resolve in hosted Security CI. |
| Analyze Java and frontend with SonarCloud and enforce quality gate | REMOTE GATE | Main/PR blocking gate and exact existing exclusions preserved. Unsupported standalone feature analysis is explicitly skipped, never PASS. |

## Security workflow matrix

| Step | Verification | Evidence / remaining execution |
| --- | --- | --- |
| secret-scan / Checkout repository | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| secret-scan / Install checksum-verified protected Gitleaks | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| secret-scan / Scan Git history | SCOPED HISTORY/PATCH CHECKED; HOSTED PENDING | One hosted digest false positive dispositioned. All148 local-ref commits scanned:11 only in unrelated non-pushed agent refs,0 in the25-commit push ancestry. Broader CLI exit1 retained; prospective patch0 findings. |
| vulnerability-scan / Checkout repository | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Setup Java 21 and Maven cache | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Provision protected Java and verified Trivy | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Provision independently verified protected Maven | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Verify packaged scan security guards | LOCAL PASS | Covered by151 current guards including exact scanner flags, protected identities, inventory completeness, traversal/ZIP/environment attacks and35 precise exception assertions. |
| vulnerability-scan / Resolve Maven dependencies | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Configure Trivy cache | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Restore Trivy databases | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Update Trivy vulnerability and Java databases | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Save updated Trivy databases | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Scan dependency vulnerabilities | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Scan infrastructure configuration | LOCAL + HOSTED PASS | Pinned Trivy0.76.2: both Dockerfiles20 successful checks each,0 HIGH/CRITICAL failures. |
| vulnerability-scan / Package backend for dependency scanning | HOSTED PASS (reused) | Latest Security CI run49217220333 at this exact base; configuration/tool/dependency inputs unchanged and locally guarded. |
| vulnerability-scan / Scan packaged Spring Boot JAR and require complete Java inventory | HOSTED PASS (reused) | Hosted PASS with complete115 embedded dependency JAR inventory. No dependency or extractor change; expensive unchanged scan reused. |

## Actual local verification

- 142/142 guards PASS under the exact Backend CI V8/LCOV command; nonempty genuine LCOV. Nine additional Redis/separate-UID execution-boundary guards PASS. Total151 unique guard cases. Final scoped selector/bootstrap tests and new source-binding assertions also PASS.
- Native postflight: both existing V48 databases PASS; both reject a requested uninstalled49 policy and runtime-role caller. Six positive/negative cases, READ ONLY transactions only. No fixtures created or removed.
- Eight memory-budget cases PASS: full projected-slot arithmetic,512MiB exact boundary/one-byte deficit, container cap, swap/OOM, missing plateau, reconciliation and unmeasurable growth. Six failure-category cases PASS; Python AST/typed exception/source-digest checks PASS. Full collector CLI is not executable locally because the Python json standard-library module is missing.
- actionlint v1.7.12, verified against the official release asset digest, PASS on both workflows. All35 workflow Bash bodies and seven LF Linux helpers PASS syntax checks. Actual scope-summary Bash cases launch/expansion/invalid PASS.
- Trivy0.76.2 local configuration scan exits0: .devcontainer/Dockerfile20/20 and isolated Dockerfile20/20, zero HIGH/CRITICAL findings. Infrastructure scanner rules unchanged. Hosted dependency and packaged scans PASS at this base, inventory115/115; reused because dependency/extractor inputs did not change.
- Gitleaks8.30.1 prospective changed-source scan has0 findings, including the added public report. **Broader local all-ref CLI exit1 is retained:** all148 local commits were swept;11 matches occur only in the unrelated Codex checkpoint root f59f0a5f6267223a11413a4dae20b65df9636246, reachable solely through local refs/agents checkpoint refs. Every line exactly matches a prior owner-reviewed synthetic/public line. None is in the25-commit feature ancestry intended for the explicit push. That ancestry has0 unresolved findings and was covered by the superset scan. No extra exceptions were added for those checkpoint refs, no refs were deleted and the workflow's full-history scanner command was not narrowed. The hosted failure itself had exactly1 finding, the now-dispositioned source digest. This is a scoped-history conclusion, not a claim that the unrelated all-ref CLI returned0.
- Security CI source remains unchanged. Main/PR Sonar configuration, exact existing exclusions, source/test/library paths and blocking quality-gate rules are preserved and guarded. Actual feature scope returns required=false with explicit NOT-PASS wording. Actual remote analysis and server-side quality gate are unverified.

## Integrity and safety

202 original migration/evidence preservation pins match;88 tracked migration files match HEAD byte-for-byte. Applied V34 and all historical capacity/launch receipts are unchanged. No applied migration, role, SQL runtime function, resource policy or Git history was modified. The new SQL is a read-only CI audit, outside all Flyway locations.

Accepted artifact: `sha256:8e7b659103876e76a75348d9ebf882989a5da0e3bea93744feb2f6cb08b8a6ca`. The48-object historical exception proof archive is unchanged: `sha256:b6a2de76685201f221fe7b60d10ca4d49a7070bb9d20817ad5c1a7ea82f033cf`. Local V49 source/API absence is confirmed. All actual database probes were bounded and read-only; no database recovery, container restart, volume reset or privileged installation was performed.

## Remaining unverified prerequisites

- No Docker CLI/socket or isolated administrator fixture is available here; no development database was reset to simulate freshness. The unchanged fresh initialization was observed on the hosted run, but the newly selected launch sequence, final Maven package, final artifact startup and post-test cleanup must still run end-to-end on the next hosted job.
- Full memory collection cannot run in this workspace: Docker and the complete Python JSON standard library are unavailable. The historical report cannot be recovered. The explicit future expansion gate must collect a new valid report and prove safety before V49 activation; its current status is OUTSTANDING, not hardware-insufficient and not PASS.
- Upload-artifact delivery and actual new job-summary rendering require hosted execution; paths/conditions/permissions and local Bash behavior were checked.
- Actual SonarCloud repository credentials, trusted main/PR analysis and remote quality gate remain required. Independent security review, staff-quota enforcement and production TLS/configuration gates remain open.
- The broader unrelated local-ref Gitleaks exit1 is disclosed above. Only the reviewed feature branch is recommended for push; never push all local refs or checkpoints.

## Evidence receipt

Full logs were retrieved via read-only GitHub APIs. Raw logs/private scanner inspection remain private under /tmp/phase07-stabilization and /tmp/phase07-hosted-ci; no credential-bearing log bundle is committed. Key receipt digests:

| Evidence | SHA-256 |
| --- | --- |
| Complete Backend run log archive | `sha256:29cf1e7d4b0abfa20dd7c1f3d9b6b4549e1f36c4c94d0a113156a934f566eae4` |
| Complete Security run log archive | `sha256:d8504c9998f16dd2f7dd21ca270b1de0d53b89e258e616de8aac7363a906cf34` |
| Final instrumented guards | `sha256:25ad945f336d208ece5ebd952d94a89109224a565fed83e72fa1ee33a09b240d` |
| Additional security guards | `sha256:208816e4573d8d1e7cb758ea0d52a9a176cb4280ab0710675a2db479784da46c` |
| Native positive postflight | `sha256:953847e2706e20b364c99ab83e7ea9cf7ea9e4aeb4336c73b44aba12c186f4fb` |
| Native negative postflight | `sha256:37b2ac23f1eebe72227cfb8259a0b6751f03d6601922057a763468ca3bc4ec4d` |
| Numerical/classification checks | `sha256:ab232631718d6163741cff4185a96204ffafc5806d92a0056b27f2bf73af099c` |
| All-ref redacted Gitleaks report | `sha256:62a5b90f10470a7a1b341e64a61c75075d07c091b14d4e6ffb7ca2193ad8f409` |
| History scope/approved-source proof | `sha256:25d99e8edb61f9f464afb0530b33586dbaeb8ce55bb149166788f28e3f16627a` |
| Local Trivy configuration report | `sha256:26d707d8c87a4a97643830b538fae64b5c3b0dff6237822f4a058c7232a8732f` |

Modified source/documentation files (this report is excluded from its own hash list):

| File | SHA-256 |
| --- | --- |
| .github/gitleaks-reviewed-findings.json | `sha256:2fa54fd293bad491e5a0ab6a3af1c82d8e4a2a8f40ebd8138939dadc6d128ec5` |
| .github/scripts/devsecops-foundation.test.mjs | `sha256:d171bace8f4364e1b930cff32bbc1c191507c29995c97a42dc428475bcc419eb` |
| .github/scripts/phase07-ci.test.mjs | `sha256:260fdd71161cc7c629de9ac700ba34c0f4c65d8d4423a7c9fd426d22a34054d3` |
| .github/scripts/security-ci.test.mjs | `sha256:4e9dab911d0d079fec188cc453ee0e6fd4d0014415265014098a7f7ed8bdc84e` |
| .github/scripts/tenant-credential-pools.test.mjs | `sha256:befa9a2c292378c61214419c075214a120be12d51c5d6c4023f7fcffc238fc2a` |
| .github/scripts/tenant-provisioning.test.mjs | `sha256:3fb3c8e04e6420d4648e85f1586aa770ae1307c5bd31312c2f1bc0d094927629` |
| .github/scripts/verify-phase07-ci.mjs | `sha256:979abb30d50eb58a4c1c49b141814d67ac653ffb9754d637b2adacf7b1aa0e01` |
| .github/workflows/backend-ci.yml | `sha256:4fa42c6c52bdc1b73807cfa3613069a86ac6a969dcd03ec146e1176b9ac287b2` |
| .gitleaksignore | `sha256:3f808634945c75b96331f8c83c7935965dbee4afe6fca7f26aaa68939660e1bd` |
| docs/tenant/phase07-stage01-security-design.md | `sha256:0ffd29d13fe54b5c8f779b9ca8872a91bfffdfff84ebfadf97b90d3ff88dba75` |
| infrastructure/phase07/isolated/check_memory_budget.py | `sha256:af231a72774aa930e9bc7457bcce0501313957d9e8302dd243b7ded6798d6b42` |
| infrastructure/phase07/isolated/memory.py | `sha256:75b0ca9c8381b534d220b851415ab898597a1318959410177dcc6e0f15628b3b` |
| infrastructure/phase07/isolated/memory_budget.py | `sha256:158bc7d4eccb73cb972e4a86109eee69a4a4b22f1e6dd4c6bce39dda72dcc0a0` |
| infrastructure/phase07/isolated/release_digest.py | `sha256:b7e8a45ef1c4fae340229ce766b7c5f4a3b1389e89b85a21682dd1447826e1e1` |
| infrastructure/postgres/tests/22_assert_ci_postflight.sql | `sha256:06053f3a00b09850117307c3b0c8ceb8516af1111a9b617f98acc13578ef13d8` |

## Owner-only Git commands

All locally executable checks above were performed; hosted-only limitations are explicit. These commands stage only this batch and push only the feature branch. Codex did not execute them.

```bash
set -euo pipefail
cd /workspace
test "$(git branch --show-current)" = "feat/tenant-provisioning"

git add -- \
  .github/gitleaks-reviewed-findings.json \
  .github/scripts/devsecops-foundation.test.mjs \
  .github/scripts/phase07-ci.test.mjs \
  .github/scripts/security-ci.test.mjs \
  .github/scripts/tenant-credential-pools.test.mjs \
  .github/scripts/tenant-provisioning.test.mjs \
  .github/scripts/verify-phase07-ci.mjs \
  .github/workflows/backend-ci.yml \
  .gitleaksignore \
  docs/tenant/evidence/phase07-ci-stabilization/report.md \
  docs/tenant/phase07-stage01-security-design.md \
  infrastructure/phase07/isolated/check_memory_budget.py \
  infrastructure/phase07/isolated/memory.py \
  infrastructure/phase07/isolated/memory_budget.py \
  infrastructure/phase07/isolated/release_digest.py \
  infrastructure/postgres/tests/22_assert_ci_postflight.sql

git diff --cached --check
git diff --cached --stat
git commit -m "fix(ci): separate launch scope and stabilize security preflight"
git push origin feat/tenant-provisioning
```

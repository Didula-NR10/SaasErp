# Phase 06 DevSecOps and Git checkpoint review

Status: **Immediate foundation corrections locally verified — hosted verification remains open.**
Date: 2026-12-03 UTC. Phase 06 local acceptance remains S08-ACCEPT-01;
production remains NO-GO. No Phase 07 implementation, push, remote merge or deployment.

## Original requirements and scope

The [numbered roadmap crosswalk](security-requirements-traceability-matrix.md#roadmap-and-workstream-crosswalk)
and [canonical requirements](security-requirements.md) remain authoritative. README.md
is empty; no separate original tool-by-tool roadmap was found in targeted repository
inspection. Phase 01 covers CI maintenance, Phase 02 architecture, Phase 10 frontend
integration, Phase 11 security/performance verification and Phase 12 production/
infrastructure/recovery. A later phase never waives an applicable earlier P0 gate.

This review originally found missing frontend CI/Dependabot, broken local native
frontend dependencies, mutable Action tags, no independent Gitleaks archive check,
and unverified SAST/hosted controls. The owner then authorized these foundation
corrections and conditional local commits. No billing implementation, applied
migration, backend test, POM or architecture change is required. The 584-test/53-suite
Stage 07 Maven evidence, including 14 ArchUnit checks, remains valid and was not rerun.

## Permanent owner-only Git rule

AGENTS.md retains all prior approved content and now permanently states: only the
project owner performs remote pushes; Codex must never git push/force-push, publish
branches, merge remotely or trigger production deployment. Local commit permission
never authorizes remote publication. The original approved efficiency content and
five-line owner-only rule are preserved unchanged in this correction.

## Requirements versus corrected implementation

| Item | Original phase / security requirement | Actual disposition |
| --- | --- | --- |
| Backend CI | 01 maintenance; 11/12 verification. SEC-SUPPLY-001/002, SEC-VERIFY-002 | Configured and locally guard-verified; actual hosted run remains unverified. Full Maven verification, restricted PostgreSQL/Redis bootstrap, tenant fixtures and generated authenticator certificates retained. |
| Frontend CI | 01 CI; 10 frontend. SEC-SUPPLY-001/002, SEC-CLIENT-001–003 | Added; locked npm installation with optional Linux bindings, Node 22, lint/build and execution of an existing test script if present. Explicitly reports no test pass when no runner/script exists. Hosted run pending. |
| Gitleaks | 01 maintenance; 11/12 supply verification. SEC-SUPPLY-002/003 | Protected checksum-verified installer added; actual full redacted local history scan passes after exact owner-approved historical false-positive dispositions. Hosted job pending. |
| Trivy filesystem/dependency/IaC/JAR | SEC-SUPPLY-002/003 | Existing checksum-verified protected provisioning and inventory gates retained. Local guard tests pass; actual current Trivy/CVE scan remains a hosted gate. |
| SonarCloud/SAST | SEC-SUPPLY-002, SEC-VERIFY-003 | Added blocking CI-based analysis of compiled Java and frontend application sources using existing SonarCloud. Existing 27 CPD-only exclusions are unchanged. Project credentials, actual analysis/rule coverage and remote quality gate require owner verification. |
| Dependabot | SEC-SUPPLY-003/005 | Added weekly npm (/Frontend), Maven (/Backend) and GitHub Actions updates, five open PRs per ecosystem. No automerge or vulnerability ignore rules. Hosted alerts/settings remain owner-controlled. |
| Action integrity | SEC-SUPPLY-001/003 | Every external uses reference in all three workflows is pinned to a verified immutable commit SHA; strict literal assertions cover all 10 uses. |
| ArchUnit/Node guards | 02 foundation and feature gates; SEC-VERIFY-002/003 | Retained 14/14 ArchUnit from Stage 07; fresh 59/59 Node guards, including all 47 baseline checks and new CI/integrity/disposition checks. |
| CodeQL/Semgrep | SEC-SUPPLY-002 | No second scanner added: existing SonarCloud is reused with explicit application roots/compiled Java/dependency inputs. Public repository visibility was confirmed via GitHub API; no private CodeQL licensing or additional scanner approval is assumed. Hosted Sonar language/rule applicability must still be verified. |
| Docker release/image scanning | 11 verification; 12 release. SEC-SUPPLY-002/004, SEC-INFRA-004 | Still deferred/not implemented. Development Dockerfile is not a production image pipeline; filesystem/JAR scans are not image scanning. |
| ZAP/Burp and k6 | 11 authorized DAST/pentest/performance. SEC-VERIFY-001/003, SEC-API-004 | Still deferred; no comprehensive pentest, staging attack or load test was added/run. |
| CycloneDX/SBOM/signing/provenance | 11 verification; 12 release. SEC-SUPPLY-004 | Still deferred/not implemented; inventory checking is not a release SBOM or provenance/signature. |
| Branch protection/deployment | SEC-SUPPLY-001/004, SEC-INFRA-005 | No checked-in production deployment job or write/OIDC deployment grant. Hosted rulesets, branch protections, Environments, Apps/webhooks/cloud auto-deploy integrations remain owner verification requirements. |

## Workflow behavior and safety

Exactly three workflows exist. All use contents:read and persist-credentials:false;
triggers are pushes to main/feat/**/fix/**/ci/**, PRs to main and manual dispatch.
No pull_request_target, deployment, registry push, production environment or write
OIDC/package permission is introduced.

- backend-ci.yml retains Java 21, PostgreSQL 17/Redis 7.4 and full clean/test-resource
  initialization. Job timeout is now 25 minutes, with a 20-minute test-step cap.
  This adds headroom to the measured local 14m17s run without removing timeout
  enforcement. Java analysis library preparation has a 3-minute cap; Sonar has
  an 8-minute cap and a 300-second quality-gate wait. Measure actual hosted timing.
- frontend-ci.yml uses npm ci --include=optional with the existing lockfile,
  npm run lint, npm run build and npm test only when a test script actually exists.
  No current frontend test runner/script or app test files exist; absence is stated
  in the job summary, not represented as passed tests. Job timeout is 10 minutes.
- security-ci.yml uses the new root-owned, fixed-path Gitleaks installer and full
  redacted history scan. Trivy retains protected tooling, current vulnerability/Java
  databases, HIGH/CRITICAL gates and complete packaged-JAR inventory checks. Both
  checkouts fetch full history, including the guard job's immutable finding proofs.
  Its -DskipTests package remains inventory packaging, not a replacement test gate.

A manual owner push matches CI triggers but no repository-defined production
workflow. Global push safety still requires owner inspection of external hosting,
GitHub Apps/webhooks and environment rules; local source inspection cannot certify
that every external deployment integration is disabled.

## SAST coverage and owner configuration

Existing SonarCloud is sufficient as the chosen SAST integration when the actual
project/language/rule/quality conditions are verified; no redundant or unapproved
scanner is added. CI analysis uses Backend/src/main and Frontend/src, backend tests,
compiled main/test classes and copied resolved Java dependencies. It reads the
unchanged .sonarcloud.properties (only the existing 27 exact CPD exclusions), then
waits for and fails on the real quality gate. No coverage/security/issue exclusion
or quality threshold is broadened. Missing settings and untrusted fork contexts
fail closed rather than silently skipping mandatory analysis.

Before owner publication/execution, configure repository variables SONAR_PROJECT_KEY
and SONAR_ORGANIZATION, and secret SONAR_TOKEN with appropriately scoped analysis
permission. Disable automatic analysis when switching this project to CI-based
analysis; confirm Java 21, JavaScript/React and the actual quality gate. Handle
Dependabot/fork credentials through an approved maintainer/trusted-branch policy;
never give untrusted code production credentials or treat missing analysis as passed.
The GitHub Actions log/step conditions and Sonar project settings must be inspected
for the exact pushed SHA. No remote Sonar result is claimed locally.

Primary reference: [SonarSource GitHub Actions guidance](https://docs.sonarsource.com/sonarqube-cloud/analyzing-source-code/ci-based-analysis/github-actions-for-sonarcloud.md).

## Immutable Action and executable provenance

These targets were resolved from official GitHub API tag refs on 2026-12-03; no
mutable tag remains in uses. Cache restore/save share the reviewed cache commit.

| Official repository/tag | Pinned commit |
| --- | --- |
| [actions/checkout@v6](https://api.github.com/repos/actions/checkout/git/ref/tags/v6) | `d23441a48e516b6c34aea4fa41551a30e30af803` |
| [actions/setup-java@v5](https://api.github.com/repos/actions/setup-java/git/ref/tags/v5) | `b6effb05e454b25005698d916606bdc6ffcbf961` |
| [actions/cache@v4](https://api.github.com/repos/actions/cache/git/ref/tags/v4) | `0057852bfaa89a56745cba8c7296529d2fc39830` |
| [actions/setup-node@v6](https://api.github.com/repos/actions/setup-node/git/ref/tags/v6) | `249970729cb0ef3589644e2896645e5dc5ba9c38` |
| [SonarSource/sonarqube-scan-action@v8](https://api.github.com/repos/SonarSource/sonarqube-scan-action/git/ref/tags/v8) | `70bad232163b09d998ea0707ee80c0ec80798c16` |

Gitleaks 8.30.1 archive SHA-256:
`551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb`.
It was independently verified against official release asset 378332058 and the
publisher checksum file, asset 378333193. The checksum file's own official digest
was also validated before comparing its archive entry. Expected digest is a source
constant, never learned from the downloaded archive/manifest at install time.

The production installer accepts no CLI/environment digest/URL/destination override;
it checks protected ownership/permissions, rejects existing/symlink destinations,
authenticates bytes before extracting only the gitleaks member into a new regular
file, checks executable version and records a protected installation manifest.
Local verification used an isolated private /tmp tool directory and the identical
pinned archive verifier; no executable/build output is committed. Existing Trivy
integrity and exact Sonar exclusions remain unchanged.

## Actual local verification

| Check | Actual result / evidence |
| --- | --- |
| Locked frontend dependency restoration | PASS: npm ci --include=optional --prefer-offline restored Linux optional bindings. package-lock.json is byte-unchanged. /tmp/devsecops-npm-ci.log. |
| Frontend lint | PASS / exit 0; npm run lint, existing rules unchanged. /tmp/devsecops-frontend-lint-fixed.log. |
| Frontend build | PASS / exit 0; npm run build, 34 modules transformed. Ignored dist output not committed. /tmp/devsecops-frontend-build.log. |
| Existing frontend tests | No configured script/runner/tests to execute; no pass invented. |
| Frontend dependency advisory scan | PASS / exit 0: npm audit --audit-level=high reported zero vulnerabilities. /tmp/devsecops-npm-audit.log. |
| Node CI/security/integrity guards | PASS 59/59, zero failures/skips/cancellations. /tmp/devsecops-final-guards.log. |
| YAML syntax/duplicate keys | PASS for backend/security/frontend workflows and Dependabot, using the existing cached SnakeYAML 2.7 parser with duplicate keys rejected. /tmp/devsecops-final-yaml.log. |
| Full redacted Gitleaks history | PASS after approved dispositions: zero unexcluded findings across 74 commits, ~14.34 MB. /tmp/devsecops-gitleaks-approved-history.log and redacted report. Staged and final committed content are checked again before completion. |
| Backend/ArchUnit evidence | REUSED 584/584 across 53 suites, including 14 ArchUnit checks. Backend source/tests/POM/resources/migrations are unchanged; no Maven rerun. |
| Git/configuration preservation | Whitespace and scope checks; approved AGENTS instructions preserved. Frontend lockfile and .sonarcloud.properties unchanged. No applied migration edits. |
| Hosted CI/Sonar/Trivy/deployment | NOT executed/verified locally; remain owner/external gates. |

The prior limited pattern screen (zero candidates) was explicitly not a full scan.
The initial verified Gitleaks run exited 1 with 21 findings; all were triaged before
any exception was applied. Initial automatic approval review rejected the proposed
expansion, so it remained unapplied until the owner explicitly approved only this
exact set. No rejected action was bypassed. Existing unrelated Windows safe.directory
Git warnings appear in local scanner stderr; the scan still completed all history.
Final execution status and report counts are checked, not inferred from warning text.

## Owner-approved historical false-positive dispositions

Owner approval on 2026-12-03 is conditional on verified non-secret source, exact
historical fingerprints, preserved original four exceptions and strict independent
assertions for 25 total. All 21 immutable lines were reverified before application:
8 explicit synthetic test fixtures, 7 public Idempotency-Key identifiers, and 6
copies of documentation examples identical to the original approved source. No
actual credential or unresolved finding was excluded. No complete file/directory,
rule, wildcard or future commit is ignored.

.gitleaksignore now has exactly 25 fingerprints. The independent literal assertion
in security-ci.test.mjs checks the exact list and uniqueness; new guards also verify
all 21 immutable historical source-line hashes/classifications. The machine-readable
[review evidence](../../.github/gitleaks-reviewed-findings.json) contains metadata and
source hashes only, no credential values. Sonar's 27 CPD exclusions are untouched.

| Exact approved fingerprint | Verified reason | Source line SHA-256 |
| --- | --- | --- |
| `4a105e1c2b69891c677efc6d4a5bf4774eae8f47:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:generic-api-key:15` | explicit synthetic/test literal | `1eb8737cf6a414a9bee456ab747faeca9dfcf84af5b546e3e0395b2ec47da152` |
| `4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:generic-api-key:14` | explicit synthetic/test literal | `dfe0c44f3ead1ea4c4dfa8f03f0a18aa6565ba0d7e94ef681c4f9fa9b9ea065d` |
| `4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:1016` | public idempotency identifier, not an authentication credential | `bd6d34d350094a21289b14d843299fcb0e62495ffb544fdf0d91f904d831488c` |
| `e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:generic-api-key:12` | explicit synthetic/test literal | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` |
| `e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:generic-api-key:19` | explicit synthetic/test literal | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` |
| `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:425` | public idempotency identifier, not an authentication credential | `accd8bb59c9aa984dec7437cc384ad4d92ebe4a14b6c4c397ca5d4946eff5791` |
| `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:439` | public idempotency identifier, not an authentication credential | `f8142f9e82900dfcb201fa61a2e2f95242f0b010e1273a77975992bb958d64ab` |
| `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:566` | explicit synthetic/test literal | `4fd91a0736095eb7c52ac03987f7e4e4c9601a22f97a6d8662921dc6f0a53187` |
| `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:594` | explicit synthetic/test literal | `1491e581e2b4f32935784964f2988b8369018b76b630ec9aacd25b8bb8cc3a1e` |
| `364bc2ed4a7d1b1e37b48d489633aba5bee707ea:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:554` | explicit synthetic/test literal | `4fd91a0736095eb7c52ac03987f7e4e4c9601a22f97a6d8662921dc6f0a53187` |
| `364bc2ed4a7d1b1e37b48d489633aba5bee707ea:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:581` | explicit synthetic/test literal | `1491e581e2b4f32935784964f2988b8369018b76b630ec9aacd25b8bb8cc3a1e` |
| `cd9074fe736b8a040d459016280f649e17215e47:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:356` | public idempotency identifier, not an authentication credential | `accd8bb59c9aa984dec7437cc384ad4d92ebe4a14b6c4c397ca5d4946eff5791` |
| `cd9074fe736b8a040d459016280f649e17215e47:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:370` | public idempotency identifier, not an authentication credential | `f8142f9e82900dfcb201fa61a2e2f95242f0b010e1273a77975992bb958d64ab` |
| `cd9074fe736b8a040d459016280f649e17215e47:docs/security/phase04-authentication-foundation.md:generic-api-key:107` | identical to existing owner-reviewed documentation example | `aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f` |
| `cd9074fe736b8a040d459016280f649e17215e47:docs/security/security-acceptance-criteria.md:generic-api-key:191` | identical to existing owner-reviewed documentation example | `af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad` |
| `75db25b82becb30aadd66c4bcf20da543d054fd2:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:339` | public idempotency identifier, not an authentication credential | `accd8bb59c9aa984dec7437cc384ad4d92ebe4a14b6c4c397ca5d4946eff5791` |
| `75db25b82becb30aadd66c4bcf20da543d054fd2:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:353` | public idempotency identifier, not an authentication credential | `f8142f9e82900dfcb201fa61a2e2f95242f0b010e1273a77975992bb958d64ab` |
| `f75520af7b62698e13c0e16ac2ec58b34530372f:docs/security/phase04-authentication-foundation.md:generic-api-key:107` | identical to existing owner-reviewed documentation example | `aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f` |
| `f75520af7b62698e13c0e16ac2ec58b34530372f:docs/security/security-acceptance-criteria.md:generic-api-key:191` | identical to existing owner-reviewed documentation example | `af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad` |
| `a75ff1907dccc0142c2c50378d434e360aba7c2e:docs/security/phase04-authentication-foundation.md:generic-api-key:107` | identical to existing owner-reviewed documentation example | `aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f` |
| `a75ff1907dccc0142c2c50378d434e360aba7c2e:docs/security/security-acceptance-criteria.md:generic-api-key:191` | identical to existing owner-reviewed documentation example | `af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad` |

## Git checkpoint and owner-only publication

Starting HEAD is f9a796c1004a1692782ba2e30a38f050a7ae53ae on
feat/billing-subscription, origin https://github.com/Didula-NR10/SaasErp.git.
Cached origin/main is 6c9d4f5; the starting branch is 0 behind/9 ahead with no
upstream. No remote fetch was performed; actual server state may differ. The nine
commits contain Stage 03, 04A–D, 05, 06, 07 and 08. This correction adds a relevant
local commit only after all mandatory local checks pass. The owner alone may push;
no force-push, branch publication, remote merge or deployment is executed by Codex.

### Exact manual owner commands after local completion

Review the reported local commit and external auto-deployment settings first.

```bash
set -euo pipefail
git switch feat/billing-subscription
git status --short
git log -1 --oneline
git diff --check
git fetch origin
git rev-list --left-right --count origin/main...HEAD
git log --oneline origin/main..HEAD
git diff --check origin/main...HEAD
```

After inspecting divergence and verifying hosted credentials/required checks and
external deployment-trigger safety, only the project owner runs:

```bash
git push --set-upstream origin feat/billing-subscription
```

No remote push is part of this task. Require successful Backend/Frontend/Security
CI and SonarCloud results for that exact SHA before merge/release claims. Check
actual Gitleaks/Trivy execution, inventory completeness, quality conditions and
reviewed exceptions; do not accept skipped/missing analysis or broaden exclusions
for green results. Configure repository/Dependabot secrets and branch protection
for these checks through the owner-controlled settings. Measure actual hosted
job durations against the bounded 25-minute backend budget.

## Remote CI configuration follow-up — 2026-12-03

Owner-reported hosted results: Frontend CI, Gitleaks and backend build/tests
passed; Trivy failed in the historical exception guard before scanning, and
SonarCloud rejected missing/invalid `SONAR_PROJECT_KEY`. These are owner-provided
results, not independently inspected hosted logs.

The current Trivy `vulnerability-scan` checkout already has `fetch-depth: 0`
and `persist-credentials: false`, introduced in `be40791`. Exit 128 establishes
that the guard's historical `git show` failed; it does not establish why. A
shallow checkout can cause this, but the reported failure cannot be attributed
to missing fetch depth in the current source. The owner must compare the failing
run's exact SHA and checkout logs with this configuration; if they match, inspect
the Git failure for missing historical objects or repository access errors.
Re-running an older failed run reuses its older revision; use a run on the
corrected branch revision. Added a job-specific regression test because the
existing full-history assertion could match only the separate Gitleaks job.
No workflow, existing assertion or approved exception was changed.

Sonar configuration remains fail-closed. In GitHub repository **Settings →
Secrets and variables → Actions**, the owner must configure:

| Kind | Exact name | Required value |
| --- | --- | --- |
| Repository variable | `SONAR_PROJECT_KEY` | Actual SonarCloud project key, copied from the intended project |
| Repository variable | `SONAR_ORGANIZATION` | Actual SonarCloud organization key, not its display name |
| Repository secret | `SONAR_TOKEN` | Valid analysis token authorized for that project |

Do not use placeholders, quotes, whitespace or invented identifiers. Both keys
must match the existing validator's `[A-Za-z0-9_.:-]{1,200}` contract; the token
must contain at least eight characters and no newline. `SONAR_TRUSTED_CONTEXT`
is computed by the workflow, not an owner-configured variable. `SONAR_HOST_URL`
is already fixed to `https://sonarcloud.io`. Never paste a token into logs or
Git. Preserve the CI-analysis transition and quality-gate settings above.
After setup, run Backend CI on the current trusted branch and verify actual
Sonar analysis and the enforced quality gate; no successful analysis is claimed.

Local follow-up verification: all four Node guard suites **60/60 passed**, zero
failures/skips; all three workflow YAML files and Dependabot parsed with duplicate
keys rejected. Git diff validation passed. Full Maven was not repeated for these
test/documentation-only changes. Frontend, Gitleaks configuration, 25 exceptions,
Action pins, permissions and application/database code remain unchanged.

## Confirmed CI root causes and corrections — 2026-12-03

Subsequent owner evidence confirms Sonar credentials/upload work, but feature
branch analysis is rejected by the organization's Free plan. Official
[plan guidance](https://docs.sonarsource.com/sonarqube-cloud/administering-sonarcloud/managing-subscription/changing-plan)
limits branch analysis to main and PR analysis to PRs targeting main. Backend
tests remain unconditional. A fail-closed scope selector now runs Sonar
configuration validation, Java analysis preparation and the blocking quality gate
on main pushes/manual main runs and main-targeted PRs. Standalone `feat/`, `fix/`
and `ci/` pushes/manual runs explicitly report analysis **SKIPPED**, not successful.
Fork PRs still fail the existing trusted-context validation; no credential
exposure or automatic fork exception is introduced. Owner variables/token,
exclusions, quality conditions and Action pins are unchanged. Required PR Sonar
checks before merge and passing main analysis before production release remain
owner-enforced gates; skipped feature analysis satisfies neither.

An independent full, non-shallow clone of the published repository reproduced the
historical guard failure at published billing head
`e69d615d987110806f6681d30c5c2668e674341e`. Of 25 exact fingerprints, 13 resolved
normally and 12 referenced five unavailable commit objects:

- `364bc2ed4a7d1b1e37b48d489633aba5bee707ea`
- `cd9074fe736b8a040d459016280f649e17215e47`
- `75db25b82becb30aadd66c4bcf20da543d054fd2`
- `f75520af7b62698e13c0e16ac2ec58b34530372f`
- `a75ff1907dccc0142c2c50378d434e360aba7c2e`

These objects exist locally only through `refs/agents/.../checkpoints/...`, not
published branch reachability. The first failing command was:

```text
git show 364bc2ed4a7d1b1e37b48d489633aba5bee707ea:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
```

Sanitized stderr: `fatal: path 'Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java' does not exist in '364bc2ed4a7d1b1e37b48d489633aba5bee707ea'`.
`git cat-file -t 364bc2ed4a7d1b1e37b48d489633aba5bee707ea` also exited 128 with
`fatal: git cat-file: could not get object info`, confirming the commit itself
was absent rather than merely a renamed path. Full checkout depth cannot fetch
unpublished local checkpoint refs.

The correction preserves every exception and strict independent assertion.
`.github/historical-exception-objects.json` contains 48 original compressed Git
objects: the five commits and only the trees/blobs needed for their reviewed
paths. The helper pins archive SHA-256
`b6a2de76685201f221fe7b60d10ca4d49a7070bb9d20817ad5c1a7ea82f033cf`, validates
each Git object ID/header/length, and supplies a temporary alternate object
directory to the existing `git show` checks. It creates no refs and writes
nothing to repository `.git` or the index; temporary proofs are removed after
verification. Existing immutable commit/path/line SHA-256 and classification
assertions still execute. No unknown object is tolerated or exception broadened.

Evidence: original published guard reproduced exit 128; after applying these
working files, all four focused guard suites passed **62/62** in both the local
workspace and the independent published clone, with zero failures/skips. All
25 fingerprint source lines matched the local originals through the clean-clone
proof environment. Archive corruption fails closed. All three workflow YAML
files and Dependabot parsed with duplicate keys rejected; Git diff validation
passed. No full Maven rerun or hosted Trivy vulnerability scan/Sonar quality-gate
success is claimed. Gitleaks job/configuration, 25 exceptions, Frontend CI,
application code, migrations and workflow permissions remain unchanged.

## PR #6 quality-gate remediation — 2026-12-03

Read-only GitHub/Sonar APIs confirmed 50 GitHub annotations (45 test / 5 other)
and 146 total Sonar issues (132 in test sources) for PR head
`cefafb3ac017547d6b6f289aa96892aa2872eb74`. The hosted report assigns test code
production-only assertions/injection findings and coverage/duplication metrics.
The workflow already passed correct separate source/test roots and Java binary
paths; the checked-in `.sonarcloud.properties` lacked those classifications.
Both configuration entry points now explicitly agree on production roots,
test roots, binary paths and the JaCoCo XML import. No tests or production files
were excluded. Hosted scanner context/log retrieval required unavailable
permissions, so which analysis path ignored the prior CLI settings remains
unconfirmed. The owner must ensure automatic analysis is disabled in favor of CI
analysis and confirm indexed source/test counts in the next scanner log.

Confirmed coverage configuration defects: no JaCoCo plugin/report existed, no
XML import path existed, and previous local `-DforkCount=0` verification could
not collect Java-agent coverage. JaCoCo 0.8.16 now instruments a reused forked
test JVM and generates XML during `verify`; all `*IntegrationTest` classes run
through the existing Surefire lifecycle alongside unit tests. No coverage
exclusions were added. CI requires a nonempty report before analysis. Existing
Maven verification/bootstrap/certificate setup, quality conditions, rules and
all 27 CPD-only migration exclusions are preserved.

Corrections: billing contact validation now uses unambiguous domain segments;
signed simulator events and Merchant responses defensively copy arrays, compare
content and redact diagnostics; the password provider explicitly retains hidden
user-not-found exceptions (Spring's existing default, not evidence of prior
exploitable enumeration). Fixture lock cleanup uses try-with-resources to
preserve original failures/suppressed cleanup errors; refund concurrency test
executors now close through try-with-resources. Production cookie flags,
negative authentication tests, PayHere MD5 compatibility and financial controls
are unchanged.

Actual duplication API evidence: 1,565 duplicated new lines comprise 1,546 in
applied migrations, 12 in tests, and 7 in Java production. The Java block is
`PayHereCallbackBoundary.java:46–52` versus
`SecurityRequestBoundaryFilter.java:110–116`. A shared buffered servlet stream
removes this copy while preserving the callback's explicit refusal of async
listeners and the general boundary's listener completion/error handling.
Migration example: V15 blocks starting at 3/14/33/50/78 duplicate V14 blocks
starting at 76/86/104/120/145 (10/16/16/25/57 lines respectively).
Applied SQL and exclusions remain unchanged: the <=3% overall duplication target
cannot be claimed from this Java correction; immutable SQL dominates the report.
No migration rewrite, new exclusion, rule disablement or manual disposition
was performed to force a passing gate.

PostgreSQL applicability: hosted components identify migrations as `plsql`, an
Oracle dialect. `plsql:CharVarchar` at billing V2:12 and V20:282,283 recommends
Oracle `VARCHAR2`; PostgreSQL uses `char`/`varchar`, not `VARCHAR2`. These exact
issues require owner review as inapplicable Oracle-dialect findings. There is
no verified PostgreSQL-aware Sonar dialect configured. Do not relabel SQL as
T-SQL, alter applied migrations, or silently drop SQL analysis/duplication.

Final verification: one mandatory offline Maven `verify` passed **589/589 tests
across 56 suites**, zero failures/errors/skips, including 14 ArchUnit checks.
Full-run duration was 11m52s. The stabilized focused run passed **176/176** tests;
all four Node guard suites passed **63/63**, zero failures/skips. All workflow
and Dependabot YAML parsed with duplicate keys rejected; `git diff --check`
passed. No tests/assertions were deleted and no migrations changed.

The full run started with empty execution data/reports (generated authenticator
resources retained). A real agent-equipped fork ran unit and PostgreSQL
integration tests. JDK XML parsing validated
`Backend/target/site/jacoco/jacoco.xml`: 34 packages, 174 production source files,
304 classes; 3,420/4,301 total Java lines covered (79.52%), and 1,533/2,518
branches covered (60.88%). Against the actual PR target
`6c9d4f5b07bf1703b476f60af933b7c24db87893`, changed Java lines including the new
untracked stream helper have 1,061 covered / 78 missed lines and 593 covered /
236 missed branch outcomes: **93.15% changed-line coverage**, or **84.04% combined
changed-line/branch coverage**. These are local Git-diff/JaCoCo estimates for
Java; Sonar's own new-code accounting and SQL/other-language contributions may
differ. No SQL coverage is fabricated. Generated reports remain untracked build
output; local logs/evidence are `/tmp/sonar-remediation-full-verify.log` and
`/tmp/sonar-remediation-coverage-evidence.json`.

Hosted import, source classification and quality-gate success remain unverified.
After owner publication, verify `Sensor JaCoCo XML Report Importer` imports the
configured XML, that test sources are indexed as tests and production coverage
does not include test code, then inspect the actual new-code percentages and
issue dispositions. The local Java estimate meets 80%; **overall gate closure
is blocked**, particularly by immutable migration duplication and the exact
Oracle-dialect/manual-review findings. Thresholds and release gates are not waived.
The following source-evidence disposition inventory records the original hosted
line numbers; changed files may have shifted locally. No issue was automatically
closed or accepted in SonarCloud.


### Exact hosted finding inventory for owner review

Paths below are repository-relative; all line numbers are from the captured PR report.

| Rule | File | Lines | Source evidence / remaining action |
| --- | --- | --- | --- |
| javascript:S4790 | .github/scripts/historical-exception-proof.mjs | 21 | SHA-1 reconstructs exact Git object IDs; archive is independently pinned with SHA-256. Not authentication/password hashing. Owner review required. |
| githubactions:S6505 | .github/workflows/frontend-ci.yml | 35 | Locked frontend dependency installation requires reviewed lifecycle/native-binding setup. Preserve passing Frontend CI; owner review of install-script supply-chain risk required. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/administration/PlatformAdministratorAuthenticationIntegrationTest.java | 85 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingAdministrationIntegrationTest.java | 36 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 123 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S6829 | Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereRefundProvider.java | 8 | Refund component has a public no-arg production constructor; package-private constructor is a controlled-test seam. No real-refund enablement. Owner analyzer-applicability review required. |
| plsql:CharVarchar | Backend/src/main/resources/db/migration/billing/V20__billing_administration_and_refunds.sql | 282, 283 | Oracle VARCHAR2 recommendation is inapplicable to PostgreSQL. Applied migration immutable; owner false-positive/dialect review required. |
| java:S6813 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingAdministrationIntegrationTest.java | 24, 25, 26 | Spring integration-test fixture injection, not production services; retain test coverage and verify classification. |
| java:S2095 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingAdministrationIntegrationTest.java | 197 | Billing executor now try-with-resources; AccountProtection executor already shuts down in finally and releases start latch. Preserve concurrency assertions. |
| java:S2077 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingAdministrationIntegrationTest.java | 309, 326, 345, 349, 350, 351, 353, 354, 355, 356, 357, 358, 360, 361, 362, 363, 364, 366, 367 | Test-only fixture SQL uses fixed identifiers, generated UUIDs and scripted operation constants; no browser/provider input. Owner review if retained after test reclassification. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingAdministrationServiceTest.java | 21 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereRefundProviderTest.java | 17 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java | 140 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/SubscriptionServiceTest.java | 20 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S6813 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 86, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 988, 989 | Spring integration-test fixture injection, not production services; retain test coverage and verify classification. |
| java:S2077 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 1146, 1456, 1701, 2678, 2680, 3184, 3195, 3205, 3217, 3225, 3227 | Test-only fixture SQL uses fixed identifiers, generated UUIDs and scripted operation constants; no browser/provider input. Owner review if retained after test reclassification. |
| java:S1845 | Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantClient.java | 30 | Naming/style collision; no financial or authorization effect. Remains open for normal review. |
| java:S6218 | Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantClient.java | 133 | Corrected defensive copying, content equality/hashCode and redacted toString; mutation/value tests added. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/PaymentReconciliationWorkerTest.java | 20 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantClientTest.java | 27 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S4502 | Backend/src/main/java/com/saaserp/erp/config/PayHereCallbackSecurityConfiguration.java | 29 | CSRF exception applies only to exact POST PayHere callback; stateless, cookie/auth headers rejected, signature verified before mutations. Owner hotspot review required. |
| java:S8786 | Backend/src/main/java/com/saaserp/erp/platform/billing/application/HostedPaymentProvider.java | 24 | Corrected regex to unambiguous possessive segments; valid subdomains and malformed/long inputs tested. |
| java:S2077 | Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java | 561, 783, 786, 1079, 1094, 1097, 1101, 1104, 1176 | Test-only fixture SQL uses fixed identifiers, generated UUIDs and scripted operation constants; no browser/provider input. Owner review if retained after test reclassification. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/JdbcBillingDeadlockRecoveryTest.java | 19 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java | 28 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S4790 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 1744 | MD5 is required by the PayHere checkout/callback contract, including test signer; not password hashing. Preserve protocol and owner-review this exact use. |
| java:S4790 | Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksum.java | 78 | MD5 is required by the PayHere checkout/callback contract, including test signer; not password hashing. Preserve protocol and owner-review this exact use. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java | 37 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java | 30 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S1845 | Backend/src/main/java/com/saaserp/erp/platform/billing/domain/BillingMoney.java | 7 | Naming/style collision; no financial or authorization effect. Remains open for normal review. |
| java:S6218 | Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/SimulatorPaymentGateway.java | 153 | Corrected defensive copying, content equality/hashCode and redacted toString; mutation/value tests added. |
| plsql:CharVarchar | Backend/src/main/resources/db/migration/billing/V2__billing_orders_and_idempotency.sql | 12 | Oracle VARCHAR2 recommendation is inapplicable to PostgreSQL. Applied migration immutable; owner false-positive/dialect review required. |
| java:S2119 | Backend/src/test/java/com/saaserp/erp/config/BillingSimulatorConfigurationTest.java | 26 | SecureRandom creates synthetic test keys; cryptographic strength is intentional. Reuse is a performance recommendation, not weak-random evidence. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/config/BillingSimulatorConfigurationTest.java | 35 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S1143 | Backend/src/test/java/com/saaserp/erp/platform/administration/PlatformAdministratorAuthenticationIntegrationTest.java | 149, 630 | Corrected lock cleanup with try-with-resources; original failures are retained and close failures suppressed. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingMoneyTest.java | 14 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingPaymentServiceTest.java | 59 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/billing/BillingServiceTest.java | 51 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S2119 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 2765 | SecureRandom creates synthetic test keys; cryptographic strength is intentional. Reuse is a performance recommendation, not weak-random evidence. |
| java:S3330 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 3234, 3245, 3428 | MockMvc request-cookie reconstruction/negative fixtures; production cookieSerializer sets HttpOnly=true. Retain negative assertions; owner review if retained. |
| java:S2092 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 3234, 3245, 3428 | MockMvc request-cookie reconstruction/negative fixtures; production cookieSerializer sets Secure=true and HTTPS/Host boundaries are enforced. Owner review if retained. |
| java:S6813 | Backend/src/test/java/com/saaserp/erp/platform/administration/PlatformAdministratorAuthenticationIntegrationTest.java | 94, 95, 96, 97, 113 | Spring integration-test fixture injection, not production services; retain test coverage and verify classification. |
| java:S3330 | Backend/src/test/java/com/saaserp/erp/platform/administration/PlatformAdministratorAuthenticationIntegrationTest.java | 714 | MockMvc request-cookie reconstruction/negative fixtures; production cookieSerializer sets HttpOnly=true. Retain negative assertions; owner review if retained. |
| java:S2092 | Backend/src/test/java/com/saaserp/erp/platform/administration/PlatformAdministratorAuthenticationIntegrationTest.java | 714 | MockMvc request-cookie reconstruction/negative fixtures; production cookieSerializer sets Secure=true and HTTPS/Host boundaries are enforced. Owner review if retained. |
| java:S6813 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72 | Spring integration-test fixture injection, not production services; retain test coverage and verify classification. |
| java:S5960 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 80 | JUnit/ArchUnit test assertions; retain assertions and verify test classification after CI reanalysis. |
| java:S5804 | Backend/src/main/java/com/saaserp/erp/config/AuthenticationConfig.java | 70 | Dao provider now explicitly hides user-not-found exceptions; this was already the framework default. Generic authentication failure behavior remains tested. |
| java:S2095 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 455 | Billing executor now try-with-resources; AccountProtection executor already shuts down in finally and releases start latch. Preserve concurrency assertions. |
| java:S3330 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 1003 | MockMvc request-cookie reconstruction/negative fixtures; production cookieSerializer sets HttpOnly=true. Retain negative assertions; owner review if retained. |
| java:S2092 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 1003 | MockMvc request-cookie reconstruction/negative fixtures; production cookieSerializer sets Secure=true and HTTPS/Host boundaries are enforced. Owner review if retained. |
| java:S2119 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 1005 | SecureRandom creates synthetic test keys; cryptographic strength is intentional. Reuse is a performance recommendation, not weak-random evidence. |
| java:S5443 | Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java | 1006 | NIO createTempFile creates synthetic blocklist data with no credential material; owner review of exact test-only temporary-file use. |
| java:S1845 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 103 | Naming/style collision; no financial or authorization effect. Remains open for normal review. |
| java:S2068 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 195 | Intentional incorrect-password login test asserts unauthorized/generic error; not a credential. Retain negative security test. |
| java:S5443 | Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java | 2754 | NIO createTempFile creates synthetic blocklist data with no credential material; owner review of exact test-only temporary-file use. |
| java:S6813 | Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java | 40, 44, 48, 51, 54, 57 | Spring integration-test fixture injection, not production services; retain test coverage and verify classification. |

## Latest PR #6 CPD proposal — owner-approved exact set

The latest hosted report has 1,546 duplicated migration lines across exactly 20 previously non-excluded applied SQL files. All contain versioned function definitions, replacements or financial/security audit contracts; rewriting them would violate migration immutability. Proposed changes affect **CPD only**, preserve the existing 27 exact exclusions and all SQL issue/security analysis, and introduce no directory/glob exclusions or threshold changes. The project owner explicitly approved this exact 20-path set after reviewing the proposal. Its recorded live duplication blocks, versioned functions and unchanged applied SQL were revalidated before application. The active CPD-only list and independent literal guard now contain **47 exact paths**. This approval does not dismiss any issue or alter security/reliability analysis.

| Exact proposed additional path | Versioned functions / definitions | Hosted new duplicated lines | Actual duplicated block starts (line + size; peer file + line) |
| --- | --- | --- | --- |
| Backend/src/main/resources/db/migration/billing/V10__qualify_payment_attempt_number.sql | billing.create_simulated_payment_attempt | 103 | V10__qualify_payment_attempt_number.sql:2+69 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:157+69; V10__qualify_payment_attempt_number.sql:5+20 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:30+20 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:160+20; V10__qualify_payment_attempt_number.sql:26+29 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:52+29 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:181+29; V10__qualify_payment_attempt_number.sql:56+27 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:84+27; V10__qualify_payment_attempt_number.sql:56+15 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:84+15 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:211+15; V10__qualify_payment_attempt_number.sql:79+26 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:234+26; V10__qualify_payment_attempt_number.sql:87+18 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:115+18 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:242+18 |
| Backend/src/main/resources/db/migration/billing/V11__bind_payment_event_receipts_to_attempts.sql | billing.receive_simulated_payment_event | 45 | V11__bind_payment_event_receipts_to_attempts.sql:19+23 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:356+23; V11__bind_payment_event_receipts_to_attempts.sql:56+22 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:387+22 |
| Backend/src/main/resources/db/migration/billing/V12__materialize_payment_event_claim_candidates.sql | billing.claim_simulated_payment_events | 19 | V12__materialize_payment_event_claim_candidates.sql:3+17 ↔ V9__fix_payment_event_claim_ordering.sql:10+17; V12__materialize_payment_event_claim_candidates.sql:4+18 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:433+18; V12__materialize_payment_event_claim_candidates.sql:4+16 ↔ V9__fix_payment_event_claim_ordering.sql:11+16 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:433+16 |
| Backend/src/main/resources/db/migration/billing/V13__payhere_sandbox_checkout_and_notifications.sql | billing.create_payhere_payment_attempt, billing.receive_payhere_notification | 94 | V13__payhere_sandbox_checkout_and_notifications.sql:30+20 ↔ V10__qualify_payment_attempt_number.sql:5+20 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:160+20; V13__payhere_sandbox_checkout_and_notifications.sql:52+29 ↔ V10__qualify_payment_attempt_number.sql:26+29 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:181+29; V13__payhere_sandbox_checkout_and_notifications.sql:84+27 ↔ V10__qualify_payment_attempt_number.sql:56+27; V13__payhere_sandbox_checkout_and_notifications.sql:84+15 ↔ V10__qualify_payment_attempt_number.sql:56+15 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:211+15; V13__payhere_sandbox_checkout_and_notifications.sql:115+18 ↔ V10__qualify_payment_attempt_number.sql:87+18 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:242+18 |
| Backend/src/main/resources/db/migration/billing/V14__payhere_retrieval_and_reconciliation.sql | billing.acquire_payhere_merchant_request, billing.queue_payhere_reconciliation, billing.claim_payhere_reconciliation, billing.complete_payhere_reconciliation | 124 | V14__payhere_retrieval_and_reconciliation.sql:76+10 ↔ V15__revalidate_payhere_discovery_clock_and_leases.sql:3+10; V14__payhere_retrieval_and_reconciliation.sql:86+16 ↔ V15__revalidate_payhere_discovery_clock_and_leases.sql:14+16; V14__payhere_retrieval_and_reconciliation.sql:104+16 ↔ V15__revalidate_payhere_discovery_clock_and_leases.sql:33+16; V14__payhere_retrieval_and_reconciliation.sql:120+25 ↔ V15__revalidate_payhere_discovery_clock_and_leases.sql:50+25; V14__payhere_retrieval_and_reconciliation.sql:145+57 ↔ V15__revalidate_payhere_discovery_clock_and_leases.sql:78+57 |
| Backend/src/main/resources/db/migration/billing/V15__revalidate_payhere_discovery_clock_and_leases.sql | billing.claim_payhere_reconciliation, billing.complete_payhere_reconciliation | 124 | V15__revalidate_payhere_discovery_clock_and_leases.sql:3+10 ↔ V14__payhere_retrieval_and_reconciliation.sql:76+10; V15__revalidate_payhere_discovery_clock_and_leases.sql:14+16 ↔ V14__payhere_retrieval_and_reconciliation.sql:86+16; V15__revalidate_payhere_discovery_clock_and_leases.sql:33+16 ↔ V14__payhere_retrieval_and_reconciliation.sql:104+16; V15__revalidate_payhere_discovery_clock_and_leases.sql:50+25 ↔ V14__payhere_retrieval_and_reconciliation.sql:120+25; V15__revalidate_payhere_discovery_clock_and_leases.sql:78+57 ↔ V14__payhere_retrieval_and_reconciliation.sql:145+57 |
| Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql | billing.valid_entitlement_terms, billing.guard_subscription_purchase, billing.guard_paid_period, billing.subscription_audit, billing.allocate_subscription_order, billing.allocate_owned_subscription, billing.claim_provisioning_event, billing.acknowledge_provisioning_readiness, billing.owned_subscription_status, billing.check_plan_entitlement | 34 | V16__subscriptions_periods_and_provisioning_contract.sql:117+34 ↔ V17__durable_verified_payment_eligibility.sql:7+34 |
| Backend/src/main/resources/db/migration/billing/V17__durable_verified_payment_eligibility.sql | billing.allocate_subscription_order, billing.allocate_verified_order_trigger, billing.pending_provisioning_events | 34 | V17__durable_verified_payment_eligibility.sql:7+34 ↔ V16__subscriptions_periods_and_provisioning_contract.sql:117+34 |
| Backend/src/main/resources/db/migration/billing/V20__billing_administration_and_refunds.sql | billing.immutable_administration_evidence, billing.record_administration_evidence, billing.consume_administration_step, billing.admin_billing_read, billing.apply_admin_billing_command, billing.complete_admin_refund, billing.recover_admin_refunds, billing.admin_billing_command, billing.guard_refund_terms | 178 | V20__billing_administration_and_refunds.sql:76+31 ↔ V21__administration_audit_and_refund_conflict_checks.sql:13+31; V20__billing_administration_and_refunds.sql:108+21 ↔ V21__administration_audit_and_refund_conflict_checks.sql:46+21; V20__billing_administration_and_refunds.sql:130+74 ↔ V21__administration_audit_and_refund_conflict_checks.sql:68+74; V20__billing_administration_and_refunds.sql:203+40 ↔ V21__administration_audit_and_refund_conflict_checks.sql:146+40; V20__billing_administration_and_refunds.sql:242+14 ↔ V21__administration_audit_and_refund_conflict_checks.sql:190+14 |
| Backend/src/main/resources/db/migration/billing/V21__administration_audit_and_refund_conflict_checks.sql | billing.record_administration_evidence, billing.admin_billing_read, billing.apply_admin_billing_command | 180 | V21__administration_audit_and_refund_conflict_checks.sql:13+31 ↔ V20__billing_administration_and_refunds.sql:76+31; V21__administration_audit_and_refund_conflict_checks.sql:46+21 ↔ V20__billing_administration_and_refunds.sql:108+21; V21__administration_audit_and_refund_conflict_checks.sql:68+74 ↔ V20__billing_administration_and_refunds.sql:130+74; V21__administration_audit_and_refund_conflict_checks.sql:146+40 ↔ V20__billing_administration_and_refunds.sql:203+40; V21__administration_audit_and_refund_conflict_checks.sql:190+14 ↔ V20__billing_administration_and_refunds.sql:242+14 |
| Backend/src/main/resources/db/migration/platform/V29__billing_order_authorization_and_audit.sql | platform.record_security_audit | 36 | V29__billing_order_authorization_and_audit.sql:17+18 ↔ V29__billing_order_authorization_and_audit.sql:50+18 |
| Backend/src/main/resources/db/migration/billing/V2__billing_orders_and_idempotency.sql | billing.create_order, billing.get_order, billing.list_company_orders, billing.cancel_order | 62 | V2__billing_orders_and_idempotency.sql:99+16 ↔ V3__billing_order_idempotency_reservation.sql:27+16; V2__billing_orders_and_idempotency.sql:140+13 ↔ V3__billing_order_idempotency_reservation.sql:74+13; V2__billing_orders_and_idempotency.sql:154+19 ↔ V3__billing_order_idempotency_reservation.sql:88+19; V2__billing_orders_and_idempotency.sql:178+14 ↔ V3__billing_order_idempotency_reservation.sql:114+14 |
| Backend/src/main/resources/db/migration/platform/V30__allow_entitlement_independent_billing_sessions.sql | platform.authorize_company_session, platform.consume_account_token, platform.lock_mfa_transaction_state | 99 | V30__allow_entitlement_independent_billing_sessions.sql:1+18 ↔ V34__authoritative_subscription_access.sql:11+18; V30__allow_entitlement_independent_billing_sessions.sql:20+14 ↔ V34__authoritative_subscription_access.sql:30+14; V30__allow_entitlement_independent_billing_sessions.sql:35+47 ↔ V32__align_mfa_token_membership_status.sql:1+47; V30__allow_entitlement_independent_billing_sessions.sql:83+20 ↔ V32__align_mfa_token_membership_status.sql:50+20 |
| Backend/src/main/resources/db/migration/platform/V32__align_mfa_token_membership_status.sql | platform.consume_account_token | 67 | V32__align_mfa_token_membership_status.sql:1+47 ↔ V30__allow_entitlement_independent_billing_sessions.sql:35+47; V32__align_mfa_token_membership_status.sql:50+20 ↔ V30__allow_entitlement_independent_billing_sessions.sql:83+20 |
| Backend/src/main/resources/db/migration/platform/V33__billing_simulator_audit_actions.sql | platform.record_billing_audit | 26 | V33__billing_simulator_audit_actions.sql:1+26 ↔ V37__billing_administration_audit.sql:2+26 ↔ V34__authoritative_subscription_access.sql:299+26 |
| Backend/src/main/resources/db/migration/platform/V34__authoritative_subscription_access.sql | platform.company_has_paid_access, platform.authorize_company_session, platform.assign_company_role, platform.create_company_invitation, platform.accept_company_invitation, platform.transition_company_membership, platform.authorize_customer_session, platform.record_subscription_audit | 58 | V34__authoritative_subscription_access.sql:11+18 ↔ V30__allow_entitlement_independent_billing_sessions.sql:1+18; V34__authoritative_subscription_access.sql:30+14 ↔ V30__allow_entitlement_independent_billing_sessions.sql:20+14; V34__authoritative_subscription_access.sql:299+26 ↔ V33__billing_simulator_audit_actions.sql:1+26 ↔ V37__billing_administration_audit.sql:2+26 |
| Backend/src/main/resources/db/migration/platform/V37__billing_administration_audit.sql | platform.record_billing_administration_audit | 26 | V37__billing_administration_audit.sql:2+26 ↔ V33__billing_simulator_audit_actions.sql:1+26 ↔ V34__authoritative_subscription_access.sql:299+26 |
| Backend/src/main/resources/db/migration/billing/V3__billing_order_idempotency_reservation.sql | billing.create_order | 62 | V3__billing_order_idempotency_reservation.sql:27+16 ↔ V2__billing_orders_and_idempotency.sql:99+16; V3__billing_order_idempotency_reservation.sql:74+13 ↔ V2__billing_orders_and_idempotency.sql:140+13; V3__billing_order_idempotency_reservation.sql:88+19 ↔ V2__billing_orders_and_idempotency.sql:154+19; V3__billing_order_idempotency_reservation.sql:114+14 ↔ V2__billing_orders_and_idempotency.sql:178+14 |
| Backend/src/main/resources/db/migration/billing/V8__simulated_payment_attempts_and_event_inbox.sql | billing.reject_payment_transaction_mutation, billing.create_simulated_payment_attempt, billing.get_payment_attempt, billing.finish_simulated_checkout, billing.receive_simulated_payment_event, billing.claim_simulated_payment_events, billing.complete_simulated_payment_event | 158 | V8__simulated_payment_attempts_and_event_inbox.sql:157+69 ↔ V10__qualify_payment_attempt_number.sql:2+69; V8__simulated_payment_attempts_and_event_inbox.sql:160+20 ↔ V10__qualify_payment_attempt_number.sql:5+20 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:30+20; V8__simulated_payment_attempts_and_event_inbox.sql:181+29 ↔ V10__qualify_payment_attempt_number.sql:26+29 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:52+29; V8__simulated_payment_attempts_and_event_inbox.sql:211+15 ↔ V10__qualify_payment_attempt_number.sql:56+15 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:84+15; V8__simulated_payment_attempts_and_event_inbox.sql:234+26 ↔ V10__qualify_payment_attempt_number.sql:79+26; V8__simulated_payment_attempts_and_event_inbox.sql:242+18 ↔ V10__qualify_payment_attempt_number.sql:87+18 ↔ V13__payhere_sandbox_checkout_and_notifications.sql:115+18; V8__simulated_payment_attempts_and_event_inbox.sql:356+23 ↔ V11__bind_payment_event_receipts_to_attempts.sql:19+23; V8__simulated_payment_attempts_and_event_inbox.sql:387+22 ↔ V11__bind_payment_event_receipts_to_attempts.sql:56+22; V8__simulated_payment_attempts_and_event_inbox.sql:433+16 ↔ V12__materialize_payment_event_claim_candidates.sql:4+16 ↔ V9__fix_payment_event_claim_ordering.sql:11+16; V8__simulated_payment_attempts_and_event_inbox.sql:433+18 ↔ V12__materialize_payment_event_claim_candidates.sql:4+18 |
| Backend/src/main/resources/db/migration/billing/V9__fix_payment_event_claim_ordering.sql | billing.claim_simulated_payment_events | 17 | V9__fix_payment_event_claim_ordering.sql:10+17 ↔ V12__materialize_payment_event_claim_candidates.sql:3+17; V9__fix_payment_event_claim_ordering.sql:11+16 ↔ V12__materialize_payment_event_claim_candidates.sql:4+16 ↔ V8__simulated_payment_attempts_and_event_inbox.sql:433+16 |

Independent guard change applied under the explicit owner approval: retain the original 27 literal paths in `security-ci.test.mjs`, append **only** these 20 independently listed literals, assert exact ordered equality and a unique total of **47**, and retain existing no-wildcard/versioned-path assertions. Do not derive expected paths from the configuration under test. Owner-approved literal additions:

```javascript
'Backend/src/main/resources/db/migration/billing/V10__qualify_payment_attempt_number.sql',
'Backend/src/main/resources/db/migration/billing/V11__bind_payment_event_receipts_to_attempts.sql',
'Backend/src/main/resources/db/migration/billing/V12__materialize_payment_event_claim_candidates.sql',
'Backend/src/main/resources/db/migration/billing/V13__payhere_sandbox_checkout_and_notifications.sql',
'Backend/src/main/resources/db/migration/billing/V14__payhere_retrieval_and_reconciliation.sql',
'Backend/src/main/resources/db/migration/billing/V15__revalidate_payhere_discovery_clock_and_leases.sql',
'Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql',
'Backend/src/main/resources/db/migration/billing/V17__durable_verified_payment_eligibility.sql',
'Backend/src/main/resources/db/migration/billing/V20__billing_administration_and_refunds.sql',
'Backend/src/main/resources/db/migration/billing/V21__administration_audit_and_refund_conflict_checks.sql',
'Backend/src/main/resources/db/migration/platform/V29__billing_order_authorization_and_audit.sql',
'Backend/src/main/resources/db/migration/billing/V2__billing_orders_and_idempotency.sql',
'Backend/src/main/resources/db/migration/platform/V30__allow_entitlement_independent_billing_sessions.sql',
'Backend/src/main/resources/db/migration/platform/V32__align_mfa_token_membership_status.sql',
'Backend/src/main/resources/db/migration/platform/V33__billing_simulator_audit_actions.sql',
'Backend/src/main/resources/db/migration/platform/V34__authoritative_subscription_access.sql',
'Backend/src/main/resources/db/migration/platform/V37__billing_administration_audit.sql',
'Backend/src/main/resources/db/migration/billing/V3__billing_order_idempotency_reservation.sql',
'Backend/src/main/resources/db/migration/billing/V8__simulated_payment_attempts_and_event_inbox.sql',
'Backend/src/main/resources/db/migration/billing/V9__fix_payment_event_claim_ordering.sql',
```

Approval of this proposal does not approve individual issue dispositions, security exclusions, migration edits or a passing hosted quality gate.

## Latest PR #6 follow-up — confirmed scope cause and bounded dependency recovery

The owner supplied the complete scanner log for PR revision
`0f9f708a343fff416e7e71e1e248ee74cf201a9e`, analysis
`3455086a-0935-455e-bb63-6a57f8ee908f`. It explicitly says `sonar.sources` and
`sonar.tests` have no effect under the new analysis scope UX, then parses all
236 Java files as Main and reports no Test sources. This confirms the cause
previously unavailable from public logs; it was not a missing JaCoCo upload.
The JaCoCo importer logged **Importing 1 report(s)**.

The exact hosted coverage arithmetic is:

| Hosted category | New lines to cover | Uncovered lines | Conditions to cover | Uncovered conditions |
| --- | ---: | ---: | ---: | ---: |
| Production Java | 1,136 | 80 | 829 | 236 |
| Misclassified Java tests | 3,839 | 3,839 | 0 | 0 |
| CI scripts, including misclassified Node tests | 200 | 200 | 0 | 0 |
| SQL | 25 | 25 | 0 | 0 |

Thus `(1,136 - 80 + 829 - 236) / (1,136 + 829 + 3,839 + 200 + 25)`
is **1,649 / 6,029 = 27.35%**, displayed as 27.4%. The prior Java-only estimate
omitted those additional denominator terms and was never combined-gate proof.
No Frontend application source changed against the PR target; frontend scope
remains in whole-project analysis, with no invented frontend coverage. The log
also confirms PL/SQL parsing errors for PostgreSQL statements and a subsequent
SQL dialect sensor identifying all 68 SQL files as `postgres`; this reinforces
the individual Oracle-rule review recommendations without disabling SQL analysis.

The correction removes the two explicitly ignored root properties and uses
`sonar.test.inclusions=Backend/src/test/**,.github/scripts/*.test.mjs` to classify
tests while retaining issue analysis. This test-pattern key is exposed by the
live Cloud settings API. No general analysis or coverage exclusion is added:
whole-project application, CI-script, frontend and SQL analysis remains enabled.
Java binary/test-binary paths and JaCoCo import remain explicit. Genuine built-in
Node/V8 LCOV coverage is generated and imported for CI scripts. All 67 guards
pass uninstrumented; the 38-test instrumented subset produces LCOV. The native
child environment guard remains unmodified and runs in Security CI: instrumenting
that fixture would cause Node itself to inject `NODE_V8_COVERAGE` into native-child
options. Its strict environment assertion was not weakened or bypassed.
Hosted reindexing must still confirm actual Test classification and imports.
The supplied log also showed Surefire looking in the incorrect root-level
`target/surefire-reports`; `sonar.junit.reportPaths` now points explicitly to
`Backend/target/surefire-reports` in both canonical settings and CI arguments.

Dependency recovery retains the existing setup-java Maven cache and unchanged
Spring Boot version. The Trivy prerequisite now has an 8-minute step bound and
at most three dependency-resolution attempts, with 10s/30s backoff only for
explicit Maven Central HTTP 429. Every attempt uses strict checksum validation
(`-C`); only retries add `-U` to invalidate cached transfer failures. Integrity,
authentication, spawn/signal and non-429 failures remain fail-closed. The same
required dependency/filesystem/configuration/packaged-JAR scans and thresholds,
historical proofs, Gitleaks job and immutable Action pins remain in place.

Genuine corrections: email/phone checks now use bounded deterministic loops,
not recursive/backtracking regex; token cache and supported-currency constants
have unambiguous names; the disabled production refund constructor is explicit;
stream and worker resources close through try-with-resources; test SecureRandom
instances are reused without reducing cryptographic strength. MD5, merchant
binding, payment evidence, negative tests, cookie security and financial controls
are preserved. A new invalid-email fixture initially described a valid maximum-
length address; it was corrected to a genuinely malformed repeated-dot suffix,
and the corrected 20-test focused run passed. No original assertion was removed.

Sanitized persistent evidence:

- [File-level coverage](phase06-pr6-sonar-coverage.csv): 130 changed-file measures,
  including exact production-Java uncovered lines and condition outcomes (80 / 236).
- [Individual issue inventory](phase06-pr6-sonar-findings.csv): all 154 hosted
  records (148 open, six already closed), exact IDs/rules/paths/lines, source
  evidence and recommended individual owner actions. No disposition was applied.

Priority owner-review issues include protocol MD5 `AaI8XV-FLLFOOeRFdi3w`
(`java:S4790`, PayHereChecksum.java:78), Oracle `VARCHAR2` recommendations
`AaI8XV_XLLFOOeRFdi32`, `AaI8XV_2LLFOOeRFdi33`, `AaI8XV_2LLFOOeRFdi34`
(`plsql:CharVarchar`, billing V2:12, V20:282/283), exact callback CSRF
`AaI8XV-_LLFOOeRFdi30`, Git object-ID SHA-1 `AaI8XWEaLLFOOeRFdi59`,
and explicit hidden user-not-found handling `AaI8XV_MLLFOOeRFdi31`.
For protocol MD5, recommend documented acceptance of the provider compatibility
constraint rather than falsely claiming MD5 is a strong general-purpose hash.
Frontend lifecycle-script finding `AaI8XWFoLLFOOeRFdi5-` remains a separate owner
supply-chain review; passing Frontend CI was not modified. Reclassify tests first;
do not blanket-dismiss their injection/assertion/SQL/cookie findings.

Final mandatory verification: **590/590 Maven tests across 56 suites**, zero
failures/errors/skips, including 14 ArchUnit tests. A single full offline `verify`
ran after Java implementation stabilized, in 14m28s. The corrected focused run
passed **20/20**; its accumulated coverage data contained older class IDs, so it
was discarded before the full run. The full report is fresh and valid: 34
packages, 174 source files, 304 classes, with no JaCoCo class-ID mismatch. Overall
Java line coverage is 3,436/4,317 (79.59%). All **67/67** uninstrumented guards and
the separate **38/38** instrumented coverage tests passed. All three workflows
and Dependabot YAML validated; final Git diff validation passed.

Combined local new-code estimate (Git diff against the actual PR base, genuine
JaCoCo/V8 counters, correct Test classification assumed):

| Category | Covered lines | Missed lines | Covered branch outcomes | Missed branch outcomes |
| --- | ---: | ---: | ---: | ---: |
| Changed Java | 1,077 | 78 | 625 | 234 |
| Changed production CI scripts | 114 | 35 | 57 | 11 |
| Unchanged SQL new-code denominator from hosted evidence | 0 | 25 | 0 | 0 |
| Total | 1,191 | 138 | 682 | 245 |

This gives **1,873/2,256 = 83.02%**. This includes SQL and CI scripts and is not
the prior Java-only estimate. V8/JaCoCo line/branch accounting can differ from
Sonar's exact new-code accounting; test reclassification and report import must
still be confirmed in the next hosted run. No frontend changes or SQL coverage
are fabricated. Local evidence is `/tmp/sonar-latest-full-verify.log`,
`/tmp/sonar-latest-java-coverage-evidence.json`, and
`/tmp/sonar-latest-combined-coverage-evidence.json`; genuine XML/LCOV reports are
under `Backend/target/site/` and remain ignored build output.

The exact 20 approved CPD additions were applied only after revalidating their
recorded live block evidence and unchanged applied contents. The independent
guard requires exactly 47 ordered, unique literal paths. All prior 27 CPD paths,
all 25 Gitleaks fingerprints, immutable migrations, Frontend CI, Spring Boot
version, vulnerability thresholds and financial/security controls are preserved.
No Sonar issue was dismissed or accepted. No local result establishes hosted
quality-gate success or PR merge approval; outstanding individual owner reviews
and every production gate remain open. No staging, commit, push or merge occurred.

## Owner acceptance and four individual disposition approvals — 2026-12-03

The project owner accepts the completed local remediation on the recorded
590/590 Maven, 67/67 Node guard, 38/38 instrumented-test evidence and genuine
83.02% combined local coverage estimate. This does not establish hosted gate
success or authorize PR #6 merge, staging, commit, push, or Phase 07 work.

The owner separately approves only the following four issue decisions, conditional
on their documented source evidence, which was rechecked against the current
source. The supplied IDs each omit one `O` compared with the captured Sonar IDs.
Both spellings are recorded below; manual actions must use the canonical ID and
confirm the matching rule/file/line. No other issue is covered by this approval.

| Owner-supplied ID (verbatim) | Canonical Sonar ID | Rule / evidence | Approved individual disposition |
| --- | --- | --- | --- |
| AaI8XV-FLLFOeRFdi3w | AaI8XV-FLLFOOeRFdi3w | java:S4790; PayHereChecksum.java:78; MD5 used solely for provider protocol compatibility | Accepted: documented PayHere MD5 protocol compatibility risk |
| AaI8XV_XLLFOeRFdi32 | AaI8XV_XLLFOOeRFdi32 | plsql:CharVarchar; billing V2:12; PostgreSQL currency char(3) | False positive: inapplicable Oracle VARCHAR2 recommendation |
| AaI8XV_2LLFOeRFdi33 | AaI8XV_2LLFOOeRFdi33 | plsql:CharVarchar; billing V20:282; PostgreSQL idempotency_digest char(64) | False positive: inapplicable Oracle VARCHAR2 recommendation |
| AaI8XV_2LLFOeRFdi34 | AaI8XV_2LLFOOeRFdi34 | plsql:CharVarchar; billing V20:283; PostgreSQL request_digest char(64) | False positive: inapplicable Oracle VARCHAR2 recommendation |

Manual SonarCloud instructions (project owner only):

1. Sign in with **Administer Issues** permission, open project
   `Didula-NR10_SaasErp`, select PR **6**, and open each canonical issue
   individually in **Issues**. Confirm its rule and source evidence above.
2. For `AaI8XV-FLLFOOeRFdi3w`, use the issue status menu **Open → Accept**,
   enter the MD5 comment below, and select **Change status**. The resulting
   status is **Accepted**, not False positive.
3. For each of the three exact Oracle-rule issues, use **Open → False positive**,
   enter the corresponding SQL comment below, and select **Change status**.
4. Confirm only these four records changed; retain the issue audit comments and
   verify the hosted gate after reanalysis. Do not bulk-select other findings,
   disable rules or change exclusions/thresholds. If a record is already closed
   by analysis, preserve that outcome rather than changing a different issue.

MD5 comment:

> Project owner approves acceptance of PayHere-required MD5 solely for checkout/callback protocol compatibility. This does not approve MD5 for password hashing or general cryptography. External PayHere verification and all production gates remain open. Evidence: PayHereChecksum.java:78 and the Phase 06 DevSecOps checkpoint.

SQL comments (use the exact issue's field/location):

> Project owner confirms the Oracle VARCHAR2 recommendation is inapplicable to PostgreSQL currency char(3), billing V2:12. The applied migration remains unchanged and SQL security/reliability analysis stays enabled. No rule is disabled.

> Project owner confirms the Oracle VARCHAR2 recommendation is inapplicable to PostgreSQL idempotency_digest char(64), billing V20:282. The applied migration remains unchanged and SQL security/reliability analysis stays enabled. No rule is disabled.

> Project owner confirms the Oracle VARCHAR2 recommendation is inapplicable to PostgreSQL request_digest char(64), billing V20:283. The applied migration remains unchanged and SQL security/reliability analysis stays enabled. No rule is disabled.

UI reference: [SonarCloud individual issue editing](https://docs.sonarsource.com/sonarqube-cloud/managing-your-projects/issues/editing).
Approval is recorded locally only: **no remote disposition was executed**.
The CSV retains captured hosted statuses and now records the four owner approvals
separately. Of 148 captured open issues, these four have owner-approved manual
actions pending; 144 other records still require hosted reanalysis/review, not
automatic dismissal. The exact 47 CPD-only paths, thresholds, SQL analysis,
applied migrations, Gitleaks and Frontend CI remain unchanged. No tests rerun.

## Six remaining finding review — 2026-12-03

The owner reports hosted coverage and duplication gates passing. This correction
preserves the current Sonar scope/autoconfiguration settings, coverage imports,
47 exact CPD-only exclusions and quality thresholds. No Trivy/Gitleaks setting,
applied migration, PayHere MD5 implementation or approved Oracle disposition was
changed. This entry records source review and verification, not remote issue
dispositions or production release approval.

| Finding | Exact source evidence / correction | Individual disposition |
| --- | --- | --- |
| historical-exception-proof.mjs:21; javascript:S4790; AaI8XWEaLLFOOeRFdi59 | SHA-1 is used only to compare raw Git object bytes with the existing 40-hex Git ID. Before parsing or inflation, verifyHistoricalObjects checks the entire archive against independently stored SHA-256 b6a2de76685201f221fe7b60d10ca4d49a7070bb9d20817ad5c1a7ea82f033cf. All 48 objects and existing commit/path/line SHA-256 assertions remain verified. The fingerprint allowlist remains exactly 25 independently asserted historical entries. No authentication/password/payment signature uses this SHA-1 operation. | Recommend approval of this constrained Git compatibility use and individual False positive (or safe hotspot review if presented as a hotspot); owner approval still required. |
| PayHereCallbackSecurityConfiguration.java:29; java:S4502; AaI8XV-_LLFOOeRFdi30 | The same exact matcher gates the entire chain and CSRF exemption: HTTP POST plus both requestURI and servletPath equal /api/v1/billing/provider-notifications/payhere. NullSecurityContextRepository and STATELESS prevent browser-session authentication; the boundary rejects Cookie and Authorization headers and enforces HTTPS, exact Host, optional same Origin, bounded form body and no query parameters. Provider signature/merchant/order/amount validation, durable replay protection and independent retrieval/reconciliation remain unchanged. GET/suffix and PUT/PATCH/DELETE negative HTTP cases are verified. | Recommend individual False positive/safe hotspot review; no scope defect found and no production exemption widened. Owner approval still required. |
| AuthenticationConfig.java:70; java:S5804; AaI8XV_MLLFOOeRFdi31 | DaoAuthenticationProvider explicitly hides user-not-found exceptions; CompanyAuthenticationProvider checks account/MFA state only after password verification. A deterministic spy test verifies one same-parameter Argon2id match for unknown, active, suspended and pending accounts after dummy-hash initialization, with no grant or password upgrade. Real HTTP tests require identical generic 401 responses for known/unknown wrong passwords and identical 429 responses after ten attempts, with no authenticated session. | Recommend individual False positive; owner approval still required. Equal configured password-verification work is verified, not a statistical guarantee of identical end-to-end latency. |
| frontend-ci.yml:35; githubactions:S6505 | npm ci now retains --include=optional and adds --ignore-scripts. The frontend regression guard requires this command. Clean locked installation, oxlint and Vite build pass without any lifecycle-script exception or trusted-script fallback. Source, lockfile and Action pins remain unchanged. | Code correction; verify closure in hosted reanalysis. |
| DatabaseMigrationIntegrationTest.java:817 | Only profile.executeUpdate can satisfy the expected SQLException/23514. Connection setup, company fixture insertion, statement preparation, rollback and resource closing are outside assertThrows. Unexpected setup/cleanup SQLExceptions fail the test separately. | Code correction; verify closure in hosted reanalysis. |
| DatabaseMigrationIntegrationTest.java:1346 | Only statement.execute(sql) can satisfy the expected SQLException/42501. Connection/statement acquisition and rollback/closing cannot satisfy the assertion; rollback remains in finally and resources close through try-with-resources. | Code correction; verify closure in hosted reanalysis. |

Focused Java verification passed **15/15**: seven CompanyAuthenticationProviderTest
cases, two targeted DatabaseMigrationIntegrationTest cases and six targeted HTTP
authentication/callback/replay/retrieval/rollback cases. All four relevant Node
guard suites passed **67/67**. Clean frontend command was
`npm ci --include=optional --ignore-scripts --prefer-offline --no-audit --no-fund`;
24 packages installed from the existing lockfile, then `npm run lint` and
`npm run build` passed. No frontend test runner is configured; no frontend test
pass is claimed. Existing PostgreSQL/Redis services and dependency caches were
reused. The single mandatory full offline Maven verification passed **592/592
tests across 56 suites**, with zero failures/errors/skips, including 14 ArchUnit
tests and all 38 account-protection integration cases. Fresh reports/execution
data were used; no full-suite rerun was needed. Logs are
`/tmp/sonar-six-focused-java.log`, `/tmp/sonar-six-full-java.log`,
`/tmp/sonar-six-node.log`, and `/tmp/sonar-six-frontend-{install,lint,build}.log`.
Git diff validation passed. Hosted closure of the three code-corrected findings
still requires reanalysis; the three review recommendations require separate
individual owner approval.

No finding was accepted/dismissed remotely, no Git staging/commit/push/merge was
performed, and Phase 07 has not started. All existing production release gates
remain open, including external timing calibration/security review and provider
verification; the three recommendations above do not constitute their approval.

## Owner approval of the three reviewed findings — 2026-12-03

The project owner explicitly accepts the completed local remediation and approves
these three individual dispositions based on the documented evidence above:

| Canonical issue ID | Owner-approved disposition | Scope of the decision |
| --- | --- | --- |
| AaI8XWEaLLFOOeRFdi59 | Accepted — documented Git SHA-1 compatibility | Historical Git object identity only, independently protected by the pinned SHA-256 archive and existing proof assertions; not approval of SHA-1 for authentication, passwords or payment verification. |
| AaI8XV-_LLFOOeRFdi30 | False positive | Restricted exact POST server-to-server callback boundary, without browser credential authentication; payment verification, replay protection and reconciliation remain required. |
| AaI8XV_MLLFOOeRFdi31 | False positive | Verified generic public login responses, equivalent configured Argon2 verification work and account-protection controls. |

The owner's Markdown-escaped `AaI8XV-\_LLFOOeRFdi30` denotes the canonical
`AaI8XV-_LLFOOeRFdi30`. These approvals supersede the pending-owner-review
recommendations for these three issues in the preceding review; SHA-1 is approved
as **Accepted**, rather than the earlier proposed False positive. They authorize
no disposition of other findings and preserve all prior approvals.

All three remote actions remain **NOT EXECUTED**. Recording owner approval is
not a claim that SonarCloud status changed, the hosted quality gate passed, or
production deployment is approved. Security controls, coverage configuration,
all 47 exact CPD-only exclusions, quality thresholds, applied migrations,
Gitleaks and Frontend CI remain unchanged. No implementation or test rerun was
performed, and no Git staging, commit, push or merge occurred. Phase 07 has not
started. Execution stops after this approval record; all production gates remain
preserved.

## Maven executable correction and email simplification — 2026-12-04

Implementation complete; final full verification pending. The initial absolute
path/environment implementation was insufficient: it trusted arbitrary paths and
inherited JVM/loader/Maven injection variables. The completed resolver uses only
`/usr/bin/mvn`, requires a root-owned provider link into
`/usr/share/apache-maven-3.<minor>.<patch>/bin/mvn`, validates root ownership and
nonwritable parent directories, and checks the complete distribution (including
boot/lib/configuration) for unexpected ownership, group/other writes, special
entries and links. The executable must be nonempty, regular and executable.
It reuses the existing protected-tool validators and validates the protected JDK
installation before use. Runtime never reads executable/policy overrides from
CLI arguments or environment variables. In-process fixture/local verification
seams follow the existing protected-tool test pattern.

Hosted compatibility is based on the official
[runner image Java-tools installer](https://github.com/actions/runner-images/blob/main/images/ubuntu/scripts/build/install-java-tools.sh),
which extracts Maven under `/usr/share` and links `/usr/bin/mvn` to it. Unexpected
future provider layouts fail closed. This relies on the trusted hosted image's
root-owned Maven distribution; no independent upstream archive attestation is
claimed. No permission normalization or root execution of Maven is performed.

The child receives only `HOME` (from passwd), protected `JAVA_HOME`, fixed
`PATH=/usr/bin:/bin`, `LANG`, `LC_ALL`, and `MAVEN_SKIP_RC=1`. No inherited
credentials, loader/JVM injection variables, Maven arguments/options or shell
startup settings are forwarded. The real account home preserves setup-java's
existing `~/.m2` cache/settings; Maven rc scripts are skipped. Cache configuration,
strict `-C` checksums, fixed 10s/30s bounded Central HTTP 429 retries and fail-closed
scanner prerequisites remain intact. A reported zero exit with a spawn error or
signal also fails closed.

The exact multiline workflow command is independently asserted. Regression tests
cover valid hosted layout, arbitrary roots, writable ancestors/directories/JARs,
wrong ownership policy, missing/empty/nonexecutable or linked launchers, linked
libraries, incomplete configuration, unsafe home, protected Java and malicious
inherited environment. The requested `Contact.validEmail()` is preserved; two
additional contact tests exercise five accepted addresses (including existing
local-part dot behavior) and eleven malformed addresses, covering both outcomes.

Verification:
- All four existing Node guard suites: **75/75**, zero failures/skips, via
  `node --test .github/scripts/*.test.mjs`; log `/tmp/maven-trust-node-all.log`.
- Focused contact/payment-provider Java verification: **8/8**, zero
  failures/errors/skips; `mvn -o -f Backend/pom.xml
  -Dtest=PayHereHostedPaymentProviderTest test`,
  log `/tmp/maven-trust-java-focused.log`.
- One final offline Maven verification: pending; prior 592/592 evidence is retained
  in `/tmp/valid-email-maven.log` but does not cover the two new tests.
- Actual offline `dependency:resolve` with `-B -ntp -C` and the restricted child
  environment: **BUILD SUCCESS**, reusing existing artifacts. Local evidence uses
  an isolated snapshot of the existing Maven 3.10.2 installation and the cached
  JDK, with explicit in-process UID-1000 fixture policies. It does not claim that
  the Dev Container has the root-owned hosted `/usr/bin/mvn` layout. Logs:
  `/tmp/maven-trust-dependency-execution.log`,
  `/tmp/maven-trust-child-environment.json`. No dependency download/install needed.

Modified files: `.github/scripts/resolve-maven-dependencies.mjs`,
`.github/scripts/devsecops-foundation.test.mjs`,
`.github/workflows/security-ci.yml`,
`Backend/src/main/java/com/saaserp/erp/platform/billing/application/HostedPaymentProvider.java`,
`Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java`,
and this canonical handoff. Sonar scope, coverage configuration, the 47 CPD-only
exclusions, applied migrations, Gitleaks, Trivy scanning logic and quality-gate
thresholds are unchanged. No staging, commits, pushes, merges, deployment or
remote issue changes were performed. Hosted CI/SonarCloud confirmation and all
production gates below remain owner actions; Phase 07 has not started.

## Hosted Maven permission regression correction — 2026-12-04

The owner reports that SonarCloud now passes and all seven approved dispositions
have been applied remotely. No Sonar setting or remote disposition is changed by
this correction. That report supersedes the older pending-hosted-Sonar statements
above; remaining production release requirements are preserved.

Comparison: `356a12c^` resolved dependencies through PATH and did not validate
`/usr/share`; `356a12c` required the provider installation and all its parents to
be protected. Hosted `/usr/share` is writable and correctly fails the unchanged
shared validator. That new provider-tree assumption caused the regression.

Correction: independently authenticated Maven **3.10.2** is staged privately and
installed root-owned under `/hich-maven-tools`, using the existing protected-tool
validators. The SHA-512 pin was retrieved separately from
[Apache Archive](https://archive.apache.org/dist/maven/maven-3/3.10.2/binaries/apache-maven-3.10.2-bin.tar.gz.sha512)
and [Maven Central](https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.10.2/apache-maven-3.10.2-bin.tar.gz.sha512),
then matched against the downloaded archive. A protected manifest records every
installed file digest; runtime rechecks ownership, permissions, file inventory
and digests. No hosted provider permissions are readjusted or trusted. Provisioning
runs as root; dependency resolution still runs unprivileged with the protected
Java installation, existing account/cache home and restricted child environment.
Strict checksums, bounded HTTP 429 retries and fail-closed scan prerequisites are
preserved. This correction supersedes the provider-path design described above.

Verification: all existing Node guards plus focused provisioning regressions
passed **80/80**, zero failures/skips (`/tmp/maven-permission-final-node.log`).
The unchanged instrumented backend Node command also passed **51/51** with LCOV
outputs isolated in `/tmp/maven-permission-{instrumented-node.log,node-lcov.info}`;
no coverage configuration or existing Java report was changed. Workflow shell
syntax and final diff checks passed.
The previous failure was reproduced against a mode-777 simulated `usr/share`;
separate protected provisioning and actual cached `-o -B -ntp -C
dependency:resolve` then passed **BUILD SUCCESS**, leaving that directory mode
unchanged (`/tmp/maven-permission-dependency-success.log`). The local fixture uses
an explicit UID-1000 policy; hosted root-owned provisioning still needs CI
confirmation. An initial Maven 3.9.11 probe could not reuse the newer cache's
repository-ID metadata and failed closed; pinning the matching verified 3.10.2
release resolved that local compatibility issue without cache changes.

The previous full Java verification completed **594/594 across 56 suites**, zero
failures/errors/skips (`/tmp/maven-trust-final-verify.log`), superseding the older
pending marker above. Java/application/test/migration files remain unchanged in
this correction; no full Maven verification or Java tests were rerun. Sonar,
coverage configuration, 47 CPD exclusions, quality thresholds, shared validators,
Gitleaks, Frontend CI and Trivy scanning code remain unchanged.

Changed files: `provision-maven.mjs` (new), `resolve-maven-dependencies.mjs`,
`devsecops-foundation.test.mjs` (all under `.github/scripts`),
`.github/workflows/security-ci.yml`, and this canonical handoff. No local blocker
remains. Hosted Trivy rerun is required to confirm recovery. No staging, commits,
pushes, merges, deployment or remote status changes were performed.

## Remaining blockers and deferred requirements

Local foundation corrections do not establish successful remote CI/SonarCloud,
actual hosted branch protections, owner deployment settings or production readiness.
Those require the owner actions above. No unresolved local scan finding is waived.

Phase 11 retains authorized DAST (ZAP/Burp choice), manual penetration testing,
independent human code/security review and ASVS applicability, adversarial/race/
outage/recovery verification, k6-equivalent load/capacity testing, and analysis-gate
effectiveness. IDs: SEC-VERIFY-001/002/003, SEC-SUPPLY-001–005, SEC-API-004 and
applicable feature controls.

Phase 12 retains production Docker images and image scanning, CycloneDX-equivalent
SBOM, signing/provenance and immutable authorized deployment, TLS/edge/proxy and
DB/Redis/network/credential isolation, hardened containers, independent audit and
verified encrypted backup/PITR/restore with security-state reconciliation and
approved RPO/RTO. IDs: SEC-INFRA-001–006, SEC-SUPPLY-001–005, SEC-AUDIT-003,
SEC-RECOVERY-002/003. No release image, deployment workflow or comprehensive pentest
was implemented here.

All existing Phase 06 production gates remain open: independent human review under
S07-REVIEW-01, SEC-BUSINESS-002, PayHere external verification, commercial refund
approvals, populated migrations, Phase 12 isolation/restore, remaining business/
security/legal approvals, remote CI and SonarCloud. LIVE and real refunds remain
blocked. Phase 07 has not started.


## Main CI recovery Task 01 — owner-approved post-squash Gitleaks correction

Branch: fix/post-merge-ci-recovery. Phase 07 is paused. This entry records the
owner's explicit approval of exactly nine verified post-squash exceptions under
“APPROVED — MAIN CI RECOVERY TASK 01 IMPLEMENTATION”. Prior approvals remain intact.

The pinned Gitleaks 8.30.1 full-history CI scan reproduced nine unapproved findings
across 87 commits (~16.44 MB), exit 1. All belong to squash commit
414ec640936e187b62f94078392911fb755500ce and generic-api-key. Squashing changed the
commit component of each fingerprint and moved some source lines; whole-line
SHA-256 values still match previously approved immutable source. Six findings are
synthetic test literals and three are public Idempotency-Key identifiers, not
authentication credentials. No new/real credential was identified among these nine.

Before editing, every full fingerprint, complete hash and classification was
compared with the investigation matrix and the squash source. Prior source evidence
was revalidated using the checksum-pinned historical object archive. All comparisons
passed. No source line or secret value is reproduced in this report.

| Approved post-squash fingerprint | Classification | Complete source-line SHA-256 |
| --- | --- | --- |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:generic-api-key:12` | explicit synthetic/test literal | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:generic-api-key:19` | explicit synthetic/test literal | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:generic-api-key:14` | explicit synthetic/test literal | `dfe0c44f3ead1ea4c4dfa8f03f0a18aa6565ba0d7e94ef681c4f9fa9b9ea065d` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:generic-api-key:15` | explicit synthetic/test literal | `1eb8737cf6a414a9bee456ab747faeca9dfcf84af5b546e3e0395b2ec47da152` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:454` | public idempotency identifier, not an authentication credential | `accd8bb59c9aa984dec7437cc384ad4d92ebe4a14b6c4c397ca5d4946eff5791` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:468` | public idempotency identifier, not an authentication credential | `f8142f9e82900dfcb201fa61a2e2f95242f0b010e1273a77975992bb958d64ab` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:595` | explicit synthetic/test literal | `4fd91a0736095eb7c52ac03987f7e4e4c9601a22f97a6d8662921dc6f0a53187` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:623` | explicit synthetic/test literal | `1491e581e2b4f32935784964f2988b8369018b76b630ec9aacd25b8bb8cc3a1e` |
| `414ec640936e187b62f94078392911fb755500ce:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:1571` | public idempotency identifier, not an authentication credential | `bd6d34d350094a21289b14d843299fcb0e62495ffb544fdf0d91f904d831488c` |

The original 25 exception entries are retained byte-for-byte in their original
order; exactly these nine are appended, total 34. The independent literal expected
list and count in security-ci.test.mjs are updated together. The reviewed evidence
retains its original 21 records and original approval, with nine records and a
separate explicit post-squash approval appended, total 30. A new guard accounts for
all 34 approvals: four original documentation exceptions, 21 previously reviewed
records and nine newly approved squash records. All 30 evidence hashes are checked
against their immutable source, and the original four documentation hashes have
independent literal assertions. The pinned 48-object proof archive is unchanged.

To avoid recurrence, preserve reviewed commit IDs with non-rewriting merges where
possible. Squash/rebase results require fresh fingerprint review on the resulting
history; feature-branch scan success cannot authorize future commit identities.
Never generate automatic exceptions merely from a path or a synthetic-looking
value. Keep exact owner-reviewed dispositions and the full-history scan fail closed.

Changed recovery files only: .gitleaksignore;
.github/gitleaks-reviewed-findings.json; .github/scripts/security-ci.test.mjs;
.github/scripts/devsecops-foundation.test.mjs; this checkpoint. The pre-existing
modified tenant register is outside recovery scope and remains untouched.
No scanner/rule, proof archive, workflow, Trivy, SonarCloud, Maven provisioning,
application, migration or threshold changes. No Maven tests or Git mutations.

Verification completed locally:

| Check | Result |
| --- | --- |
| Before correction, unchanged pinned full-history scan | Gitleaks 8.30.1: 87 commits, nine unapproved findings, exit 1; private redacted report /tmp/post-squash-gitleaks-dAyseC/findings.json. |
| After correction, same scan mode/version and CI detection configuration | 87 commits, zero unapproved findings, exit 0; private redacted report /tmp/main-ci-recovery-task01-xWkv3l/findings.json. |
| All affected security guards | node --test .github/scripts/*.test.mjs: 82 passed, zero failures/errors/skips; log /tmp/main-ci-recovery-task01-guards.log. |
| Exception accounting | Exactly 34 unique entries: original 25 preserved byte-for-byte and nine approved additions. Four legacy documentation approvals plus 30 reviewed records cover every entry. |
| Evidence preservation | Original 21 evidence records and their approval/scope unchanged; nine exact approved records appended, total 30. Complete hashes match the investigation matrix and immutable source. |
| Historical proof integrity | Same pinned archive hash and 48 verified Git objects; checksum/corruption rejection guard passes. Original four documentation line hashes independently verified. |
| Scope and working tree | Exactly five recovery files changed; pre-existing tenant-register edit SHA-256 unchanged; branch remains fix/post-merge-ci-recovery; nothing staged. |
| Final diff review | git diff --check PASS; literal allowlist/assertion and metadata diffs reviewed; no unintended paths or protected configuration changes. |

No remaining local blocker for this narrow correction. Hosted verification remains
owner-managed and unverified by this task; no claim of recovery for other CI jobs
or production readiness. No SonarCloud recovery begins here. Owner performs any
staging, commit, push or merge after review, excluding the unrelated tenant edit.


## Main Sonar recovery — owner-approved 14-finding implementation

Branch/base: fix/main-sonar-recovery at 0a17461 (origin/main). Phase 07 Stage 02A/02B
remain excluded from source ancestry. The owner approved the coordinated 14-finding
implementation; no issue disposition, suppression, scope or threshold change is
included. Hosted main quality-gate conditions and success remain unverified.

| Finding | Implemented treatment | Regression evidence |
| --- | --- | --- |
| S01 | Normalize/check destination containment; walk directories using SecureDirectoryStream with NOFOLLOW_LINKS; create output and inventory relative to anchored handles with CREATE_NEW; fail closed without secure filesystem support. Existing ZIP budgets, inventory, CRC, filename, duplicate and fresh-root restrictions retained. | Existing archive negatives plus deterministic directory rename/symlink substitution, symlink leaf rejection and no outside write tests. |
| S02 | Reject prototype-related names on read/write, use null-prototype role map and canonical own permission fields/arrays; retain Owner protection. | Reserved-name read/write rejection, no global mutation, own fields, custom role round-trip and Owner tests. |
| S03 | Project employees and commission rates into fresh objects, checking own fields/types; preserve existing amounts and valid records. | Unknown fields discarded; malformed data and invalid numbers rejected; valid zero/large/fractional values and legitimate employee persistence preserved. |
| S04/S05 | Static invitation count/list alternatives with bound company/search/limit/offset; authorization/expiry/order unchanged. | Captured SQL/argument tests and real restricted-identity membership search/pagination regression. |
| R01 | Iterative Start-Class grammar, preserving package separator and identifier rules. | Differential randomized corpus and 24,001-character qualified class without stack overflow. |
| R02/R03 | Defensive array constructors/accessors, content equality/hashCode and constant redacted diagnostic output; nullable fields retained. | Independent equal arrays/hash, changed values, all-array mutation isolation, nulls and redaction tests for both records. |
| R04 | Iterative ASCII account-email parser; existing normalization, 254-character/64-local-part bounds and dot/label rules preserved. | Differential old-grammar corpus and boundary cases; existing identity policy tests. |
| R05 | Iterative configured-host parser; existing URI, canonical HTTPS, origin and request checks preserved. | Differential hostname corpus, long-host case and existing origin/session boundary tests. |
| R06 | Explicit native creation-time precondition; unexpected null fails with ProtectionFailure instead of manufacturing a timestamp. Other verification requirements unchanged. | Native timestamp preservation/null rejection before credential write; real PostgreSQL transaction rollback regression. |
| R07/R08/R09 | Shared linear-time optional email validator used by POS submit/render and supplier submit. No arbitrary length or business-rule change. | Exhaustive short-input differential corpus, edge cases and 500,000-character matching/nonmatching inputs. |

Frontend tests live under .github/scripts/frontend-*.test.mjs, which is already
classified as tests by the protected Sonar configuration. The existing
DevSecOps guard entrypoint imports them so the unchanged backend CI test/LCOV
command executes them and records frontend coverage. No package dependency,
workflow or Sonar source/test-scope change was required. Touched frontend files
were normalized from CRLF to LF to satisfy the existing whitespace check; semantic
review uses git diff --ignore-space-at-eol as well as the complete diff.

Verification completed so far:

- Four security guard suites: 90/90 PASS, zero failures/errors/skips; includes
  six frontend regressions and three new archive regressions (grammar equivalence,
  anchored substitution/link denial, unsupported filesystem).
- Unchanged CI-format Node coverage command: 58/58 PASS; existing LCOV report
  includes frontend production modules. emailValidation.js: 100% line/branch/function
  coverage; hrStorage.js: 91.67% lines; roleStorage.js: 96.83% lines. These local V8
  measurements do not establish Sonar's hosted quality-gate results.
- Frontend regressions: 6/6 PASS; lint and production Vite build PASS.
- Initial focused Java failures were test-oracle mistakes (empty URI authority
  handling and existing search lowercasing); corrected expectations preserve the
  original controls. The revised focused unit run passed.
- New real PostgreSQL regressions: 2/2 PASS (invitation queries/pagination and
  null-timestamp rollback). This reused database had extra historical migrations;
  these targeted results are not clean-environment integrated acceptance.
- Pinned Gitleaks 8.30.1 full-history scan: 101 commits, zero unapproved findings,
  exit 0. Existing 34 fingerprints, 30 evidence records and pinned historical proof
  archive are unchanged. No new exception or detection-rule change.

**Integrated verification blocker:** branch switching left Phase 07 platform V38
and billing V25 in Backend/target resources and already applied in the shared
PostgreSQL development/test databases. This branch contains only V37/V24. Stale
build outputs were removed with offline Maven clean, and the existing ephemeral
authenticator certificate setup was regenerated in Backend. No applied migration,
checksum, database history or Phase 07 source/stash was changed.

A clean isolated PostgreSQL environment is required for the one complete Maven
checkpoint. The owner was asked to supply it or explicitly authorize preserving
old databases under archival names and recreating clean ones using existing setup.
No authorization is inferred from elapsed time. Do not ignore future migrations,
weaken history assertions or reset/delete shared data to obtain green tests.

Clean-output focused unit verification: 27/27 PASS, zero failures/errors/skips
(/tmp/sonar14-clean-focused.log). Architecture verification: 14/14 PASS, zero
failures/errors/skips (/tmp/sonar14-architecture.log). Together with the earlier
2/2 real PostgreSQL regressions, 43 distinct focused Java cases passed; the two DB
cases retain the environment limitation above. No full Maven verify has been
executed or claimed. Complete integrated Maven verification: NOT RUN, pending
the owner's clean-database decision. Existing architecture,
authentication, WebAuthn, billing and tenant-isolation acceptance remains mandatory
at that checkpoint. Hosted CI/Sonar analysis is owner-managed and unverified.

Changed recovery scope: PrepareBootScan.java; security-ci.test.mjs;
frontend-email-validation.test.mjs; frontend-storage.test.mjs;
devsecops-foundation.test.mjs (test imports only); PlatformAdminLoginService.java;
ProtectionRepository.java; AccountIdentity.java; HostPolicy.java;
NativeWebAuthnCeremonies.java; JdbcMembershipRepository.java; emailValidation.js;
roleStorage.js; hrStorage.js; PosPanel.jsx; Views.jsx; AccountProtectionIntegrationTest.java;
NativeWebAuthnCeremoniesTest.java; ValidatorReliabilityTest.java;
ProtectionCredentialTest.java; PlatformAdminCredentialTest.java;
JdbcMembershipRepositoryTest.java; this canonical checkpoint.

Protected workflows, Trivy settings, Maven provisioning/resolution, Sonar settings,
coverage/quality thresholds, applied migrations, Gitleaks exceptions/evidence/proofs,
and Phase 07 source/stash remain unchanged. No Git mutations or deployment. No claim
that local implementation closes hosted findings or guarantees quality-gate success.


Final local review for this checkpoint: git diff --check PASS; semantic frontend
diff reviewed separately from CRLF normalization. Protected files were compared
byte-for-byte with HEAD, including all 34 exceptions, 30 evidence records, proof
archive, Sonar settings, scanner/provisioning scripts, workflows, migrations and
Compose configuration. The Phase 07 audit SHA-256 and stash reference are unchanged.
All 14 corrections are implemented with focused evidence, but final local acceptance
remains BLOCKED by the unexecuted clean-database integrated checkpoint. No security
or reliability finding is declared closed in hosted SonarCloud.


### Approved isolated-database checkpoint — environment preflight blocked

Owner authorized a fresh isolated database or dedicated temporary PostgreSQL
instance while requiring complete preservation of the Phase 07 databases.
Connection factories, test URLs, role/database guards, bootstrap scripts and
cleanup paths were inspected before any new test execution. Both the development
and test connections must target the new instance: tests assert the actual names
hich_erp / hich_erp_test and exact restricted identities, and bootstrap accepts
only those reviewed tuples. A uniquely named database on the shared instance
cannot satisfy these controls without changing or weakening them.

A dedicated temporary PostgreSQL 17 instance is therefore required. No postgres,
initdb, pg_ctl, psql, Docker, Podman, nerdctl or ctr executable is available here;
standard/rootless Docker/Podman sockets are absent, and no remote Docker host or
isolated PostgreSQL endpoint is configured. The existing PostgreSQL service is
reachable only as a database, not as a separately controllable container/runtime.
No new connection or SQL write to the Phase 07 databases was made in this attempt.
No database, role, password, schema, history, checksum or persistent data was reset,
renamed, repaired, cleaned, downgraded or recreated.

Exact owner action: provision a separate PostgreSQL 17 instance with a fresh,
non-shared data directory, administrator hich_dev and initial hich_erp_test database;
make it reachable from this workspace. Supply its endpoint and credentials via
secure temporary process environment, not chat or committed configuration. Provide
psql access for the unchanged bootstrap scripts, or execute the existing hosted-CI
00_create_roles.sql through 04_create_test_tenant_fixtures.sql sequence in that
isolated instance. Do not attach the existing postgres_data volume. Both DB_HOST /
DB_PORT and TEST_DB_HOST / TEST_DB_PORT must resolve to the isolated instance;
the existing Phase 07 endpoint and its credentials must not be inherited by the
verification child. Generate four independent restricted credentials there.

After the isolated endpoint is available, validate its identity/separation, repeat
the unchanged V1 bootstrap, apply only branch migrations (platform V37/billing V24),
then run the single complete Maven verification with the process-scoped isolated
configuration. The full test totals, JaCoCo XML and integrated acceptance are still
PENDING; the previously recorded focused, frontend, guard and Gitleaks results are
retained without unnecessary reruns. Hosted SonarCloud remains unverified.

Only this canonical checkpoint was updated during this preflight; the previously
authorized 23-file scope, protected configuration, Phase 07 stash and untracked
audit document remain preserved. No Git mutations, Maven execution or deployment.


### Final integrated isolated-PostgreSQL checkpoint — 2026-12-04

This checkpoint supersedes the earlier unavailable-isolated-environment and
preflight blockers for this recovery. The owner provisioned the separate
saas2-sonar-verification-db PostgreSQL 17 container and its independent volume,
then executed unchanged CI bootstrap scripts 00–04. The agent did not create,
recreate, remove or alter containers, networks or existing PostgreSQL volumes.

The temporary preflight originally compared an address with a netmask against a
plain IP string. The owner approved exactly one SQL-expression replacement in
/tmp/saas2-sonar-verification/Preflight.java: inet_server_addr()::text became
host(inet_server_addr()). Exact IP equality and every other assertion remain.
The corrected complete preflight passed, and passed again at integrated startup.
Both DB_HOST and TEST_DB_HOST resolve to saas2-sonar-verification-db at
172.18.0.6:5432. The actual server address and the unique cluster marker match
configuration and run-id for all four authenticated restricted identities.
All runtime/migrator privilege and inheritance checks, both NOLOGIN restricted
group roles, expected memberships and all 12 forbidden cross-database connections
(SQLState 42501) passed. Private temporary files are vscode-owned with mode 0600
under a mode-0700 directory. No credentials are recorded here.

The verification child used the reviewed temporary environment in a subshell,
removed unrelated inherited overrides and skipped Maven rc scripts. All suite
connection factories, fixed database names, negative connection checks and fixture
cleanup routes target this isolated instance. No connection or SQL operation was
sent to the original Phase 07 PostgreSQL service in this verification. Its platform
V38/billing V25 histories and persistent data were not changed; no history repair,
clean, downgrade, validation bypass or original-volume operation was performed.

Integrated evidence:

- Both unchanged central V1 bootstrap commands: BUILD SUCCESS.
- Exact branch migrations applied and validated in both isolated hich_erp and
  hich_erp_test: platform V37 and billing V24, with zero pending migrations.
  Flyway applied 36 platform and 23 billing migrations after the explicit V1
  baselines. Existing validation and clean-disabled settings remained active.
- Existing clean/certificate-generation CI sequence completed. Exactly one full
  offline mvn -o -B -ntp verify: BUILD SUCCESS, exit 0, elapsed 11:55.
- Independently aggregated Surefire XML: 60 suites, 606 tests, zero failures,
  zero errors and zero skips. Architecture: 14/14; database migration: 37/37;
  administrator authentication: 26/26; authentication: 93/93; account protection:
  40/40; native WebAuthn: 9/9; billing administration: 17/17; cross-tenant security:
  10/10; tenant routing: 21/21. All are included in the 606 total.
- JaCoCo XML generated, 838,360 bytes, 3,515 covered / 858 missed lines and
  1,707 covered / 971 missed branches. Existing frontend LCOV restored
  byte-for-byte after clean, 32,319 bytes; emailValidation.js 18/18 lines,
  hrStorage.js 66/72 and roleStorage.js 61/63. These are local artifacts, not
  evidence of a passing hosted SonarCloud quality gate.
- Preserve prior passing evidence without unnecessary reruns: four security guard
  suites 90/90; CI-format Node coverage 58/58; frontend regressions 6/6; lint and
  production Vite build PASS.
- Pinned Gitleaks 8.30.1 full-history scan: 101 commits, zero unapproved findings,
  exit 0. Binary identity verified. All 34 fingerprints, 30 full-hash reviewed
  records and 48 historical proof objects verified with the existing strict
  approval/classification assertions; corrupt-proof rejection also passed.
- The 84 checked protected files match HEAD byte-for-byte, including workflows,
  provisioning/scanner settings, Sonar settings, Maven POM, Compose, bootstrap
  SQL, applied migration sources, Gitleaks exceptions/evidence/proof archive.
  No protected source/test scope, quality threshold or permission was weakened.
- Branch remains fix/main-sonar-recovery, based directly on origin/main at
  0a17461; Phase 07 Stage 02A/02B commits remain absent. Recovery scope remains
  exactly 23 files. The Phase 07 stash and untracked audit document retain their
  previously recorded identities. Final git diff --check passed.

Final local acceptance matrix (hosted issue closure remains owner-managed):

| Finding | Local acceptance and evidence |
| --- | --- |
| S01 | PASS — preserved archive adversarial guards, including anchored path/link substitution and fail-closed filesystem handling. |
| S02 | PASS — preserved prototype-name, own-field, canonical-role and persistence regressions. |
| S03 | PASS — preserved employee/rate storage projection and valid-value regressions. |
| S04 | PASS — static count SQL unit and isolated membership search/pagination integration regressions. |
| S05 | PASS — static list SQL unit and isolated membership search/pagination integration regressions. |
| R01 | PASS — preserved differential Start-Class grammar and adversarial long-input guard. |
| R02 | PASS — administrator credential defensive-copy, equality/hash and redaction tests in full Maven. |
| R03 | PASS — protection credential defensive-copy, equality/hash and redaction tests in full Maven. |
| R04 | PASS — email grammar differential/boundary and identity regressions in full Maven. |
| R05 | PASS — hostname grammar differential and authentication/origin regressions in full Maven. |
| R06 | PASS — native timestamp preservation/null rejection and isolated database rollback regression in full Maven. |
| R07 | PASS — preserved POS submit email grammar and adversarial-input regression. |
| R08 | PASS — preserved POS render email grammar and adversarial-input regression. |
| R09 | PASS — preserved supplier email grammar and adversarial-input regression. |

Private verification logs and preserved LCOV remain under
/tmp/saas2-sonar-verification. Local integrated acceptance is complete; no local
verification blocker remains. Owner final review and actual hosted CI/SonarCloud
analysis are outstanding. Actual main quality-gate conditions and hosted success
remain unverified; resolving these 14 findings does not guarantee that gate.
The temporary database and its independent volume remain intact for acceptance.
No Git mutations, remote issue changes, deployment or database cleanup occurred.


### PR #19 targeted resource and HR taint review — 2026-12-04

Branch fix/main-sonar-recovery, HEAD 3849edd. The owner authorized investigation,
implementation and focused verification of exactly two new-code findings. The
previous 606/606 Java checkpoint remains valid for unchanged backend application
code; no full Maven rerun, database connection, migration operation or container
operation was performed for this follow-up.

Hosted evidence was read using existing noninteractive GitHub credentials without
printing or persisting them. Sonar's public issue API confirms exactly these two
open PR findings and provides the HR flow. The existing PR check reports new-code
security rating B and reliability rating E, each requiring A. No remote issue
state, quality threshold or analysis setting was changed.

- [java:S2095, AaJB9L4AUzBm21ekBkbT](https://sonarcloud.io/project/issues?id=Didula-NR10_SaasErp&issues=AaJB9L4AUzBm21ekBkbT&pullRequest=19):
  confirmed resource lifecycle defect. The old loop opened a child, closed its
  parent, then adopted the child. If parent.close() threw, cleanup still referenced
  the parent and leaked the child. The old cleanup could also replace the primary
  exception with a cleanup exception and did not cover Error paths.
  The focused fix extracts the ownership walk: each parent uses try-with-resources;
  current adopts the new child before automatic parent closure. Checked, runtime
  and Error failures close the current owned stream using try-with-resources,
  preserving the primary exception and suppressed cleanup failures. Successful
  return transfers the final handle to the existing caller-owned try block.
  Root-only traversal retains the same transfer contract. On a failed child open,
  closing the already-closed parent again is harmless under DirectoryStream's
  idempotent close contract. Anchored relative opens, NOFOLLOW_LINKS, CREATE_NEW,
  fail-closed provider handling, containment, CRC and archive budgets remain intact.
- [jssecurity:S8475, AaJB9L1MUzBm21ekBkbS](https://sonarcloud.io/project/issues?id=Didula-NR10_SaasErp&issues=AaJB9L1MUzBm21ekBkbS&pullRequest=19):
  false positive for the reported injection flow, submitted as evidence for owner
  review; no disposition changed and no HR production change introduced.

Exact HR source-to-sink flow from the hosted issue:

Views.jsx:1104 event.target.value -> employeeName state (:1047) -> onAddEmployee
(:1057) -> App.jsx:577 saveEmployee -> hrStorage.js:42 parameter -> trim (:43)
-> employee.name (:57) -> writeHrData (:60) -> canonicalHrData (:37), own string
projection (:20) -> JSON.stringify -> fixed localStorage.setItem (:38).

Why the earlier correction did not remove this finding: own-field/type validation
and fresh-object projection preserve valid employee text; they do not remove the
string's taint. JSON serialization is a data format boundary, not an HTML
sanitizer. Retaining taint alone does not demonstrate an injection vulnerability.

Concrete consumer evidence: readHrData parses and revalidates the same schema;
read/write paths project only id/name/employeeCode strings and the three fixed,
finite, nonnegative commission rates. Employee names/codes render as React text in
Views.jsx:1115/:1148 and PosPanel.jsx:390, and are copied into local sale/accounting
text. No raw-HTML, script-evaluation, URL/navigation or backend authorization sink
consumes these fields. Browser storage remains client-mutable presentation/POS
state and is not an authoritative backend permission boundary; this review does
not assert tamper-proof storage or introduce client-side authorization.

An executable check used Vite's existing SSR loader and ReactDOMServer to render
the actual HRPayrollView after saving Unicode names and markup-shaped payloads
through the real storage API. The img/svg payloads appeared as escaped text, never
as attacker-controlled elements; Unicode and commission values were preserved.
Two added storage regressions confirm JSON delimiter payloads cannot change record
structure/rates, valid Unicode/markup-shaped text round-trips, and malformed stored
text fields are rejected before either write path. Arbitrary HTML stripping,
encoding changes or artificial name/commission limits would change valid behavior
without fixing a demonstrated consumer vulnerability, so none was added.

Focused verification:

- security-ci.test.mjs: 35/35 PASS, including three new deterministic ownership
  regressions. Normal parent closure and caller-owned leaf closure, root-only
  ownership, checked/runtime/Error opening failures, parent-close failures,
  adopted-child cleanup and suppressed-error preservation all passed. Existing
  traversal, symlink/directory substitution and unsupported-provider cases passed.
- Other three existing security guard suites: 60/60 PASS, including all six storage
  regressions and the independent strict Gitleaks/proof checks. Combined four-suite
  result: 95/95, zero failures/skips (previous 90 plus five added regressions).
  Standalone storage run: 6/6 PASS. Actual HR React rendering experiment: PASS.
- Frontend lint: exit 0. Production Vite build: exit 0.
- Pinned Gitleaks 8.30.1, unchanged full-history CI flags: 102 commits, zero
  unapproved findings, exit 0; binary SHA-256 identity verified. All 34 fingerprints,
  30 reviewed full-hash records and 48 historical proof objects remain unchanged.
- Final git diff --check PASS. Only PrepareBootScan.java, security-ci.test.mjs,
  frontend-storage.test.mjs and this canonical checkpoint changed. HR production
  code, the other 12 corrections, backend code, applied migrations, workflows,
  Sonar settings, Gitleaks, Trivy and Maven provisioning are unchanged. The Phase 07
  stash and untracked audit retain their previously verified identities.

Analysis warnings inspected from the hosted backend log: unresolved Java
imports/types; Java preview-feature use; the binary Frontend/src/assets/hero.png
being read as UTF-8 text; and an unavailable PL/SQL Data Dictionary limiting four
PL/SQL rules. Exact per-file import/type details require analyzer DEBUG output,
which is unavailable in the captured log. The PR compute-task metadata was readable,
but its detailed warnings endpoint returned 404 (activity endpoint 401); the exact
mapping to the owner's two UI-persisted warnings therefore remains unverified.
No scanner/scope/encoding, database or CI change was made speculatively.

Private hosted snapshots, focused logs and the actual SSR rendering experiment
remain under /tmp/pr19-targeted. Local authorized work is complete. Owner review
of the HR false-positive evidence and a new hosted analysis are outstanding;
the findings were not closed remotely and hosted success is not claimed. No Git
mutations or publication occurred. Existing Phase 07 databases were not contacted.


### Main quality-gate coverage recovery — 2026-12-04

Branch fix/main-coverage is directly based on c57f79be4461228c0fd77c762f50f8a4664f0d3a.
HEAD, origin/main and read-only git ls-remote for live main matched before the final
verification. The completed security/reliability corrections were not reopened.

The hosted main snapshot confirms coverage as the only failed gate condition:
71.6596258298% reconstructed (UI 71.66%, API rounded 71.7%), required 80%.
Existing previous_version new-code period starts 2026-11-25T17:17:45Z. Its 5,376
executable new lines plus 2,909 conditions give 8,285 coverage obligations; 5,937
were covered. A PR's diff coverage is a different scope and does not establish
coverage for this existing main period. No period, threshold or scope was changed.

Configuration/report investigation:

- Backend/pom.xml attaches JaCoCo to the existing single Surefire fork and generates
  XML at verify. Hosted logs confirm import of one XML report, and imported backend
  counts match the report. The three ErpApplication lines are outside the existing
  hosted new-code period; reconstruction follows that existing mapping.
- Existing .sonarcloud.properties and the unchanged backend workflow import
  Backend/target/site/jacoco/jacoco.xml and Backend/target/site/node/lcov.info.
  No missing-file or unresolved-path import warning was found. Report paths were
  not changed. SQL CPD-only exclusions remain unchanged; no coverage exclusion added.
- Genuine reporting gap: existing archive/security tests were absent from the
  hosted Node coverage entrypoint. Its scan-boot-jar.mjs coverage was 0 despite
  passing standalone tests. The existing foundation test entrypoint now imports
  security-ci.test.mjs, so unchanged CI commands execute and measure those tests.
  Under profiling Node mutates native spawn options by adding NODE_V8_COVERAGE;
  the test spy now snapshots the original boundary environment before that
  mutation. The strict exact environment assertion is unchanged, not relaxed.
- PrepareBootScan.java is exercised in standalone JDK subprocesses, outside Maven
  JaCoCo instrumentation/class reporting. Its 134 new lines remain at 0 in imported
  coverage; no synthetic Java-to-LCOV mapping or fabricated report was introduced.
- The frontend accountProtection.js API was not executed by previous Node tests.
  New tests exercise its real module, resetting state through its public logout
  contract, with one module identity in LCOV. AccountProtection.jsx's 76 new lines
  remain genuinely untested by this pipeline. SQL's 56 new executable lines remain
  unmeasured by these Java/JavaScript reports even though migrations execute.
- Main's hosted analysis logs warn that the PL/SQL Data Dictionary is unavailable,
  limiting S3641/S3921/S3651/S3618. Java unresolved import/type and preview-feature
  warnings also appear in logs. No DEBUG per-import details are available; no
  speculative analyzer, database, workflow or scope correction was made.

Meaningful tests added (production logic is byte-identical to HEAD):

- ApiCoverageTest (3): SQL-state-to-HTTP error/redaction contracts, platform-only
  catalogue principal and idempotency digest, membership actor/target/approval
  bindings and safe DTO projections.
- CatalogCoverageTest (5): pagination/product identifiers; draft identity/version/
  idempotency validation; metadata bounds; price/currency and nullable/unlimited
  quotas; publication step-up denial/audit and publish/retire outcomes.
- CatalogRepositoryCoverageTest (1): actual row mappers, nullable financial quotas,
  malformed feature JSON, empty results and bound platform mutation arguments.
- ManagementCoverageTest (7): support validation, scoped reads, internal-note
  permission, concurrency/denial paths, authorization before database access,
  bounded audit queries, malformed dashboard JSON, degraded health, announcement
  audience/expiry validation and row/timestamp mapping.
- MembershipCoverageTest (4): company-scoped search/page validation, invitation
  idempotency conflicts/revocation, rate/proof/account checks, self/status transition
  rejection and binding of step-up, dual approval and apply operations.
- TrustCoverageTest (3): real bounded metadata stream at/beyond 16 MiB, EOF closure,
  invalid/missing/valid X.509 trust roots and wrong-origin rejection without network.
- ProtectionApiCoverageTest (3): transaction binding/rate checks before proofs,
  session rotation/clearing, factor calls, distinct email-token purposes and native
  authenticated session installation.
- HmacCoverageTest (3): genuine randomly generated test key and actual MAC signing;
  production/environment/key rejection; signed malformed financial payloads;
  valid payment states; exact +/-300-second replay bounds, wrong keys/signatures,
  null/oversized envelopes and malformed JSON. No secret fixture added.
- ManagementApiCoverageTest (3): customer/platform separation, optimistic versions,
  announcement argument bindings and registration decision reason/digest checks.
- MembershipRepositoryCoverageTest (2): company/status/search bindings, real row
  mapping/counts, null/empty invitation results and session/host-bound mutations.
- frontend-auth-coverage.test.mjs (3): same-origin CSRF headers/caching, one-time
  refresh and token rotation, no retry of rejected proofs, secure-browser/native
  WebAuthn requirements and server challenge binding for register/authenticate.

All 34 new Java tests passed focused verification. Initial failures were test-only
fixture mistakes (restubbing a throwing mock, an unstubbed JdbcTemplate overload,
and an assertion's generic map type); fixtures were corrected without changing
production behavior or weakening assertions.

Clean integrated checkpoint:

- Reused owner-provisioned saas2-sonar-verification-db, existing unique cluster
  marker and 172.18.0.6 endpoint. Complete preflight passed before execution and at
  integrated startup: four restricted logins, exact endpoint/cluster equality,
  group restrictions and cross-database denials. Temporary process-scoped config
  removed unrelated inherited overrides. Existing Phase 07 service/databases were
  not connected to or modified; no container, volume, migration history or data reset.
- Existing clean and ephemeral certificate-generation sequence, then exactly one
  mvn -o -B -ntp verify: BUILD SUCCESS, exit 0, elapsed 10:21.
- Independently counted Surefire XML: 70 suites, 640 tests, zero failures/errors/skips.
- Unchanged hosted Node coverage command through the three original entrypoint
  files: 98/98 PASS, zero failures/skips; now also runs all 35 archive guards.
- Genuine JaCoCo XML: 838,276 bytes. Genuine LCOV: 51,908 bytes, copied byte-for-byte
  into the existing configured path after Maven clean. No fabricated coverage.
- Pinned Gitleaks 8.30.1 full-history scan: 104 commits, zero findings, exit 0.
  Existing strict guards verified all 34 fingerprints, 30 reviewed full-hash
  records and 48 historical proof objects, including corruption rejection.

Coverage reconstruction from final clean-run JaCoCo, genuine merged LCOV and the
hosted c57f79b new-line flags (percentages combine lines and conditions):

| Component | Hosted before | Locally reconstructed after |
| --- | --- | --- |
| Backend Java | 74.08% | 85.87% |
| Frontend new code | 49.79% | 73.74% |
| CI scripts | 63.38% | 74.35% |
| SQL | 0% | 0% |
| Combined | 71.66% | 83.49% |

The reconstructed after value is 7,019 covered / 8,407 obligations: 5,376 new lines
remain constant; real newly imported V8 branch information increases conditions
from 2,909 to 3,031. This is 3.49 percentage points above the required 80%; the
preferred 85% stretch target is not reached. These are local reconstruction values,
not a new hosted analysis. Sonar analyzer/LCOV merging and future commit new-line
mapping may differ; exact future hosted coverage cannot be guaranteed locally.

Largest targeted file improvements (before hosted, after genuine local report):

| File | Before | After | Remaining local gaps |
| --- | --- | --- | --- |
| SupportService.java | 13.19% | 93.75% | 3 lines / 6 conditions |
| JdbcMembershipRepository.java | 52.48% | 98.02% | 0 lines / 2 conditions |
| CompanyMembershipController.java | 7.35% | 97.06% | 2 lines / 0 conditions |
| CatalogService.java | 41.10% | 97.55% | 1 lines / 3 conditions |
| PlatformAuthenticatorTrustConfiguration.java | 23.16% | 81.05% | 13 lines / 5 conditions |
| OperationalManagementService.java | 2.50% | 98.33% | 1 lines / 1 conditions |
| PlatformCustomerAdminController.java | 3.03% | 100.00% | 0 lines / 0 conditions |
| AccountProtectionController.java | 52.48% | 90.10% | 4 lines / 6 conditions |
| MembershipService.java | 45.70% | 100.00% | 0 lines / 0 conditions |
| HmacPaymentEventAuthenticator.java | 75.00% | 94.59% | 8 lines / 0 conditions |
| JdbcCatalogRepository.java | 54.39% | 99.12% | 0 lines / 1 conditions |
| security/accountProtection.js | 0% | 100% | No reported new-line/condition gaps |
| scan-boot-jar.mjs | 0% | 98.01% | 3 conditions |

Changed scope: the ten Java test classes above, frontend-auth-coverage.test.mjs,
devsecops-foundation.test.mjs (imports only), security-ci.test.mjs (spy snapshot
only), and this canonical checkpoint: 14 files. Nine Java test classes are under
platform/coverage, hidden by the pre-existing **/coverage/ Git ignore rule. Exact
owner commands force-add only those nine Java source files; .gitignore is unchanged,
and generated coverage/build artifacts and the tenant audit are excluded.

Final diff/strict scope checks passed. Production source, completed corrections,
workflows, Sonar configuration, thresholds, Maven provisioning, Trivy, Gitleaks and
migrations are unchanged. Phase 07 stash and untracked audit identities preserved.
Private snapshots, calculations, logs and exact owner-only Git commands are under
/tmp/coverage-recovery. No staging, commits, pushes, merges or branch switches.
Local mandatory verification is complete. Actual hosted main quality-gate success
remains a production gate pending owner commit/push and main analysis; it is not
claimed. The isolated PostgreSQL instance and volume remain intact.

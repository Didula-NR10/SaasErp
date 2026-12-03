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

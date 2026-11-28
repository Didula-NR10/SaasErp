# Phase 04 security CI correction — 2026-11-28

This correction changes CI discovery and verification only. The last authentication/authorization backend result remains 350 passing automated tests; Maven and backend tests were not rerun for this correction. No application code, migrations, backend tests, architecture or production infrastructure changed.

## Exact Gitleaks false positives

The owner manually reviewed the two findings as ordinary security-policy vocabulary, not credentials. Local `git rev-parse HEAD` and `git show --no-patch` resolve the full commit to `f8732921a9b1127064990557c2eb407c9efbc901` (`feat: implement secure authentication and authorization foundation`). Reading each file with `git show COMMIT:PATH` and numbering the historical lines confirms:

| Historical file and line | Owner-reviewed justification |
| --- | --- |
| `docs/security/phase04-authentication-foundation.md:107` | The test-coverage row lists disabled, pending, unverified, MFA and privileged denial scenarios. The slash-separated words describe policy states; they do not authenticate to any service. |
| `docs/security/security-acceptance-criteria.md:191` | AC-S-01 requires denial for pending, disabled and unverified accounts. The slash-separated account states are ordinary acceptance criteria, not an API key. |

The root `.gitleaksignore` contains exactly these two finding fingerprints:

```text
f8732921a9b1127064990557c2eb407c9efbc901:docs/security/phase04-authentication-foundation.md:generic-api-key:107
f8732921a9b1127064990557c2eb407c9efbc901:docs/security/security-acceptance-criteria.md:generic-api-key:191
```

The format is `commit:file:rule:line`, verified against the [Gitleaks v8.30.1 example and fingerprint documentation](https://github.com/gitleaks/gitleaks/blob/v8.30.1/README.md#gitleaksignore). These exceptions apply only to the historical findings. Full checkout history (`fetch-depth: 0`), redaction, all detection rules, `gitleaks git` and `--exit-code 1` remain unchanged. No Markdown exclusion, rule disablement, broad allowlist or history rewrite is introduced.

## Trivy discovery root cause and pinned-source review

The failed command supplied the executable application JAR itself as the filesystem scan root. In v0.76.2 the [filesystem walker](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/fanal/walker/fs.go) computes paths relative to that root. For the root file this is `.`. The [Java JAR analyzer](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/fanal/analyzer/language/java/jar/jar.go) selects files by extension, so that input does not select the JAR analyzer. This explains the reported zero language-specific files; it is not evidence of an empty dependency set. The previous inventory gate correctly failed, but its substring-based path matching also needed replacement.

The exact supported flags were checked in the [v0.76.2 filesystem CLI reference](https://github.com/aquasecurity/trivy/blob/v0.76.2/docs/guide/references/configuration/cli/trivy_filesystem.md), [report flags](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/flag/report_flags.go) and [vulnerability flags](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/flag/vulnerability_flags.go). Empty config/ignore-file arguments disable repository configuration/ignore loading; JSON package listing includes packages without vulnerabilities. Unfixed findings remain included.

The [report structs](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/types/report.go) expose `Results[].Class`, `Type`, `Packages` and `Vulnerabilities`. The [language scanner](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/scan/langpkg/scan.go) emits `Class: lang-pkgs`, `Type: jar`; `Target` can be an application path or an aggregate `Java` label. The [application aggregator](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/fanal/applier/docker.go) merges JAR package lists without replacing their package paths. Therefore `Target` is not used as a substitute for package paths. The [JAR properties conversion](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/dependency/parser/java/jar/types.go), [JAR parser](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/dependency/parser/java/jar/parse.go) and [language analyzer](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/fanal/analyzer/language/analyze.go) preserve each archive's path in `Packages[].FilePath`, with Maven `Name` in `group:artifact` form and `Version`. [Package identifier serialization](https://github.com/aquasecurity/trivy/blob/v0.76.2/pkg/fanal/types/package.go) exposes `Identifier.PURL`. Schema version 2 is also demonstrated by the pinned [official Java report fixture](https://github.com/aquasecurity/trivy/blob/v0.76.2/integration/testdata/spring4shell-jre11.json.golden).

## Corrected artifact scan and inventory enforcement

The workflow invokes:

```sh
node .github/scripts/scan-boot-jar.mjs
```

The helper creates a unique directory under `RUNNER_TEMP`. `PrepareBootScan.java` runs with the existing JDK 21 and standard ZIP/manifest APIs, without Maven or new dependencies. It requires exactly one regular `.jar` candidate, a Spring Boot `JarLauncher` manifest with `Start-Class`, compiled launcher/application class headers, and a nonempty embedded dependency inventory. Multiple JAR candidates are rejected rather than guessed.

Before writing files, it rejects duplicate normalized paths, absolute paths, traversal, backslashes, control characters, file/directory collisions, nested or non-JAR library entries and oversized archives/entries. Only direct allowlisted `BOOT-INF/lib/*.jar` byte streams are copied into a fresh directory using `CREATE_NEW`. No archive paths outside that allowlist are extracted, and no archive permissions, symlinks or other filesystem metadata are restored. Each copied dependency must match its declared size/CRC and open as a nonempty ZIP/JAR. Bounds are 100,000 entries, 128 MiB per entry and 1 GiB aggregate archive/expanded size. The expected inventory is recorded from these actual entries, outside the scan directory.

The actual scanner invocation is equivalent to:

```sh
/hich-ci-tools/trivy/0.76.2/trivy rootfs \
  --config '' \
  --ignorefile '' \
  --ignore-unfixed=false \
  --scanners vuln \
  --pkg-types library \
  --severity HIGH,CRITICAL \
  --exit-code 1 \
  --list-all-pkgs \
  --format json \
  --output "$work/report.json" \
  "$work/scan"
```

The scan root contains the actual embedded JAR bytes at `BOOT-INF/lib/<filename>.jar`; it does not substitute POM scanning. The validator requires nonempty schema-2 JSON results and exact scan-root-relative `Packages[].FilePath` equality for every expected library. Basename, substring, absolute-path, nested-JAR and `Target` substitutes do not count. Every matching package must have a valid nonempty Maven group/artifact/version and a versioned Maven PURL whose decoded identity agrees with `Name` and `Version`. Missing coverage, incomplete identity, empty/missing/malformed reports and malformed vulnerability structures fail closed. HIGH/CRITICAL findings also fail validation if the scanner unexpectedly returns zero.

The original scanner status is retained even if inventory validation fails, so a vulnerability/runtime error cannot be replaced with success or masked by a validator exit code. Existing dependency and infrastructure scans, scanner pins, Maven caching, vulnerability/Java database caches and job/check names (`Gitleaks Secret Scan`, `Trivy Vulnerability Scan`) remain unchanged. No continue-on-error, vulnerability suppression or fabricated production inventory is added.

## Local verification and remaining Actions evidence

- `node --test .github/scripts/security-ci.test.mjs`: **16 tests passed, zero failures, cancellations or skips**. Fixtures exercise complete/missing inventory, empty/malformed reports and identities, unsafe/duplicate archive entries, application artifact requirements, actual byte extraction and scanner failure status preservation (including statuses 1, 2 and 17 with valid, malformed or missing reports). Report/scanner mocks are test fixtures only.
- `node --check` passed for both CI JavaScript files. The regression suite compiles only the standalone CI extractor with `javac`; it does not compile or test application code.
- The extractor processed the already existing `Backend/target/erp-0.0.1-SNAPSHOT.jar`: **114 dependency JARs**, each independently compared byte-for-byte against `unzip -p` of the original artifact. This is extraction evidence, not a Trivy identification/vulnerability result.
- Workflow YAML parsed with duplicate-key rejection using the already cached SnakeYAML library. A structural comparison against the original workflow confirmed that all prior settings remain identical except the intended artifact scan command and added regression step; all **11 workflow run blocks passed `bash -n`**. `git diff --check` also passed.

Neither scanner is installed locally. No local Trivy Java database was downloaded, Docker image rebuilt, Maven command run, or commit/push made. GitHub Actions must still execute the corrected workflow with the pinned scanners and refreshed databases, confirm full-history Gitleaks behavior with exactly these two exceptions, identify every packaged dependency, enforce HIGH/CRITICAL findings including unfixed findings, and retain both required check results. No actual scanner success is claimed here.


## SonarCloud PR #4 security and immutable-migration correction

The public project settings for `Didula-NR10_SaasErp` returned `sonar.autoscan.enabled=true`. Repository inspection found no SonarScanner workflow, Maven analysis configuration, `sonar-project.properties` or prior `.sonarcloud.properties`. The PR check is published by the SonarQube Cloud GitHub application. This correction preserves automatic analysis; it does not add a second CI analysis.

### Artifact scanner trust boundaries

| Reported issue | Correction |
| --- | --- |
| `jssecurity:S8707`, CLI path traversal | The production entrypoint accepts no arguments. Repository root comes from `import.meta.url`; the only target is its fixed `Backend/target` directory and the only extractor is the adjacent checked-in helper. Temp storage is derived from the default hosted checkout layout and must equal `RUNNER_TEMP`. Cache storage must be the canonical `trivy-cache` child and must equal `TRIVY_CACHE_DIR`. Relative, option-like, malformed, unexpected and symlink-resolved paths and invalid directory types deny before tools run. |
| `jssecurity:S8705`, command argument injection | CLI paths are removed. Process arguments are arrays of fixed options and validated absolute paths; `shell: false` is explicit. No shell command concatenation or interpolation is used. |
| `javascript:S4036`, Java PATH resolution | Java is invoked at `/hich-ci-tools/jdk-21/bin/java`, from the complete protected JDK provisioned before repository tests/builds. The canonical installation, all protected ancestors, root ownership, executable permissions and provisioning digests are checked. Provider JAVA_HOME is used only at bootstrap, not as a scanner override. There is no fallback to PATH. |
| `javascript:S4036`, Trivy PATH resolution | The scanner validates and invokes `/hich-ci-tools/trivy/0.76.2/trivy`, matching the protected, checksum-verified installation destination. A missing, empty, nonexecutable, symlinked or group/other-writable executable fails closed. There is no CLI/environment override for this executable. |

The initial assumption that hosted JDK descendants and `/usr/local/bin` would be nonwritable was disproved by commit `43b3776` diagnostics. JAVA_HOME resolves through a provider symlink, and both the resolved JDK and `/usr/local/bin` have mode 777. The protected-copy correction below replaces that execution-path assumption without changing any provider/system directory permissions.

Child processes receive private HOME/TMPDIR directories and fixed locale values. Java receives only its validated JAVA_HOME in addition to those base values. Trivy receives only the validated database cache in addition to those base values. PATH, inherited JVM/loader options, credentials and arbitrary TRIVY_* overrides are not forwarded. The workflow's vulnerability/Java database restore/update/save paths are retained, as are rootfs mode, explicit library scanning, every-dependency path/identity validation, HIGH/CRITICAL enforcement including unfixed findings, and scanner status propagation.

`PrepareBootScan.java` is unchanged. Its duplicate/traversal/unexpected-entry, fresh-directory, regular-file, manifest/class, size/CRC and embedded-archive checks remain covered by the original regression cases. The test harness now invokes its compiler/JVM by absolute paths and substitutes Trivy only through an in-process process-runner test seam; production does not accept test configuration through arguments or environment variables.

This entrypoint deliberately supports the current `ubuntu-latest`, default checkout, x64 Temurin 21 tool-cache layout. A changed runner layout or tool distribution fails closed and needs an explicit code/test review. Filesystem ownership and tool provenance still rely on the trusted ephemeral runner; this does not sandbox arbitrary malicious code already executing as the runner user or root.

### Duplication-only exclusion for immutable Flyway history

V5–V9 deliberately preserve and replace PostgreSQL security function definitions. Refactoring prior migration bodies would change Flyway checksums and the upgrade path for already migrated databases. Moving historical definitions into mutable shared includes would also change their meaning. Applied migrations are historical records, so repeated replacement definitions are justified duplication; normal application duplication remains subject to the existing 3% gate.

The official [automatic-analysis configuration](https://docs.sonarsource.com/sonarqube-cloud/analyzing-source-code/automatic-analysis#additional-analysis-configuration) explicitly supports `sonar.cpd.exclusions` in `.sonarcloud.properties` on the default branch, while warning that wildcard patterns are not allowed there. The added root file therefore contains only `sonar.cpd.exclusions`, with the ten exact existing migration paths: billing V1 and platform V1–V9. It uses no wildcard and no source/security exclusion. It leaves all applicable static/security issue analysis of the migration files enabled. Java, JavaScript, infrastructure, repeatable SQL and other application sources retain normal duplication checks. No migration, security requirement ID, security rule, rating requirement or quality-gate threshold is changed.

The exact repository property value is in [`.sonarcloud.properties`](../../.sonarcloud.properties). New migrations are not silently added to that exact list; any extension requires review.

For PR #4 before that file reaches the default branch, the project administrator can configure the same exact comma-separated list in **Administration → General Settings → Analysis Scope → Duplication → Duplication Exclusions**. Alternatively, the UI supports this narrowly scoped versioned-Flyway path pattern (UI only):

```properties
sonar.cpd.exclusions=Backend/src/main/resources/db/migration/**/V*__*.sql
```

The [official duplication-exclusion documentation](https://docs.sonarsource.com/sonarqube-cloud/managing-your-projects/project-analysis/setting-analysis-scope/exclude-from-coverage-duplication) documents the property and UI path, and [path-pattern semantics](https://docs.sonarsource.com/sonarqube-cloud/appendices/defining-matching-patterns) document the wildcard form. This is a duplication-only project setting, not `sonar.exclusions`. Do not add `sonar-project.properties` for automatic analysis; it is ignored in this mode. Do not disable automatic analysis or introduce a parallel analysis job for this change.

### Verification and owner actions

The existing lightweight Node.js suite plus new negative security cases passed: **29 tests, zero failures, cancellations or skips**. This includes real standalone-extractor execution against synthetic stored/deflated JAR fixtures; malformed/missing reports; every-dependency Maven identity checks; the explicit 114-library completeness case; rootfs/library/severity flags; scanner statuses 1, 2, 17 and signal exit 143; unexpected CLI arguments; unsafe CI paths; symlink escapes; invalid/writable executable and JDK paths; and the restricted child environment/cache behavior. Script syntax checks passed. No Maven build, Trivy database download, Docker rebuild, application change, migration change, commit or push was performed.

Owner actions remain: apply the duplication-only project setting for the current PR if needed, review/land the default-branch configuration through the normal process, and trigger fresh SonarCloud and GitHub Actions runs. Confirm both the Security A rating and duplication ≤3%, review whether any remaining duplication is outside immutable migrations, and confirm the hardened runner paths/cache with live rootfs scanning of all 114 packaged libraries. Local mocked scanner tests do not establish live scanner success or Sonar issue closure. No new remote success is claimed.


## Hosted-runner protected tool provisioning correction

The diagnosed runner has UID/GID 1001, JAVA_HOME `/opt/hostedtoolcache/Java_Temurin-Hotspot_jdk/21.0.13-2/x64` resolving to `/usr/lib/jvm/temurin-21-jdk-amd64`, writable provider JDK/cache paths, and writable `/usr/local/bin`. Rejecting that provider alias and requiring protected permissions in those provider locations prevented execution. Both incompatibilities are resolved by provisioning a separate protected destination; the scanner does not accept those writable execution paths.

### Installation and permissions

The workflow now runs `provision-ci-tools.mjs` with sudo immediately after `actions/setup-java`, before repository test execution, dependency resolution or Maven packaging. Its only bootstrap input is the provider JAVA_HOME; the entrypoint accepts no CLI arguments. A clean environment and the hosted image's fixed `/usr/local/bin/node` bootstrap runtime are used, with absolute `/usr/bin/sudo`, `/usr/bin/env`, `/usr/bin/curl` and `/usr/bin/tar` paths. This initial provider-runtime trust applies before repository build/test code runs.

Before creating anything, provisioning checks the root filesystem `/`: canonical directories, UID 0, and no group/other write permission. It refuses any existing final destination, including dangling symlinks. A newly created private staging directory directly under `/` is populated and validated, then atomically renamed to `/hich-ci-tools`.

| Protected path | Purpose |
| --- | --- |
| `/hich-ci-tools/jdk-21/` | Complete Java 21 JDK: launchers, compiler, modules, native libraries, configuration and supporting files. |
| `/hich-ci-tools/jdk-21/bin/java` | Fixed Java executable used by the artifact scanner. |
| `/hich-ci-tools/jdk-21/bin/javac` | Compiler retained for the lightweight extractor tests and complete JDK operation. |
| `/hich-ci-tools/trivy/0.76.2/trivy` | Verified pinned scanner used for existing source/config/cache steps and artifact rootfs scanning. |
| `/hich-ci-tools/installation.json` | Root-owned tool versions, authenticated archive digest and executable SHA-256 snapshots. |

New entries are root-owned because provisioning runs as root without preserving source ownership. Directories receive mode 755. Files carrying provider execute bits receive mode 755; other files and the installation manifest receive mode 644. Modes are set explicitly, independent of the bootstrap umask. No chmod/chown is performed on `/opt`, `/usr/local/bin`, `/usr/lib/jvm` or other provider directories. The scanner validates all destination ancestors, every installation entry and required executable type/permission/ownership, and verifies executable snapshots against the protected manifest. Malformed manifests, symlink escapes and executable substitutions fail closed. Errors include the failed path and condition.

### Full JDK and link handling

The allowed provider alias has the expected Temurin 21 x64 tool-cache shape and must resolve exactly to `/usr/lib/jvm/temurin-21-jdk-amd64`. The canonical resolved source must contain Temurin Java 21 x64 `release` metadata, java/javac launchers, `lib/modules` and `lib/server/libjvm.so`. Other locations or versions are rejected.

The complete source tree is copied; the launcher alone is insufficient. Internal JDK links are rewritten as relative links into the copied JDK, including originally absolute internal links. They are validated to remain inside the protected JDK after copying and publication. Approved external configuration links under `/etc/java-21-temurin` or `/etc/java-21-openjdk` are materialized into the destination. Only the expected JDK `lib/security/cacerts` entry may import either exact resolved CA-store file `/etc/ssl/certs/java/cacerts` or `/etc/ssl/certs/adoptium/cacerts`; neither path is a general external-link root. The nonempty regular file is copied byte for byte as a regular destination file with mode 644. Unapproved external links, unresolvable link cycles, dangling links and special files fail. No runtime JDK link is allowed to escape to the writable provider installation. Copied java and javac must load and report version 21 before publication.

This intentionally trusts the hosted image's initial JDK bytes and bootstrap utilities, despite their diagnosed permissions, before repository build/test execution. The [hosted image Node installer](https://github.com/actions/runner-images/blob/main/images/ubuntu/scripts/build/install-nodejs.sh) explicitly makes `/usr/local/bin` writable; accepting that path for ongoing scanner execution would not provide the requested protected boundary. The bootstrap trust is not generalized to arbitrary executable overrides.

### Independently pinned Trivy integrity

The expected archive SHA-256 is checked into `provision-ci-tools.mjs`, independent of the runtime download:

```text
bc0fc726e017b8927a62b2d3531d7a84ee01769daf5c99ed866dced54089fdbf
```

It was cross-checked against both the [official v0.76.2 release asset metadata](https://api.github.com/repos/aquasecurity/trivy/releases/tags/v0.76.2) and the [official release checksum manifest](https://github.com/aquasecurity/trivy/releases/download/v0.76.2/trivy_0.76.2_checksums.txt). The checksum manifest itself had SHA-256 `802e4ac1418ed967cd3c4b901f4f71ca00b7363ede67778665a22d9f13f58c83`, matching its independent asset metadata. Only those small metadata/checksum files were retrieved locally; no Trivy binary or databases were downloaded locally.

In CI, the HTTPS download is hashed before extraction or execution. Any mismatch fails. The authenticated archive's `trivy` member is streamed into a fixed newly created regular file; archive paths are never unpacked into the filesystem. The extracted binary must report exactly 0.76.2. Subsequent scanner validation also checks its protected executable snapshot. The independent checked-in digest is not replaced with a checksum downloaded alongside a potentially changed binary.

### Retained controls and verification

All fixed scanner flags, rootfs/library mode, HIGH/CRITICAL and unfixed enforcement, restricted child environment, argument arrays, `shell:false`, CLI argument rejection, archive extraction protections, every-library Maven identity coverage and exit-code propagation remain. The complete 114-dependency inventory requirement is unchanged. The protected JAVA_HOME is published for the existing tests/Maven steps. Database restore/update/save configuration and mandatory job names are unchanged; source scanning still uses `fs`, infrastructure scanning still uses `config`. The temporary diagnostic step is removed. Exact Flyway CPD exclusions, migrations, backend tests/application code, Maven dependencies and security thresholds are unchanged.

Local verification: **41 lightweight script/archive regression tests passed, zero failures or skips**. New cases cover the actual provider symlink and writable source ancestors; complete JDK copying and contained internal links; approved external configuration materialization; protected root-to-parent ancestry; malicious/dangling destination links; writable protected directories; executable substitution; and rejected unauthenticated archive bytes. Existing malformed-report, 114-library inventory, archive and scanner failure cases remain. Node syntax checks, duplicate-key-rejecting YAML validation, all 11 workflow Bash syntax checks and `git diff --check` also passed. Structural comparison confirmed preserved Gitleaks, cache, scan, packaging and mandatory job settings outside the intended provisioning/test-command changes and diagnostic removal. No local root installation was performed. The root filesystem ownership and permissions were checked read-only; installation/copy behavior was exercised in isolated temporary fixtures with an explicit test ownership policy.

Protected tools reduce accidental or lower-privilege executable substitution. They do **not** isolate arbitrary repository code running with runner-level sudo privileges: such code can modify root-owned tools, manifests, scripts or outputs. Integrity of the initial provider image, reviewed workflow/provisioning code and ephemeral runner remains a trust assumption. A different provider JDK location or external configuration layout fails closed and requires review. GitHub Actions must still verify the actual full hosted-JDK copy, tool installation and live rootfs scan; no remote success is claimed here. No backend Maven run, Docker rebuild, large database download, commit or push was performed.


### Root-filesystem installation compatibility correction

The latest hosted-runner diagnostic showed that `/usr/share` is also group/other writable. Provisioning now validates `/` itself (canonical directory, UID 0 and no group/other write bits), creates `/.hich-ci-tools-<random>` directly under it, and publishes to `/hich-ci-tools`. All checksum, executable snapshot, ownership, mode and symlink checks remain unchanged; no system directory permissions are relaxed.

The provisioning step has ID `provision-tools`. Tests, Maven dependency resolution, cache setup/update/save, scans and packaging now require successful provisioning and their relevant prerequisites. A failed provisioning step remains a failed job; dependent steps skip instead of attempting a missing executable.

Remaining assumptions: the ephemeral Ubuntu runner provides a canonical, root-owned, non-group/other-writable `/` with enough space for the complete JDK and tools; sudo/root creation there is permitted; the existing provider Temurin 21 location, bootstrap utilities, checkout layout and canonical runner-temp/cache paths still match the validated contract. Arbitrary code with runner-level sudo remains outside the protection boundary. Both existing Node.js suites passed locally: 41 tests, zero failures, cancellations or skips. `git diff --check` passed, and a repository search found no stale installation/staging references. YAML and all nine vulnerability-job Bash syntax checks passed; structural verification confirmed all ten downstream steps require provisioning success, with no failure suppression and no unrelated workflow changes. Actual hosted provisioning and scanning still require a fresh GitHub Actions run.


### Adoptium certificate truststore compatibility correction

The hosted Temurin JDK links `lib/security/cacerts` to `/etc/ssl/certs/adoptium/cacerts`. Provisioning now accepts that exact resolved file exclusively at the expected JDK entry, alongside the previously supported exact Java CA-store path. Directories, empty files, unauthorized destinations (including descendants of approved file paths), and reuse of either exception by another JDK entry are rejected. No broad `/etc` exception or external destination symlink is introduced. The copied store is root-owned through provisioning and explicitly mode 644, regardless of source write permissions.

Before publishing the protected installation, its Java runtime must load the copied keystore, find trusted X.509 certificate entries, and initialize a PKIX trust manager with accepted issuers. A temporary static Java source validator is removed on success or failure. This uses the standard Java [KeyStore file loader](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/security/KeyStore.html) and [TrustManagerFactory](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/javax/net/ssl/TrustManagerFactory.html); it does not install certificates, replace TLS trust managers, or disable certificate validation. Malformed or unusable stores fail before publication.

The complete JDK copy, internal/configuration link handling, Java and javac 21 startup guards, Trivy archive checksum/fixed-member extraction/version guards, protected installation validation and workflow prerequisite conditions were reviewed. No additional confirmed compatibility defect was found. The workflow and scanner are unchanged: provisioning precedes repository tests/builds; dependent steps require successful provisioning and their prerequisites; rootfs/library scanning, HIGH/CRITICAL including unfixed findings, inventory completeness and failure propagation remain enforced.

Both existing Node.js suites passed locally: **47 tests, zero failures, cancellations or skips**, including actual Java/javac archive-extractor execution, real local-JVM truststore validation, the Adoptium/legacy link fixtures, unauthorized targets and entry reuse, nonregular/empty/malformed stores, escaping links and writable destination rejection. Node syntax checks and `git diff --check` passed. Test fixtures mirror the diagnosed absolute paths beneath private temporary directories; no host `/etc` files or protected tool installation were modified.

Remaining hosted-runner assumptions are unchanged: the pristine provider image supplies authentic JDK and certificate-store bytes, the validated Temurin location/configuration layout and bootstrap utilities remain available, and `/` permits protected root-owned installation. Local validation used the cached JDK and its certificate store; actual hosted Temurin copying, tool startup, network TLS and live Trivy scans still require GitHub Actions verification. Protected tools do not isolate arbitrary code with runner-level sudo. No Maven, Docker build, vulnerability database download, commit or push was performed.

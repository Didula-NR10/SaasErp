# Phase 07 — accepted security design and Stage 02A register

## PR25 SonarCloud closure - final local correction receipt

2026-12-15 UTC: **PASS - final local launch-scope verification.** Final integrated Maven **912 tests, zero failures/errors/skips**, final packaged execution boundary PASS, both restricted V48/V35 postflights PASS and scoped fixture/operation/generation/physical/queue/budget state clean. Python **19/19** plus eight budget and six classification checks PASS; Node guards **207/207**, actionlint and all seven rendered bootstrap bodies PASS. Final local new-code estimate **85.73% (2,957/3,449)**; original-block duplication projection **1.82%**. Remote Sonar measurements/ratings are not yet PASS.

Trivy config, POM/npm filesystem and strict **115/115 embedded JAR** checks PASS, zero HIGH/CRITICAL. The final artifact matches the scanned production-correction artifact byte-for-byte; original dependency bytes and all **202 historical pins** remain unchanged. Gitleaks full HEAD ancestry (25 commits) PASS; final prospective-file refresh covers the exact owner manifest. All existing scanner dispositions remain intact.

Nineteen actionable findings are corrected; ten exact historical/protocol/validated-identifier dispositions require individual owner review. Complete original inventory: 29 issues, 73 duplication groups and 93 source pages. Exact CPD additions are 17 immutable migrations and four hash-pinned historical capability-definition files, independently asserted; owner review precedes publication. No blanket source/issue/coverage exclusions. See [the consolidated 29-issue matrix](../security/phase07-sonarcloud-quality-gate.md), [final receipt](evidence/phase07-sonar25/verification.json), [workflow matrix](evidence/phase07-sonar25/workflow-matrix.json) and [owner-only Git commands](evidence/phase07-sonar25/owner-commands.md).

The owner restored PostgreSQL; authenticated connections verified original databases, cluster and address. Redis had lost volatile TLS/ACL setup; guarded approved restoration retained every credential/keyring byte and data count, with 256 MiB/noeviction and both restricted TLS identities verified. The intermediate integrated attempt exposed a test-phase race: caller timeout precedes durable admission cleanup. The corrected bounded read-only barrier observed queue 1 -> 0 before the independent 64-slot assertion; the original 65th-slot rejection, connection caps and all deadlines remain unchanged. Final integrated 912/912 PASS includes this correction. No further local verification is necessary unless source changes.

**Remote closure remains BLOCKED** on owner review/authorized Sonar dispositions and reanalysis, plus hosted-only fresh Docker/protected-tool execution. No remote issue state was changed. Installed V48, inactive V49, original 840-test acceptance and all 20/40-user evidence are preserved. No capacity tests, resource-policy increases, Windows diagnostics or Git mutations occurred. BR-LAUNCH-STAFF-10 and mandatory 100-user/V49 expansion (including TenantIdleReclamationPostgresTest) remain outstanding; no production or Phase 08 approval.

## Current handoff - revised local launch acceptance

Updated 2026-12-14 UTC. **PASS - revised local launch acceptance.** Final secret scan of
the exact 212-file feature staging manifest PASS, zero findings; scanner rules
and allowlists unchanged. This owner-approved acceptance is for
**20 concurrent users globally**, within the operating assumption of **at most
ten staff/company**. It does not accept 100-user capacity, install V49, enforce
the staff quota, authorize production deployment or start Phase 08.

| Launch cohort | Sustained evidence | Successful ops/s | Errors / missed ticks | Read / write p95 | Overall p99 |
| --- | --- | --- | --- | --- | --- |
| 2 companies x 10 active staff | 120s warmup + 600s measure; 12,000 measured operations | 20 | 0 / 0 | 45.01 / 45.26 ms | 209.11 ms |
| 20 companies x 1 active staff | 120s warmup + 600s measure; 12,000 measured operations | 20 | 0 / 0 | 40.79 / 40.96 ms | 61.80 ms |

Both cases had zero warmup errors, leakage/corruption or deadlocks. Each
reconciled all 2,880 successful writes including warmup and closed its fixtures.
The concentrated case used four physical reservations; maximum fanout used
20/24 physical and 20/25 generations, one physical/company. The earlier
40-user/10-company sustained PASS and 20-user/10-company short PASS are reused.
This covers the realistic fixed-cohort launch distribution extremes without
reopening discovery; operating at 20 leaves 50% throughput/concurrency headroom
below the verified40 cohort. Original rate (one operation/user/second), 80/20
read/write mix, read p95<=500 ms, write p95<=1000 ms, overall p99<=2000 ms and
error fraction<=0.005 remain unchanged.

**Final integrated Maven: 840 tests PASS, zero failures/errors/skips, 93 suites.**
Independent source/report audit covers all 84 required source test classes.
The sole remaining source test class, **TenantIdleReclamationPostgresTest**,
was explicitly deferred by the owner on 2026-12-14 to the mandatory V49
expansion gate. The local command used only its uniquely checked tag; no other
exclusions were authorized or applied. Assertions are intact, and expansion CI
still runs it without exclusion. All test source, including this class, compiled.
One clean offline integrated verify ran with freshly generated authenticator
test certificates and existing caches. Earlier closure focused checks 37/37
and new policy checks 6/6 PASS are retained; affected guards 106/106 PASS, with
the final changed harness/credential guard suite 11/11 PASS.

**Artifact execution boundary PASS:** separate UID, restricted web startup,
privileged file denial, invalid/conflicting mode rejection, no web migrations,
closed environment and credential-log checks. The initial restricted startup
failed; its standard cleanup discarded detailed startup logs. One diagnostic
recheck, differing only by private failure-log retention, passed every original
assertion against the unchanged artifact without application, security or
resource changes. The initial cause was not reproduced; both outcomes and
assertion-equivalence proof are retained rather than hidden.

**Integrity and cleanup PASS:** both databases retain identical before/after
platform V48 / billing V35 history digests. Original applied source pins match;
all 85 packaged migration files match source byte-for-byte. The artifact has
no V49 migration or test-only helpers/private test key. Final source (494 files)
and all 85 original capacity-evidence files are unchanged through verification.
Final audits show zero owned schemas, staff/owner accounts, memberships, roles,
operation contexts, companies, generations, physical reservations, queues,
budgets, live worker backends or remaining owned work. Existing historical
worker identity metadata is retained by design; it carries no live budget or
owned fixture state and was not deleted to satisfy the audit.

Installed policy remains **2 physical/company, 24 global tenant physical, one
runtime control and one worker control**, with 12 in-flight/company, 25
generations, queue64 and two-second acquisition deadline; PG max100/reserved3
unchanged. Runtime assembly now defaults to that installed V48 policy. The
prepared 8/company/two-runtime-control graph needs explicit
`app.tenant-runtime.expansion-approved=true` and the installed expansion
migration; otherwise it fails closed. Source-level fair reclamation and central
checkout improvements are preserved. No applied migration or installed limit
was changed. The harness company bound was corrected to min(users,25) solely
to permit the twenty-company launch check within the existing generation cap.

The external interruption left exact synthetic runtime reservations. Existing
server quiescence guards were used to reconcile one dead-owned instance before
normal company/catalog cleanup; all counts returned to zero. The service restart
also lost volatile Redis TLS/ACL setup: the subsequent startup-only INCOMPLETE
result had no capacity measurement and was preserved separately. Existing
approved restoration reused all credential/key files; their hashes remain
unchanged. Restricted TLS identities, pinned scripts and 256 MiB/noeviction
readiness were confirmed before the completed launch measurement. No blind
recovery, database reset, new resource or Windows diagnostic was used.

**Outstanding expansion gates - mandatory, NOT PASS:** memory safety approval,
controlled V49/role-policy installation (8/company, 56 tenant physical, runtime
control2 + worker1), actual V49 cross-process reclamation native regression and
the original 100-user 1/10/25-company capacity matrix with its original rates,
durations and SLOs. No 100-user capacity test was run or accepted in this closure.

**BR-LAUNCH-STAFF-10 - separately tracked production requirement, NOT IMPLEMENTED.**
Membership creation/invitation acceptance and reactivation do not impose a
ten-staff quota. Listing counts are pagination and OWNER counts protect the
last owner; neither enforces this business limit. Define owner, pending,
suspended and invitation slot counting and enforce it atomically across all
membership entry paths before relying on a hard production guarantee. Local
capacity acceptance assumes the approved population; it does not waive or
falsely certify quota enforcement. Existing hosted CI/SonarCloud, independent
security review and production TLS/configuration gates also remain outstanding.

Changed closure files: V48/default runtime assembly, fail-closed policy tests,
matched baseline/expansion native fixtures, sole expansion test tag, capacity
harness bound, affected strict guard and this evidence. Earlier Phase07
implementation/preparation is preserved. Exact feature staging scope is recorded
in [owner-stage-paths.txt](evidence/phase07-launch-closure/owner-stage-paths.txt).
Detailed results: [launch report](evidence/phase07-launch-closure/report.json),
[test-class audit](evidence/phase07-launch-closure/integrated-test-scope-audit.json)
and original [capacity report](evidence/phase07-local-capacity/report.json).
All code remains unstaged/uncommitted. No Git mutations, production deployment,
paid infrastructure or Phase 08 work occurred. Owner-only staging/commit/feature-push commands are prepared and syntax-checked
in the evidence directory. The report status is PASS; Codex has not executed
those commands.

### Owner commit whitespace correction (2026-12-14 UTC)

The owner-staged commit check reported 176 whitespace issues across six paths.
Two mutable defects are corrected in the working tree only: spaces on one empty
capacity-harness line, and one extra LF outside the SQL helper's final dollar
terminator. The applied billing V34 migration is **byte-unchanged** (SHA-256
188fcb7d27ea87a6b29894146484b0e89d111881dc2ee78ac9d121d6a5758b5c).
Exact-path attributes allow only its existing end-of-line blanks and those of
two archived measured-source snapshots. Their independently pinned hashes are
checked by CI. EOF/indentation checks remain active; no global whitespace
setting or blanket evidence whitespace exception is introduced.

The existing PowerShell file has 170 ASCII CRLF lines, not actual trailing
spaces. Its bytes are unchanged: exact-path `-text whitespace=cr-at-eol`
preserves the verified CRLF bytes and recognizes CR only. Spaces before CR
still fail. Both historical evidence directories also use `-text` to prevent
automatic checkout/staging newline conversion; other whitespace checks remain.
No immutable migration/evidence file was rewritten or hidden by a binary diff
attribute.

Affected existing CI guard suite **17/17 PASS** (including six new exact-scope,
hash and real-Git positive/negative checks; the existing Backend CI already runs
this suite). Four freshly compiled capacity-harness class files match the
840-test build byte-for-byte. All 85 migration files, 85 local-capacity evidence
files, 32 launch evidence files and the accepted artifact remain unchanged.
The historical source-fingerprint manifests retain their original verification
point; they are not rewritten to pretend the formatting patch did not occur.
The new [formatting receipt](evidence/phase07-whitespace-correction/report.json)
records before/after hashes and behavior equivalence. SQL/function bodies are
unchanged, no SQL was executed, and neither full Maven nor capacity was rerun.
The 840-test and launch PASS evidence, BR-LAUNCH-STAFF-10 and mandatory100
expansion statuses remain as recorded above.

The staged index is still the owner's original 212-file staging: Codex made no
Git mutation. The prospective working-tree check passes; the cached check still
sees the two old mutable defects until the owner refreshes them. Use the new
[owner refresh commands](evidence/phase07-whitespace-correction/owner-refresh.sh),
not the archived initial-staging script that requires an empty index. These
refresh only the formatting/guard/policy/documentation additions, validate the
staged immutable byte hashes and run the normal cached whitespace check.

## Current CI stabilization - launch and expansion are separate

2026-12-14 UTC. Comprehensive source preflight complete; **hosted launch verification
remains PENDING and expansion remains OUTSTANDING**. Complete logs from Backend
[49217220335](https://github.com/Didula-NR10/SaasErp/actions/runs/49217220335)
show fresh V48/V35 initialization, cleanup attestation and Redis setup PASS.
The memory collector returned FAIL about 260 ms later. Its reason/report was
not printed or uploaded; the run has zero artifacts. Exact resource versus
measurement cause is unrecoverable, so memory safety is not approved and no
hardware-insufficiency claim is made. The failed gate stopped before V49 copy.

The workflow incorrectly treated every launch push as expansion. Push/PR and
default dispatch now verify the approved **20-user V48 launch**, explicitly using
baseline native fixtures and excluding only the owner-deferred tag on
TenantIdleReclamationPostgresTest. A strict selector independently enforces that
single tagged class and the selected source/fixture policy. Explicit expansion
dispatch retains memory/source approval, V49/role installation, mandatory native
reclamation, focused regressions, smoke, the original 100-user matrix and final
unfiltered Maven. Launch keeps its 25-minute job bound; expansion has the bounded
90-minute budget needed for the unchanged workload. The step summary explicitly
states outstanding expansion and staff-quota/production gates.

Memory failures now print stage/reasons, distinguish safety/configuration from
execution/telemetry failures, and retain only selected safe reports on failure.
The 512 MiB reserve and all admission, workload and SLO thresholds are unchanged.
Source approval also binds the new scope selector. New restricted read-only
postflight checks cover both databases, scoped fixtures, reservations and policy;
historical unrelated identities are retained. Node22/Actions pins and every shell,
workflow, scanner, native and analysis boundary are covered by the consolidated
[step-by-step verification report](evidence/phase07-ci-stabilization/report.md).

Gitleaks' one hosted finding is proven to be the SHA-256 of reviewed SQL source,
never a credential. Its exact immutable fingerprint, line hash, provenance and
independent assertions are recorded; no broad exception or historical edit was
added. The complete 148-commit local ref graph was scanned: zero unresolved
findings in the 25-commit ancestry intended for feature push. Eleven matches in
non-pushed local agent checkpoint refs exactly match previously reviewed
synthetic/public lines; the broader scanner's exit1 is documented, not hidden.
The prospective patch scan is clean. Hosted Trivy already passed at the unchanged
base dependency set with all 115 packaged dependency JARs; local infrastructure
scan passes. Existing 840-test/launch evidence, all 202 pins, migrations, artifact
and inactive local V49 are preserved. No capacity or full Maven rerun, database
reset/recovery, Git mutation, paid host or Phase08 work was performed. Fresh
Docker/collector execution and final hosted Maven/artifact/Sonar gates remain
explicitly unverified; no expansion or production PASS is asserted.

## Latest hosted bootstrap correction - attested cleanup convergence

2026-12-14 UTC. Owner committed the preceding CI correction as
`bd94f02b3ee5630a378f5a09058dcd44b4571665`. Hosted Security CI
[49214570012](https://github.com/Didula-NR10/SaasErp/actions/runs/49214570012)
PASS verifies that batch's scanner correction. Complete Backend CI logs for
[49214570019](https://github.com/Didula-NR10/SaasErp/actions/runs/49214570019)
confirm fresh central migrations, native authority bootstrap and Redis setup
PASS before the new failure at 04:47:06.599 UTC. Script 20 rejected
`Installed native cleanup predecessor changed` before memory verification.

Exact mismatch: fresh script 16 already creates cleanup body `cf8ac337...`,
byte-identical to script 20's final body. Script 20 only recognized the older
historical upgrade predecessor `2d524435...`. The accepted local database
already has final cleanup `cf8ac337...` and private ACL helper `2c4586c5...`;
its historical upgrade path had hidden this fresh-bootstrap incompatibility.
Script 20 now recognizes exactly those two cleanup body fingerprints, with
null/unknown bodies rejected. Existing owner, private ACL, TEST/admin identity,
helper fingerprint, bounded transaction and final attestation remain. Both
functions' SECURITY DEFINER and the helper's fixed search_path are also checked
before replacement. The entire cleanup function and final postconditions remain
byte-identical; neither script 16 nor any Flyway migration is edited.

**Focused verification PASS:** four affected guard suites **36/36**, including
independent exact fresh/historical pins and ordered bootstrap source checks;
read-only PostgreSQL execution of the actual rejection predicate **6/6** (fresh,
historical, unknown, empty, null and mutated fingerprints). Actual local catalog
predicates pass and V49 remains absent. Fourteen reviewed capability predecessor
checks across scripts 11/13/17/18 and the post-memory script 21 match their fresh
producers; the 14-to-16 cleanup predecessor also matches. Hosted logs already
prove the preceding 05-through-19 initialization sequence succeeds. Script 19's
issuer-only billing grant remains attested; script 21's exact issuer body and
single bounded 2-to-8 replacement are verified without installing expansion.

All **202** original preservation pins and the accepted artifact match. No data,
fixture, role, runtime function, local limit or historical receipt was changed.
No Maven/capacity/scanner rerun is needed for this test-installer preflight fix.
The [cleanup bootstrap receipt](evidence/phase07-hosted-ci-cleanup/report.json)
records exact fingerprints, full-log archive hash, audit and focused evidence.
A complete fresh PostgreSQL installation/reinstallation remains unexecuted
locally (no Docker/admin fixture); the next hosted run must verify that path.
Local launch acceptance and BR-LAUNCH-STAFF-10, memory/V49/100-user and production
gates retain their existing status. No Git mutation or Phase 08 work occurred.

## Hosted CI correction batch - migration ordering and non-root isolated runner

2026-12-14 UTC. Owner committed the preceding launch closure and whitespace
correction as f8b0b310240dd6075fcdc7f6895361fa38e0ea44. Complete logs from
[Backend CI run 49209383875](https://github.com/Didula-NR10/SaasErp/actions/runs/49209383875)
identify the first causal PostgreSQL error at 04:02:46.196 UTC:
`relation "billing.subscription_periods" does not exist`. Platform V42 creates
SQL function `platform.tenant_erp_route`, which resolves that billing V16 table
at creation. CI successfully bootstrapped both central schemas at V1, then the
standalone migrator incorrectly ran all platform migrations before billing.
The accepted local V48/V35 database had already satisfied that dependency.

Correction is confined to the standalone central migration orchestrator and its
regressions: platform foundation through V41, billing through its latest version
(currently V35), then remaining platform migrations (currently through V48).
Billing activation needs platform V41 provisioning-attempt row types. Existing
V41/V48 databases skip the lower-target foundation rather than downgrade.
The foundation copies the exact restricted Flyway configuration. Explicit V1
bootstrap, selected-database migration credentials, no-Spring/no-HTTP execution,
advisory lock, invalidation of both readiness streams, fail-closed migration
state checks, final full validation and atomic two-stream attestation remain.
CI role/bootstrap/installer ordering and environment boundaries need no change.

The same batch resolves Security CI run
[49209383864](https://github.com/Didula-NR10/SaasErp/actions/runs/49209383864):
Trivy 0.76.2 correctly rejected the isolated Dockerfile's final `USER root`
with HIGH DS-0002. Its final user now defaults to non-root 10001:10001; the
isolated deploy matches build UID/GID to a non-root Docker-enabled source owner.
Existing base-image accounts are reused with the correct home. HOME/Maven cache
move to /home/hich, with private 0700 cache ownership. Compose has no root user
or entrypoint override. Bind-mounted state/keys retain 0700/0600; a fail-closed
preflight checks owner-matched writable directories before database bootstrap.
No sudoers grant, broad chown/chmod, scanner exception or rule change is added.
Only the existing separate-UID artifact boundary verifier receives an explicit
trusted root Docker exec, preserving its runuser/sudo and private-file denial
assertions. The dispatcher rejects root for all other actions; memory, Maven,
bootstrap, focused tests and capacity still use the image's non-root identity.

Focused results: **42 Maven tests PASS** from the unchanged Java correction,
**82 execution/foundation guards reused PASS**, **21 affected credential/isolated
guards PASS**, shell syntax PASS, real Maven-image entrypoint fixture PASS.
Pinned Trivy **0.76.2** repository HIGH/CRITICAL config scan PASS: both detected
Dockerfiles have 20 successful checks and zero failures. The original Dockerfile
still produces HIGH DS-0002 with the same scanner/checks (negative control).
No Maven or capacity rerun was needed for the Docker/shell changes.
Verification and preservation details are recorded in the
[CI correction receipt](evidence/phase07-hosted-ci-correction/report.json).
The historical 840-test acceptance and capacity receipts retain their original
verification point. No full Maven, capacity, database recovery or policy
installation is required for these migration/container tooling corrections. No applied
migration, V49 expansion gate, security fence or historical evidence is edited.
Fresh PostgreSQL end-to-end verification remains pending the next hosted CI run;
no Docker executable is available locally, so the image build, Compose startup
and fresh PostgreSQL migration cycle remain unexecuted here. Entrypoint, shell,
UID selection, dispatch and permission component checks pass; actual container
mount permissions must pass the new deployment preflight. The accepted V48/V35
databases were deliberately left intact. This does not certify hosted
CI PASS or change BR-LAUNCH-STAFF-10, memory/V49/100-user or production gates.

## Prior local capacity discovery - expansion remains inactive

Updated 2026-12-13 UTC. Owner selected the existing Windows Docker development
machine, with no external infrastructure, production-policy change or Git mutation.
This entry supersedes the execution direction in the preparation entry below;
all prior valid source/security evidence and the original expansion gates remain.

**Maximum verified distributed workload: 40 concurrent users, across ten companies.**
The sustained confirmation used 120 seconds of warmup and 600 seconds of
measurement, 24000 scheduled operations, 40.0 successful operations/s,
0 measured errors (0.000%), read p95 100.21 ms, write p95
101.13 ms, and overall p99 648.68 ms. Measured missed ticks:
0; total warmup/measurement missed ticks: 0.
Successful writes 5760 = reconciled writes 5760; zero leakage/corruption
and deadlocks. Cleanup completed, and postflight independently confirms no
synthetic companies, generations, physical reservations, queues or budgets remain.

**Recommended launch operating capacity: 20 concurrent users.** The exact 20-user
distributed short profile passed at 20 operations/s with no errors or missed
ticks. It is 50% below the sustained verified concurrency, leaving room for
host variability and ingress work absent from the native harness. This supports
the 20-user launch capacity target within the tested native workload; it does
not replace full web/production acceptance or certify arbitrary tenant skew.
There are at most ten distinct staff accounts/company in the distributed tests.
Ten companies are held constant from ten users upward; five users use five.

| Distributed users | Measurement seconds | Successful ops/s | Errors | Read p95 ms | Write p95 ms | Overall p99 ms | Result |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 5 | 30 | 5.00 | 0/150 | 69.17 | 60.66 | 99.57 | PASS |
| 10 | 30 | 10.00 | 0/300 | 53.92 | 52.37 | 61.63 | PASS |
| 15 | 30 | 15.00 | 0/450 | 46.81 | 48.40 | 55.84 | PASS |
| 20 | 30 | 20.00 | 0/600 | 39.21 | 39.45 | 46.52 | PASS |
| 25 | 30 | 25.00 | 0/750 | 275.65 | 254.78 | 754.99 | PASS |
| 30 | 30 | 30.00 | 0/900 | 95.75 | 90.55 | 160.45 | PASS |
| 40 | 30 | 40.00 | 0/1200 | 110.60 | 111.81 | 397.90 | PASS |
| 50 | 30 | 50.00 | 0/1500 | 165.64 | 174.80 | 371.96 | PASS |
| 75 | 30 | 55.50 | 585/2250 | 2104.02 | 2076.84 | 2345.81 | FAIL |
| 40 sustained | 600 | 40.00 | 0/24000 | 100.21 | 101.13 | 648.68 | PASS |
| 50 sustained | 600 | 49.70 | 183/30000 | 1228.32 | 1240.81 | 1864.51 | FAIL |

The 50-user short PASS did not sustain: the 600-second run had 183 missed
scheduled operations (0.61%), read p95 1,228.32 ms and write p95 1,240.81 ms.
There were no measured admission, pool or database errors in that run.
75 users also failed its 60-second confirmation: 1117/4500 errors
(24.82%), 56.38 successful operations/s, read/write p95
2063.32/2065.10 ms, p99 2296.53 ms. Its measured failures separate
into 779 admission rejections and 338 missed measured schedule ticks; pool and
database/authority operation errors were zero. Total missed ticks 405 includes warmup.
Escalation stopped; **100 users was not run**, as explicitly instructed.

Single-company results remain separate overload evidence: 5/10 users passed
short tests; higher single-company cohorts exceed the clarified ten-staff
company maximum. The 50-user overload was inconsistent (30-second FAIL and
60-second marginal PASS); 75 failed both short and confirmation runs. No
sustained single-company rerun was performed after the distributed priority
clarification. These results do not reduce the distributed capacity conclusion.

Installed TEST policy remains **V48, 2 physical/company, 24 global tenant
physical, one runtime control and one worker control**, with 12 in-flight/company,
25 generations, queue64 and two-second acquisition deadline. Read-only policy
attestation and migration version are archived. V49 and role expansion remain
staged outside active Flyway; their memory gate is still OPEN. No security,
workload rate, 80/20 mix, SLO, role or applied migration was changed.

Measured bottleneck: at failing distributed75, the instrumented central control
checkouts consumed at least 95.5% of the single control connection; this excludes
one additional identity check/operation. Control checkout waits averaged
38-45 ms, physical holding averaged 275.75 ms, and Hikari acquisition
averaged 58.56 ms. There were 20/24 global physical reservations and
24 queued pool requests at peak. At most eight staff/company means the
12/company admission cap cannot cause these distributed rejections; backlog
reaches the global bounded outstanding admission. Aggregate engine CPU averaged
17.8% across twelve reported processors, so aggregate CPU exhaustion was
not observed. Reserved connections are not identical to active connections:
restricted monitoring hides backend states. At the passing sustained tier,
Little's law estimates 1.10 average actively held tenant connections from
27.47 ms mean holding, compared with 20 peak reservations; this is an
estimate, not an observed active/idle split. Fair reclamation and control
optimizations prepared previously are preserved without further application changes.

Sustained resources: peak workspace cgroup 2346.2 MiB, Redis
1.9 MiB with zero evictions, minimum Docker-VM MemAvailable
1548.3 MiB (required reserve 512 MiB). Host observation records
5 swap-out pages, 474 swap-in pages, pre-existing
swap 787.5 MiB; workspace OOM and OOM-kill deltas zero.
Gross PostgreSQL transaction rate 1280.81 transactions/s includes control
checks and warmup, not just business operations; rollback delta 0,
physical blocks read 10, temp bytes 0. Redis INFO CPU
indicates approximately 0.43% of one CPU core. Direct PostgreSQL/Redis
container CPU/RSS and backend private/shared memory were unavailable without
Docker access or extra privileges. These discovery observations do not approve
the inactive expansion memory gate.

Future sizing is **estimated, not verified or authorization to change limits**.
At unchanged one-operation/user/second intensity:

| Users | Minimum companies | Linear engine busy cores | Cores at 70% utilization | Tenant connection planning floor | Control connection planning floor | RAM planning allowance |
| --- | --- | --- | --- | --- | --- | --- |
| 100 | 10 | 2.85 | 5 | 4 | 2 | 8 GiB |
| 1000 | 100 | 28.50 | 41 | 40 | 19 | 16-32 GiB |

Connection floors use mean holding/control service divided by 70% utilization;
control demand is a lower bound because identity and some maintenance checkouts
were not timed. They omit burst and tenant-retention effects. RAM values are
unverified budgeting allowances, not measured minimum requirements: backend
incremental memory and production working sets remain unknown. At 1,000 users,
at least 100 companies are needed, exceeding the installed 25 resident-generation
ceiling; faster hardware alone cannot establish acceptance under unchanged
policy. No hardware purchase or external hosting is proposed for current launch.

Only test-harness discovery parameterization/observability changed in this task:
`Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java`.
Original 100-user acceptance modes retain their rate, durations, SLOs and thresholds.
Observational class copies were compiled into a disposable test classpath;
production source remained unchanged. Their exact observation patch, source
snapshots/hashes and runner files are archived for review. Java compilation PASS;
affected credential/pool harness guards **10/10 PASS**. Earlier unaffected
23 focused and 101 guard PASS evidence is reused. No Maven suite was rerun.

Evidence: [machine-readable report](evidence/phase07-local-capacity/report.json),
raw per-case results/CSVs and cleanup markers in that directory, policy/preflight/
postflight attestation, host observations and test-only instrumentation manifest.
**Local discovery is complete; overall Phase 07 acceptance remains OPEN.**
The original 100-user 1/10/25-company acceptance, inactive expansion memory gate
and final integrated verification remain future expansion gates. No Phase 08
work or Git mutations occurred; owner Git commands remain withheld until the
original local acceptance gate passes.

## Previous handoff — source release prepared, memory installation gate still open

Updated 2026-12-13 UTC. This section supersedes earlier preparation/status notes;
retain the sections below as historical evidence. **Source preparation is now
complete. No increased policy has been committed to either existing database.**
No local memory workload, Windows retry, production operation or Git mutation
was run during this completion. Overall Phase 07 acceptance remains **OPEN**.

| Current prepared policy | Bound |
| --- | --- |
| Physical/company, across processes and generations | 8 |
| Tenant physical/deployment database | 56 |
| Runtime control / dedicated worker control | 2 / 1 |
| Central / worker connection budgets | 8 / 4 |
| Application total / maintenance / superuser reserved at PG max 100 | 71 / 12 / 3; 14 further slots |
| In-flight/company / generations / queue / acquisition deadline | 12 / 25 / 64 / 2 seconds |

Implementation now includes FIFO demand bounded to 64 requests, one outstanding
request/company, and owner rotation across candidate pools. Normal checkout
cannot bypass an older requesting company. Owners exclude in-progress/new
acquisitions, take only a connection Hikari returns as idle, and preserve other
active borrowers from the same pool. Each eviction first claims an existing
server-bound physical UUID over the central control identity. A serialized
claim counter preserves two retained slots/company even across concurrent
owners. Claims never expire into free capacity: their FK disappears only with
the physical reservation, whose existing server-side backend-death check must
succeed. No new tenant SQL privilege, client-supplied PID binding, backend
termination authority or credential bypass was introduced. Actor crashes and
uncertain closure remain charged and fail closed.

The combined fresh ACTIVE/current check removes one repeated fence/key/envelope
validation at each borrow boundary; post-commit current checks, server bind and
commit fences, key authentication, role validation and connection-state resets
remain. No throughput/SLO improvement is claimed until the gated smoke runs.

The complete staged migration is
`infrastructure/phase07/pending/V49__bounded_physical_capacity.sql`, intentionally
outside Flyway until memory PASS. Additive administrator installation
`infrastructure/postgres/21_configure_tenant_resource_policy.sql` fingerprints
the predecessor, changes runtime role issuance to eight, and raises only
attested already-issued runtime roles from two to eight. Missing/altered roles
reject installation; LOGIN, passwords, expiry, migration role limit one,
function ownership, ACL and security settings remain unchanged.
Existing applied migration source bytes, including V39/V48, were not edited.
Runtime assembly, TEST assemblies, physical bounds and native/CI guards match
the prepared policy. Only attested TEST memory mode selects the old two-slot
pool/one-slot runtime control before installation; no production flag raises
limits or disables a security control.

Locally verified source evidence:
- Authority suite **9/9 PASS**, pool suite **14/14 PASS**, including active-only,
  mixed active/idle and checkout/reclaim races: **23/23 focused tests PASS**.
  All native probes compile with the ordinary test compilation. Final log:
  `/tmp/phase07-resource-final-assembly.log`. The capacity fixture now routes
  credential/key reads through the same bounded control pool as production.
  Test teardown stops pool adders before role revocation to avoid creating
  ambiguous unbound reservations during cleanup; final native-probe compilation
  is recorded in `/tmp/phase07-resource-memory-cohort-compile.log`.
- Four affected CI/security guard suites: **23/23 PASS**; final log
  `/tmp/phase07-resource-source-ready-guards.log`.
- Additional Backend-workflow foundation guard: **78/78 PASS**;
  `/tmp/phase07-resource-workflow-guards.log`. Total affected local Node guards:
  **101/101 PASS**. Its historical Git-proof checks use the existing full local
  history; this valid result is reused rather than transferring Git state or
  rerunning those unchanged proofs on the source-only isolated archive.
- Pure memory-budget boundary checks PASS (71-slot budget, exact 512 MiB boundary,
  one-byte deficit, PG cgroup cap, swap/OOM, missing plateaus, reconciliation,
  and flat/unmeasurable growth). Source digest calculation PASS.
- PostgreSQL compiled the staged SQL and exercised FIFO blocking, bounded
  admission, duplicate physical-claim rejection, the retained floor and
  runtime bypass denial in a private TEST transaction. The administrator
  installer rejected the restricted migrator. **The transaction was rolled
  back and absence of the new objects was confirmed; this was source checking,
  not installation or capacity evidence.**
- Every Linux shell helper and extracted CI bootstrap body passed syntax checks;
  Python AST/LF checks and cgroup helper execution passed. This workspace has
  neither Docker nor the full Python JSON standard library, so Docker build/
  Compose startup and full host orchestration remain unexecuted. The host and
  image preflights require/test full Python before creating the environment.

The single deployment/execution command, from the transferred source root on
an isolated Linux host, as a non-root Docker-enabled source owner, is:

```bash
bash infrastructure/phase07/isolated/deploy.sh
```

Exact starting requirements: native Linux x86_64, **8 vCPU, 16 GiB RAM, at least
40 GiB free SSD space for source/Docker/cache**, cgroup v2 with enforced memory
limits, local Unix-socket Docker Engine and Compose v2, full Python 3 standard
library and OpenSSL. No Windows/Desktop/remote Docker transport is used. Prefer
an existing host; no paid resource has been requested or created. Containers
are bounded to runner 8 GiB, PostgreSQL 4 GiB and Redis 384 MiB, with container
swap allowances disabled. Redis data remains capped at 256 MiB/noeviction.
The earlier 32 GiB suggestion is not a required or measured minimum.

Use the source archive/transfer procedure in the historical Linux preparation
entry, preserving all unstaged/untracked source and excluding secrets, .git,
existing state/volumes and generated target directories. No production data or
existing credentials are transferred. Fresh synthetic credentials, purpose
keys, PostgreSQL capabilities and Redis TLS/ACLs are created automatically.
The isolated DEV database exists only for bootstrap/cross-database denial tests;
there is one active TEST application deployment during capacity verification.

`deploy.sh` refuses an existing isolated project/state/volume and records image
IDs and original migration hashes. It bootstraps through V48, creates synthetic
security fixtures and runs exactly one host-coordinated memory gate. SQL-derived
bound/live/creating connection counts are atomically timestamped by the harness;
the collector uses cgroup charges and real host MemAvailable, **not smaps or
other processes' cmdline**. Memory mode alone establishes two and then 24
connections using ordinary fenced, read-only runtime operations before its
timed 100-user workload; this avoids relying on a failing baseline cold start
to populate the required cohorts. Smoke/matrix cold-start behavior is unchanged. It correlates two- and at-least-20-backend plateaus,
requires all 24 baseline reservations to be reached, doubles incremental
aggregate growth, and budgets up to all 71 application slots. It requires
512 MiB remaining in both host and PG cgroup, no swap growth/OOM and confirmed
fixture closure. Reports include actual PG settings and required host/PG bytes
when a real deficit is measured. Execution/missing-measurement failures are
separate from memory insufficiency. The PASS is tied to source/policy SHA-256;
changed source cannot be installed under stale approval.

On memory PASS the **same command** activates V49 in the disposable source copy,
installs matching role issuance, runs focused unit/native reclamation, isolation,
noisy-tenant and resource regressions plus guards, and then runs one-company
and 25-company smoke. Only smoke PASS enables the full original 100-user
1/10/25-company matrix (120-second warmup + 600-second measurement/case), final
integrated Maven verify, restricted web execution boundary and migration hash
check. Original 80/20 workload, scheduled 100 operations/s, latency/error limits,
overload, security and reconciliation requirements are unchanged.

Reports/logs are under `infrastructure/phase07/isolated/state/`:
`deployment-result.json`, `memory-report.json`, per-stage logs,
`acceptance/companies-{1,10,25}.txt` and CSVs, and
`acceptance-result.json`. Any failed command stops the chain. A private, fsynced
TEST catalog before-state journal supports scoped cleanup only after its
recorded process has ended; missing/failed cleanup cannot produce memory PASS.
No existing containers, volumes or database backups are removed/restored.
The same staged memory/role policy setup is wired into Backend CI before tests.

Remaining executable acceptance gates: actual Linux container build/bootstrap,
memory PASS, positive administrator install, native separate-JVM mixed-pool
reclamation and live-close denial, smoke, full matrix, integrated Maven and
execution boundary. They are automated, not passed or waived. Existing valid
unaffected evidence is reused. Hosted CI, independent adversarial review and
production-equivalent certification remain production gates; no Phase 08 work
or production deployment is authorized. Owner Git commands remain withheld
until local acceptance PASS, as instructed.

---

Date: 2026-12-04 UTC. Canonical Stage 02A design/handoff.

**Status: conditionally approved architecture; Stage 02A documentation complete for owner review.**
The owner approved the baseline subject to the amendments below. This is design
approval, not implementation or finding closure. All ten P07 findings remain
**OPEN**. Stage 02B is not authorized by this document. Each work package requires
separate owner review. No production clearance follows from local acceptance.

## Sources and evidence hierarchy

1. The owner's current “PHASE 07 — STAGE 02A: SECURITY DESIGN BASELINE” request,
   continuing the prior conditional approval, governs this baseline, its eleven mandatory amendments and the revised work packages.
   It was supplied as a conversation attachment; this document records its
   durable requirements without depending on an attachment filesystem path.
2. [AGENTS.md](../../AGENTS.md) governs engineering and owner-only Git operations.
3. The existing authoritative scheduling reference is the
   [numbered roadmap crosswalk](../security/security-requirements-traceability-matrix.md#roadmap-and-workstream-crosswalk).
   [Canonical security requirements](../security/security-requirements.md) and
   their independent acceptance assertions remain mandatory. This baseline
   supplements them; it does not replace their criteria or historical evidence.
4. [Billing final acceptance](../billing/phase06-stage08-final-acceptance.md),
   [subscription handoff](../billing/phase06-stage05-subscriptions-entitlements.md),
   [pool isolation](../architecture/connection-pool-isolation.md),
   [Redis isolation](../architecture/redis-tenant-isolation.md), and the
   [DevSecOps checkpoint](../security/phase06-devsecops-git-checkpoint.md) provide
   historical context, not proof of the new Phase 07 controls.
5. Future executed adversarial evidence must identify revision, environment,
   identities, assertions and results. Source code, planned tests, local results,
   hosted results and deployed controls must be reported separately.

The supplied [Stage 00 audit](evidence/phase07-stage00-audit-source.md) is
authoritative for original finding IDs, severities and P07-AC-01–17. The supplied
[Stage 01 proposal](evidence/phase07-stage01-design-source.md) supplies architecture,
privilege, lifecycle and evidence detail subject to the owner's amendments.
Both source reports are preserved unchanged. The audit contains repeated report
sections with some title variations; finding IDs and severities agree. The first
finding titles are retained below; the original criterion table appears in its
section 12. Stage 01's shortened AC labels map to the same numbered P07-AC IDs.
The owner's current conditional approval takes precedence over proposal text,
including its historical requests for approval and repository-status statements.
Accepted [ADR-0001](../adr/0001-modular-monolith.md),
[ADR-0002](../adr/0002-schema-per-tenant.md),
[ADR-0003](../adr/0003-clean-architecture.md) and
[ADR-0004](../adr/0004-authentication-and-session-architecture.md) remain governing.
Historical 594/594 Java evidence is regression context only; it proves none of
these proposed controls. No new audit or security redesign was performed here.

## Accepted architecture

Retain the Java 21/Spring Boot modular monolith, React/Vite, PostgreSQL, Redis,
Flyway, Clean Architecture dependency directions and explicit module contracts.
Use one PostgreSQL database with schema-per-company isolation, separate platform
and billing schemas, validated identifiers and no public-schema tenant fallback.
Each tenant receives a restricted database identity and bounded tenant pools.
The tenant login confines database authority; application authorization remains
an independent requirement on every protected transaction.

Privileged work runs in separate non-HTTP processes using the existing application
artifact, with actual process identities and separate secret delivery. A private
provisioning-security capability schema confines privileged contracts. Profiles
select behavior but cannot enforce the security boundary. Reuse the billing
outbox; do not introduce a competing event authority or new microservice.

Retain the existing 45-second billing lease, bounded transactional migrations,
verified-payment/readiness prerequisites and exactly **720 elapsed hours** of
subscription validity. Preserve customer data at expiry. Redis ACLs and credentials
must separate tenant cache, authentication/session storage and execution roles.
Sessions require safe serialization and a controlled fresh-authentication cutover.
Preserve the existing DevSecOps pipeline and security policies.

All initial connection, cache, execution and migration-duration budgets are
**provisional** until measured acceptance. No numeric budget beyond the approved
lease and subscription term is invented here.

## Security requirements register and adversarial evidence

Identifiers A01–A11 track the owner's amendments, not the original
17 acceptance criteria. All requirements are design requirements, with execution
evidence pending. Accountable roles require assignment to named people by owner.
Implementation stages below are proposed within Phase 07 Stage 02; Stage 02J
independently verifies every applicable requirement.

| ID | Required control and design constraint | Responsible package / role | Required adversarial evidence |
| --- | --- | --- | --- |
| A01 | Credential issuance must account for CREATEROLE, implicit ADMIN OPTION, effective/transitive role membership, SET ROLE and ownership authority. A NOLOGIN capability owner remains privileged. Deny unintended schema, role and ownership authority. | 02C; database/security owner | Restricted login attempts cross-tenant access, role creation/alteration, membership grants, SET ROLE, ownership transfer and capability invocation; inspect effective privileges and owner paths using the actual deployment PostgreSQL version. |
| A02 | Non-HTTP privileged processes use distinct execution identities and narrowly delivered secrets; HTTP runtime cannot obtain privileged credentials, start privileged work by profile switching, or invoke unrestricted capability entry points. | 02B; runtime/security owner | Demonstrate HTTP process cannot read worker secret mounts/environment/files, assume its identity or reach privileged entry points; inspect actual process and secret-delivery configuration. Same artifact alone proves no separation. |
| A03 | Credential envelopes use an established authenticated-encryption implementation. Require unique nonces per key under the implementation's rules, versioned keys, authenticated binding to tenant, credential generation and purpose, rotation, revocation, redaction and recovery. No custom cryptography. | 02D; security/operations owner | Reject changed ciphertext/tag/context, cross-tenant and cross-generation envelope swaps, unknown/revoked key versions and unavailable keys. Exercise rotation and restore without plaintext logs. Implementation/library and key custody remain review items before issuance. |
| A04 | Fencing must prevent competing privileged database execution, not merely reject stale acknowledgements. Establish actual database-session quiescence before replacement execution, bounded lock handling and reconciliation of ambiguous commits. | 02B/02C/02D; worker/database owner | Pause/partition a worker through lease expiry; prove its database session stops executing before successor DDL. Exercise blocked locks, connection loss after commit and restart reconciliation. Java lease checks or cancellation requests alone are insufficient proof. |
| A05 | Enforce a whole-operation deadline covering acquisition, lock waits, transaction and completion/reconciliation. Per-statement timeouts alone do not bound a migration. Duration limits remain provisional and must fit the existing 45-second lease safely. Do not silently extend it. | 02C/02D, verified with 02E; database/billing owner | Measure contention, many short statements, long transaction, network stalls and rollback. Demonstrate enforced limits and safe session quiescence. Operations that cannot fit fail closed for explicit review; preserve applied Flyway checksums. |
| A06 | Tenant login is database authority only. At the tenant transaction boundary verify current authenticated user identity, company membership, operation permission, required MFA/step-up and entitlement against trusted current authority. No caller-supplied user/tenant parameter is proof. Carry a server-established bounded context and fence revocation/expiry races through commit. | 02C with 02B/02E/02I; authorization owner | Forged context, another company, removed membership, revoked grant, stale assurance, expired/suspended subscription and writer outage deny. Race authority revocation against transaction commit; define and prove the central-authority/tenant transaction fence before activation. |
| A07 | Connection admission must cover all HTTP/worker processes, draining credential generations, central/migration/control connections and future replicas. Establish a deployment-wide limit and reserve; local pool limits alone do not suffice. | 02D; database/operations owner | Measure total server connections under simultaneous cold tenants, process scale-out, rotation/draining, retries and worker overlap. Prove aggregate admission/backpressure and reserved recovery capacity; record topology, headroom and peak measurements. |
| A08 | Safe serialization and fresh-authentication cutover preserve atomic session rotation, concurrent delta writes, CSRF, MFA assurance, revocation and existing authentication semantics. No unsafe legacy-deserialization fallback. | 02G; identity owner | Race rotation/save/logout and concurrent attribute updates; reject old IDs, old CSRF, malformed/unknown payloads, downgraded assurance and revoked grants. Exercise mixed-version/cutover restart without reading unsafe legacy objects or resurrecting sessions. |
| A09 | Redis isolation includes credential, command, key and channel restrictions, separated from authentication/session storage. Key prefixes alone are insufficient. | 02F; cache/security owner | Use actual restricted credentials for negative cross-namespace read/write, forbidden/admin commands, scripts and pub/sub channel operations. Demonstrate tenant-cache credentials cannot read or alter session/limiter/authentication state. |
| A10 | DNS, TLS and production ingress verification remain deployment gates. Do not configure live Cloudflare or Nginx in Stage 02A. | 02J evidence tracking; Phase 12 operations owner | Future deployed DNS/certificate/hostname/origin/proxy/ingress checks with owner evidence. Local tests cannot establish production edge isolation. |
| A11 | Exact recovery permission assignments, independent approval policy and production credential-key custody require explicit owner decisions. No inferred permission grants or self-approved recovery. | 02B/02C/02D/02J; owner/security approver | Approved permission matrix, independent actor rejection tests, scoped audited recovery, key access/restore/revocation rehearsal and named custodians. Keep affected capabilities closed until decisions and evidence exist. |

Additional baseline register entries: **B01** verified payment, idempotent outbox
processing, trusted readiness, exact 720-hour term and financial reconciliation
(02E, billing owner; replay/concurrency/crash/boundary tests);
**B02** cache resource limits (02H, cache owner; cardinality, eviction, quota,
memory and noisy-tenant saturation measurements with fail-closed security state);
**B03** architecture enforcement (02I, architecture owner; ArchUnit guards for
application ports, separate JPA/domain models, explicit cross-module contracts,
privileged process boundaries and no API-to-infrastructure bypass).
These are new baseline tracking IDs, not reconstructed P07 finding mappings.

## Original findings, severities and remediation register

Source: Stage 00 section 4. All ten remain **OPEN**; register publication does
not close P07-10. Stages beyond 02 are future implementation stages, not
postponement of an existing weakness required to pass the Stage 02 gate.
Required adversarial evidence is specified by the linked criterion and amendment
registers and the unchanged source reports. Accountable roles follow those registers.

| Finding | Original severity | Original title | Status | Responsible packages / stages | Register IDs | P07-AC suffixes |
| --- | --- | --- | --- | --- | --- | --- |
| P07-01 | High | Verified shared-runtime isolation limitation | OPEN | 02C/02D; 02J; Stage 02 | A01/A06/A07 | 02/03/14 |
| P07-02 | High | Verified migration-credential co-residency; compromise risk | OPEN | 02B/02C; 02J; Stage 02 | A01/A02 | 03/04/17 |
| P07-03 | High | Verified tenant lifecycle and admission gap | OPEN | 02C/02I; Stages 03/05/06 | A06/B03 | 01/05/06/10 |
| P07-04 | High | Verified readiness-check mismatch; activation race risk unverified | OPEN | 02E; 02J; Stage 05 | A06/B01 | 10/11/12 |
| P07-05 | High | Verified missing downstream fencing and recovery | OPEN | 02B/02C/02D; Stages 03/04/06 | A04/A05 | 05/07/08/09 |
| P07-06 | High | Local Redis ACL/TLS and authenticated-session acceptance PASS; production rollout/02J verification pending | LOCAL PASS; production OPEN | 02F/02G; 02J; Stage 02 | A08/A09 | 13/14/15 |
| P07-07 | Medium | Verified hostname publication gap; proxy posture unverified | OPEN | 02I; Stages 03/05/06; Phase 12 | A06/A10 | 01/06/13 |
| P07-08 | Medium | Potential resource-exhaustion risk | OPEN | 02D/02H; 02J; Stage 06 | A07/B02 | 14/16 |
| P07-09 | Medium | Verified architecture-test coverage blind spots | OPEN | 02I; 02J; every stage | B03 | 17 |
| P07-10 | Low | Verified evidence/documentation reconciliation gap | OPEN | 02A/02J; every stage | A11/B03 | 15/17 |

## Original 17 security acceptance criteria

Verbatim Stage 00 section 12 criterion text and IDs; all mandatory, all execution
evidence pending. The 02A documentation check is not a security test pass.

| ID | Required evidence |
| --- | --- |
| P07-AC-01 | Client tenant/schema identifiers cannot establish authority; company UUID mapping remains canonical.                                 |
| P07-AC-02 | Compromised runtime credentials fail direct qualified cross-tenant SQL and unauthorized role-switching tests for the approved model. |
| P07-AC-03 | Runtime cannot create/drop schemas, alter grants, modify histories or claim/ack provisioning.                                        |
| P07-AC-04 | Consumer cannot forge payment, subscription terms, arbitrary tenants or administrative roles.                                        |
| P07-AC-05 | One company schema and idempotent company/product provisioning under concurrent and duplicate events.                                |
| P07-AC-06 | Missing, failed, partial and quarantined resources remain inaccessible.                                                              |
| P07-AC-07 | Every migration uses an explicit approved location/version set; no unrestricted recursive tenant scan.                               |
| P07-AC-08 | Checksums/history remain valid; crash and nontransactional migration recovery are explicitly tested.                                 |
| P07-AC-09 | Lease expiry prevents stale side effects/finalization; retries and operator recovery remain bounded.                                 |
| P07-AC-10 | Current eligibility and verified resource generation are checked at finalization, including revocation races.                        |
| P07-AC-11 | Exactly one initial 720-hour interval; no pending-time consumption or replay extension.                                              |
| P07-AC-12 | Expiry/refund/reversal preserve approved data and subscription semantics.                                                            |
| P07-AC-13 | Host, origin, proxy, direct-backend and subdomain-reassignment negatives pass.                                                       |
| P07-AC-14 | Connection reuse and Redis access cannot cross the approved tenant/security boundary.                                                |
| P07-AC-15 | Audits contain actor/service identity, tenant, event, generation and correlation without secrets.                                    |
| P07-AC-16 | Bounded load/failure tests preserve other tenants and central billing access.                                                        |
| P07-AC-17 | Existing architecture, security, migration-integrity and CI guards remain enforced.                                                  |

### Criterion implementation and adversarial evidence crosswalk

The Stage 01 mapping below supplements the verbatim original criteria above.
Stage 02 packages are assigned through each finding in the remediation register;
02J independently reviews all 17. Later stages retain their integrated evidence
obligations. No shortened evidence description replaces an original criterion.

| Criterion | Additional adversarial evidence | Finding suffixes | Phase 07 stages |
| --- | --- | --- | --- |
| P07-AC-01     | Client tenant/schema/host values cannot establish authority; canonical UUID mapping preserved                       | 01, 03, 07 | 02–05       |
| P07-AC-02     | Actual A login cannot read/write qualified B tables, change authority through `search_path`, or assume B roles      | 01         | 02          |
| P07-AC-03     | API and tenant runtime cannot DDL, manage roles, alter histories, or claim/ack provisioning                         | 01, 02     | 02          |
| P07-AC-04     | Consumer cannot fabricate payment, subscription terms, target companies or administrator authority                  | 02, 04, 05 | 02–05       |
| P07-AC-05     | Duplicate/out-of-order events and concurrent products produce one company schema and idempotent resources           | 03, 05     | 03–04       |
| P07-AC-06     | Missing, partial, stale-generation and quarantined resources deny admission                                         | 03, 07     | 03–05       |
| P07-AC-07     | Only approved migration locations/versions execute; arbitrary paths and recursive roots reject                      | 03, 05     | 03–04       |
| P07-AC-08     | Real migration failures preserve history/checksums; partial outcomes reconcile safely                               | 05         | 04          |
| P07-AC-09     | Paused stale worker cannot start new steps or finalize after replacement; unquiesced work blocks takeover           | 05         | 04          |
| P07-AC-10     | Product withdrawal, purchaser/member/company suspension and payment reversal race finalization safely               | 03, 04     | 02, 05      |
| P07-AC-11     | Initial activation is once, exactly 720 hours; pending time and replay cannot consume/extend it                     | 04         | 05          |
| P07-AC-12     | Renewal, expiry, refund and chargeback preserve approved periods and data rules                                     | 04         | 05–06       |
| P07-AC-13     | Reserved/duplicate hosts, sibling origins, spoofed forwarding, direct backend and reassignment attacks reject       | 06, 07     | 05          |
| P07-AC-14     | Real PostgreSQL/Redis credentials cannot cross their boundary; connection/session leakage tests pass                | 01, 06, 08 | 02–06       |
| P07-AC-15     | Audits identify actor/job, company, generation, manifest and correlation without credentials or PII payloads        | 06, 10     | 02–06       |
| P07-AC-16     | Bounded saturation preserves other companies and central renewal; measured 100-user workload meets the approved SLO | 08         | 04, 06      |
| P07-AC-17     | Existing CI, architecture, migration-integrity and security assertions remain enforced                              | 02, 09, 10 | Every stage |

For P07-AC-08, automatic nontransactional migrations remain prohibited. Test
rejection and safe quarantine/reconciliation now; actual nontransactional recovery
requires a separately reviewed procedure before that path can be enabled. This
preserves the original criterion without authorizing unsupported execution.

## Threat model, credential flow and database privilege matrix

These are accepted design contracts carried from Stage 01 sections 1–3, subject
to A01–A11. They describe intended authority, not current deployed privileges.

| Threat boundary | Required containment | Residual exposure |
| --- | --- | --- |
| Stolen tenant A login | Deny B/central data, DDL and role switching | A's granted data and bypass of application user permissions within A |
| Stolen central API login | No tenant tables or provisioning authority | Reviewed central functions remain sensitive |
| Stolen tenant cache login | Deny other tenants, sessions and security keys/channels | Shared Redis availability |
| Compromised web JVM | No migrator/issuer secrets | Multiple runtime credentials legitimately available to that JVM |
| Stale worker or ambiguous commit | Exclusive database execution and receipt reconciliation | Already committed work cannot be undone by lease expiry |
| Privileged worker, capability owner or DBA compromise | Narrow capability targets, audit, independent recovery | Administrative trust boundary remains |
| Outage or stale restore | Fail closed; fence writers, reconcile and fresh authentication | Reduced availability; restore alone cannot restore trustworthy authority |

Credential flow: controlled central migration process receives only selected
central migrator secrets and exits without HTTP. Web receives the central API
identity, runtime-envelope keyring and purpose-specific Redis identities only.
Provisioning receives consumer/issuer authority and job-scoped migration secrets,
never through HTTP. Actual process identity and secret mount/access enforcement
must be proven (A02). Web verifies a narrow compatibility attestation and retains
Hibernate validation without receiving Flyway history access or migration secrets.

| Identity                             | Allowed authority                                                                                                                                               | Explicitly forbidden                                                                                                                                                       |
| ------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Central API login                    | Existing reviewed central functions and identity privileges; narrow routing/credential-envelope reads                                                           | Tenant-table grants, tenant ownership, migration secrets, provisioning claim/ack, role creation or switching                                                               |
| Tenant runtime login A, generation N | `CONNECT` to its designated database; `USAGE` on A; explicitly approved A table DML and sequence usage; narrow company-bound transaction authorization function | B access, central table reads, financial commands, DDL, ownership, `TRUNCATE`, role membership, `CREATEROLE`, `CREATEDB`, replication, `BYPASSRLS`, database `CREATE/TEMP` |
| Tenant owner A                       | `NOLOGIN`; owns A’s schema, objects and migration history                                                                                                       | Ordinary application login                                                                                                                                                 |
| Job migration login A                | Short-lived login; can assume **only owner A** for the assigned job; narrowly granted finalization capability                                                   | Other tenant owners, role creation, database creation, unrelated billing/admin functions                                                                                   |
| Provisioning consumer                | Existing pending/claim/eligibility functions; bounded failure acknowledgement and receipt reads                                                                 | Arbitrary SQL provisioning, tenant data reads, credential issuance, payment or subscription fabrication                                                                    |
| Credential issuer login              | Execute fixed, job-bound credential/schema capability functions                                                                                                 | Raw `CREATEROLE`, arbitrary schema creation, universal role membership                                                                                                     |
| Provisioning capability owner        | Protected `NOLOGIN` administrative role; minimum underlying privileges needed by reviewed capability functions                                                  | Direct application login or membership granted to web/worker logins                                                                                                        |
| Central migrator                     | Own approved central schemas/histories in its designated environment                                                                                            | Deployment in the web process; tenant runtime use                                                                                                                          |
| Security-capability migrator         | Controlled migration of the private provisioning capability schema                                                                                              | Web/consumer use                                                                                                                                                           |
| Metadata identity, if required       | JDBC/catalog metadata sufficient for Hibernate bootstrap                                                                                                        | Tenant business-table access or tenant fallback                                                                                                                            |
| Human operator                       | Existing platform authentication, explicit tenant permissions, operation-bound step-up and approved recovery requests                                           | Direct tenant credentials through HTTP; generic SQL/DDL endpoints                                                                                                          |
| DBA break-glass                      | Explicit operator procedure                                                                                                                                     | Routine application operation                                                                                                                                              |


Runtime identities must have neither inherited nor assumable cross-tenant roles,
and no broad `hich_runtime` membership. Revoke global/schema default privileges
for each object creator (tables, sequences, functions and types); explicitly grant
only manifest objects. Check other databases and PUBLIC CONNECT, not just schema
USAGE. Runtime never owns objects or reads/writes Flyway histories. Role names
include environment/database, full company identity and generation within identifier
limits, never browser-controlled input. Tenant schema remains `tenant_<32 hex UUID>`.

Capability functions derive targets from protected jobs, validate identifiers,
fix trusted search paths, revoke PUBLIC execution and expose no arbitrary SQL.
The capability owner's NOLOGIN attribute does not remove CREATEROLE, implicit
ADMIN OPTION, membership or ownership risk; A01 requires effective-authority proof.

Credential lifecycle: generate 256-bit random passwords in the privileged issuer;
use the supported PostgreSQL driver PasswordUtil SCRAM implementation, not custom
SCRAM. Transfer verifiers only over authenticated TLS; verifiers are sensitive.
Encrypt passwords with established AEAD under separate runtime/migration keyrings,
binding company, database, purpose, login and generation plus key version. Enforce
nonce uniqueness, redact all secrets and authenticate before releasing plaintext.
At most one active and one draining runtime generation; both count toward budgets.
Revocation requires NOLOGIN, grant revocation, pool closure and termination/confirmed
quiescence of established sessions. Expiry alone does not close existing sessions.
Unknown/revoked keys fail closed; key backup/restore and generation reconciliation
must precede recovery. No secrets in events, HTTP, logs, exceptions or CLI arguments.

## Provisioning state machines and transaction boundaries

Carried from Stage 01 sections 5–7; state names are proposed implementation
contracts. They do not claim existing registry or worker implementation.

| Aggregate             | Proposed states and rules                                                                                                              |
| --------------------- | -------------------------------------------------------------------------------------------------------------------------------------- |
| Tenant foundation     | `RESERVED → INITIALIZING → BASE_READY`; failures enter `RETRY_WAIT` or `QUARANTINED`; maintenance is explicit                          |
| Product resource      | `NOT_PROVISIONED → PROVISIONING → MIGRATED → READY`; retry/quarantine are product-specific unless shared-schema integrity is uncertain |
| Execution attempt     | `CLAIMED → EXECUTING → VERIFYING → FINALIZING → COMPLETED`; expiration enters `FENCING → RECONCILING` before another executor          |
| Credential generation | `STAGED → ACTIVE → DRAINING → REVOKED`                                                                                                 |
| Host publication      | `RESERVED → VERIFIED_PORTAL → ERP_PUBLISHED`; reassignment/retirement enters `HELD`                                                    |
| Billing event         | Reuse existing `PENDING/PROCESSING/RETRY/ACKNOWLEDGED/DEAD_LETTER` states                                                              |

Important invariants:

- One tenant schema per company; product readiness does not create additional company schemas.
- Event receipts are unique by event ID/schema version.
- Resource work is idempotent by company/product/approved manifest, not only by event ID.
- An existing schema is never adopted solely because its name matches.
- Unknown ownership, history or contents cause quarantine.
- Subscription expiry does not delete schemas or change resource readiness.
- Failure enabling product B need not disable product A if shared integrity is proven intact.
- Uncertain shared integrity quarantines ERP access while central billing remains available.

**Short transactions**

| Transaction         | Work                                                                                   |
| ------------------- | -------------------------------------------------------------------------------------- |
| Claim               | Existing billing claim only; commit before tenant work                                 |
| Plan                | Validate current event, reserve registry/job identity and commit                       |
| Credential issuance | Create only the assigned identities; store encrypted generations and audit             |
| Migration step      | One bounded transactional Flyway migration, with guarded progress                      |
| Finalization        | Privilege activation, resource readiness, period activation, acknowledgement and audit |
| Recovery approval   | Record an authorized recovery intent; no DDL inside the HTTP request                   |

For new finalization and tenant mutation fences, use this deterministic order:

1. Non-locking discovery of candidate IDs.
2. Account rows, sorted by UUID.
3. Company rows, sorted by UUID.
4. Membership rows, sorted by company/account.
5. Product/policy rows in a fixed order.
6. Billing orders, sorted by UUID.
7. Subscription rows, then periods in sequence order.
8. Billing outbox event.
9. Tenant/product registry rows.
10. Job generation/progress records.
11. Tenant objects in the approved manifest order.

Re-read identities and versions after acquiring locks. Discovery reads confer no authority.

Use non-blocking advisory acquisition where interacting with existing subscription advisory locks, and `NOWAIT`/bounded lock acquisition for the new fence. A conflict rolls back the entire attempt before retry. Do not hold partially acquired locks indefinitely while a legacy writer holds a different order.

Existing payment, allocation, suspension and reversal paths must participate in race verification. Change their locking through additive migrations only where needed; do not introduce a second financial workflow.

**Atomic readiness finalization**

Provide one hardened billing entrypoint that:

- authenticates the assigned job executor;
- validates event, current lease token and generation;
- locks/rechecks purchaser, membership, company, supported product and verified payment;
- verifies completed migration/resource evidence;
- invokes a fixed tenant-owned privilege-activation hook;
- activates the credential generation through a narrow administrative capability;
- publishes product readiness and the exact ERP route;
- allocates the first period, records audit and acknowledges the existing event.

All database effects occur in **one PostgreSQL transaction**. The tenant hook grants only the manifest’s approved objects to the registry-selected runtime identity. It exposes no generic SQL and is not executable by ordinary runtime logins.

Preserve:

- exactly 720 elapsed hours;
- PostgreSQL time;
- successful replay returning the original result without extending dates;
- existing renewal behavior;
- approved `REVIEW` handling;
- no automatic refund/chargeback entitlement mutation.

DNS, certificates and proxy preflight occur before finalization; external operations are not represented as part of the database transaction.


A06 strengthens the proposed company-bound authorization function: validating
session_user establishes company database authority only. Trusted authenticated
user, current membership, permission, assurance and entitlement must be bound to
the same tenant transaction through a reviewed server-authenticated context.
Caller-controlled IDs alone are insufficient. Lock/recheck current authority
through commit and prove races with suspension, withdrawal and payment reversal.
No new ERP access is enabled until this mechanism is implemented and verified.

For takeover: disable old generation, cancel/terminate sessions identified by
database/login/PID/backend-start, confirm quiescence, reconcile committed migration
history/resource manifests and immutable finalization receipts, then advance the
generation. Never start replacement DDL while the old executor is unquiesced.
Unknown ownership/history/content or ambiguous outcome means quarantine. Never
blindly replay financial work, drop customer schemas, clean/repair Flyway or edit
applied migrations. Preserve bounded retries and the existing five-claim dead-letter
contract. Recovery approval records intent; HTTP never performs privileged DDL.

## Revised Stage 02 sequence

Each package stops for separate review; sequence is not blanket implementation
authorization. Cross-package dependencies must be reviewed before use.

| Package | Scope / implementation stage | Review exit evidence |
| --- | --- | --- |
| 02A | Approved design baseline and security requirements register | Original 10 findings/severities and 17 criteria transcribed and mapped; owner review pending. |
| 02B | Privileged execution separation | A02/A04/A11 boundaries and fail-closed execution proof. |
| 02C | PostgreSQL tenant authority and privilege enforcement | A01/A04/A05/A06/A11 privilege and transaction-fence evidence. |
| 02D | Connection management and credential lifecycle | A03/A04/A05/A07/A11 lifecycle, aggregate budget and recovery evidence. |
| 02E | Existing billing finalization correction | B01 and A05/A06; preserve outbox, lease and paid-time invariants. |
| 02F | Redis ACL and credential separation | A09 actual ACL negative evidence. |
| 02G | Session serialization and rotation security | A08 concurrency, cutover and auth regression evidence. |
| 02H | Cache resource limits | B02 measured saturation and isolation evidence. |
| 02I | Architecture enforcement corrections | B03 and A06 architecture/security guards. |
| 02J | Integrated security acceptance | All original criteria, register requirements and adversarial scenarios; independent review, residual-risk disposition and production-gate separation. |

## Redis and session implementation contracts

Retain one Redis service with distinct ACL users and connection factories for
session/authentication, rate limiting, each tenant cache, privileged ACL operations
and monitoring. Cache A uses only `hich:tenant:<A>:*`; limiter and session namespaces
are separate. Monitoring cannot write application data. Restrict commands, keys
and channels explicitly; deny global/destructive operations, ACL management and
unrestricted scripting to application identities. Never switch AUTH on a reused
cross-tenant connection. Use protected transport and independent secret delivery.
Real credential tests must attempt forbidden commands, cross-tenant/session key
access and cross-channel publish/subscribe, not merely inspect ACL configuration.

Use an explicit versioned session attribute codec with a closed type set and fixed
SecurityContext representations, never arbitrary polymorphic classes. Authenticate
payloads before parsing with a dedicated keyring; bind session ID, namespace,
attribute and format version. Enforce attribute/whole-session size limits. Rebind
protected attributes to the new ID in the same atomic rotation protocol as the
current RENAME behavior while preserving concurrent delta writes, CSRF, assurance
and revocation. Namespace/security-epoch cutover requires fresh authentication,
with no Java-deserialization compatibility reader and no loss of factors or data.
Test poisoned Java payloads, unsupported types, bad tags, cross-session swaps,
concurrent rotation/save/logout, old cookies and restored stale session state.
Authenticated payloads do not prove freshness: current PostgreSQL authority checks
remain mandatory and valid-cookie replay remains a residual risk.

Additional integrated adversarial cases from Stage 01 section 10 remain required:
active/idle credential rotation and confirmed revocation; future-object defaults
under actual owner/migrator identities; cross-database denial; multibyte cache
size boundaries, overwrite races and expiration accounting recovery; role-name
inputs targeting system roles, another company or unowned existing schemas;
audit failure rolling back finalization/acknowledgement; and ambiguous commit
recovery via immutable receipt without replaying financial effects. Mocks cannot
prove database/Redis credential containment; use actual restricted logins rather
than a superuser issuing SET ROLE as a substitute.

## Provisional resource and execution budgets

Stage 01 starting values are retained as proposals requiring measurement, not
approved capacity/SLO guarantees. Application connections: central web 8, tenant
runtime 24, provisioning including central/tenant work 4, credential/control 2;
total 38, plus at least 12 maintenance/headroom and PostgreSQL system reserves.
A07 applies this budget across all processes, replicas and draining generations;
do not multiply 38 by process count without explicit budget review. Startup/admission
must reject incompatible capacity; local limits and approximate role connection
limits alone do not establish a deployment-wide bound.

Proposed tenant pools: 25 live/draining generations, maximum 2 each, minimum idle
0, at most 2 connections/company across generations; lazy construction, idle-only
eviction and confirmed physical closure before capacity reuse. Queue at most 64
operations with an initial 2-second admission deadline. No shared fallback or
pool per user. Pin database/company/login/generation; physical A connections never
become B connections. Preserve session reset/reuse verification within A and test
thread reuse across companies with separate connections. Keep central and tenant
persistence units separate with catalog-only bootstrap and manifest validation.

Proposed transactional step limit: 15 seconds; new steps require at least 20 seconds
remaining of the existing 45-second lease. A05 adds whole-operation lock/acquisition/
transaction/completion enforcement; those initial numbers are not proof it fits.
Reject automatic nontransactional migrations pending separately reviewed recovery.

Proposed cache limits: 64 KiB encoded UTF-8/value including valid empty values;
1,024 entries/8 MiB managed payload per company; retain key limits and 1 ms–24 h
TTL. Require atomic overwrite accounting and bounded expiration cleanup, real
capacity errors, deployment Redis memory limits and alerting. Optional data-cache
fallback must reauthorize against truth; never stale authentication/entitlement allows.
Measure 100 concurrent users over one, ten and many companies against an explicit
owner-approved SLO, with cold pools, rotation, overload and recovery.

## Revised Phase 07 Stage 02–06 roadmap

The Stage 01 plan below is retained with Stage 02 subdivided above by the owner's
approved sequence. Every later stage needs separate authorization. Existing
weaknesses remain Stage 02 exit gates; later integration does not waive them.

| Stage                                     | Implementation scope                                                                                                                                                                                      | Mandatory exit                                                                             |
| ----------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------ |
| **02 — Foundational remediation**         | Tenant-specific authority and bounded pools; remove shared tenant grants; separate privileged secrets; repair readiness checks; Redis/session/cache hardening; architecture gaps; evidence reconciliation | Existing-weakness adversarial tests pass. Provisioning remains disabled                    |
| **03 — Registry and safe initialization** | Registry/lifecycles, dedicated identities, schema creation capabilities, manifest allowlist and controlled host reservations                                                                              | Runtime privilege denial, ownership, uniqueness and unknown-schema quarantine proven       |
| **04 — Orchestration and recovery**       | Existing outbox consumer, job credentials, scoped Flyway execution, fencing, progress, bounded retries and recovery                                                                                       | Real crash/lease/concurrency tests; no overlapping executor or blind recovery              |
| **05 — Atomic activation and routing**    | Hardened finalization, privilege activation, product readiness, exact host publication and transaction admission                                                                                          | Exactly-once 720-hour activation, revocation races and retained billing/data access proven |
| **06 — Consolidated acceptance**          | End-to-end, adversarial, capacity, operational and documentation review                                                                                                                                   | Functional and security gates pass; production restrictions separately recorded            |


## Residual risks and owner decisions

Shared PostgreSQL and Redis remain shared availability/resource trust boundaries.
Compromised tenant logins expose that tenant's database authority, while compromised
privileged workers/capability owners may have broader impact. Encryption cannot
protect credentials from an authorized compromised decryptor. Revocation, session
rotation, authority/commit races and ambiguous database outcomes remain unproven.
Current credentials and historical controls are not upgraded by this design.
A stolen valid session retains its documented replay risk. Unmeasured budgets may
exhaust capacity. These are explicit open risks, not accepted implementation gaps.

Owner decisions still required: exact recovery permissions and actor assignments;
independent approval policy and separation of duties; production encryption-key
custody, delivery, rotation/revocation and disaster recovery; measured aggregate
connection/cache/execution/deadline budgets; named accountable implementers and
reviewers; approval of the concrete enforcement and recovery mechanisms before implementation. Engineering must propose concrete mechanisms and evidence for review,
rather than treating unresolved owner policy as implicit authorization.

## Acceptance gates and future infrastructure / DevSecOps roadmap

**Functional:** verified-payment eligibility, idempotent readiness/finalization,
exact 720 elapsed hours, renewal preservation, expiry data retention and bounded
migration/recovery behavior. Future feature implementation requires appropriate
unit, PostgreSQL/Redis/API integration and regression tests.

**Security:** all original 17 criteria preserved and independently mapped; ten
findings remain OPEN until separately reviewed remediation evidence; A01–A11 and
B01–B03 adversarial evidence, tenant isolation, transaction fencing, aggregate
capacity, session races and actual Redis ACL denials. Preserve architecture,
fresh-database initialization, restricted identities, generated test resources,
mandatory scans, immutable migration checksums and exact independent allowlist
assertions. Design approval or a green local suite alone cannot close findings.

**Production:** Phase 11 independent security/penetration/performance acceptance;
Phase 12 DNS/TLS/ingress, secret delivery and key custody, permission/approval
assignments, backup/restore, recovery, monitoring and operational runbooks.
Production gates do not block unrelated authorized local work, but cannot be
silently waived before exposure. No live Cloudflare/Nginx changes are authorized.

Preserve future Terraform and Ansible infrastructure automation; Nginx/Cloudflare
edge controls; Prometheus, Grafana, Loki and Alertmanager observability; optional
Nagios Core; k6 capacity testing; OWASP ZAP and Burp Suite security testing;
container signing, SBOM and provenance; backup/recovery tooling. These remain
future Phase 11/12 acceptance work, with no installation or configuration now.

Maintain Phase 01 CI and Phase 02 architecture guards throughout delivery. Reuse
existing SonarCloud, Trivy, Gitleaks, Dependabot and pinned Actions policies; verify
hosted runs and quality gates independently of historical/local results. Do not
weaken exclusions, thresholds or scanner assertions. Phase 11 supplies measured
security/load evidence; Phase 12 supplies release artifact/image and infrastructure
verification, alerting, credential rotation and disaster-recovery rehearsal. This
is a roadmap of future evidence, not permission to install tools, change CI,
publish, deploy, introduce Kubernetes or start additional work packages.

## Stage 02A handoff

Only this design and a narrow crosswalk reference are edited in this task. The two
owner-supplied evidence files remain unchanged and must accompany owner review. No application,
SQL, migration, Docker, Redis, authentication, billing or CI changes are authorized.
Historical evidence remains intact. Documentation-only verification consists of
relative-link resolution, scope/status inspection and whitespace checks; Maven
is intentionally not run under the explicit task restriction. No new runtime,
hosted or production evidence is claimed.

**Stage 02A source blocker resolved:** both supplied reports are linked, original
severities and criteria are preserved, and remediation/evidence mappings are
recorded. Documentation is ready for owner review, not self-approved. All ten
findings remain OPEN; implementation and adversarial evidence are pending.
Stage 02B must not begin without separate owner authorization.

## Stage 02B pre-implementation checkpoint — historical blocker (superseded)

Stage 02B is authorized, but no remediation code has been implemented. P07-02
remains **OPEN / High**. Inspection identified an incompatibility with the existing
CI initialization; the owner's explicit stop condition applies before workflow edits.

- `.github/workflows/backend-ci.yml` exports both runtime and migration passwords
  through GITHUB_ENV to subsequent steps. Its standalone CentralSchemaBootstrap
  commands baseline V1 only; no separate command applies remaining central
  migrations before `mvn verify` starts application contexts.
- `FlywayConfig` currently instantiates and initializes platform/billing migrators
  in the ordinary Spring application. Removing them as required leaves a freshly
  baselined CI database incomplete; the new compatibility check must reject it.
- `DatabaseMigrationIntegrationTest` explicitly requires both Flyway beans and
  their initializers inside the application context. It needs separation into
  privileged migration verification and unprivileged application verification,
  retaining the existing integrity/privilege assertions.
- `compose.yml` delivers development/test migration credentials to the workspace
  container and mounts the entire repository, including the ignored `.env` path.
  An environment-only launcher scrub would not establish a secret-file boundary.
  No secret values were inspected or printed in this checkpoint.

Required owner direction: authorize the narrowly scoped CI initialization and
credential-delivery adjustment needed to run central migration separately before
web tests, and isolate web process secrets from privileged test/setup processes.
Preserve fresh-database bootstrap, restricted identities, fixture/certificate
setup and independent CI guards; no test, history protection or gate may be waived.
Do not silently reinterpret the baseline-only command to run migrations or hide
privileged migration work inside ordinary web initialization.

Verification here is static source inspection only. No process/container boundary,
compatibility mechanism, privilege negative, authentication/billing regression or
migration execution result has been established. No Maven suite was run because
implementation stopped before code changes. No new independently verified security
finding is asserted; the observed secret co-residency is part of existing P07-02.
Production secret-delivery verification remains required after local remediation.

Modified file for this checkpoint: this canonical register only. Stage 02B is
incomplete; execution modes and credentials retain their existing behavior. No
workflow, application, SQL, migration, container or security-policy changes were
made. Stage 02C has not begun. Stop for owner review.

## Stage 02B implementation and verification — 2026-12-04

The owner's blocker-resolution authorization permits only necessary backend CI,
test initialization, Docker and secret-delivery changes. It supersedes the stop
condition recorded above. **P07-02 remains OPEN / High**, with local remediation
implemented and verification tracked below; no finding is closed by this entry.
Stage 02C and tenant provisioning remain disabled/unstarted.

### Execution and credential contracts

| Boundary | Before Stage 02B | Implemented Stage 02B behavior |
| --- | --- | --- |
| Ordinary web | Runtime and central migrator credentials; Flyway beans initialize at startup | Explicit HICH_EXECUTION_MODE=web; no production Flyway beans; Boot Flyway auto-configuration excluded; migration/provisioning environment rejected; runtime datasource plus boolean compatibility contract; Hibernate validate retained |
| Central migration | Ordinary web startup performs migrations | HICH_EXECUTION_MODE=central-migrate; standalone code with no Spring context/listener/workers; only selected restricted migrator credentials delivered by launcher/container; exact platform then billing locations; nonzero sanitized failure |
| Future provisioning | Placeholder role; no consumer | Explicit provision mode fails closed; no worker, issuer, tenant migration or capability implemented |
| Trusted tests/developer workspace | Both environments' setup credentials available | Explicit privileged test boundary, not claimed as a production sandbox; original Flyway test graph moved to test-only configuration |
| Restricted web container | No separate configured boundary | Separate uid 10001, read-only artifact-only mount, dropped capabilities/no-new-privileges, no workspace/.env/secret-file/Docker socket mount; only runtime/Redis credentials delivered |
| Migration command container | No separate configured boundary | On-demand same artifact, uid 10002, restricted filesystem/capabilities and selected migration environment, no runtime/Redis passwords or HTTP listener |

The two Compose profiles are command execution boundaries, not new microservices.
Use the existing built `Backend/target/erp-0.0.1-SNAPSHOT.jar`; no image was built
or downloaded here. The developer workspace remains trusted and retains setup
credentials. Its ignored `.env` permissions were restricted to 0600 locally;
its contents were not printed or modified. The restricted container never mounts it.
Production must supply its own reviewed secret-delivery and host-access controls.
The migration command retains CentralSchemaBootstrap's existing explicit database/
identity target map; no new production identity allowlist or administrator fallback
is introduced. Deployment-specific identities/grants require separate verification.

### Compatibility and integrity

Additive platform V38 and billing V25 establish owner-only compatibility evidence
and a narrow SECURITY DEFINER boolean function with fixed pg_catalog lookup path,
revoked PUBLIC execution and explicit runtime grants. No history SELECT or owner
authority is granted to web. The expected manifest hashes filenames/bytes of the
packaged approved migration resources; the stored history fingerprint detects
history changes after validation. This is migrator-owned compatibility evidence,
not a replacement for Flyway checksum validation or artifact signature verification.

The standalone command obtains a session advisory execution fence, validates the
restricted identity, withdraws previous attestations for both streams, applies and
validates each exact stream, rejects unresolved migration states, then publishes
both attestations in one transaction. Failure cannot publish new success; missing,
incompatible or altered evidence rejects web startup before Hibernate initialization.
The explicit V1 baseline command and every applied historical migration stay intact.
Normal web component scanning cannot instantiate migration datasources.

### CI and changed test semantics

Migration passwords no longer propagate through GITHUB_ENV. A 0600 temporary file
is available only to trusted setup/test steps and removed after the restricted
probe and in an always-run cleanup step. This file is not an isolation boundary
against the trusted runner account. The probe executes the packaged web as uid
65534, proves secret-file denial and reads that actual uid's process environment.
The launcher explicitly removes all non-allowlisted variables, since local sudo
policy was observed to preserve more variables than requested. Failure to inspect
the actual environment fails the probe; a denied /proc read is never a pass.

CI explicitly applies/attests both databases after unchanged V1 bootstrap and
before existing clean/generated certificate/full verification steps. The original
DatabaseMigrationIntegrationTest assertions are retained, with an explicit import
of the test-only privileged configuration. Its initializer/Hibernate ordering
assertions now verify that privileged test graph; ordinary web instead depends
on the compatibility gate and has no Flyway beans. New integration cases use
actual runtime/migrator logins for evidence integrity and role denial. No test is
removed, skipped or weakened. Independent Node assertions cover the new delivery
contract while preserving the original bootstrap, fixture and required full tests.

### Local verification ledger

- Standalone test-database migration: PASS, platform V38/billing V25 validated.
- Development V1-only schema initialization: PASS; 37 platform and 24 billing
  migrations applied using the restricted migrator, preserving V1 baseline.
  This is fresh central-schema evidence, not a new PostgreSQL server installation.
- Separate-uid packaged web process: PASS; compatible startup without Flyway;
  actual `.env`/sentinel secret reads denied; disabled/invalid/conflicting modes
  and migration without credentials fail; actual child environment contains no
  migration/provisioning/PGPASSWORD values; migration passwords absent from logs.
- Node guard suites: 81/81 PASS after workflow/launcher changes.
- Focused Java verification: original migration integrity 37/37, bootstrap 20/20
  and final execution-boundary 4/4 PASS (61 distinct cases across focused runs).
- Comprehensive `mvn -o -B -ntp verify`: BUILD SUCCESS; 598 tests, zero failures,
  errors or skips; 14 architecture tests retained; JaCoCo XML generated.
  Local duration 19:25. Existing 20-minute verify step and 25-minute job budgets
  remain unchanged; hosted timing/headroom still requires verification.
- Rebuilt JAR: standalone migration with selected migrator-only environment PASS;
  repeated execution validated both streams with zero new migrations and no HTTP.
  Final web probe PASS, including kernel UID 65534, missing/invalid/disabled/
  conflicting mode rejection, secret-file denial and actual child environment.
- Password-value scan of focused/full/artifact verification logs: PASS; no configured
  password values found. No secrets were emitted by that scan.
- Applied historical migrations, both original source reports and protected
  scanner/Maven provisioning files: no tracked changes, verified by read-only Git diff.
- `git diff --check`, local document links and original 17 criteria / ten OPEN
  findings consistency checks: PASS. All implementation changes remain unstaged.

An initial overlapping compile/package attempt caused test-compilation failure;
serial verification supersedes it. No application source was changed to mask that
failure. An initial probe incorrectly treated a denied /proc read as success;
that harness error was corrected and the fail-closed probe rerun successfully.

### Remaining acceptance and deployment gates

Hosted backend CI and clean service bootstrap have not run. Docker is unavailable
in this workspace: Compose mount/identity restrictions have static guard evidence,
not executed container evidence. Actual image/runtime secret delivery, lack of host
or daemon escalation access and production compatibility/restore procedures still
require owner/deployment verification. Keep P07-02 OPEN until sufficient reviewed
adversarial evidence exists. No new independent security finding is claimed.
All other findings and original criteria retain their OPEN/pending dispositions.

Runtime credentials still retain their existing reviewed central permissions and
shared tenant grants; changing tenant authority belongs to 02C. Redis ACL/session,
billing logic, frontend, scanner configuration, historical exceptions, Sonar scope,
exclusions, thresholds and protected Maven/tool provisioning are not changed.

### Operator execution and review inventory

Run commands from Backend in the trusted developer/setup boundary:

```bash
# Preserve the existing explicit V1 bootstrap procedure for fresh schemas first.
bash ../scripts/run-central-migrations.sh hich_erp
bash ../scripts/run-central-migrations.sh hich_erp_test
mvn -o -B -ntp verify
bash ../scripts/verify-execution-boundary.sh
```

The migration launcher whitelists the selected environment's DB connection and
migrator variables; it never forwards runtime/Redis credentials in the child
environment or command line. The trusted setup account still controls its runner
and files, which is why ordinary web runs under a different identity. The probe
requires existing sudo/runuser access and a built artifact; it installs nothing.
For artifact-only containers, use the separately selected `central-migration` or
`restricted-runtime` Compose profiles after building/verifying the JAR. Do not run
the web app inside the privileged workspace and call that an isolated deployment.
No production ingress/TLS configuration is supplied here.

Changed files for owner review:

- `.github/workflows/backend-ci.yml`: credential-file scope, standalone migration
  setup, privileged test harness, separate-uid runtime probe and guaranteed cleanup.
- `.github/scripts/devsecops-foundation.test.mjs`: retain bootstrap/full-test guards
  and independently assert the new secret-delivery/container contract.
- `Backend/src/main/java/com/saaserp/erp/ErpApplication.java`: explicit mode selection,
  fail-closed unsupported modes, no Boot Flyway auto-configuration, safe command failure.
- Remove `Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java`; preserve its
  bean graph/policies as test-only `Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java`.
- Add `Backend/src/main/java/com/saaserp/erp/config/CentralMigrations.java` and
  `SchemaCompatibilityConfig.java`: non-HTTP command and pre-Hibernate startup gate.
- `Backend/src/main/resources/application.properties`: remove migration credentials;
  retain Hibernate validation and disabled automatic Flyway execution.
- Add platform `V38__central_runtime_compatibility.sql` and billing
  `V25__central_runtime_compatibility.sql`; no historical migration edits.
- `Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java`:
  one explicit privileged-configuration import; all original assertions retained.
- Add `Backend/src/test/java/com/saaserp/erp/config/ExecutionBoundaryIntegrationTest.java`.
- Add `scripts/launch-restricted-web.sh`, `scripts/run-central-migrations.sh` and
  `scripts/verify-execution-boundary.sh`.
- `compose.yml`: on-demand artifact-only runtime/command boundaries; line endings
  normalized to LF so new lines pass the repository whitespace check.
- This canonical design/register: blocker history, current remediation, evidence,
  changed-file inventory, residual risks and hosted/production gates.

Ignored local `.env` permission change (0600) is not a tracked content change and
must never be staged. No credentials or generated build artifacts belong in Git.

### Stage 02B conditional-acceptance verification follow-up — 2026-12-04

Owner conditionally accepted the implementation and local regression evidence;
final acceptance still requires the outstanding container/deployment evidence.
This follow-up changes only this Stage 02B register entry. No rebuild, Maven run,
new dependency installation, application change or CI timeout change was performed.

**Exact execution blocker:** command lookup found no docker, podman, nerdctl or ctr.
Neither DOCKER_HOST nor DOCKER_CONTEXT is configured. No socket exists at
/var/run/docker.sock, /run/docker.sock, /run/podman/podman.sock,
/run/user/1000/docker.sock or /run/user/1000/podman/podman.sock.
Consequently the actual web/migration containers cannot be launched or inspected
from this workspace. No executed container-isolation or container-startup pass is
claimed. A trusted environment with an existing Docker daemon/client and the
verified artifact is required to complete these outstanding checks; no daemon
socket may be delivered to the web container.

| Outstanding verification | Evidence reused / inspected | Disposition |
| --- | --- | --- |
| Actual web/migration container execution | No available client, endpoint or socket | BLOCKED; not executed |
| Web container migration environment, secret files, privileged mounts and Docker socket denial | Compose explicitly selects runtime/Redis variables, uid 10001, artifact-only read-only mount, no env_file/workspace/socket mount; static guards previously passed | Container negative tests remain UNVERIFIED; static configuration is not proof of running-container state |
| Migration completion with no HTTP | Retained same-JAR migration log shows both streams validated and no HTTP startup; command constructs no Spring context | Local process evidence retained; actual container verification BLOCKED |
| Compatible web startup after migration | Retained /tmp/phase07-artifact-web.log records PASS for separate uid, startup, file denial, mode rejection and clean actual environment | Local process evidence retained; actual container verification BLOCKED |
| Actual restricted database identities | Retained 4/4 ExecutionBoundaryIntegrationTest and 37/37 DatabaseMigrationIntegrationTest results; probes use hich_runtime_test and hich_migrator_test logins directly; development initialization used hich_migrator_dev | Previous real PostgreSQL evidence retained; no superuser SET ROLE substitute; new container verification not performed |

**Deleted file:** Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java.
Its production @Configuration registered privileged Flyway data sources and migration
initializers during ordinary component scanning. Removing it from production is
necessary to prevent web startup from constructing/executing that privileged graph.
Its full bean graph is preserved in
Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java.
A read-only comparison against HEAD confirmed exact content preservation after
normalizing only the class name and the test-only annotation. The existing
DatabaseMigrationIntegrationTest explicitly imports it; all assertions remain.
The standalone production migration command replaces the old startup behavior.

**CI timeout inspection:** backend-ci.yml retains a 20-minute Maven verification
step and a 25-minute job timeout. Retained BUILD SUCCESS records 19:25 (1,165 seconds),
leaving 35 seconds, about 2.9%, against the 1,200-second step limit. If that duration
were reproduced, the job would have 5:35 for all other work, including setup,
migrations, probes and analysis. Its dependency preparation and Sonar analysis
have separate 3-minute and 8-minute caps; those caps are not measured runtimes.
No hosted run/timing evidence is available in this follow-up. Local timing does
not establish hosted timing: headroom is narrow and must be assessed against the
actual hosted critical path. No speculative timeout adjustment was made.

**Exact working-tree inventory:** independently compared Git status with the
expected 17 paths: seven modified, one deleted, nine untracked, none staged.
No .env, secret directory, private-key, certificate-store or generated build file
is included. The ignored local .env remains mode 0600; no contents were read or
changed in this follow-up.

- `.github/scripts/devsecops-foundation.test.mjs`
- `.github/workflows/backend-ci.yml`
- `Backend/src/main/java/com/saaserp/erp/ErpApplication.java`
- `Backend/src/main/java/com/saaserp/erp/config/CentralMigrations.java`
- `Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java`
- `Backend/src/main/java/com/saaserp/erp/config/SchemaCompatibilityConfig.java`
- `Backend/src/main/resources/application.properties`
- `Backend/src/main/resources/db/migration/billing/V25__central_runtime_compatibility.sql`
- `Backend/src/main/resources/db/migration/platform/V38__central_runtime_compatibility.sql`
- `Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java`
- `Backend/src/test/java/com/saaserp/erp/config/ExecutionBoundaryIntegrationTest.java`
- `Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java`
- `compose.yml`
- `docs/tenant/phase07-stage01-security-design.md`
- `scripts/launch-restricted-web.sh`
- `scripts/run-central-migrations.sh`
- `scripts/verify-execution-boundary.sh`

Existing 598/598 Java and 81/81 Node results are retained, not rerun or relabelled
as container evidence. P07-02 remains OPEN / High; Stage 02C has not begun.
Final local acceptance is still conditional on the missing actual container
verification or an explicit owner disposition. No Git mutations were performed.


## Stage 02B hosted migration recovery — 2026-12-04

Branch feat/tenant-provisioning, HEAD 5ab42d05af2616e8de75b7bb559ac398fac5b67f,
contains verified green main 3f12f1e. Main recovery remains complete; its source,
tests, workflows, scanners, provisioning and quality settings were not reopened.
P07-02 remains OPEN / High pending final owner acceptance and hosted evidence.
No Stage 02C work is included.

### Confirmed failure and narrow correction

The exact original failing hosted run is
https://github.com/Didula-NR10/SaasErp/actions/runs/47322780235 (0da2bb9).
Unchanged bootstrap scripts 00–04 run as administrator, set independent restricted
credentials, create migrator-owned central schemas and tenant fixtures, then the
explicit bootstrap records V1 BASELINE rows using each restricted migrator.
The next step sources its private migration file and invokes the unchanged
run-central-migrations.sh for hich_erp and hich_erp_test without HTTP.
Hosted logs show platform V2–V38 applied and 39 migrations validated, followed by
the sanitized process exit 1 before billing migration and compatibility publication.

A temporary compiled diagnostic probe on the existing isolated PostgreSQL 17
instance reproduced IllegalStateException at the old CentralMigrations.java:64
("Unverified migrations"). Flyway info contained a legitimate V1
BASELINE_IGNORED SQL entry, plus its explicit applied BASELINE marker. The old
blanket !isApplied() check rejected this expected resolved file even after Flyway
validation succeeded. Billing remained V24 with V25 pending. There was no SQL
exception at this rejection point. Privileged production diagnostics remain
suppressed; only exception classes, safe source frames, schema/version/state and
endpoint identity were reported. No credential value was printed.

CentralMigrations now recognizes only BASELINE_IGNORED at version 1 when the same
history contains the exact existing bootstrap contract: version-1 BASELINE,
baseline migration type, expected restricted migrator as installer, approved
CentralSchemaBootstrap.DESCRIPTION and null checksum. Successful legacy SQL-V1
histories remain accepted. Flyway migrate/validate, zero-pending checks and
rejection of every other unapplied state remain. Future/missing/checksum-invalid
histories still fail the preceding unchanged Flyway validation. No history repair,
validation bypass, broad ignored-state permission or administrator fallback was
introduced. Both-stream invalidation, the advisory execution fence and atomic
publication remain unchanged.

Four new CentralMigrationsTest cases verify approved baseline plus ignored V1,
legacy SQL V1, absent/incorrect marker metadata and all other unapplied states or
ignored versions. An initial fixture used Mockito's default numeric checksum;
it was corrected to Flyway's real null baseline checksum, without weakening the
production contract or assertions. The original 20 bootstrap and four actual
restricted-identity integration tests remain unchanged and pass.

### Reproduction, execution separation and integrated results

- Reused only saas2-sonar-verification-db at 172.18.0.6. The unique cluster marker,
  both database routes, all four actual restricted logins, group flags and forbidden
  cross-database access passed the complete existing isolation preflight.
- The existing isolated databases already had explicit V1 baselines and V37/V24
  history from main verification. Only additive Stage 02B V38/V25 migrations were
  applied. No database/container/volume was reset, recreated or removed; existing
  development/Phase 07 databases were not connected to or modified.
- The unchanged hosted migration launcher now exits 0 for both isolated databases:
  platform V38 and billing V25 validate and both compatibility attestations publish.
  Successful execution did not start Spring HTTP. Credentials/ownership/grants
  matched the restricted bootstrap contracts; no grants or credentials were altered.
- Focused verification: 28/28 PASS (4 new state tests, 20 existing bootstrap tests,
  4 existing execution-boundary integration tests), no failures/errors/skips.
- Exactly one clean integrated mvn -o -B -ntp verify after the existing certificate
  setup: BUILD SUCCESS, exit 0, 16:38. Independently summed XML: 72 suites,
  648 tests, zero failures, errors or skips. Main coverage-recovery tests retained.
- Unchanged verify-execution-boundary.sh: PASS using the actual UID 65534. Packaged
  web started with compatibility/Hibernate checks, no Flyway, no migration/
  provisioning/PGPASSWORD environment, privileged-file denial and clean logs.
  Invalid, disabled and conflicting modes rejected. A separate actual nobody probe
  also could not read the private isolated credential file. This is process-level
  evidence, not a new Docker-container execution claim.
- The newly built JAR was also executed separately for both databases with only
  the selected migrator environment: exit 0, validated/no pending migrations,
  attestation renewal succeeded and no HTTP startup. No runtime passwords were
  delivered to those migration children. The temporary database remains intact.
- Genuine JaCoCo XML: 841,600 bytes; 4,090 covered/340 missed lines (92.33%),
  2,054 covered/692 missed branches (74.80%). CentralMigrations: 55/55 lines,
  42/50 branches. These are local Java metrics, not hosted new-code coverage.
- Existing CI Node coverage command: 99/99 PASS, zero failures/skips. Its foundation
  entrypoint includes all archive/security guards. Genuine LCOV (52,161 bytes)
  copied byte-for-byte to the unchanged configured report path after clean.
- Pinned Gitleaks 8.30.1 full-history scan: 107 commits, zero findings, exit 0.
  All 34 fingerprints, 30 reviewed full-hash records and 48 proof objects preserved
  and verified by strict guards; proof-corruption rejection remains active.
- Private verification logs were compared against the four configured temporary
  database passwords: none contained those values. No secrets recorded here.

### Preservation and remaining external verification

Only CentralMigrations.java, new CentralMigrationsTest.java and this canonical
register changed. All existing applied migration files, bootstrap SQL, privileges,
execution launchers, workflows, Maven provisioning, Trivy, Gitleaks, SonarCloud
configuration/80% threshold, the 14 corrections and main coverage tests remain
unchanged. Phase 07 stash references and original audit documents are preserved.
No Git mutations or deployment occurred. Final git diff --check passed.

The isolated cluster was safely upgraded, not freshly provisioned. The exact
00–04 service-bootstrap sequence was inspected against the original hosted logs
and existing setup but was not rerun from an empty PostgreSQL service. Docker
runtime/admin secret delivery is unavailable inside this workspace; no socket,
extra privilege, destructive schema reset or weakened identity map was introduced
to force that test. The observed V1-baseline state reproduces the actual migration
failure, and the unchanged migration step succeeds locally after correction.
A wholly fresh service-bootstrap rerun and final success on GitHub Actions remain
external acceptance gates, not claimed local passes. Local timing does not prove
hosted timeout headroom; existing budgets remain unchanged.

Private sanitized diagnostics and logs are under /tmp/stage02b-recovery. Earlier
598/598 Java, 81/81 Node and owner-supplied external evidence remain historical
records; they are not relabelled as executions of this correction. P07-02 stays
OPEN / High. Stage 02C remains unstarted.


## Stage 02B hosted restricted-process verifier recovery — 2026-12-05

Branch feat/tenant-provisioning, HEAD b3a5f1. Hosted Backend CI run 47476158152
passed initialization, explicit V1 baselines, migration/attestation, certificates
and 648 tests, then exited 1 in the restricted-web verification step. Its always-run
secret cleanup passed. The successful CentralMigrations correction, migration
integrity and main recovery remain untouched; P07-02 stays OPEN / High.

### Confirmed script defect and reproduced failing command

The verifier computes its Java executable/PID pattern using the job's JAVA_HOME,
but omitted JAVA_HOME from sudo's explicit preserve list. The local sudo policy
retains JAVA_HOME even without that request, masking the defect. The captured
hosted job selects JDK 21 at /opt/hostedtoolcache/Java_Temurin-Hotspot_jdk/21.0.13-2/x64.
Its exact ubuntu-26.04 image is ubuntu26/20261129.15; published toolset configuration
selects default Java 25, and install-java-tools.sh writes the default JAVA_HOME
under /usr/lib/jvm into /etc/environment. Sudo/PAM can restore that value when the
job value is not explicitly preserved. The launcher then uses a different valid
Java executable from the one the verifier's pgrep pattern expects.

Primary sources: the original hosted run above; runner image
https://github.com/actions/runner-images/blob/ubuntu26/20261129.15/images/ubuntu/toolsets/toolset-2604.json
and images/ubuntu/scripts/build/install-java-tools.sh at the same tag; sudo's
https://github.com/sudo-project/sudo/blob/main/docs/sudoers.man.in describes PAM
values replacing variables not preserved from the invoking environment.

Before editing the repository script, a temporary copy with line-only ERR tracing
was executed using real sudo/runuser/nobody, a real JVM and a clearly identified
small Java process fixture. A test sudo adapter models only the published default
JDK replacement and otherwise delegates to real /usr/bin/sudo. The process starts,
but the original child_pid=$(sudo -n pgrep ... | head -1) assignment exits 1 because
its pattern names the selected JDK rather than the launched fallback path. This
was reproduced at temporary-copy line 65 (original line 64). The original cleanup
wait explains a delayed silent exit. The exact live hosted child path was not
logged; attribution of that same hosted command uses the published image and
matching reproduction, not a claimed live hosted trace. A separate missing-JDK
reproduction also fails before the expected application rejection marker.

### Minimal correction and diagnostic contract

Only scripts/verify-execution-boundary.sh changes executable behavior:

- Explicitly preserve JAVA_HOME alongside the existing closed variable list, so
  setup-java's selected JDK reaches the unchanged launcher and matches PID lookup.
  No broad preserve-env or new credential variable is introduced.
- Add fixed check IDs, line and exit status via ERR tracing, disable shell xtrace,
  and avoid printing private web logs. No command expansion, environment value or
  credential is printed. Explicit failures retain fixed safe messages.
- Fail closed if the real nobody identity cannot execute, traverse the selected
  JDK path or read the already-public staged artifact. Existing parent permissions
  are not relaxed. Stage directory/JAR permissions and 0600 private files remain.
- Retain all negative modes, readiness, exact UID, no-Flyway, actual /proc environment,
  privileged-file and credential-log assertions. Conflicting-mode rejection now
  also verifies the expected rejection marker and absence of HTTP. Cleanup still
  targets only the harness's own temporary process and stage directory.

No workflow or launch-restricted-web.sh change. Passing steps and their always-run
secret cleanup are unchanged. No application, grants, bootstrap/migrations, Maven
provisioning, scanner, coverage policy or authentication/billing change.

### Focused verification and limitations

- New .github/scripts/execution-boundary.test.mjs: 3/3 PASS, zero failures/skips.
  Tests use the actual verifier/unchanged launcher, real sudo and UID 65534, JDK
  compilation of an explicit process fixture, and actual /proc checks. They do not
  use an ERP substitute as evidence of database/authentication correctness.
- Hosted-style JDK fallback: full verifier mechanics PASS after the fix; the fixture
  sleeps 60 seconds but returns promptly after verifier shutdown, proving child
  termination. The original script failed the same reproduction at PID lookup.
- A synthetic inaccessible JDK parent (0700) fails at selected-jdk-access; no real
  JDK/file permissions were changed. A synthetic migration canary in the fixture's
  private web log fails at credential-log-denial and never appears in diagnostics.
- Existing CI guard entrypoints: 99/99 PASS; shell/Node syntax and diff checks PASS.
  All 34 fingerprints, 30 reviewed records and 48 historical proof objects remain
  unchanged and their existing integrity checks pass. Both stashes and protected
  audit sources remain intact.
- No Maven suite, backend rebuild, database reset, branch change or Git mutation.
  The hosted 648-test pass is retained as hosted evidence, not relabelled locally.
- Full ERP runtime rerun is blocked locally: the existing isolated hostname
  saas2-sonar-verification-db returns ENOTFOUND. Preflight correctly rejects before
  database execution. No bypass, original-database fallback, socket mount, new
  container or credential permission relaxation was used. Restoring that external
  service or rerunning GitHub Actions is needed for actual ERP startup acceptance.

Exactly three files: verifier script, new focused test and this canonical register.
Private captured hosted logs and reproduction details are under
/tmp/restricted-step-recovery. The focused confirmed defect is corrected; actual
hosted step success and restored-database ERP startup remain unverified. No Stage
02C work or remote issue/quality-gate changes occurred.


## Stage 02C — preflight; implementation and database verification pending

Owner authorized Stage 02C PostgreSQL authority separation. Read-only preflight
confirmed branch feat/tenant-provisioning at
20dfe3e7157ba0c17b1e1a04822d06b0e0f681a5 with an initially clean working tree.
GitHub check-runs for that exact SHA independently report completed/success for
Build and Test Backend, Lint and Build Frontend, Gitleaks Secret Scan and Trivy
Vulnerability Scan. This confirms the Stage 02B hosted baseline; it is not
Stage 02C acceptance or a new production/SonarCloud claim.

### Acceptance mapping and current authority

- A01; P07-AC-02/03/14: require actual tenant-specific logins, qualified cross-tenant
  read/write denial, role/ownership/default-ACL and capability abuse verification.
  Current bootstrap still defines central migrator/runtime identities, the shared
  hich_runtime group and the closed hich_provisioner placeholder. Test fixtures
  501/502 grant the same hich_runtime_test login SELECT on both routing probes.
  The unregistered TenantConnectionProvider also requires hich_runtime membership.
  These remain documented limitations, not evidence of credential-level isolation.
- A04/A05: require database execution quiescence and bounded whole-operation
  deadlines; central migration advisory locking does not prove tenant-job fencing.
- A06: require current server-established transaction authority and revocation
  fencing. Tenant-specific SQL credentials alone cannot establish application
  authorization. Customer provisioning and tenant persistence activation stay closed.
- A11: recovery assignments, independent approval and credential-key custody remain
  owner decisions. No recovery grants or capability activation were inferred.
- P07-AC-17: preserve existing migration checksums, Stage 02B process/JDK boundary,
  authentication/billing, main recovery and CI/scanner/coverage policy controls.

Canonical section “Credential and database privilege matrix” defines identity
categories and naming constraints (environment/database, full company UUID and
credential generation), but supplies no concrete tenant-role spelling or callable
issuer/finalization signatures. The preserved design source proposes a separate
provisioning-security migration stream and protected registry/generation/job
foundations; those interfaces are not implemented on this branch. Owner clarification
was requested before selecting concrete names/interfaces under the request's
instruction to use exact canonical contracts. No alternate architecture or arbitrary
SQL capability was introduced. This is a specification dependency, not a claim that
the accepted authority model needs redesign.

### Isolated database blocker and preservation

The existing isolated hostname saas2-sonar-verification-db returns ENOTFOUND from
this workspace. Its private temporary credential file remains nonempty, owned by
UID 1000 and mode 0600. No credentials were printed. The old Sonar verification
wrapper also pins an obsolete branch/HEAD and contains a prior-run marker guard;
it must not be invoked as a Stage 02C integration command or have its isolation
checks bypassed. Endpoint/cluster identity, actual catalog ACLs and real restricted
connections have not been verified in this preflight.

Owner action requested: restore the existing temporary container's workspace-network
reachability while preserving its independent volume. Do not substitute the existing
Phase 07 PostgreSQL endpoint. No database connections, DDL, migration commands,
container/volume changes or Maven verification were executed. Fresh bootstrap,
upgrade, real-identity positives/negatives and full integrated coverage acceptance
remain pending; prior artifacts are not relabelled as Stage 02C results.

All three stash references remain preserved without application or deletion:
56e385d0c360953d80128f9e90d400fdc662a3a5,
1685b8b2a1fb2347a60da981f993a785cfe2558d,
c5f1093ae0227569b674898dc4c7afd0549ffa7a.
Existing security guard entrypoints pass 99/99, failures 0, skips 0. Fingerprint
count is 34 and reviewed evidence count is 30. All 48 historical objects pass the
independently pinned archive checksum and individual Git object integrity checks.
Original audit/design sources remain unchanged. No application, bootstrap, migration,
workflow, scanner, provisioning, coverage policy or execution-verifier file changed.
All findings, including P07-01, remain OPEN. Stages 02D and later are not started.

Pinned Gitleaks 8.30.1 full-history scan using the existing CI flags completed
with exit code 0: 109 commits scanned, no leaks found. This is baseline scanner
evidence; it does not replace the pending PostgreSQL authority verification.


## Stage 02C — concrete authority contract decision (before implementation)

Owner explicitly authorized concrete names and signatures within the accepted
architecture. This supersedes the earlier contract-clarification dependency.
The endpoint now resolves to 172.18.0.5, but the preserved isolation pin remains
172.18.0.6. No writes are permitted until the owner confirms the restored endpoint
and the complete isolation probe passes. Administrator delivery/access must remain
exclusive to the existing temporary instance; no development endpoint fallback.

### Deterministic identities and authority boundaries

For the existing fixed databases hich_erp and hich_erp_test, environment codes are
d and t respectively. Lowercase company UUID hex is exactly 32 characters:
- owner: hich_<environment>_o_<uuidhex> (41 ASCII bytes), NOLOGIN;
- runtime generation: hich_<environment>_r_<uuidhex>_g<generation>;
- migration generation: hich_<environment>_m_<uuidhex>_g<generation>.
Generation is a positive signed bigint in canonical decimal form; generated names
are at most 62 ASCII bytes and use only lowercase letters, digits and underscore.
There is no caller-supplied role/schema/SQL identifier. Schema remains tenant_<uuidhex>.

Per environment, hich_security_owner_dev/test is NOLOGIN NOINHERIT CREATEROLE,
NOCREATEDB NOSUPERUSER NOREPLICATION NOBYPASSRLS. Its database CREATE and CONNECT
with grant option serve only the fixed capability. It owns no central schemas.
hich_security_migrator_dev/test is NOLOGIN and owns provisioning_security and its
protected request table. It is an administrator-controlled deployment identity,
not a web/consumer identity. hich_issuer_dev/test is NOLOGIN NOCREATEROLE and has
only database CONNECT, private-schema USAGE and the one preparation EXECUTE grant.
No application login is a member of any of these roles. Existing central roles,
bootstrap scripts 00–04, applied migrations and process boundaries remain unchanged.

### Private capability and lifecycle

New administrator-only script 05_configure_tenant_security.sql installs the private
schema and reviewed fixed capability in a transaction after existing initialization.
It refuses an existing schema/role collision rather than adopting unknown objects.
This is PostgreSQL authority bootstrap, analogous to existing role scripts; it does
not insert/edit Flyway history or run through the central migrator. Subsequent
changes require an independently reviewed forward-only private migration stream.

provisioning_security.prepare_tenant_authority(p_job uuid) RETURNS void is SECURITY
DEFINER, SET search_path = pg_catalog, pg_temp. Only the issuer has EXECUTE; PUBLIC
and central runtime have neither private schema access nor execution grants.
Targets derive exclusively from the private authority_requests row keyed by job UUID,
insertable only by the controlled security migrator/DBA. It contains company UUID,
positive generation, expiration, and PREPARED/CLOSED state. This is dormant DDL
approval metadata, not a second billing event queue or proof of paid entitlement.
The issuer cannot create, modify or select these requests or select tenant targets.
Preparation never claims billing work, acknowledges readiness or activates credentials.
Future protected job/lease/entitlement binding must be reviewed before activation.

Preparation is an atomic first-tenant operation: lock its protected request, reject
expired/used requests and pre-existing role/schema names, create owner/runtime/
migration roles with no password and NOLOGIN, create owner-owned schema, revoke
PUBLIC/default function/type privileges globally and in that schema for the owner,
and grant migration SET only to its own owner (INHERIT FALSE, ADMIN FALSE). Runtime
has no memberships, ownership or DDL; only CONNECT and own schema USAGE, with no
business DML until the approved manifest activation contract exists. No broad
hich_runtime membership or central table/schema grants are added. Other-database
PUBLIC authority must reject preparation rather than silently widening scope.

PostgreSQL 17 grants a non-superuser creator ADMIN OPTION automatically. The
capability owner retains explicitly audited ADMIN TRUE/INHERIT FALSE memberships
on only the roles it creates. Its automatic grant remains ADMIN TRUE, SET FALSE,
INHERIT FALSE and is attributed to bootstrap superuser OID 10; the creator cannot
rewrite that grant. A separate creator-attributed ADMIN FALSE, INHERIT TRUE, SET
TRUE grant is transiently required for owner-only schema/GRANT/default ACL work:
PostgreSQL 17 checks inherited ownership for those operations. The function removes
its own transient grant explicitly with GRANTED BY current_user before final
validation; it never attempts to remove the bootstrap-superuser ADMIN grant.
No tenant SET/INHERIT grant to the capability owner remains on completion. The
capability fixes createrole_self_grant to empty, rejects other grantors/options,
and grants migration SET to its own owner with ADMIN/INHERIT FALSE. Request table
access is SELECT plus UPDATE(state), not permission to alter tenant/job targets. This privileged NOLOGIN
owner remains an administrative compromise boundary; no issuer/web membership
or unrestricted SECURITY DEFINER endpoint makes it directly assumable. Explicit
post-creation membership and privilege assertions must reject ambient escalation.

Role activation, password/SCRAM delivery, rotation, revocation/session quiescence,
manifest grants and connection pools are Stage 02D dependencies, not enabled here.
There is deliberately no generic GRANT, ALTER ROLE, DROP, SQL executor or recovery
capability. Existing fixture grants are preserved as legacy routing tests, not
misrepresented as tenant-credential isolation. P07-01 and related findings stay OPEN;
A04/A05/A06/A11 end-to-end evidence and production activation remain outstanding.

PostgreSQL 17 semantics reviewed against official CREATE ROLE, GRANT and CREATE
FUNCTION documentation: https://www.postgresql.org/docs/17/sql-createrole.html,
https://www.postgresql.org/docs/17/sql-grant.html,
https://www.postgresql.org/docs/17/sql-createfunction.html.


### Stage 02C implementation checkpoint — database execution still pending

Five repository paths currently comprise the scoped change: this canonical register,
infrastructure/postgres/05_configure_tenant_security.sql,
infrastructure/postgres/tenant_security_capabilities.sql,
infrastructure/postgres/tests/verify_tenant_authority.sh, and
.github/scripts/tenant-authority.test.mjs. Existing bootstrap 00–04, all applied
migrations, application code, workflows and main recovery guards remain unchanged.
The capability helper signature is provisioning_security.tenant_role_name(uuid,
text,bigint) RETURNS name, SECURITY INVOKER; only its owning capability identity can
invoke it. Preparation is the sole SECURITY DEFINER operation and the only issuer
execution grant. Private request ownership/role memberships, routine grants,
object collisions and effective database/schema privileges are checked explicitly.

| Authority | Before | Implemented contract (not yet database-verified) |
| --- | --- | --- |
| Central API | Shared hich_runtime membership; legacy fixture A/B SELECT | Existing behavior preserved; no new tenant or private capability grants |
| Tenant runtime | No dedicated identities | Deterministic generation role; NOLOGIN, no password/membership/ownership; CONNECT and own schema USAGE only |
| Tenant migration | No job-specific identities | Separate dormant generation role; SET only its own owner; no ADMIN or inheritance |
| Tenant owner | Fixtures owned by central migrator | New tenant schema owned by dedicated NOLOGIN role; default table/sequence/function/type privileges closed |
| Issuer | Closed provisioning placeholder only | Separate dormant issuer with fixed job-only capability; no target-table read/write, raw CREATEROLE or SQL input |
| Private administration | No private capability schema | Separate NOLOGIN schema migrator and NOLOGIN capability owner; no web/consumer memberships |

The SQL uses a transient INHERIT/SET owner grant for schema/GRANT/default-ACL work,
then removes only its own grant. PostgreSQL 17's creator ADMIN membership attributed
to bootstrap superuser OID 10 remains explicitly audited, with INHERIT/SET FALSE.
Official PostgreSQL 17 aclchk.c confirms ALTER DEFAULT PRIVILEGES uses inherited
ownership (has_privs_of_role); SET permission alone is insufficient. Runtime grants
are an explicit empty manifest at this stage; the regression harness grants only
its own newly created test business table/sequence, through actual migration logins.

#### Infrastructure recovery evidence and owner execution boundary

Owner confirmed the restored temporary address 172.18.0.5 and approved changing
only the private temporary endpoint pin. Agent applied that exact pin replacement;
all original preflight assertions remain unchanged. The original probe then failed
at its first connection (Preflight.java line 22), SQLState 08001. A separate agent
TCP probe confirmed ECONNREFUSED. No database write was attempted.

Owner-supplied Windows inspection reports: container running, PostgreSQL stopped,
existing PGDATA owned by postgres, missing /run/recovery/admin-password, and the
original startup shell waiting for that tmpfs file. The original setup script uses
an independent labelled volume plus a tmpfs password file and wait loop; a restart
can lose tmpfs contents while retaining the initialized database volume.

Prepared owner-only /tmp/stage02c-verification/Restore-IsolatedPostgres.ps1 checks
container/volume/run labels and approved pins, requires existing PG_VERSION 17 and
pg_control, then restores an atomic private startup-gate token. That token does
NOT recover/reset the stored SQL administrator password. The official image's
existing-cluster branch skips initialization, so stored database credentials and
grants are preserved. Administrator access is checked through the container's
existing Unix-socket policy as OS postgres; no pg_hba change, trust enablement,
password reset, container recreation or volume replacement is performed. Recovery
must finish with the complete original workspace isolation preflight before DDL.

Prepared owner-only Bootstrap-Stage02C.ps1 copies hash-checked code only, keeps
administrator access inside the container, requires platform V38/billing V25 and
absent private schema, applies the one-time authority bootstrap to the two existing
isolated databases, and runs the real-connection psql harness. It does not rerun
00–04 on populated databases. These PowerShell scripts have not been executed by
the agent; no owner execution result is claimed at this checkpoint.

The container harness covers real issuer/migration/runtime logins, replay/unknown/
expired/unbounded request denial, qualified A-to-B reads/writes and reverse reads,
search_path bypass, SET ROLE/GRANT/role/schema/table/TEMP creation denial,
ownership/TRUNCATE/history/private capability denial, default table/sequence/
function/type ACLs, exact ownership and legitimate table CRUD/sequence access.
It snapshots central histories and disables only its own fixture logins in EXIT
cleanup, without dropping schemas, tables or other data. Those PostgreSQL tests
are prepared, not passed. Administrator credentials never enter the workspace.

#### Agent-executed verification and remaining gates

- Existing guard entrypoints: 99/99 PASS. Four new authority guards: 4/4 PASS,
  including final focused verification after the ownership correction. Combined
  guard invocation also passed 103/103 with zero failures/skips; later changes
  were confined to new authority files and rechecked with the four focused guards.
- Shell syntax PASS. Pinned Gitleaks 8.30.1 scan of new PostgreSQL working files:
  exit 0, no leaks. The existing same-HEAD full-history evidence remains exit 0,
  109 commits, no leaks; no redundant identical history scan was needed.
- All 34 fingerprints, 30 evidence records and 48 independently verified historical
  objects remain unchanged. Protected source paths compare identical to HEAD;
  all three stashes remain preserved. git diff --check PASS.
- Existing JaCoCo XML (841600 bytes) and frontend LCOV (52161 bytes) remain present;
  neither is presented as new Stage 02C integrated coverage evidence.
- Fresh full-cluster initialization, upgrade-path execution, actual identity tests,
  the one complete Maven verification and new coverage acceptance remain pending
  restored isolation and owner container bootstrap execution. No Maven run occurred.

This is not final Stage 02C acceptance, hosted verification or production approval.
Customer provisioning remains disabled. A04/A05/A06/A11 end-to-end enforcement,
credential delivery/revocation/session quiescence and connection management depend
on later approved packages. All original findings remain OPEN, including P07-01.


### Stage 02C isolation restored — agent-executed preflight PASS

Owner supplied PASS results for startup-gate restoration, PostgreSQL readiness,
and original cluster identity / existing administrator socket access. These are
owner-executed Docker results. No further recovery or database recreation was used.

Agent independently compiled the unchanged original Preflight.java with the verified
Java 21.0.13.1 executable into private mode-0700 directory
/tmp/stage02c-verification/isolation-classes. Verified Preflight.class is nonempty,
javap exposes its main method, and the explicit runtime classpath includes both
that directory and the cached PostgreSQL 42.7.14 driver containing Driver.class.
The complete original probe then exited 0: all four runtime/migrator logins passed
against the original sonar cluster marker at approved endpoint 172.18.0.5; both
restricted NOLOGIN group checks passed and all twelve forbidden cross-database
connections were denied. This supersedes the previous unavailable-endpoint and
Java-launch blockers. Every original assertion remains unchanged.

A trailing carriage return in the main-class argument reproduced the reported
ClassNotFoundException without database execution. Temporary PowerShell workspace
stdin helpers now normalize CRLF, and future bootstrap invokes the exact locally
verified run-isolation-preflight.sh rather than duplicating Java invocation logic.
No repository CI/JDK provisioning or security configuration changed for this fix.

Agent read-only catalog inspection confirmed both isolated databases at platform
V38 / billing V25, all migration success flags true, platform/billing owned by the
appropriate hich_migrator_dev/test, no provisioning_security schema and no private
security roles installed. Existing development PostgreSQL was never targeted.

Remaining execution dependency: owner-only administrator bootstrap inside the
isolated container, as previously selected to avoid admin credential delivery into
the workspace. Linux has no Docker client/socket and all four delivered identities
remain NOCREATEROLE. Owner was supplied the corrected container-local bootstrap
and real-identity regression sequence. This is an administrator execution boundary,
not a further design approval. No agent-side privilege bypass was attempted.
The one complete integrated Maven runner is prepared but has not started; it is
gated on successful authority database verification. No new acceptance claim or
finding closure is made by this checkpoint.


## Stage 02C — final local verification and owner acceptance handoff

Status: dormant PostgreSQL authority foundations implemented and locally verified;
final owner acceptance and subsequent hosted verification remain separate gates.
This final checkpoint supersedes earlier pending local test/tooling statuses above.
All ten original findings retain their severities and remain OPEN. In particular,
P07-01 remains OPEN / High: legacy shared routing fixtures and the unregistered
shared-runtime provider are preserved, not represented as a completed per-tenant
application connection boundary. Stage 02D has not begun; customer provisioning
and credential activation remain disabled.

### Executed evidence and provenance

Owner explicitly reported successful isolated private-authority bootstrap and all
real-identity security regressions. This is owner-executed Docker/psql evidence,
not an agent claim of Docker execution. The private schema/roles were absent before
installation in both isolated databases; the new one-time bootstrap therefore
received fresh authority initialization coverage while upgrading the existing
Stage 02B platform V38 / billing V25 databases non-destructively. The owner harness
also checked unchanged central history fingerprints before/after its operations.

The full fresh-cluster 00–04 initialization sequence was not rerun on populated
isolated databases. Its exact unchanged scripts retain the verified green hosted
20dfe3e baseline; new authority installation/upgrade evidence is the owner-run 05
bootstrap. No new full hosted initialization/quality-gate result is claimed.

Agent independently verified before and after integrated tests, using real restricted
connections and read-only catalogs: installed SECURITY DEFINER source exactly
matches the reviewed file; private schema/function ownership, trusted search_path,
createrole_self_grant, dormant private/fixture roles, no incoming private-role
memberships and no residual capability-owner SET/INHERIT grants are correct.
Actual central runtime calls to the private capability fail with SQLState 42501
in both environments. The complete original isolation probe passes all four logins,
both restricted group-role checks, original marker/address checks and all twelve
forbidden connections. Final histories remain successful at V38 / V25, with their
original designated central migrator owners.

One complete agent-executed Maven checkpoint: mvn -o -B -ntp verify, after the
existing clean/generated-authenticator-resource sequence, BUILD SUCCESS in 11:14.
Surefire XML: 72 suites, 648 tests, failures 0, errors 0, skipped 0. This includes
14 architecture tests, 133 shared-tenant tests, 185 platform-identity tests,
109 billing tests and 4 execution-boundary integration tests. These are selected
suite categories, not an additional test total. No repeated complete Maven run.

JaCoCo XML verified complete: LINE 4088 covered / 4430 total (92.28%); BRANCH
2053 / 2746 (74.76%). Fresh guard-generated frontend LCOV has five mapped source
records: 461 / 489 lines (94.27%), 136 / 140 branches (97.14%). Required email,
HR storage, role storage and account-protection mappings are present. The actual
fresh LCOV was copied byte-for-byte to the existing CI report path; no report
values were edited. LCOV SHA256:
c2a7a07245d3a78780c235a3a085c9b8dc6f86e928b785d89c8acfb58183ac9d.
These local full-report metrics do not establish hosted SonarCloud new-code coverage.

Security/frontend guards: 103 tests, PASS 103, failures/errors/skips 0 (existing
99 plus four new authority guards). Pinned Gitleaks 8.30.1 full-history CI command:
exit 0, 109 commits scanned, no findings. Binary SHA256 matches the independently
pinned 88f91962aa2f93ac6ab281d553b9e125f5197bbbce38f9f2437f7299c32e5509.
All 34 approved fingerprints and 30 reviewed records remain byte-for-byte unchanged;
all 48 historical proof objects pass the pinned archive and individual object
checks. No exceptions, rule changes, broad allowlists or suppressions were added.

### Acceptance requirement disposition

| Requirement | Stage 02C evidence / remaining boundary |
| --- | --- |
| A01; AC-02/03 | PASS for new foundations: real A/B qualified read/write and search_path denial; SET ROLE, role/GRANT/schema/table/TEMP/ownership/TRUNCATE/history/private function denial; own migration/runtime operations, exact ownership and table/sequence/function/type defaults verified. Creator ADMIN provenance and transient-grant removal audited. |
| AC-01 | Deterministic database/environment plus full immutable UUID and positive generation; bounded 62-byte role identifiers, fixed schema names and protected-job-only target derivation. No browser role/schema or arbitrary SQL parameter. |
| A04 | Row NOWAIT and immediate transaction advisory-lock admission, atomic DDL and closed request replay are present. Replacement-worker/session quiescence and ambiguous-commit reconciliation remain activation gates for later approved work. |
| A05 | Nonzero whole-statement server timeout must fit the protected request deadline and existing 45-second ceiling; expired/unbounded requests reject. Full worker/network/lock-duration adversarial measurements remain pending; lease was not extended. |
| A06; AC-04 | Existing authentication/billing regressions PASS. No customer grants, readiness acknowledgement or client-side authorization was introduced. Current-authority/entitlement/commit fencing must be proven before future activation; dormant DDL approval metadata is not payment authority. |
| AC-14 | Actual new credential/schema boundaries and original cross-database denials PASS; connection-pool/credential lifecycle and Redis guarantees remain later-package work. |
| A11 | No human recovery assignment, independent approval policy or key-custody permission was inferred. Those capabilities stay closed. |
| AC-17 | 648 Java / 103 guard tests PASS; coverage artifacts verified; protected code, applied migrations, scanner/CI/quality policies and historical proof integrity preserved. |

### Scope, preservation and remaining gates

Exactly five changed repository paths:
- .github/scripts/tenant-authority.test.mjs
- docs/tenant/phase07-stage01-security-design.md
- infrastructure/postgres/05_configure_tenant_security.sql
- infrastructure/postgres/tenant_security_capabilities.sql
- infrastructure/postgres/tests/verify_tenant_authority.sh

All existing application/authentication/billing/main-recovery source and tests,
applied migrations and Flyway checksums, bootstrap 00–04/shared configuration,
workflows, Trivy, Maven provisioning, SonarCloud thresholds/scope/exclusions,
coverage policy and Stage 02B verifier/selected-JDK correction are unchanged.
Original register content is retained as an exact prefix; both preserved source
reports remain unchanged. All three stashes remain untouched. No Git mutation.

git diff --check PASS. All database execution was confined to the independently
attested temporary instance; neither the existing development PostgreSQL endpoint
nor its volumes were targeted. No container/volume recreation, Flyway clean/repair,
history modification, credential disclosure or development-data reset occurred.
The authority installer fails on existing security objects; future private-schema
upgrades need a separately reviewed forward-only mechanism, not rerunning 05.

No blocking local regression remains for these dormant foundations. Final owner
acceptance, hosted fresh-initialization/quality checks and eventual production
bootstrap/secret delivery remain external gates. Stage 02D credential activation,
rotation/revocation/session quiescence and bounded per-tenant pools, later billing/
transaction fences and independent Stage 02J adversarial acceptance remain required.
No production/customer tenant activation or finding closure is authorized here.

Detailed private local artifacts are under /tmp/stage02c-verification; generated
Maven/coverage reports remain build artifacts and are excluded from Git commands.

## Stage 02D — concrete implementation contract (before implementation)

Owner authorized credentials and bounded connection management only. Branch
feat/tenant-provisioning, initial HEAD 2afc829, initially clean; three stashes retained.
Original complete isolated PostgreSQL preflight passes. Stage 02C source/authority
contracts and existing applied SQL are immutable inputs to this package.

Credential envelopes use JCE AES-256-GCM (96-bit nonce, 128-bit tag), with versioned
purpose-scoped key-service interfaces. AAD binds format version, database, full
company UUID, derived login, RUNTIME/MIGRATION purpose, generation, expiry and key
version. Key providers must keep runtime/migration and database key domains separate;
web receives only a runtime-purpose provider. Durable nonce allocation must precede
encryption and never reset with key reuse. Restores require key-version fencing and
operator recovery; no in-memory random-only uniqueness or fallback key is accepted.
Generate 32 random bytes; use supported pgjdbc PasswordUtil SCRAM encoding, not
custom password hashing. Plaintext/keys/verifiers/nonce/ciphertext containers have
redacted diagnostics and defensive copies; short-lived plaintext is wiped on close.
Missing/revoked/expired/context-mismatched data fails with fixed sanitized errors.
Production key custody/restore decisions remain A11 gates; no production key is
created, delivered or embedded by this implementation.

New tenant pool management remains unregistered until later admission gates.
Verified server-side authority must precede selection, not just TenantContext presence.
The existing legacy provider/fixtures remain regression controls; a separate runtime-
purpose provider implements the new generation-aware Hibernate contract, with no
shared credential fallback. Existing central authentication/billing routes stay intact.
Limits are exactly the provisional design ceilings: 24 physical tenant connections,
25 live/draining generations, 2 physical/company across generations, max 2/pool,
minimum idle 0, bounded queue 64 and total admission deadline 2 seconds. Global
admission must use a deployment coordinator, including active/draining/creating
sessions. Reservations are not silently reclaimed on TTL/connection loss before
confirmed physical closure; orphan capacity fails closed for controlled recovery.
Central/provisioning/control budgets remain 8/4/2, plus maintenance/headroom 12
and PostgreSQL reserved capacity. Incompatible capacity/topology must reject before
customer activation. Existing central Hikari maximum 10 conflicts with the proposed
8; the required central limit correction will be isolated and tested.

Rotation permits only one active and one draining generation/company. New borrowing
of stale/revoked generations rejects; eviction is idle-only, active work drains,
and no capacity is recycled before physical close confirmation. Revocation includes
database NOLOGIN/grant revocation/session quiescence through a privileged capability;
web never receives that authority or migration credentials. Current-authority commit
fencing, billing readiness and customer activation remain later-stage gates and must
not be inferred from a pool lease or database password. No Stage 02E work is authorized.

### Stage 02D implementation checkpoint — verification in progress

The new code is deliberately dormant: no Spring bean or tenant persistence-unit
registration, customer readiness acknowledgement, HTTP provisioning endpoint or
Stage 02E worker is enabled. `TenantOperationFence` is mandatory and has no
permissive production implementation. Its future trusted adapter must capture the
current authenticated principal before dispatch and hold the reviewed membership,
permission, MFA/assurance, entitlement and transaction-commit fence across the
lease. Thread-local tenant identity alone cannot authorize a borrow. The existing
central application, authentication, billing and legacy regression provider remain
unchanged apart from the required central Hikari ceiling of eight.

The encrypted envelope contains binding metadata, key version, 12-byte nonce and
authenticated ciphertext only. Runtime envelope reads use a narrow central
capability; migration envelopes remain in the private authority schema. Runtime
key authority cannot allocate migration nonces or open migration envelopes.
`JdbcCredentialKeys` requires an already registered durable counter, autocommit,
an idle PostgreSQL transaction and enabled fsync/synchronous commit. Missing or
exhausted counters fail closed. Operators must never restore/reuse a counter with
the same key: fence the old version and install distinct key material first.
Production key custody, backup, restore and independent recovery approvals remain
A11 gates. Test keys are separate random files under a private temporary directory,
not a production key-delivery implementation.

The additive lifecycle installer is `06_configure_credential_lifecycle.sql`;
Stage 02C installer/functions are not edited or rerun on the existing cluster.
New private functions have these exact signatures:

- `provisioning_security.manage_tenant_credential(uuid,text,text,text,bytea,bytea)`
  with closed actions STAGE, ACTIVATE, DISABLE and QUIESCE.
- `provisioning_security.credential_job_binding(uuid)` and
  `provisioning_security.credential_job_state(uuid)` return protected metadata.
- `provisioning_security.load_migration_credential(uuid)` is issuer-only.

Targets derive from protected job UUIDs, not caller-selected role/schema names.
The capability owner receives schema USAGE and narrow access to the new runtime
envelope table, never broad central table grants. Only the issuer can execute the
private capabilities. Activation defaults to denied. Runtime data grants are an
explicit protected ordinary-table/sequence manifest, excluding migration history.
Stage 02C owner/role naming, SET-only migration authority, creator ADMIN provenance,
secure search paths and removal of temporary self-grants remain enforced.

The Java privileged control accepts only bounded authenticated transports. Its
default requires PostgreSQL TLS `verify-full`; isolated tests explicitly inject a
pinned cluster/address transport. It validates exact job/envelope metadata before
sending a SCRAM verifier. STAGE/ACTIVATE require at least 20 seconds remaining of
the protected maximum 45-second job deadline. Each operation is bounded to 15
seconds, including disable plus quiesce. DISABLE commits NOLOGIN/PASSWORD NULL and
REVOKING first. QUIESCE rejects the same top-level transaction, terminates actual
role sessions, verifies none remain, revokes connection/data/schema/gateway and
migration-owner grants, then records REVOKED. An ambiguous failure requires state
reconciliation; callers must not infer a successful revocation from a timeout.

New tenant Hikari pools retain only the encrypted envelope, decrypt immediately
before physical authentication, validate actual database/role/effective privilege
state, bind the server-derived backend PID, and reset PostgreSQL session state on
acquisition and release. Every borrow authenticates the current envelope and
revalidates both current authority and generation state. Cached lease validation
compares the complete stored envelope, not only its generation metadata. Retired
pools admit no new work. Existing draining work releases normally while its trusted
fence remains current; revocation additionally terminates the actual sessions.
Key revocation, expired/tampered/substituted envelopes and unavailable metadata
fail closed. Plaintext unavoidable inside pgjdbc/JVM immutable objects is a memory
threat boundary, not a promise of complete JVM memory erasure.

Deployment admission is durable in platform V39, with a narrow `tenant_admission`
schema exposing only `bind_runtime_connection(uuid)` to an activated runtime role.
There is no tenant access to platform, billing or the private schema. Backend PID
and session user are obtained server-side. Deployment instance claims enforce
aggregate central/worker/control ceilings 8/4/2 and PostgreSQL capacity for 38 plus
12 maintenance/headroom connections in addition to reserved server connections.
Physical reservations include creating/active/draining sessions: 24 deployment-
wide, two/company across generations; generation budget is 25 live/draining pairs,
with at most two generations/company. Admission queue is 64 and caller deadline
is two seconds. Pool creation is single-flight; eviction is idle-only. Separate
processes must use the same coordinator database, never local counters alone.
Control pool checkout is at most two seconds, maximum two/minimum idle zero.

No claim expires on a TTL. Capacity is reused only after confirmed server-side
quiescence. A crashed process, failed unbound connection or ambiguous closure may
retain capacity and reduce availability; no unreviewed automatic recovery API is
exposed. Controlled orphan-claim recovery and replica/topology budgeting remain
explicit production gates. Tenant Hibernate metadata acquisition fails closed
until a separately reviewed catalog-only adapter exists. Neither gate changes
central persistence or permits a shared unrestricted tenant fallback.

### Stage 02D acceptance traceability

| Criterion | Implemented boundary / retained acceptance dependency |
| --- | --- |
| P07-AC-01 | Full immutable company UUID and server-verified context precede pool selection; no client-selected role/schema authority. |
| P07-AC-02 | Tenant-restricted authentication and effective privilege validation; actual qualified SQL and routing regressions PASS. |
| P07-AC-03 | Runtime has no role control, owner membership, schema CREATE, history grants or private capability execution. Existing 02C negatives retained. |
| P07-AC-04 | Existing payment/authentication boundaries retained; no payment/customer activation authority is implemented here. |
| P07-AC-05 | Pool creation is single-flight; company/product provisioning idempotency remains a later-stage requirement. |
| P07-AC-06 | Missing, inactive, expired, substituted and incompatible credential/generation state fails closed; no shared fallback. |
| P07-AC-07 | Existing explicit migration locations retained; only additive central V39 introduced. Tenant migration execution remains dormant. |
| P07-AC-08 | Existing applied migration bytes retained; nonce restore fencing and ambiguous-state reconciliation documented. Full crash/recovery acceptance remains open. |
| P07-AC-09 | Protected lifecycle job/statement deadlines and committed disable/quiesce split; complete provisioning lease/recovery remains later work. |
| P07-AC-10 | Mandatory current-authority fence SPI, generation/envelope checks and rotation/revocation protocol; full eligibility/commit adapter remains gated. |
| P07-AC-11 | No initial subscription interval or readiness acknowledgement changed; later activation acceptance remains required. |
| P07-AC-12 | Billing semantics/data-retention implementation unchanged; credential revocation does not delete company data. |
| P07-AC-13 | Host/origin/proxy implementation unchanged; endpoint and tenant identity checks do not replace those later adversarial tests. |
| P07-AC-14 | Separate tenant-role pools, session reset and deployment-wide physical admission; all twelve PostgreSQL regressions PASS; Redis implementation unchanged and existing regressions retained. |
| P07-AC-15 | Fixed sanitized errors and redacted secret containers; no secret API/logging path added. Existing security evidence retained. |
| P07-AC-16 | Explicit global generation/physical/queue/budget limits and deadlines; separate-JVM, exhaustion and bounded 100-user regressions PASS. Capacity/SLO certification remains open. |
| P07-AC-17 | Focused tests, guards, pinned scan and immutable historical evidence checks recorded below; integrated verification pending. |

P07-01 through P07-10 remain OPEN at their original severities. Stage 02D does not
close A04/A05/A06/A11 end-to-end acceptance, 02J independent adversarial verification,
hosted checks or production activation. No finding closure or production readiness
is inferred from these dormant contracts.

### Stage 02D verification status

Agent-executed: original complete isolation preflight PASS; actual central forward
migration and attestation PASS on both preserved isolated databases, platform V39 /
billing V25. V39 is now applied and immutable; any required SQL migration correction
must be forward-only. The original endpoint, cluster marker, central credentials
and cross-database permission denials were rechecked before writes. Existing
application/development PostgreSQL endpoints and persistent volumes were not used.

Focused Java regressions: 25 passed, zero failures/errors/skips before the final
bounded-repository constructor check; focused PostgreSQL tests and the one complete
integrated Maven verification have not run yet. Security/frontend guards, including
fresh genuine LCOV generation: 111 passed, zero failures/skips. Pinned Gitleaks
8.30.1: full-history exit 0, 110 commits, zero findings; changed-source scan exit 0,
zero findings. All 34 fingerprints, 30 reviewed records and 48 historical proof
objects remain unchanged and verified. Existing Stage 02B verifier, Stage 02C source
pins, all applied old migrations, scanner/Sonar/Trivy/Maven provisioning policies
and all three stashes are retained. `git diff --check` passes.

Owner-only administrator setup created the new isolated admission schemas. A
concurrent Maven recompile temporarily replaced `target/classes` during probe
compilation; the agent corrected the temporary tooling by using a stable private
compiled snapshot, then applied and attested V39/V25 successfully. The owner resume
sequence installs only the remaining private lifecycle/test fixture objects; it
refuses repeated schema creation/key generation and validates the original cluster,
volume, endpoint, versions and absence of the new lifecycle tables first.
Administrator credentials remain inside PostgreSQL. Restricted fixture delivery is
still pending; no database regression or full-stage acceptance is claimed.

Necessary CI changes are limited to fresh Stage 02C/02D private authority/test-fixture
installation after central migration, process-scoped private test-fixture input for
the existing Maven command, cleanup of those new temporary secrets, and adding the
existing/new authority guard entrypoints to genuine coverage collection. Shared
fresh bootstrap creates the narrow admission schema needed before V39. Maven
provisioning, Maven command/step/job timeouts, scanner/quality policies, coverage
thresholds, application authentication/billing and applied migrations are unchanged.

### Stage 02D historical external execution blocker — superseded

The owner reports that Resume-Stage02D.ps1 returned to the PowerShell prompt
without PASS/FAIL output. Read-only agent catalog checks confirm both isolated
databases have V39/V25, but neither has credential_jobs; the test-control role,
all 12 new fixture schemas and the private control.properties file are absent.
No owner preflight process is running, and Preflight.class has not been refreshed
since the earlier successful migration preflight. This is an incomplete external
administrator installation, not a failed tenant regression or database readiness
check. The precise Windows execution cause remains unverified: the host script
copy, PowerShell process state/error records and Docker Desktop execution are not
accessible from this workspace. No speculative bootstrap retry or SQL correction
is justified. The downloaded non-secret script must be inspected before resuming.

Latest affected authority tests PASS 7/7 after enforcing the bounded repository
datasource; unique credential/pool unit coverage remains 25 passing tests. All
12 PostgreSQL regression methods compile, including separate-JVM global quota
checks, racing rotations, 100-user one/ten/twelve-company workloads and central
availability. They have NOT executed. Full Maven verification has NOT started.
Fresh frontend LCOV is 461/489 lines and 136/140 branches, retained byte-for-byte
at the existing report path. Existing JaCoCo full-suite evidence is historical;
no current Stage 02D full coverage percentage is claimed. Actual restricted OS
identity key-file probing is also unverified because passwordless sudo is not
available; private file/directory modes are 0600/0700.

AC-15 actor/event/correlation audit acceptance remains a later requirement;
redacted diagnostics and protected job metadata alone do not establish it.
No Git mutation, development database access or finding closure occurred.

### Stage 02D exact working scope (35 paths, verification pending)

- .github/scripts/tenant-credential-pools.test.mjs
- .github/workflows/backend-ci.yml
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/CredentialBinding.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/CredentialKeys.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/CredentialSecret.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/EncryptedCredential.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/RuntimeCredentialRepository.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/TenantConnectionAdmission.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/TenantOperationFence.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/TenantRuntimeAuthority.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/FencedRuntimeCredentialAuthority.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcCredentialKeys.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcRuntimeCredentialRepository.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcTenantCredentialControl.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialCipher.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialIssuer.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/HikariTenantRuntimePoolFactory.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProvider.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/JdbcTenantConnectionAdmission.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/TenantRuntimePool.java
- Backend/src/main/resources/application.properties
- Backend/src/main/resources/db/migration/platform/V39__credential_nonce_and_tenant_connection_admission.sql
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/FencedRuntimeCredentialAuthorityTest.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantAdmissionProcessProbe.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialCipherTest.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialDatabaseFixture.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialPostgresTest.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProviderTest.java
- docs/tenant/phase07-stage01-security-design.md
- infrastructure/postgres/06_configure_credential_lifecycle.sql
- infrastructure/postgres/configure_application_database.sql
- infrastructure/postgres/tenant_credential_capabilities.sql
- infrastructure/postgres/tests/create_tenant_fixture_keys.mjs
- infrastructure/postgres/tests/setup_tenant_credential_fixture_helpers.sql
- infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh

### Stage 02D resumed verification checkpoint

The owner subsequently confirmed completion of both private lifecycle installations,
all 12 foundations, private fixture delivery and final isolation checks. The agent
rechecked the delivered 0600 vscode-owned control file, original isolation preflight
and actual catalog/function bodies. Both databases now match all four prepared
private lifecycle functions byte-for-byte, with correct SECURITY DEFINER owners,
secure search paths and PostgreSQL 17 creator ADMIN provenance. Central runtime
private-schema and new-tenant schema denials still hold. The earlier external
execution blocker is superseded; no further bootstrap, key generation, migration,
volume recreation or recovery was executed in this continuation.

Initial actual PostgreSQL regressions: 12 executed, ten passed, two failed because
an exhausted admission deadline can return a SQLException without SQLState and
Set.of(...).contains(null) threw NullPointerException. This confirmed Java error
handling defect was corrected using null-safe exact SQLState comparisons. A new
unit regression and only the two failed PostgreSQL scenarios were rerun: 3/3 PASS.
The original twelve database scenarios therefore all have passing focused evidence.
100-user saturation tests demonstrated queue rejection rather than unbounded growth:
ten companies used 20 physical sessions/ten generations; twelve companies used 24
physical sessions/twelve generations; each completed 64 and boundedly rejected 36.
Central connection access remained available. These are local boundary measurements,
not an approved production capacity/SLO guarantee.

Exactly one complete Maven verification was then started after another complete
isolation preflight. It reported an existing architecture-rule violation: the new
JDBC-specific TenantConnectionAdmission SPI had been placed under application.
The guard was preserved; the SPI was moved to infrastructure.pool, with its explicit
child-JVM import updated. This is a package correction, without SQL/runtime lifecycle
behavior changes. The full run is allowed to finish; its original reports will be
preserved. A focused verify checkpoint will run all architecture and Stage 02D suites
against the corrected package and regenerate genuine JaCoCo coverage. No second
complete suite is planned under the owner's one-full-run instruction. Final evidence
must distinguish that original full attempt from the corrected focused result.

### Stage 02D final local checkpoint — supersedes preceding pending/blocker statuses

Implementation is ready for owner review as dormant credential/pool infrastructure.
It does not enable provisioning, tenant persistence-unit registration, a readiness
acknowledgement or Stage 02E work. P07-01 through P07-10 remain OPEN at their original
severities. The full original register, 17 criteria and both source reports remain
preserved; no historical evidence is replaced by a later optimistic summary.

Three confirmed corrections were completed during integrated verification:

- Nullable JDBC SQLState on exhausted admission is handled with null-safe exact
  comparisons, returning the existing sanitized SQLException. Its regression PASS.
- The JDBC-specific admission SPI resides in infrastructure.pool; application/domain
  have no JDBC dependencies. All 14 existing architecture assertions PASS unchanged.
- Cold test JVM initialization could exceed the harness's one-second first checkout.
  Sanitized reproduction identified the exact child phase as
  isolated-connection-and-identity, SQLTransientConnectionException, before any
  budget registration/security assertion. TEST SETUP now retries transient startup
  within five seconds and still requires exact cluster/database/address/session
  identity. Identity mismatches reject immediately. Production two-second admission,
  queue/physical/generation limits and every restricted-identity assertion remain
  unchanged. Failed fixture setup closes its datasources; failed child logs are
  retained privately with safe check identifiers. No CI timeout was changed.

Verification provenance is intentionally explicit:

| Evidence | Actual result |
| --- | --- |
| One complete offline Maven verify attempt | 686 tests: 684 passed, 2 failures, 0 errors, 0 skips; 11:14. Original logs, all reports and coverage data retained privately. Failures were architecture placement and cold child setup. |
| Corrected architecture plus all Stage 02D Maven verify | 52/52 PASS, 0 failures/errors/skips; 3:42. |
| Final cold-start regression plus PostgreSQL Maven verify | 20/20 PASS, 0 failures/errors/skips; 2:50. Includes one additional startup/identity-negative unit test. |
| Latest per-suite Surefire reports | 687 tests, 0 failures/errors/skips. These combine unchanged full-run suites with corrected focused suites; they are NOT a claim that one all-green 687-test complete run occurred. |
| Actual restricted PostgreSQL scenarios | 12/12 PASS, including routing/qualified-SQL denial, purpose/tenant substitution, durable nonces, rotation, committed disable/quiescence, revoked-login denial, global queue/physical bounds and central availability. |
| Separate JVM repetition after cold-setup correction | 10/10 PASS; actual shared coordinator/role connections, same assertions and twelve-second outer bound. |
| Security/frontend guards | Existing complete 111/111 PASS evidence reused; affected Stage 02D guards 8/8 rechecked after corrections. No guard was weakened. |
| Pinned Gitleaks 8.30.1 full history | Exit 0, 110 commits, no findings; reused for unchanged HEAD 2afc829 and unchanged scanner/ignore/configuration. Final changed-source scan is recorded below. |

The architecture, authentication, WebAuthn, billing, tenant-isolation and execution-
boundary suites are present in the current complete report set. Stage 02D has 39
Java cases (cipher 8, fenced authority/setup 8, pool/admission 11, PostgreSQL 12).
No second complete Maven suite was run. Consequently a fresh all-green single
complete execution of the final tree remains unverified; hosted CI must establish
its own full-suite and quality-gate acceptance. Local composed evidence is not a
hosted or production success claim.

Genuine JaCoCo XML, generated by the verified Maven report goal from retained full
execution data plus corrected focused execution data: LINE 4472/4861 (92.00%),
BRANCH 2330/3218 (72.41%), INSTRUCTION 32741/36016 (90.91%). No coverage counters,
thresholds, exclusions or source/test scope were edited. Genuine frontend LCOV is
461/489 lines (94.27%), 136/140 branches (97.14%), with all five original frontend
records. These are local report totals; hosted SonarCloud new-code coverage remains
unverified. The original full-attempt reports remain separate from final reports.

Final 100-user runs across ten companies completed 64/rejected 36 at the bounded
queue, with 20 physical sessions/ten generations. Across twelve companies the same
64/36 outcome used 24 physical sessions/twelve generations. Dedicated saturation
verified 24 held physical sessions/twelve generations and two per company, while
the one-company overload rejected predictably. Separate coordinator objects and
separate JVMs shared the global physical/company and 64-entry queue limits. These
results establish boundaries, not a production SLO or throughput guarantee.

Both isolated databases retain successful platform V39/billing V25 and enabled
fsync/synchronous_commit. V39 SHA256 remains
75e47b2eed9c6b28365ce421ab29f077df74d39fe073f7ad2afe72916fd0bb55.
Actual catalog attestation matches all four installed private lifecycle function
bodies, owners and secure search paths. Creator ADMIN provenance is intact with no
residual inherited/SET self-grants. All generated fixture runtime/migration roles
are NOLOGIN after tests. Final instance/generation/physical/queue/live-tenant-session
counts are all zero. Fixture keys, private setup files and the independent volume
are retained for owner acceptance, not regenerated or removed.

No development PostgreSQL endpoint or existing persistent volume was targeted.
No bootstrap/migration/key-generation/recovery setup was repeated in this
continuation. Normal migration-integrity tests ran on the isolated test database,
including their deliberate rolled-back failure probes. Existing applied migration
source/checksums, Stage 02B verifier/JDK separation, Stage 02C source pins, original
14 Sonar corrections, main coverage tests, authentication/billing behavior, all 34
fingerprints, 30 evidence records, 48 proof objects, Trivy/Sonar/Maven provisioning
policies and all three stashes remain unchanged. Workflow changes are only the
previously documented demonstrated Stage 02D setup/input/cleanup/coverage additions.

Remaining gates: owner acceptance of this explicitly composed local evidence;
hosted full-suite/quality/security checks; A06 trusted transaction/commit-fence and
catalog-only metadata integration; A11 production key custody/restore/secret
delivery and controlled orphan-claim recovery; reviewed deployment topology and
capacity/SLO acceptance; later independent adversarial verification. All remain
closed before customer activation. No Stage 02E implementation or Git mutation.

Exact scope remains the 35 paths listed above, with TenantConnectionAdmission in
infrastructure.pool. Exact owner-only staging/commit/push commands are prepared in
/tmp/stage02d-verification/owner-git-commands.sh; private test material and generated
artifacts are excluded. Review the full-run limitation before manual Git operations.

Final preservation/scanning confirmation: fresh pinned Gitleaks changed-source scan
of exactly 35 final repository paths exited 0 with no findings. All 34 fingerprints,
30 reviewed records and 48 archived proof objects verify and remain byte-for-byte
unchanged. Every previously tracked applied migration source and protected security
component checked against HEAD is unchanged. All three stash object IDs match the
accepted checkpoint; the index is empty. Exact owner command paths match the current
35-file working scope. `git diff --check` PASS. No hosted or production acceptance
is asserted; the original complete-run failures and subsequent focused passes remain
separate evidence. Detailed private artifacts are under /tmp/stage02d-verification.

## Stage 02E — billing eligibility and readiness activation fence

**Status:** final clean local Maven verification and populated legacy upgrade PASS. Gitleaks provenance investigation PASS; the retained strict all-ref scan still FAILS on checkpoint-only fingerprints, so formal owner acceptance remains BLOCKED if zero findings across those retained refs is required. No scanner/ref/exception change was made. Final closure ledger below supersedes the complete-run and legacy-upgrade blockers. P07-04 remains OPEN.

The accepted Stage 02E scope is additive billing finalization correction, not tenant registry,
worker, routing or ERP activation implementation. Payment confirmation, subscription
allocation, provisioning eligibility and activation remain separate database contracts.

### Implemented requirements

| Requirement | Stage 02E implementation |
| --- | --- |
| Purchased product and vertical eligibility | Billing checks the subscription product, its availability/provisioning flag, the company profile selected product and the purchased plan family/product match. |
| Persisted readiness evidence | Additive `billing.provisioning_readiness_evidence` binds event, subscription, company, product and generation, with READY resource/migration digests and immutable evidence transitions. |
| Activation not from payment or boolean alone | Successful acknowledgement requires an exact persisted READY evidence row; `p_ready=true` without evidence is rejected. |
| Current authority | Finalization rechecks company, product, selected vertical, order, payment transaction, purchaser, membership, plan family and plan version under transactional row locks. |
| Stale/superseded requests | Finalization rejects stale tokens, expired leases, superseded or competing pending periods and mismatched/cancelled/reversed payment evidence. |
| Replay and outbox preservation | Existing 45-second claim/lease, retry/dead-letter and ack-token replay semantics remain intact. |
| 720-hour interval | Activation continues to set `valid_until-valid_from` to exactly `720 hours`; the immutable paid-period constraint is unchanged. |
| Dormant ERP activation | No tenant registry, customer worker, routing change or ERP activation is enabled. |

### Exact changed paths

- [V26__billing_readiness_evidence_and_activation_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql)
- [DatabaseMigrationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java)
- [ScopedPaidCompanyFixture.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java)
- [AuthenticationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java)
- [phase07-stage01-security-design.md](/workspace/docs/tenant/phase07-stage01-security-design.md)

### Verification evidence

- Additive PostgreSQL migration V26 applied directly to the existing test billing schema and reached version 26; its first run found and the correction removed one mixed table/function revoke syntax error.
- `SubscriptionServiceTest`: 2 tests, 0 failures, 0 errors.
- The requested Spring/real-PostgreSQL focused migration run did not execute Stage 02E integration assertions. It stopped at pre-existing V39 platform migration setup because `tenant_admission` is absent from the existing test database. PostgreSQL reported 37 Spring context errors from that one context-initialization failure, not 37 distinct Stage 02E test failures.
- No full Maven suite, JaCoCo report or hosted CI result is claimed.
- Gitleaks was not available at the shell path during this Stage 02E work; no Gitleaks or hosted security result is claimed.
- Existing migration sources, security components and all three stashes were not modified. Applied migration V16–V25 and V16–V25 checksums were preserved; V26 is additive.

### Concurrency and transaction limitations

The database contract uses advisory/subscription/outbox and consulted-row locks, but complete real-PostgreSQL
concurrency evidence remains to be run: competing activation, concurrent eligibility changes,
rollback recovery, stale acknowledgement, replay and cross-tenant denial. The existing
transaction/audit hooks and lease behavior remain preserved but are not relabelled as pass evidence.
No customer provisioning or routing activation occurred.

### Remaining downstream dependencies

- Stage 02F: Redis ACL and credential separation.
- Stage 02G: session serialization and rotation.
- Stage 02H: cache resource limits.
- Stage 02I: architecture enforcement.
- Stage 02J: integrated adversarial acceptance and P07-04/P07-AC-10–12 owner review.
- Stages 03–06: tenant registry, worker, migration fencing and persistence/routing admission.

### Stage 02E continuation evidence — 2026-12-05

The implementation was continued with additive billing migrations V27–V30. V26–V30
were validated against the existing PostgreSQL test database. V26–V30 are additive
corrections; V39 and every previously applied migration remain unmodified.

V27 binds a resource-generation UUID to the outbox lease. V28 distinguishes FAILED
readiness evidence from READY evidence and rejects READY-to-retry conversion. V29
and V30 remove PL/pgSQL row-variable ambiguity found by real PostgreSQL execution
and establish one unambiguous eligibility/finalization implementation.

| Test / guard | Evidence |
| --- | --- |
| Direct PostgreSQL Stage02eReadinessPostgresTest | 4 tests, 0 failures, 0 errors: missing evidence, stale generation, lease expiry, vertical mismatch, replay, competing activation, false readiness and exact 720-hour interval. |
| Focused billing unit set | 6 tests, 0 failures, 0 errors across SubscriptionServiceTest and JdbcBillingDeadlockRecoveryTest. |
| Frontend lint | PASS; `npm run lint` exit 0. |
| Frontend build | PASS; `npm run build` exit 0. |
| JaCoCo local report | PASS report generation: 32,741/36,016 instructions, 4,472/4,861 lines and 2,330/3,218 branches covered; this is partial execution evidence, not complete Maven acceptance. |
| Architecture guards in complete Maven attempt | ArchitectureTest 4/4, ModuleArchitectureTest 7/7 and TenantBoundaryArchitectureTest 3/3 passed. |
| Complete Maven `verify` | Executed once. 670 tests: 431 passed, 238 context errors and 1 compatibility assertion failure. The failures originate at the same local platform bootstrap/V39 gate, not a Stage 02E assertion. |

The real-PostgreSQL suite did not execute a passing application-context suite
because the local test database lacks the CI-approved `tenant_admission` schema
and V39 authority setup. `02_configure_hich_erp_test.sql` is the repository's
accepted authority initializer. No reset, volume recreation or migration weakening
was used. The direct PostgreSQL suite is separate evidence and passed.

The complete Maven run showed central compatibility rejection and V39
`tenant_admission`/privilege setup unavailable in the current database. The
owner must run the reviewed local bootstrap as the database administrator.
The command must use the owner's PGPASSWORD and must never export or print it.
Preflight rejects a non-superuser or a wrong database:

```bash
cd /workspace
test -n "${CI_POSTGRES_ADMIN_PASSWORD:-}"
export PGPASSWORD="$CI_POSTGRES_ADMIN_PASSWORD"
test "$(psql --host "$TEST_DB_HOST" --port "$TEST_DB_PORT" --username hich_dev \
  --dbname postgres --no-psqlrc --set ON_ERROR_STOP=1 --tuples-only --no-align \
  --command "SELECT rolsuper AND EXISTS (SELECT 1 FROM pg_database WHERE datname='hich_erp_test' AND pg_get_userbyid(datdba)=(SELECT oid FROM pg_roles WHERE rolname='hich_dev')) FROM pg_roles WHERE rolname=current_user")" = "t"
psql --host "$TEST_DB_HOST" --port "$TEST_DB_PORT" --username hich_dev \
  --dbname hich_erp_test --no-psqlrc --set ON_ERROR_STOP=1 \
  --file infrastructure/postgres/02_configure_hich_erp_test.sql
unset PGPASSWORD
```

This command does not reset databases or volumes and does not change web-runtime
credentials. After it succeeds, rerun the Maven suite once; no migration checksums
or security thresholds are to be weakened.

### Exact Stage 02E changed paths

- [V26__billing_readiness_evidence_and_activation_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql)
- [V27__billing_readiness_generation_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql)
- [V28__billing_readiness_failure_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql)
- [V29__billing_readiness_profile_alias_correction.sql](/workspace/Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql)
- [V30__billing_readiness_row_alias_correction.sql](/workspace/Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql)
- [Stage02eReadinessPostgresTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/Stage02eReadinessPostgresTest.java)
- [ScopedPaidCompanyFixture.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java)
- [AuthenticationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java)
- [DatabaseMigrationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java)
- [phase07-stage01-security-design.md](/workspace/docs/tenant/phase07-stage01-security-design.md)

### Security preservation and remaining gates

No alternative activation entry point was found. Existing outbox claim, 45-second
lease, retry, dead-letter and 720-hour paid-period contracts remain in place.
V26–V30 recheck product, selected vertical, company, purchaser, membership,
payment evidence, plan and persisted readiness generation inside the activation
transaction. P07-04 remains OPEN: the complete application-context suite and
owner/hosted acceptance are still blocked locally by the platform bootstrap gate.

Gitleaks and Trivy binaries were not available in the local shell. Full-history
Gitleaks and hosted CI are not claimed. All 34 fingerprints, 30 evidence records,
48 proof objects and all three stashes remain unchanged. Customer provisioning,
tenant routing and downstream worker/registry activation remain dormant.

### Stage 02E verification recovery — 2026-12-10 (BLOCKED)

Read-only diagnostics against the failed run's `postgres/hich_erp_test` endpoint
confirmed platform V38, billing V30, no `tenant_admission` schema and absent
platform/billing compatibility rows. The shared V39 context failure precedes
02E assertions. Independently, the compatibility assertion correctly rejects
absent attestations: `CentralMigrations` invalidates both rows before migrations
and publishes them only after both streams validate. No compatibility bypass,
manual attestation, administrator setup or database migration was performed.

Read-only Flyway billing validation PASS for all applied migrations, including
V26 (-141673069), V27 (-1985447130), V28 (-207322195), V29 (14404304) and
V30 (-116714415). All five source hashes remain unchanged. V26 establishes
evidence, V27 generation binding, V28 FAILED/READY handling, and V29/V30 are
necessary applied ambiguity corrections; none was consolidated or edited.

Source review identified three runtime gaps: event-unique FAILED evidence prevents
successful retry, replacement lease tokens can reuse old generation evidence,
and acknowledgement captures its clock before lock waits. Additive
`Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql`
is prepared to retain immutable evidence per claim, clear generation on replacement
claims, require exact claim/evidence binding, validate purchased plan eligibility
and recheck expiry after locks. It has NOT been applied or PostgreSQL-verified.
V27 also introduces an upgrade limitation: its new ACKNOWLEDGED/non-null-generation
constraint cannot validate previously acknowledged rows populated before V27.
V31 does not resolve an earlier V27 upgrade failure; populated legacy-upgrade
acceptance remains BLOCKING and requires a reviewed migration-integrity solution.

Six missing direct-PostgreSQL regression cases were added to
`Stage02eReadinessPostgresTest.java`: FAILED retry recovery, replacement-claim
evidence rejection, lease expiry during advisory-lock waits, committed vertical
change during finalization, audit-failure rollback, and runtime/foreign-event
denial. They are prepared, NOT executed. Offline Maven `test-compile` passed
before subsequent fixture/test corrections; final compilation remains pending.
`AuthenticationIntegrationTest.java` cleanup now scopes readiness deletion to
the fixture companies and restores its immutable trigger in the existing
privileged transaction. `DatabaseMigrationIntegrationTest.java` now requires V31.
Recovery changes are these three tests, V31 and this canonical handoff; earlier
02E paths remain unchanged by this continuation. Original Surefire reports and
coverage were preserved under `/tmp/stage02e-verification`.

Security/frontend guards: 160/160 PASS, zero failures/skips. Pinned Gitleaks
8.30.1 binary/installation checksum verified. CI-equivalent all-ref history scan:
114 commits, 11 findings, exit 1. All findings originate in agent-host checkpoint
commit f59f0a5f6267223a11413a4dae20b65df9636246 under `refs/agents`; all eleven
line hashes match existing approved reviewed records. Separate complete HEAD
ancestry scan: 16 scanned commits, zero findings, exit 0. This narrower diagnostic
does not supersede the failing all-ref result. No allowlist, scanner policy, CI,
Git ref or history was changed. Historical Maven 670/431/1/238/0 and JaCoCo
92.00% line/72.41% branch evidence remain historical, not recovered acceptance.

The accepted isolated endpoint fails DNS/TCP and the original preflight.
Owner restoration started the existing container but PostgreSQL readiness timed
out. This is consistent with the prior lost tmpfs startup-gate incident; recurrence
has NOT yet been proven by container inspection. The agent has no Docker client
or socket. Prepared owner-only
`/tmp/stage02e-verification/Restore-StartupGate.ps1` validates the original
container/volume/workspace/endpoint, diagnoses TCP/socket readiness and missing
`/run/recovery/admin-password`, then invokes the unchanged accepted
`/tmp/stage02c-verification/Restore-IsolatedPostgres.ps1` only for that exact
missing-file case. Recovery restores an ephemeral startup gate only; it never
resets stored SQL credentials, recreates resources, reruns bootstrap/migrations
or changes CI. Resume 02E verification only after the complete original isolation
preflight passes. Owner execution and final 02E acceptance remain BLOCKED.

### Stage 02E recovered verification — final local ledger, 2026-12-10

Owner reported recovery PASS. Agent independently verified all four original
restricted isolated logins, cluster/address identity and cross-database denial.
Both preserved databases started at platform V39/billing V25 with zero acknowledged
events. No bootstrap, key generation, container/volume replacement or recovery was
repeated. Restricted central migration execution applied only pending V26–V31,
then only pending V32 after its focused regression exposed the review-selection
defect. Both databases now validate at V39/V32 with runtime compatibility PASS
for both streams. The previous compatibility failure was absent attestation on
the wrong endpoint, not a weakened or changed assertion. Previously applied
migrations, including newly applied V31 before V32, retain their source hashes.
No new fresh-database initialization is claimed.

V31 binds evidence to the exact lease token and generation, preserves failed and
expired-attempt evidence across retries, and rechecks the clock after lock waits.
V32 excludes REVIEW periods when finding the latest authoritative period: an
unresolved later purchase cannot supersede an eligible pending paid purchase.
Both preserve the single-pending-period rejection, immutable payment evidence,
45-second lease, replay/retry/dead-letter rules and exact 720-hour interval.

HTTP fixtures now create the purchased-vertical company profile and valid hex
readiness digests. The wrong-vertical fixture temporarily configures a second
supported product inside a rolled-back transaction. Account-protection fixtures
now supply an eligible synthetic catalogue/profile and restore the exact prior
plan state/timestamps and provisioning flag. All original security assertions,
timeouts, privileges and production controls remain unchanged.

| Execution | Actual evidence |
| --- | --- |
| Initial focused set | 148 tests: 134 passed, 1 failure, 13 eligibility setup errors, 0 skips. Original evidence retained. |
| Corrected affected HTTP set | 17 tests: 15 passed, 2 errors; one alternate-product fixture issue and one reviewed-period selection defect. |
| V32 plus the final two HTTP regressions | 2/2 PASS, 0 failures/errors/skips. |
| One complete clean offline Maven verify | 701 tests: 661 passed, 0 failures, 40 AccountProtectionIntegrationTest setup errors, 0 skips; 18:10. Missing published plan caused payment_attempts_order_id_fkey rejection before security assertions. |
| Corrected AccountProtectionIntegrationTest Maven verify | 40/40 PASS, 0 failures/errors/skips; 6:37. Genuine appended JaCoCo data and report generation completed. |
| Latest complete per-suite Surefire report set | 701 tests, 0 failures/errors/skips; composed from the complete attempt and the corrected focused suite, NOT one green complete execution. |
| Compatibility / architecture | ExecutionBoundaryIntegrationTest 4/4; architecture 14/14 PASS in the complete run. |
| Readiness / HTTP / tenant security | Direct readiness 10/10, AuthenticationIntegrationTest 97/97, cross-tenant 10/10, routing 21/21, all 39 Stage 02D credential/admission cases PASS in the complete run. |
| Existing security/frontend guards | 160/160 PASS reused; reviewed guard inputs remain unchanged. Existing frontend lint/build PASS reused; frontend source unchanged. |
| Pinned Gitleaks 8.30.1, final all-ref history | 114 commits, 11 findings, exit 1. All are in agent-host checkpoint f59f0a5f6267223a11413a4dae20b65df9636246, outside HEAD ancestry; all eleven line hashes match existing reviewed records. No suppression/ref change. |
| HEAD ancestry diagnostic | Retained unchanged-HEAD scan: 16 scanned commits, zero findings, exit 0. Does not replace the failing all-ref result. |
| Added Java/SQL source scan | Pinned Gitleaks stdin scan of added lines in four tracked code files and all eight new code files: zero findings, exit 0. Documentation/history scopes are reported separately. |

Genuine merged JaCoCo: LINE 4474/4861 (92.04%), BRANCH 2327/3218 (72.31%),
INSTRUCTION 32738/36016 (90.90%). This combines the actual complete-attempt and
corrected focused execution data against unchanged production Java sources.
Genuine frontend LCOV remains 461/489 lines (94.27%), 136/140 branches (97.14%)
across all five original files. No thresholds, exclusions, counters or coverage
scope were altered. A strict complete-run acceptance parser still exits 1 because
the original complete run failed; the composed report set is not relabelled green
complete-run evidence. No second complete Maven run was executed.

Read-only final attestation PASS: original endpoints, four exact private lifecycle
function bodies, secure owners/search paths, creator ADMIN provenance and runtime
tenant/private denial remain intact in both databases. Durable settings remain
enabled; generated fixture role generations are NOLOGIN; instance/generation/
physical/queue/live-tenant-session counts are zero. Post-correction cleanup PASS:
synthetic paid orders, readiness and owned profiles removed; mobile_shop/plus
catalogue baseline restored. Original fixture keys and isolated volume retained.
All 34 fingerprints, 30 reviewed records and 48 verified historical proof objects,
all three exact stash IDs, CI/scanner controls and the empty index are preserved.

Exact final scope (13 repository paths):

```text
Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql
Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql
Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql
Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql
Backend/src/main/resources/db/migration/billing/V32__billing_review_period_readiness_selection.sql
Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/Stage02eReadinessPostgresTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
docs/tenant/phase07-stage01-security-design.md
```

BLOCKING acceptance limitations: no single green complete run of the final tree;
the strict all-ref Gitleaks failure; and V27 cannot upgrade a populated pre-V27
ACKNOWLEDGED event with null generation. The recovered zero-acknowledgement
databases do not prove that legacy upgrade path. Applied V27 was not edited and
later V31/V32 cannot repair a failure occurring before they execute. A reviewed
migration-integrity solution remains required for that legacy state.

PRODUCTION GATES remain hosted CI/SonarCloud/Trivy and independent adversarial
acceptance, A06 trusted transaction/commit integration, A11 key custody/recovery
and deployment capacity review. All P07 findings retain their existing OPEN
status/severity. No customer activation, Git mutation, production deployment or
Stage 02F work occurred. Evidence and owner-only checkpoint Git commands are
under `/tmp/stage02e-verification`; private/generated artifacts are excluded from
the staging scope. Branch feat/tenant-provisioning, HEAD
74e529b83a1212110873cf6edd86db33c2749a43; five modified tracked paths and eight
untracked paths, all unstaged. Owner review/CI does not waive the stated blockers.

### Stage 02E final closure — 2026-12-11

**PASS:** final implementation, populated upgrade verification and one complete final-tree Maven run. **FAIL:** retained strict all-ref Gitleaks invocation. **BLOCKED:** formal zero-finding all-ref acceptance under the owner restriction that refs and exceptions remain unchanged. The two functional/test blockers from the 2026-12-10 ledger are CLOSED; the checkpoint provenance investigation is complete. No scanner failure is relabelled PASS.

Implementation decision: register `LegacyReadinessUpgrade` in the existing central migration factory and privileged test factory. It supports only the exact billing V27 script and its new-column statement, requires a transaction and the existing restricted migration identity, and fills only the newly added generation column on already-ACKNOWLEDGED rows. The existing event ID is a historical marker, not resource-generation proof. No READY evidence, acknowledgement state/token, purchase, paid interval or subscription is fabricated or changed. Malformed legacy acknowledgements without a token fail closed for review. Applied V26–V32 SQL and checksums remain unchanged. The production factory pins the canonical table; the strictly bounded fixture constructor can target only independently historied test objects in hich_erp_test.

No existing database was reset, recreated or baselined. Upgrade tests use independent disposable histories marked at V25 and identifier-mapped copies of V26–V32; canonical migration files/histories remain intact. The fixtures reference actual owned verified purchases and compare their complete paid-period/payment/subscription snapshots, audit counts and original acknowledgement fields before/after. Original rejection reproduces SQLState 23514 without the hook. With the hook, V26–V32 complete, replay does not extend the exact 720-hour grant, no READY evidence is created, and a new readiness recording on the closed event denies. Injected V27 failure (22012) rolls back the added column and historical update; retry applies only pending fixture migrations without repair. Only a failed/unapplied fixture copy is changed for that retry.

| Closure evidence | Actual result |
| --- | --- |
| New hook unit/security cases | 6/6 PASS: exact event/schema/script/statement scope, transaction requirement, fixture identifier bounds, unrelated-event no-op, untrusted identity denial and malformed acknowledgement denial. |
| First affected focused run | 37 tests, 35 passed, 0 failures, 2 fixture-index naming errors, 0 skips. Both errors were at V31 after V27 completed; original evidence retained. |
| Corrected affected focused cases | 2/2 PASS; only private fixture constraint/index identifiers corrected. No production SQL changed. |
| One complete clean offline Maven verify of final tree | **710 tests, 710 passed, 0 failures, 0 errors, 0 skips; BUILD SUCCESS; 16:31.** No composed report claim. All 17 source/documentation hashes matched the launch checkpoint when the run finished. Only this documentation is updated afterward. |
| Full-run upgrade/readiness / compatibility / architecture | 13/13, 4/4 and 14/14 PASS respectively; bootstrap guards 20/20 and new hook unit cases 6/6 PASS. |
| Full-run existing security regressions | Account protection 40/40, authentication 97/97, administrator authentication 26/26, all 39 Stage 02D cases, cross-tenant 10/10 and routing 21/21 PASS. |
| JaCoCo from that single clean execution | LINE 4512/4901 (**92.06%**), BRANCH 2355/3246 (**72.55%**), INSTRUCTION 32918/36193 (90.95%). No retained backend execution data merged. |
| Existing Node/frontend evidence | 160/160 guards reused after input review; frontend lint/build and genuine LCOV reused for unchanged frontend sources: 461/489 lines, 136/140 branches, five files. |
| Added Java/SQL source scan | Pinned Gitleaks 8.30.1, added lines in six tracked code files plus all ten new code files: zero findings, exit 0. |
| Post-run authority/data checks | Both isolated databases V39/V32 and runtime compatibility PASS; four exact private lifecycle bodies, owners/search paths, creator grants and runtime denial preserved. Durable settings on, generated tenant roles NOLOGIN, all tenant admission/session counts zero. No upgrade-fixture tables/indexes/functions or owned financial/profile/readiness residue remains; catalogue baseline restored. |

Gitleaks provenance and push scope:

- Checkpoint `f59f0a5f6267223a11413a4dae20b65df9636246` is a root commit, dated 2026-12-05T16:32:16Z, with subject `Agent host session 7a5665ce-1389-4f02-a435-c2dfbcdbbe94 - baseline checkpoint`.
- Its only containing refs are `refs/agents/7a5665ce-1389-4f02-a435-c2dfbcdbbe94/checkpoints/turn/0`, `/turn/1` and `/turn/2`. No head, remote-tracking branch or tag contains that commit. The repository is not shallow and has no replacement refs.
- HEAD remains `74e529b83a1212110873cf6edd86db33c2749a43`. The checkpoint is not its ancestor and is not reachable in the object graph selected by the exact owner push `git push origin HEAD:refs/heads/feat/tenant-provisioning`. No mirror/custom push refspec is configured. This is local graph/configuration proof; no remote contact or push was performed.
- All eleven flagged lines match the exact file, rule and SHA-256 of already reviewed records. All 30 matching reviewed historical source lines were also verified through the unchanged 48-object proof archive. The same approved source blobs/lines are already reachable from HEAD; the checkpoint commit and its new fingerprint identities are not. Content absence is not claimed.
- The retained all-ref scan still reports 114 scanned commits, eleven findings, exit 1. The unchanged-HEAD history diagnostic reports sixteen scanned commits, zero findings, exit 0. These are separate scopes; neither the diagnostic nor this classification suppresses or replaces the failing all-ref result. With checkpoint refs and the 34 exceptions immutable under the owner instructions, no compliant action in this task can make that all-ref invocation zero-finding.

Exact correspondence (one representative reviewed fingerprint per finding; all matches and object/ref details are retained in `/tmp/stage02e-closure/gitleaks-provenance.json`):

| Checkpoint finding | Exact SHA-256 of source line | Approved reviewed fingerprint |
| --- | --- | --- |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:12` | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` | `e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:generic-api-key:12` |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:15` | `1eb8737cf6a414a9bee456ab747faeca9dfcf84af5b546e3e0395b2ec47da152` | `4a105e1c2b69891c677efc6d4a5bf4774eae8f47:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:generic-api-key:15` |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:14` | `dfe0c44f3ead1ea4c4dfa8f03f0a18aa6565ba0d7e94ef681c4f9fa9b9ea065d` | `4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:generic-api-key:14` |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:19` | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` | `e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:generic-api-key:19` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:454` | `accd8bb59c9aa984dec7437cc384ad4d92ebe4a14b6c4c397ca5d4946eff5791` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:425` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:468` | `f8142f9e82900dfcb201fa61a2e2f95242f0b010e1273a77975992bb958d64ab` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:439` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:595` | `4fd91a0736095eb7c52ac03987f7e4e4c9601a22f97a6d8662921dc6f0a53187` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:566` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:623` | `1491e581e2b4f32935784964f2988b8369018b76b630ec9aacd25b8bb8cc3a1e` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:594` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:1571` | `bd6d34d350094a21289b14d843299fcb0e62495ffb544fdf0d91f904d831488c` | `4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:1016` |
| `docs/security/phase04-authentication-foundation.md:107` | `aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f` | `cd9074fe736b8a040d459016280f649e17215e47:docs/security/phase04-authentication-foundation.md:generic-api-key:107` |
| `docs/security/security-acceptance-criteria.md:191` | `af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad` | `cd9074fe736b8a040d459016280f649e17215e47:docs/security/security-acceptance-criteria.md:generic-api-key:191` |

Preservation PASS: original 34 fingerprints, 30 reviewed records and 48 independently verified proof objects are byte-for-byte unchanged. All three original stash object IDs remain unchanged; index empty. Existing CI/scanner/Maven/Sonar policies and applied SQL remain unchanged. Existing migration-factory checks are byte-for-byte intact apart from the single hook-registration line in each factory. No new grants, security bypass, exception, ref deletion/rewrite, Git mutation, deployment or Stage 02F work.

Exact final repository scope (17 paths):

```text
Backend/src/main/java/com/saaserp/erp/config/CentralSchemaBootstrap.java
Backend/src/main/java/com/saaserp/erp/config/LegacyReadinessUpgrade.java
Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql
Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql
Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql
Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql
Backend/src/main/resources/db/migration/billing/V32__billing_review_period_readiness_selection.sql
Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/config/LegacyReadinessUpgradeTest.java
Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/Stage02eReadinessPostgresTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
docs/tenant/phase07-stage01-security-design.md
```

Closure artifacts: `/tmp/stage02e-closure/full-maven.log`, `full-results.json`, `final-tree.sha256`, `gitleaks-provenance.json`, `preservation.json`, `final-authority.log`, `final-database.log`, `final-cleanup.log`, `upgrade-cleanup.log` and `owner-git-commands.sh`. Prior failed/partial evidence remains separate and is superseded only where this ledger supplies actual passing evidence.

Remaining acceptance limitation: strict retained-ref Gitleaks result is still FAIL despite proven non-push-reachable, already-reviewed content. Owner/security disposition of that environment artifact and required hosted CI/security/quality-gate results remain external acceptance gates; no local approval is inferred. Existing A06/A11, deployment/capacity and independent adversarial production gates remain closed. All P07 findings keep their existing OPEN severity/status; customer activation is not enabled. No additional full verification is needed for these documentation-only updates.


## Stage 02F + 02G — Combined implementation and acceptance

2026-12-12 UTC. **PASS: local implementation and acceptance for both substages.**
Owner confirms 02E hosted CI green. Hosted 02F/02G CI and production activation
remain separate gates. No Stage 02H work or Git mutations were performed.

Implementation and decisions:

- Immutable TLS factories use separate authentication/session, limiter and
  per-tenant credentials. Each cache identity reaches only its exact UUID prefix.
  Missing files/credentials fail closed; connections never switch AUTH identity.
  ACL operations, monitoring and dormant execution credentials stay outside the
  runtime secret directory and cannot be requested through runtime configuration.
- Exact command/key/channel ACLs deny enumeration, destructive/admin operations,
  arbitrary EVAL, script loading/flushing and pub/sub to application identities.
  EVALSHA invokes only preloaded reviewed scripts and remains subject to caller
  ACL checks inside Lua. NOSCRIPT fails closed without a runtime fallback.
- The version-2 closed binary codec authenticates before attribute decoding with
  dedicated HMAC-SHA-256 key versions. It binds namespace, session ID, attribute
  and format; enforces 16 KiB attributes/128 KiB sessions; and has no Java reader
  or polymorphic serializer. SecurityContext uses exact principals/authorities
  and fixed WebAuthenticationDetails or the company hostname bound to its grant.
  The platform principal factory is wired through the existing identity contract
  to preserve module independence.
- Rotation rebinds every authenticated attribute in the atomic RENAME operation,
  with revision fencing/retry, concurrent deltas, pre-mutation size/revision
  validation and no resurrection by stale saves. CSRF, MFA and PostgreSQL current
  authority checks remain mandatory. A trusted external epoch retires old
  processes/namespaces and is never restored from a Redis snapshot.
- Restricted web receives only scoped read-only secrets and public CA trust.
  Its real OS boundary preserves the selected JDK/runtime environment across PAM
  through private data-only handoff, without source/eval or credentials in args.
  Redis administrator/control environment is rejected by HTTP startup.

Actual final verification:

| Evidence | Result |
| --- | --- |
| Clean offline Maven verify; final Maven inputs match pinned source | **743 tests; 0 failures; 0 errors; 0 skips; BUILD SUCCESS** |
| Surefire XML/log reconciliation | 84 suite reports; exact totals agree |
| Authentication / MFA / administrator integration | 98 / 40 / 26 PASS |
| Architecture | 14 PASS, including module cycles |
| Codec / atomic Redis sessions / ACL negatives | 9 / 9 / 6 PASS |
| Control/default Redis identities / protected configuration | 2 / 4 PASS |
| Exact owner cutover SQL rehearsal | 2 PASS: both grant classes revoked, actor/correlation audit, factors preserved, audit failure rolls back; all rehearsals roll back existing-data changes |
| Isolated PostgreSQL preflight | All four original restricted identities PASS; original cluster/databases retained; cross-database denials PASS |
| Applied migrations | No new/edited applied migrations; accepted readiness/V31/V32 source hashes PASS; full database/migration suite PASS (37 tests) |
| Real restricted web process | Separate uid; correct JDK; privileged files/environment denied; invalid/conflicting modes rejected; no Flyway; clean logs PASS |
| Security/frontend guards | 164 distinct tests PASS using valid evidence; final affected configuration suites 81/81 and process guards 4/4; remaining unchanged guards reused |
| JaCoCo lines | **4712/5108 = 92.25%** |
| JaCoCo branches | **2503/3437 = 72.83%** |

The first integrated attempt ran 743 tests with one stale limiter-mock failure
and zero errors/skips. The mock was updated from RedisScript to RedisCallback
without weakening its connection-failure or fail-closed assertions; its two-test
suite PASS, followed by the fresh complete green verification above. The failed
attempt remains under `/tmp/stage02fg/integration-attempt-1/`. Service restart
during the interruption required owner recovery of the preserved containers.
Post-recovery TLS/ACL and isolation preflights PASS; all existing Redis credential
and keyring files are byte-identical before/after volatile configuration restoration.
No bootstrap, credential regeneration or migration was repeated for recovery.
The post-run shell harness cleanup of its deliberately private nobody-owned
secret directory was corrected without relaxing permissions. Four real-UID
process regressions and the three Redis/session policy guards PASS (7/7); the
actual restricted process and cleanup then PASS. Maven Java/resource/SQL/config
inputs remain byte-identical to the green run, so its valid evidence is reused.

Security preservation and limitations:

- Stage 02D tenant credential lifecycle, pool admission, fencing, OS separation,
  restricted identities, CI policies and coverage thresholds remain intact.
  No applied Flyway content or checksum, scanner exception or analysis policy
  was weakened. Authentication/tenant/financial regressions pass in the full run.
- The 34 fingerprints, 30 reviewed records and 48 historical proof objects remain
  byte-identical to HEAD. Proof SHA256 remains
  b6a2de76685201f221fe7b60d10ca4d49a7070bb9d20817ad5c1a7ea82f033cf.
  All three accepted stash identities remain unchanged.
- Pinned Gitleaks 8.30.1 changed-source scan: **zero findings**; unchanged historical evidence is reused.
  The documented eleven agent-checkpoint all-ref findings remain disclosed;
  existing reviewed-hash/provenance evidence is reused. No refs/history/exceptions
  were deleted, rewritten or broadened. The explicit owner push targets only the
  feature branch. No fresh all-history scan is represented as green.
- Legacy password-protected development administration/listener remains for the
  preserved service. Production templates disable default and plaintext access;
  ephemeral CI default is health-only. Production TLS/certificate/secret custody,
  rendered persistent ACL delivery, hosted CI/Sonar/scanner results and independent
  02J review remain gates. Shared Redis availability and valid-cookie replay remain
  residual risks; cache quotas/cardinality/eviction are deferred to 02H.

Approved owner cutover, not activated here: drain/stop every old and corrected
HTTP process; retain factors/data and rollback inventory; generate a never-used
externally retained epoch/dedicated keyring; install protected TLS and exact ACLs
with default disabled and no test patterns; preload only reviewed build scripts;
execute the owner SQL with the restricted migrator, named actor and correlation;
publish the new manifest atomically after database commit; start corrected
binaries only. Failure keeps HTTP stopped. Restore/key revocation must retire
old processes/epoch, never reuse a previous epoch, enable a legacy reader or
un-revoke old grants. This is a documented deployment gate, not local activation.

Exact changed paths (31; all left unstaged/uncommitted):

```text
.github/scripts/execution-boundary.test.mjs
.github/scripts/prepare-redis-security-fixtures.sh
.github/scripts/redis-session-security.test.mjs
.github/workflows/backend-ci.yml
Backend/src/main/java/com/saaserp/erp/ErpApplication.java
Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java
Backend/src/main/java/com/saaserp/erp/config/RedisSecurityConfig.java
Backend/src/main/java/com/saaserp/erp/config/RedisTenantCacheConfig.java
Backend/src/main/java/com/saaserp/erp/config/ScopedRedisConnections.java
Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AtomicRedisSessionRepository.java
Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AuthenticationThrottle.java
Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodec.java
Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java
Backend/src/main/resources/application.properties
Backend/src/test/java/com/saaserp/erp/config/ScopedRedisSecurityConfigurationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationStorageFailureTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodecTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/RedisSessionSecurityIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java
Backend/src/test/java/com/saaserp/erp/security/SessionCutoverDatabaseIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisAclIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisControlAclIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/TenantRedisCacheIntegrationTest.java
compose.yml
docs/tenant/phase07-stage01-security-design.md
infrastructure/redis/redis-security.conf.example
infrastructure/redis/session-security-cutover.sql
infrastructure/redis/users.acl.template
scripts/launch-restricted-web.sh
scripts/verify-execution-boundary.sh
```

Owner-only Git commands, after reviewing final evidence (Codex did not execute):

```bash
cd /workspace
git add -- \
  .github/scripts/execution-boundary.test.mjs \
  .github/scripts/prepare-redis-security-fixtures.sh \
  .github/scripts/redis-session-security.test.mjs \
  .github/workflows/backend-ci.yml \
  Backend/src/main/java/com/saaserp/erp/ErpApplication.java \
  Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java \
  Backend/src/main/java/com/saaserp/erp/config/RedisSecurityConfig.java \
  Backend/src/main/java/com/saaserp/erp/config/RedisTenantCacheConfig.java \
  Backend/src/main/java/com/saaserp/erp/config/ScopedRedisConnections.java \
  Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AtomicRedisSessionRepository.java \
  Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AuthenticationThrottle.java \
  Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodec.java \
  Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java \
  Backend/src/main/resources/application.properties \
  Backend/src/test/java/com/saaserp/erp/config/ScopedRedisSecurityConfigurationTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationStorageFailureTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodecTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/RedisSessionSecurityIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java \
  Backend/src/test/java/com/saaserp/erp/security/SessionCutoverDatabaseIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisAclIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisControlAclIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/TenantRedisCacheIntegrationTest.java \
  compose.yml \
  docs/tenant/phase07-stage01-security-design.md \
  infrastructure/redis/redis-security.conf.example \
  infrastructure/redis/session-security-cutover.sql \
  infrastructure/redis/users.acl.template \
  scripts/launch-restricted-web.sh \
  scripts/verify-execution-boundary.sh
git diff --cached --check
git commit -m "feat(security): isolate Redis access and authenticate sessions"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

Branch: `feat/tenant-provisioning`. HEAD:
`c19a1dacdd00a21d9eb458cc4c3f32bb90d140a8`. Index remains unchanged/unstaged.

### 02F + 02G hosted CI recovery — 2026-12-12 UTC

**Correction verified locally; hosted rerun pending owner commit/push.**
Failed [Backend job 150467354353, run 48923254580](https://github.com/Didula-NR10/SaasErp/actions/runs/48923254580/job/150467354353),
commit `6416d40979aed49fbfec02f0372e492e1f9b5c9f`. Logs were retrieved through
existing authenticated read access before editing and retained privately under
`/tmp/stage02fg-ci-recovery/`. No remote action was triggered.

Exact hosted result: **718 tests, 94 failures, 78 errors, zero skips**. Emitted
failure/error entries and individual method names are retained in
`/tmp/stage02fg-ci-recovery/failed-tests.json` (172 entries, including the
administrator class-setup failure). Affected suite summaries were:

| Suite | Hosted failure scope |
| --- | --- |
| CrossTenantSecurityIntegrationTest | Nine Redis-dependent methods errored |
| AuthenticationIntegrationTest | 93 assertions failed; five errors |
| RedisSessionSecurityIntegrationTest | All nine methods errored |
| AccountProtectionIntegrationTest | All 40 methods errored; initial Redis failure prevented cleanup and later seeds collided on hostname uniqueness |
| PlatformAdministratorAuthenticationIntegrationTest | Class setup failed before the normal 26 tests could execute |
| RedisControlAclIntegrationTest | Connection failure and failed expected-auth-denial assertion |
| RedisAclIntegrationTest | Five connection-using methods errored; metadata-only factory assertion passed |
| TenantRedisCacheIntegrationTest | Eight connection-using methods errored; missing-context assertion passed |

Root cause is proven by the job's Docker creation command publishing only
`6379:6379`, successful in-container ACL/TLS fixture installation, then repeated
`Connection refused` at `localhost/127.0.0.1:6380`. Hosted Maven runs on the runner
with `REDIS_HOST=localhost`; the restricted factories and integration tests use
TLS port 6380. Local acceptance used Docker-network DNS `redis:6380`, which bypasses
host port publication. The duplicate-hostname errors are cleanup fallout, not a
migration or uniqueness defect. No TLS certificate, credential or ACL denial is
reported as the initiating failure.

Necessary correction only:

- Publish `6380:6380` alongside the existing setup port in the hosted Redis service.
- Add an independent exact port-contract guard. It failed against the original
  workflow and passes after the one-line mapping correction.
- Application code, security assertions, TLS/ACL policies, migrations, coverage
  thresholds and scanner/CI policies remain unchanged.

Actual verification:

- Affected CI/Redis/security guards: **82 tests PASS; zero failures/skips**.
- Real restricted TLS login through a temporary loopback-only transparent TCP
  route to the preserved Redis service: PASS. This models runner-host access;
  TLS is neither terminated nor weakened, and server credentials/configuration
  are unchanged. Both loopback listeners were removed after verification.
- CI-style `REDIS_HOST=localhost` focused Maven: **26 tests PASS; zero failures,
  errors or skips**: session security 9, ACL 6, control/default identities 2,
  tenant cache 9. No bootstrap, database recovery or migrations were run.
- Accepted full local **743/743** and JaCoCo **92.25% lines / 72.83% branches** are
  reused because no Java, resource, dependency or migration implementation changed.
  Another full local Maven run is not justified by this workflow-only correction.
- Pinned changed-source Gitleaks: zero findings. The 34/30/48 evidence files
  remain byte-identical to HEAD, all three accepted stash identities are unchanged,
  and the index remains unstaged. Existing full-history limitations are not waived.
- Hosted confirmation remains pending a new run from the corrected commit; no
  hosted success is inferred from local forwarding. The original failed commit
  retains its old workflow configuration.

Changed files for this recovery only:

- `.github/workflows/backend-ci.yml`
- `.github/scripts/redis-session-security.test.mjs`
- `docs/tenant/phase07-stage01-security-design.md`

Owner-only commands (not executed by Codex):

```bash
cd /workspace
git add -- .github/workflows/backend-ci.yml .github/scripts/redis-session-security.test.mjs docs/tenant/phase07-stage01-security-design.md
git diff --cached --check
git commit -m "fix(ci): publish Redis TLS port for backend tests"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

Production activation, independent 02J gates and the documented Gitleaks
history limitations remain unchanged. Stage 02H has not started.


### 02H–02J execution — 2026-12-12 UTC

**02H local PASS; 02I local PASS; 02J automated local acceptance RECOVERED PASS.
Independent security review/sign-off remains OPEN. Stage 03 NOT STARTED.**
Implementation remains unstaged/uncommitted on `feat/tenant-provisioning`.
Provisioning and production activation remain closed. Prior hosted CI is owner-reported
green; all results below are local, with no new hosted CI or SonarCloud result claimed.

02H implements 65,536 encoded UTF-8 bytes/value, including empty values, 1,024 entries
and 8,388,608 managed payload bytes/company, retaining existing key and TTL limits.
One operator-preloaded EVALSHA performs overwrite accounting, deletion and expiration
cleanup bounded to 1,024 entries. All namespaces share the company's reserved quota
ledger. Reservations precede value writes; write failures may conservatively retain
quota. Errors propagate and missing scripts never trigger runtime EVAL/SCRIPT LOAD.
This bounds managed-cache writes; compromised same-tenant credentials still share
Redis's availability boundary. The deployed verification memory policy and fresh
hosted fixture match the 256 MiB/noeviction template. Production alert delivery at
80% memory utilization, rejected writes and quota denials requires operations evidence.

02I adds annotation-based controller, repository-port, separate JPA model, inner-layer
SQL/JPA access, cross-module contract and privileged-entrypoint guards. Negative
fixtures live outside Spring's application scan. The approved ErpApplication mode
dispatcher remains the sole non-config migration entrypoint exception, protected by
the existing process controls. A flat-package controller JDBC bypass was corrected
through an application service/port and infrastructure adapter, preserving the
same database function, session authority, SQL arguments and API assertions.

#### Owner-approved isolated Redis update

The earlier automatic approval rejection was resolved by the owner's explicit
approval in this conversation. The update executed successfully; no PowerShell
fallback or approval bypass was needed. Before mutation, TLS-authenticated default,
monitor and ACL-operator identities confirmed the same preserved Redis 7.4.12 service:
`run_id=2153200cd28694f5b2dd02db5bc4652354872a67`. Immediate pre-update memory was
2,044,824 bytes, with no existing keys in populated databases (empty-dataset SHA-256
`e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`).

Only the reviewed quota script, its eleven necessary additional commands for four
existing tenant test identities, and 268,435,456-byte/noeviction settings changed.
Script SHA-1: `af22c23726b40a499280dfe86139db1a245f0e89`.
Before/after checks confirmed unchanged service run ID, identity set, credential
files, TLS CA, non-command ACL fields, key/channel restrictions, data and expirations.
An independent read-only exact assertion confirmed each test identity's 20-command
allowlist, sole own-tenant key pattern, zero channels and pinned script presence.
No credentials, certificates, resources or customer data were recreated, removed
or rotated; no service restart, CONFIG REWRITE or production activation occurred.

| Actual local verification | Result |
| --- | --- |
| Preflight/build | Actual restricted PostgreSQL 17.12 login and Redis TLS verification PASS. Linux-native /tmp/stage02hij/repo; offline Java 21/Maven, existing services/caches/fixtures; authenticator resources regenerated after clean. |
| Focused implementation evidence reused | 46 tests PASS: architecture 24, cache adapter 19, management API 3. |
| Affected Redis regression after update | **41/41 PASS**, zero failures/errors/skips: cache 14, ACL 6, control policy 2, cross-tenant integration 10, authenticated sessions 9. |
| Final clean integrated attempt | **760 tests, 759 passed, 0 failures, 1 error, 0 skips**, across 85 suites. The sole error was unchanged TenantCredentialPostgresTest.twoIndependentCoordinatorsShareCompanyPhysicalAndQueueLimits receiving a fail-closed deployment-admission rejection. Every Redis regression passed. |
| Affected recovery through Maven verify | **12/12 PASS**, zero failures/errors/skips; same unmodified PostgreSQL credential/admission suite, deadlines, assertions and database privileges. Maven verify completed packaging and coverage. The precise lower-level cause of the earlier rejection was not captured by the existing redacting adapter; no specific root cause is asserted. |
| Combined final test evidence | **760 distinct tests PASS**, zero current failures/errors/skips. All other 84 XML suite reports are byte-identical to the clean attempt; only the affected 12-test suite was rerun. The clean attempt's one error remains recorded separately; no single all-green clean-run result is claimed. |
| Packaged process security | **PASS** with actual separate OS uid: compatible web starts, privileged files denied, invalid/conflicting modes rejected, no Flyway in web, clean environment/logs. |
| Final coverage from genuine execution data | Lines **4,730/5,126 = 92.27%**; branches **2,520/3,453 = 72.98%**. Includes the clean attempt and affected recovery; no thresholds, exclusions or security controls changed. |
| CI/security/scanner evidence reused | **166/166 CI/security guards PASS**, zero failures/skips; pinned Gitleaks 8.30.1 changed-code scan: zero findings. Unchanged implementation/configuration hashes verified in workspace and Linux snapshot. Historical/all-ref Gitleaks limitations remain unchanged. |
| Resource/isolation measurements | Actual 64 KiB UTF-8 boundary, 1,024 shared entries, 8 MiB managed payload saturation, deletion/expiration recovery, 100 competing byte-quota writes (one admitted into one remaining slot), concurrent overwrite accounting, and tenant B availability while A is saturated PASS. Observed service high-water **12,996,768 bytes**, final used memory **2,090,720 bytes**, cap **268,435,456 bytes**, **zero evictions**. This is not an owner-approved production capacity/SLO measurement. |
| Preservation | 34/30 evidence sources unchanged; 48 historical proof objects independently verified; three original stash IDs unchanged; index empty. Applied migrations, PostgreSQL infrastructure, frontend, CI workflow policies and coverage thresholds unchanged. |

The initial pre-approval run's 1 failure/22 errors were caused by the old Redis ACL/
script/memory fixture and are preserved under resume/prior-blocked-*. The earlier
invalid architecture entity fixture was moved outside Spring scanning before the
final clean attempt; migration and application-context regressions pass. No tests
were removed, assertions weakened, admission deadlines extended, migration checksums
changed or application identities broadened to obtain passing evidence. The final
clean attempt's separate admission error and successful affected recovery remain
visible under resume/clean-attempt-* and resume/admission-recheck.log.

02J criterion disposition (automated evidence; **independent sign-off not claimed**):

| Criterion | Current disposition |
| --- | --- |
| P07-AC-01 | Current trusted context/UUID mapping regressions pass; new routing remains closed. |
| P07-AC-02 | Actual restricted PostgreSQL qualified-SQL/role negatives pass. |
| P07-AC-03 | Runtime privilege and central history denials pass; actual OS process boundary passes. |
| P07-AC-04 | Existing consumer/payment authority controls retained; future privileged execution remains closed. |
| P07-AC-05 | Concurrent registry/provisioning acceptance remains assigned to Stages 03–04. |
| P07-AC-06 | Current fail-closed admission passes; future registry/quarantine scenarios remain Stages 03–05. |
| P07-AC-07 | Explicit migration/allowlist guards pass; no new migration executor enabled. |
| P07-AC-08 | Applied sources unchanged and migration tests pass; unsupported nontransactional execution remains prohibited; future recovery proof is not claimed. |
| P07-AC-09 | Existing fences/credential and separate-JVM admission evidence retained; future orchestration takeover proof remains Stage 04. |
| P07-AC-10 | Existing readiness/finalization eligibility regressions pass; future registry activation stays gated. |
| P07-AC-11 | Existing exact 720-hour/idempotency regressions pass. |
| P07-AC-12 | Existing expiry/renewal/REVIEW and data-preservation semantics retained. |
| P07-AC-13 | Local host/authentication regressions pass; deployed DNS/TLS/origin/proxy/direct-backend/reassignment evidence remains a deployment gate. |
| P07-AC-14 | Actual PostgreSQL/Redis credential boundaries, sessions, quota scripts and combined cross-tenant integration pass. |
| P07-AC-15 | Existing audit/redaction controls pass; no new privileged activation or audit-completeness claim. |
| P07-AC-16 | Local cache saturation, overwrite/expiry recovery, bounded rejection and other-tenant availability pass. Existing pool-load evidence retained; owner-approved one/ten/many-company capacity/SLO acceptance remains open for its assigned later capacity stage. |
| P07-AC-17 | Current guards/process checks and all distinct test evidence pass, with the clean-attempt admission error and affected Maven recovery separately recorded. |

A01–A08 and B01 retain earlier 02B–02G evidence and documented limitations; current
regressions do not close future end-to-end gaps. A09 now has actual updated-command
containment and exact policy evidence. A10 remains a deployment gate. A11 recovery
permission assignments, independent approvers and production key custody remain
owner decisions; affected recovery capabilities stay closed. B02/B03 pass locally.
Independent security review/sign-off remains OPEN; local automated acceptance does
not supply that approval. Shared-service availability, valid-cookie replay and
Gitleaks history limitations remain residual risks. Production ingress, key custody/
recovery, aggregate capacity/SLO and delivered alerting remain separate production
gates. Hosted CI/SonarCloud verification of these unstaged changes is not claimed.
**Stage 03 remains unstarted and requires independent review and separate authorization.**

Private evidence: /tmp/stage02hij/resume/{preflight.log,service-update.log,
final-acl-policy.log,focused.log,clean-attempt.log,clean-attempt-reports/,
admission-recheck.log,final-results.json,final-process-boundary.log,final-memory.log,
final-source-hashes.json}; reused guards/scanner/preservation evidence under
/tmp/stage02hij/. Current JaCoCo XML: repo/Backend/target/site/jacoco/jacoco.xml.
This continuation changed the canonical evidence and approved running Redis fixture;
implementation/configuration sources below are unchanged from the preceding execution.

Changed paths for 02H–02J:

- `.github/scripts/redis-session-security.test.mjs`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/PlatformCustomerAdminController.java`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/application/CustomerDecisionRepository.java`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/application/CustomerDecisionService.java`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/infrastructure/JdbcCustomerDecisionRepository.java`
- `Backend/src/main/java/com/saaserp/erp/shared/cache/application/TenantCache.java`
- `Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java`
- `Backend/src/test/java/architecturefixtures/ArchitectureViolations.java`
- `Backend/src/test/java/com/saaserp/erp/architecture/PrivilegedAccessArchitectureTest.java`
- `Backend/src/test/java/com/saaserp/erp/platform/coverage/ManagementApiCoverageTest.java`
- `Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java`
- `Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisControlAclIntegrationTest.java`
- `Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCacheTest.java`
- `Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/TenantRedisCacheIntegrationTest.java`
- `infrastructure/redis/redis-security.conf.example`
- `infrastructure/redis/users.acl.template`
- `docs/tenant/phase07-stage01-security-design.md`

Owner-only commands, after review; not executed:

```bash
cd /workspace
git add -- .github/scripts/redis-session-security.test.mjs \
  Backend/src/main/java/com/saaserp/erp/platform/administration \
  Backend/src/main/java/com/saaserp/erp/shared/cache \
  Backend/src/test/java/architecturefixtures \
  Backend/src/test/java/com/saaserp/erp/architecture/PrivilegedAccessArchitectureTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/coverage/ManagementApiCoverageTest.java \
  Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis \
  infrastructure/redis docs/tenant/phase07-stage01-security-design.md
git diff --cached --check
git commit -m "feat(tenant): enforce cache quotas and architecture boundaries"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

### Phase 07 Stage 03 — registry and safe initialization — 2026-12-12 UTC

**Local implementation and acceptance PASS. Stage 04 NOT STARTED.**
Owner explicitly authorized Stage 03 and confirmed Stage 02 hosted CI green.
This section is the canonical Stage 03 handoff. Local results do not claim new
hosted CI/SonarCloud success, independent security sign-off or production clearance.

Implemented under `platform.tenancy` with an application repository port, framework-free
state enums and an explicitly assembled infrastructure adapter. There is no HTTP
endpoint, component-scanned issuer bean, worker, scheduler or provisioning activation.
The existing `provision` execution mode still rejects startup.

| Stage 03 acceptance | Implemented behavior and actual evidence |
| --- | --- |
| Registry and lifecycle | Additive central V40 separates foundation, product resources, approved manifests, versioned event receipts, host reservations and audit. Database constraints/triggers preserve binding immutability and valid lifecycle edges; product readiness and paid periods are not activated. |
| Verified authority | Targets derive only from the existing verified billing event/current claim. Existing eligibility, payment retrieval, account/membership and selected-product checks are reused under bounded locks. Forged/stale claims and suspended authority deny. No caller tenant/schema/role/path or SQL input is accepted. |
| Safe initialization and ownership | Issuer-only fixed capability reuses unchanged Stage 02 authority issuance. One deterministic UUID schema, NOLOGIN owner/runtime/migration roles, owner-owned bootstrap marker, revoked PUBLIC/default privileges and no runtime marker/business grants. Actual native PostgreSQL ownership/replay assertions pass. |
| Idempotency and concurrency | One company foundation/job/schema identity; per-company/product immutable manifest binding; receipt unique by event/schema version. Concurrent duplicate plans converge under nonblocking company admission. Two paid products reuse the foundation; quarantining product B preserves A's resource state. |
| Migration readiness | Only approved `mobile_shop`/`salon` version 1 maps to `classpath:db/tenant-migration/foundation`; exactly one SQL file and its independent SHA-256 are pinned. Unsupported versions/products/paths reject. Tenant Flyway/history/business migration execution remains Stage 04 work. |
| Quarantine and data preservation | An existing unrecognized schema is never adopted, including matching UUID/owner naming. Quarantine persists without altering its schema OID, owner or existing objects. Recognized initialization replays validate exact marker shape/binding, ownership, object set, defaults and role paths; uncertain shared integrity quarantines resources. No drop/repair/adoption endpoint exists. |
| Controlled hosts | Exact normalized registered company host is reserved uniquely; reserved names reject. Bindings cannot be reassigned and HELD cannot silently return to RESERVED. Portal verification/ERP publication remain dormant until their later stage. |
| Audit and isolation | Service identity comes from PostgreSQL session_user; event/company/generation/manifest/correlation are recorded without credentials or claim tokens. Audit failure rolls back reservation and leaves paid time pending. Actual central, tenant and issuer logins reject table bypass, raw DDL, role assumption and unauthorized capability execution. |

The owner performed one necessary host installation using the prepared hash-pinned
PowerShell wrapper. It checked the preserved isolated container/volume/workspace/
cluster identity and applied additive installer 07 in the two isolated environment
databases without restarting or replacing resources, data, credentials or TLS.
A missing nested-definer EXECUTE permission was corrected using additive script 08
by the existing restricted central function-owner migrator. Installed 07/capability
source and applied V40 were preserved; fresh CI executes 05, 06, 07, 08 in that order.
An independent exact assertion also pins the hosted guard command including the
new Stage 03 guard. Existing setup, generated certificates, restricted identities,
scanner policies, analysis settings, timeouts and coverage thresholds remain intact.

The issuer adapter uses the accepted bounded pool/15-second whole-operation pattern,
requires at least 20 seconds of the existing 45-second billing lease and fails closed
on authority/transport errors. Production default transport requires effective
PostgreSQL-driver `verify-full` settings plus actual server SSL, rejects custom TLS
factories/hostname verifiers and honors JDBC URL override precedence. Six focused
policy tests cover downgrade/override, actual-SSL indication, transaction/pool bounds,
invalid claims and redaction. These are unit transport-policy checks; native PostgreSQL
tests reuse the separately attested isolated cluster/IP transport from Stage 02 and
do not assert deployed PostgreSQL TLS acceptance.

| Verification | Actual result |
| --- | --- |
| Service/CI preflight | Restricted PostgreSQL 17.12 identity PASS; protected Redis 7.4.12 TLS/identity, 256 MiB/noeviction and zero evictions retained. Existing services/dependency caches reused; no Docker rebuild/restart or database recreation. |
| Focused native Stage 03 | **11/11 PASS**, including ownership, replay, multi-product isolation, bounded concurrent reservation, quarantine, stale authority, host controls, immutable state, audit rollback and real-login denials. Test DDL/roles roll back; exact committed registry fixtures are cleaned. |
| Focused transport policy | **6/6 PASS** after effective JDBC URL/TLS precedence hardening. |
| Manifest and architecture | Manifest **3/3**, architecture **24/24 PASS**; all rerun in final integration. |
| Final clean offline Maven verify | **88 suites, 780 tests PASS; zero failures, errors or skips**. Linux-native `/tmp/phase07-stage03/repo`, generated authenticator resources recreated after clean. Packaging and JaCoCo completed. |
| Final Java coverage | Lines **4781/5180 = 92.30%**; branches **2556/3503 = 72.97%**. No thresholds/exclusions changed. |
| Actual packaged process boundary | **PASS**, separate OS uid: compatible web starts, privileged files denied, invalid/conflicting modes reject, no Flyway in web, clean environment/logs. |
| CI/security guards | **170/170 PASS**; final CI-hook checks **117/117 PASS** and final transport guard **4/4 PASS**. Independent exact installation/manifest/command-list assertions accompany configuration changes. |
| Source scanning | Pinned Gitleaks 8.30.1 changed-source scan and final CI/transport deltas: **zero findings**. This does not supersede documented history/all-ref limitations. |
| Installed capabilities and fixture footprint | Both isolated databases' installed initializer body matches reviewed source (SHA-256 `d9d645654b33eb10a7e88497741316b1cf6a6372974bcacc5def7f7dca4d7147`), private NOLOGIN owner and issuer-only execution. Two approved manifests; zero retained Stage 03 registry/schema/role fixtures. |
| Preservation | Every previously tracked migration and Stage 02 authority/credential source unchanged. 34/30 evidence sources byte-identical, all 48 proof objects independently verified; three stash identities unchanged; index empty. Frontend unchanged; no Git mutations or remote actions. |

Manifest SQL SHA-256:
`7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd`.
Earlier focused failures were test catalog probes correctly denied private schema
usage and the nested-definer grant fixed by 08; no privileges were relaxed for those
probes. Metadata tests use public catalog OIDs. A late transport-policy correction
required the final clean verification above; the earlier passing revision's reports
are preserved separately rather than counted as current acceptance.

**Local blockers: none.** Existing independent security review, production credential/
key custody and recovery permission assignments, deployed DNS/TLS/proxy/ingress,
capacity/SLO/alert delivery and Stage 03 hosted CI/quality-gate confirmation remain
open. No production activation, ERP admission/publication, subscription allocation,
outbox acknowledgement, migration executor, crash recovery or orchestration was added.
The initializer currently accepts only the pre-migration bootstrap marker; future
migration/history/object acceptance must use explicitly approved manifests and
fenced execution. Stage 04 still owes its lease/session-quiescence, deadline,
ambiguous-commit and migration-progress evidence. Applicable A01–A11/P07 gates remain
in force; this stage does not waive later acceptance obligations.
**Stage 03 is ready for owner review; Stage 04 needs separate authorization.**

Private evidence: `/tmp/phase07-stage03/{migration.log,bridge.log,installed-verification.log,
registry-final.log,transport-focused.log,all-guards.log,ci-hook-guards.log,
transport-guards.log,integrated.log,process-boundary.log,final-results.json,
final-source-hashes.json,preservation.json,gitleaks*.json}` and
`repo/Backend/target/site/jacoco/jacoco.xml`.

Changed paths:

- `.github/scripts/tenant-credential-pools.test.mjs`
- `.github/scripts/tenant-initialization.test.mjs`
- `.github/workflows/backend-ci.yml`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/application/TenantInitializationRepository.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/domain/TenantFoundationState.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/domain/TenantProductState.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantInitializationRepository.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantMigrationManifest.java`
- `Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql`
- `Backend/src/main/resources/db/tenant-migration/foundation/V1__tenant_resource_manifest.sql`
- `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java`
- `Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantInitializationRepositoryTest.java`
- `Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantMigrationManifestTest.java`
- `Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Stage03TenantRegistryPostgresTest.java`
- `infrastructure/postgres/07_configure_tenant_initialization.sql`
- `infrastructure/postgres/08_configure_tenant_initialization_bridge.sql`
- `infrastructure/postgres/tenant_initialization_capabilities.sql`
- `docs/tenant/phase07-stage01-security-design.md`

Owner-only commands after review; not executed:

```bash
cd /workspace
git add -- .github/scripts/tenant-credential-pools.test.mjs \
  .github/scripts/tenant-initialization.test.mjs .github/workflows/backend-ci.yml \
  Backend/src/main/java/com/saaserp/erp/platform/tenancy \
  Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql \
  Backend/src/main/resources/db/tenant-migration/foundation/V1__tenant_resource_manifest.sql \
  Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java \
  Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure \
  Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Stage03TenantRegistryPostgresTest.java \
  infrastructure/postgres/07_configure_tenant_initialization.sql \
  infrastructure/postgres/08_configure_tenant_initialization_bridge.sql \
  infrastructure/postgres/tenant_initialization_capabilities.sql \
  docs/tenant/phase07-stage01-security-design.md
git diff --cached --check
git commit -m "feat(tenant): add registry and safe resource initialization"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

## Stage 04–06 execution register — 2026-12-12

**BLOCKED — implementation present; native integrated acceptance incomplete.**
This supersedes the earlier protocol-only implementation checkpoint. Stage 03
hosted CI is owner-confirmed green; no new hosted run is claimed. No production
activation, Git mutation or Phase 08 work has occurred.

### Implemented execution and authorization

The standalone UID-10003 worker now uses `JdbcTenantProvisioningStore`, persistent
PostgreSQL claim/attempt/generation records, the accepted credential authorities,
actual scoped Flyway execution, committed disable/quiescence, strict native schema
inspection, bounded retry, durable quarantine and immutable activation receipts.
The consumer and issuer each use one bounded connection. No central migrator
credential is accepted by this worker. Its launcher scrubs inherited environment;
purpose/database-bound private key files require exact ownership and permissions.

Atomic finalization composes current billing eligibility, completed migration
inspection, fixed tenant-owned grants, runtime activation, exact hostname
publication, resource readiness, existing outbox acknowledgement, audit and the
original exact 720-hour allocation in one PostgreSQL transaction. A suspended
purchaser follows the existing REVIEW contract. Verified renewals use the existing
financial event and rotate runtime credentials through fixed capabilities.

The runtime service binds a trusted server session, current membership,
permission, MFA, paid period, product readiness and credential generation on the
actual tenant connection. Authority locks, a deferred commit check and server
transaction timeout fence revocation/expiry. Dynamic host publication retains
exact HTTPS Host/Origin validation. This graph is opt-in; production activation
remains disabled. The tenant Hibernate provider is kept inside the resource
service, preserving the existing central persistence unit.

The explicit tenant bundle contains immutable V1 plus V2 only; its independent
SHA-256 is `befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051`.
No clean/repair, recursive tenant root, automatic nontransactional migration,
customer-schema adoption or self-approved recovery path was added.

### Actual service and migration state

The owner reported PASS for the original Stage0406 installation, backend
attestation correction and strict-inspection/TOAST correction. Restricted local
migrators subsequently applied additive platform V41–V47 and billing V33–V35 in
both preserved databases and passed their compatibility checks. All these applied
migration bytes are now immutable. Original migration contents remain unchanged.

The preserved PostgreSQL verification cluster is
`sonar-6276bd6cbde1477fadc6df7bd80546c3`, endpoint `172.18.0.5`, PostgreSQL 17.12,
max_connections 100. Local native PostgreSQL uses the accepted explicitly pinned
isolated test transport; production connectors require verify-full TLS. The
accepted Redis service remains TLS-only for these fixtures, 256 MiB/noeviction,
with existing scoped credentials, namespaces and private CA. No Redis update was
performed in this continuation.

The latest native run failed **before provisioning acceptance**: the corrected
cleanup reached `DROP ROLE` and PostgreSQL returned SQLSTATE `2BP01` because the
second retained runtime role still had `CONNECT` on `hich_erp_test`. The
read-only inventory identified the exact grantor as
`hich_security_owner_test`. It covered both retained fixture IDs
`04a00000-09bc-43bf-9637-65b44dd7c5ff` and
`04a00000-465d-474d-b7e8-c5a87edcad73`, their six disabled/quiescent roles,
database and object ACL grantors, six `hich_dev`-granted memberships, four
global owner default-ACL dependencies, tenant-schema dependencies, and the
`tenant_admission` dependencies of both migration roles. The only fixture
database ACL was `CONNECT` for the second runtime role, granted by
`hich_security_owner_test`.

The unapplied test-only script 16 now revokes that exact database privilege
inside a private SECURITY DEFINER helper running as its actual grantor, before
any fixture role is dropped. It checks for unexpected database ACLs, memberships,
default ACLs and role dependencies; validates the roles are disabled and
quiescent; and retains only a narrowly preflighted `DROP OWNED ... RESTRICT` for
the two verified global default-ACL objects. It does not use broad `DROP OWNED`
or unrestricted `CASCADE`. The earlier record-alias error is corrected. The
helper's EXECUTE privilege is not granted to test-control, API, issuer,
consumer or PUBLIC identities. Applied migrations, scripts 10/14, script 15,
execution capabilities and `hich_erp` remain unchanged.

### Partial execution-fence installation and scoped resume — pending

Script 15 installs the remaining registered-tenant downstream DDL/history fence.
The protected functions validate actual login/PID/backend-start, current claim,
generation and a non-renewable server deadline. History guards reject arbitrary
mutation; strict inspection accepts only their exact function/types/names.
V47 starts the 15-second budget before credential and connection acquisition;
Java propagates that same absolute budget. The separate raw job-login test does
not use the Java migration watchdog.

Owner execution of the original wrapper partially succeeded. Read-only native
inspection of both databases confirmed:

| Database | Actual installed state |
| --- | --- |
| `hich_erp` | Both event triggers enabled; trigger functions owned by `hich_security_owner_dev`, event triggers owned by `hich_dev`; strict execution inspector installed. This committed installation is preserved. |
| `hich_erp_test` | Neither event trigger nor event-trigger function installed; previous inspector and script-14 cleanup still installed. Both retained synthetic QUARANTINED fixtures remain. Test validation rolled back. |

Both databases retain platform V41–V47 and billing V33–V35 with matching applied
checksums. Actual function-body SHA-256 evidence:

- Committed development inspector:
  `861930112a1dca504f0392d71d968f04e3c21fbbe093c8b7aee1171997cc2112`.
- Committed DDL/history event functions:
  `40aadf67aa02a8eefbb74ef0b31fb79112ef9d349bec00642b0df08a3c526930`,
  `70a70134270f638d12239956f20b6588bbcfe165717cd6c70e3f6cd9fdfe3e7d`.
- Unfinished test inspector:
  `6be1bb659c0eab7a82d87bcbb98e161a8d8eead089bf275aa7ab3a3f5e653c2d`;
  previous test cleanup:
  `8abcc8ca673692bf24f3d8486c1b31d152a1a70edf4ce93a7d65c125985867e1`.

The unsupported operation was reproduced directly on PostgreSQL 17.12 inside a
rolled-back transaction:

```sql
REVOKE USAGE ON SCHEMA tenant_admission
FROM hich_t_m_04a0000009bc43bf963765b44dd7c5ff_g1
GRANTED BY hich_security_owner_test;
-- SQLSTATE 0A000: grantor must be current user
```

Object ACL revocation cannot impersonate a different grantor with this clause.
The failed cleanup was running as `hich_dev`; the grants were issued by
`hich_security_owner_test`. The correction executes fixed revocations as the
issuing owner through the private helper, without SET ROLE, arbitrary SQL,
additional external grants or weakened fixture scope. Only unapplied script 16
was corrected; no applied migration or committed capability was edited.

The consolidated owner-only `/tmp/phase07-stage0406/Recover-ExecutionFence.ps1`
pins the corrected script 16
(`d9ecbfb59e244c1abf3e75be7e3974eb4ff1bff4d1ae28767782cc773c66d247`), the
complete install candidate
(`f02dc0791512dcfa56a90732610691842dec1f6cb93487da15f40dd1f3f2fded`), and the
rollback candidate
(`1a1215e4fb2093fa8d37a522c32ef73df258969229c0129e252e7253cbf41b68`), as well
as the unchanged applied script 15 and execution-capability bytes. Its read-only
preflight checks both fixture role/ACL/grantor/membership/default-ACL/dependency
inventories together. It validates the preserved container, volume, workspace
and cluster; checks `hich_erp` read-only; verifies the exact test-database
predecessor and fixture scope; then runs the full installation and both fixture
cleanups inside one bounded transaction ending in `ROLLBACK`. It verifies the
predecessor, retained fixture inventory and credential fingerprint were restored
before installing only the unfinished test-database corrections. Read-only
postconditions check the private helper ACLs, both event triggers and all ten
applied migration checksums. The wrapper SHA-256 is
`949b08ab02736d5fade44d423457e11ebe4acb5fe81e4421e70ac95fea70dfca`.

Do not run the earlier `Resume-ExecutionFence.ps1` or other incremental
installer. The updated focused provisioning guard passed **4/4**. This session
cannot access the preserved verification Docker container (`docker` is
unavailable); its available JDBC settings point to a different test database
with no retained fixture roles. Therefore the target database state and the
corrected privileged rollback transaction were not revalidated here, and no
installation was attempted. The target's exact post-failure transaction state
must be checked by the owner wrapper before it proceeds. Privileged rollback
validation and the test-only installation remain owner-only and pending:

```powershell
& ([scriptblock]::Create(((docker exec --user vscode saas2-workspace-1 cat /tmp/phase07-stage0406/Recover-ExecutionFence.ps1) -join "`n")))
```

**Do not rerun the original wrapper or repeat the committed development setup.**
The administrator credential is intentionally outside this container; no approval
control was bypassed. After owner PASS, continue affected native regressions,
capacity scenarios and the planned final integrated acceptance; none is waived.

### Verification evidence and remaining acceptance

- Focused worker/key/manifest tests: **35/35 PASS**, no failures/errors/skips.
- Current architecture guards plus the new durable-quarantine regression:
  **25/25 PASS**, no failures/errors/skips. Together these are 60 distinct focused
  Java tests; they are not native integrated acceptance.
- Affected CI/bootstrap/security/process guards: **58/58 PASS**, no skips.
  The revised provisioning subset subsequently passed **4/4**, including one new
  exact-grantor/helper-privacy guard (three existing cases reused).
- All current main/test sources compile on Java 21 using cached offline Maven and
  Linux-native storage. Applied V41–V46/V33–V35 hash preservation passed; V47 was
  subsequently pinned after its successful application. Whitespace check passed.
- Historical full regression retained: **807/807 Java, 115/115 Node PASS**;
  JaCoCo **92.39% lines, 73.28% branches**. These figures precede the current
  adapter changes and must not be reported as current integrated coverage.
- Current native suite: **FAIL**, latest attempted run 1 test/1 cleanup error.
  The expanded native suite is compiled but **not executed** while its cleanup
  prerequisite and event-trigger install remain pending. No successful native
  provisioning/activation result is claimed.
- Current final clean integrated verification, current JaCoCo, complete source
  secret scan, and approved capacity measurements: **NOT RUN**.

Compiled native cases cover atomic activation rollback, forged principals,
qualified cross-tenant SQL, revoked membership, commit/revocation locking, exact
host/origin/reassignment negatives, purchaser REVIEW, expiry rollback and billing
access, renewal, concurrent durable workers, duplicate polling, restricted-UID
execution, noisy-tenant overload and paused raw migration-session recovery.
Compilation is not acceptance of these cases. Further in-scope failures must be
fixed after the administrator install; no criterion is waived.

| Criteria | Evidence disposition |
| --- | --- |
| AC-01–04 | Accepted Stage 02 identity/privilege evidence retained; new transaction/worker native cases pending. |
| AC-05–09 | Durable adapter, closed bundle, reconciliation/quarantine and downstream fence implemented; new native concurrency/crash/deadline/recovery acceptance pending. |
| AC-10–12 | Atomic finalizer, current authorization and renewal integrated; rollback/race/expiry/720-hour native cases pending. |
| AC-13–15 | Exact publication/routing, scoped pool/Redis foundations and audit bindings retained/extended; new native acceptance pending. |
| AC-16 | Owner SLO below; no measurements executed. |
| AC-17 | 25 affected Java architecture/new-case checks and 58 CI/security guards passed; final clean integrated run pending. |

### Owner-approved AC-16 capacity contract

Run **100 concurrent authenticated users**, evenly distributed across **1, 10,
25 companies**, with **120-second warm-up plus 600-second sustained workload per
scenario**. Read p95 <=500 ms; write p95 <=1000 ms; overall p99 <=2000 ms;
unexpected errors <=0.5%, counting normal admission rejections as failures.
Deliberate overload is separate. Require zero leakage, corruption, deadlocks or
limit violations; preserve existing pool/queue/cache/Redis limits. Record hardware,
workload mix, throughput, latency, errors and resource peaks.

The explicit test-only `Phase07Capacity` harness uses actual authenticated tenant
transactions, 80% inventory reads/20% atomic writes at one operation/user/second,
no retries, independent company markers, write reconciliation, PostgreSQL resource
sampling, actual Redis TLS monitor identity and memory/policy sampling. It is
outside the bounded default Maven suite. Planned commands after native stability:
`bash /tmp/phase07-stage0406/capacity.sh smoke`, then one full
`bash /tmp/phase07-stage0406/capacity.sh acceptance` (36 minutes). Neither command
has been executed. Local measurements will remain provisional; production-
equivalent capacity validation remains a release gate.

### Preservation and independent gates

All ten original findings remain OPEN pending independent review. Production
DNS/TLS/ingress/direct-backend posture, key custody/delivery/recovery, named
approvers and recovery permission assignments remain explicit gates. Automated
tests cannot substitute for human approval. No new recovery permission was
inferred. The documented retained-ref/full-history Gitleaks limitation remains;
a scoped source scan must never be substituted for historical PASS.

The accepted 34 fingerprints/30 reviewed findings/48 historical proof objects
remain the existing evidence baseline. No history/staging/remote mutation was
performed. Read-only inspection still shows all three original stashes:
`56e385d0c360953d80128f9e90d400fdc662a3a5`,
`1685b8b2a1fb2347a60da981f993a785cfe2558d`,
`c5f1093ae0227569b674898dc4c7afd0549ffa7a`.
Synthetic test catalog state is restored to each fixture's captured entry values;
earlier failed fixture cleanup changed isolated test publication timestamps, so
byte-exact recovery of those original test timestamps is not claimed. Production
catalog/customer data was not modified by these fixture operations.

### Exact changed paths and owner Git handoff

All implementation changes remain unstaged/uncommitted. The following inventory
is the current review scope; commit/push are **not recommended while acceptance
is blocked**. After engineering acceptance and owner review, the owner can run
this complete PowerShell command from the repository root on the existing feature
branch. It refuses a different branch and checks each Git result.

```powershell
& {
    if ((git branch --show-current) -ne 'feat/tenant-provisioning') { throw 'Expected feature branch' }
    $paths = @(
        '.github/scripts/tenant-provisioning.test.mjs',
        'Backend/src/main/java/com/saaserp/erp/config/TenantProvisioningCommand.java',
        'Backend/src/main/java/com/saaserp/erp/config/TenantRuntimeConfig.java',
        'Backend/src/main/java/com/saaserp/erp/platform/identity/application/PublishedTenantHosts.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/api/TenantResourceController.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/application/TenantProvisioningStore.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/application/TenantProvisioningWorker.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/application/TenantResourceQueries.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcPublishedTenantHosts.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantOperationFence.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantProvisioningStore.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantResourceQueries.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantMigrationExecutor.java',
        'Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantProvisioningManifest.java',
        'Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/FileCredentialMaterial.java',
        'Backend/src/main/resources/db/migration/billing/V33__atomic_tenant_activation.sql',
        'Backend/src/main/resources/db/migration/billing/V34__attested_worker_backend_identity.sql',
        'Backend/src/main/resources/db/migration/billing/V35__bind_activation_evidence_to_execution_uuid.sql',
        'Backend/src/main/resources/db/migration/platform/V41__durable_provisioning_and_activation_metadata.sql',
        'Backend/src/main/resources/db/migration/platform/V42__tenant_transaction_authority_and_routes.sql',
        'Backend/src/main/resources/db/migration/platform/V43__current_tenant_context_and_renewal_locks.sql',
        'Backend/src/main/resources/db/migration/platform/V44__tenant_assurance_commit_fence.sql',
        'Backend/src/main/resources/db/migration/platform/V45__release_ephemeral_tenant_contexts.sql',
        'Backend/src/main/resources/db/migration/platform/V46__downstream_migration_execution_fence.sql',
        'Backend/src/main/resources/db/migration/platform/V47__absolute_migration_step_budget.sql',
        'Backend/src/main/resources/db/tenant-migration/foundation/V2__tenant_activation_contract.sql',
        'Backend/src/test/java/com/saaserp/erp/platform/tenancy/application/TenantProvisioningWorkerTest.java',
        'Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/FileCredentialMaterialTest.java',
        'Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantProvisioningManifestTest.java',
        'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java',
        'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningFixture.java',
        'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningPostgresTest.java',
        'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07WorkerProcess.java',
        'infrastructure/postgres/09_configure_tenant_provisioning.sql',
        'infrastructure/postgres/11_configure_provisioning_backend_attestation.sql',
        'infrastructure/postgres/13_configure_provisioning_inspection.sql',
        'infrastructure/postgres/15_configure_provisioning_execution_fence.sql',
        'infrastructure/postgres/tenant_provisioning_capabilities.sql',
        'infrastructure/postgres/tenant_provisioning_execution_capabilities.sql',
        'infrastructure/postgres/tenant_provisioning_inspection_capabilities.sql',
        'infrastructure/postgres/tenant_provisioning_recovery_capabilities.sql',
        'infrastructure/postgres/tests/10_configure_provisioning_test_controls.sql',
        'infrastructure/postgres/tests/12_configure_provisioning_workload_fixture.sql',
        'infrastructure/postgres/tests/14_reconcile_provisioning_fixture_cleanup.sql',
        'infrastructure/postgres/tests/16_reconcile_provisioning_fixture_acl.sql',
        'scripts/run-tenant-provisioner.sh',
        '.github/scripts/tenant-initialization.test.mjs',
        '.github/workflows/backend-ci.yml',
        'Backend/src/main/java/com/saaserp/erp/config/AuthenticationConfig.java',
        'Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/HostPolicy.java',
        'Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcTenantCredentialControl.java',
        'Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java',
        'docs/tenant/phase07-stage01-security-design.md'
    )
    git add -- @paths
    if ($LASTEXITCODE -ne 0) { throw 'Staging failed' }
    git commit -m "Complete Phase 07 tenant provisioning and activation" `
        -m "Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>"
    if ($LASTEXITCODE -ne 0) { throw 'Commit failed' }
    git push origin HEAD:feat/tenant-provisioning
    if ($LASTEXITCODE -ne 0) { throw 'Push failed' }
}
```

    ### Continuation update — owner execution and native cleanup repair

    The owner ran `Recover-ExecutionFence.ps1` and supplied a PASS transcript. Its
    complete corrected installation/fixture-cleanup transaction rolled back
    successfully; the script then installed only the unfinished execution fence in
    `hich_erp_test`. It verified the committed `hich_erp` state unchanged. This
    supersedes the preceding section's pending execution-fence installation state.

    The subsequent native suite did **not** pass: all 14 cases errored during setup,
    execution or cleanup, so no provisioning acceptance is claimed. In the retained
    test fixtures, cleanup also needs to handle exact synthetic companies that have
    no registry row and no owner role. Script 16 now authorizes its private
    grantor-specific ACL helper against the exact fixture profile plus matching
    synthetic hostname, rather than requiring a registry row. It preserves exact
    grantor revocations, quiescence checks, scoped role cleanup, and the narrowly
    preflighted `DROP OWNED ... RESTRICT`; it adds no broad cascade or grants.

    The consolidated owner-only candidate
    `/tmp/phase07-stage0406/Repair-Phase07-NativeCleanup.ps1` pins:

    - Script 16 source: `820beb9e14276b92db1963a53d5ece8b2eb5b8fc40bbdac81f9ae094c201145a`.
    - Rollback validation: `313e395c4d4627e8108e3f852b2290370de05594dd1e5f473996c64392e467de`.
    - Test-only install: `739a1ce1de31f4a4fbc64d79e8ace16ad2e10d0056f2984c48e97172ef6008a9`.
    - PowerShell wrapper: `66b7a8dff9d9c00ee811e4f347127b6bbc46379deabdfb9a0d2eebe3c2d89897`.

    The wrapper verifies the preserved container/workspace/volume identity, checks
    `hich_erp` read-only, pins the exact currently installed test predecessors,
    validates cleanup of all scoped synthetic fixtures in a transaction ending in
    `ROLLBACK`, checks fixture/credential fingerprints and predecessor restoration,
    then installs only the two corrected test cleanup functions. It verifies
    post-install function ownership/private ACLs, fixture/credential fingerprints,
    and applied migration checksums. This new rollback transaction and installation
    have **not** yet been run; the target container is unavailable from this
    continuation. The updated focused provisioning guards passed **5/5** and
    `git diff --check` passed.

    Run the following only from the owner's PowerShell session to validate and
    install this isolated test-database repair:

    ```powershell
    & {
        $repair = & docker exec --user vscode saas2-workspace-1 cat /tmp/phase07-stage0406/Repair-Phase07-NativeCleanup.ps1
        if ($LASTEXITCODE -ne 0) { throw 'Cannot read cleanup repair script' }
        & ([scriptblock]::Create(($repair -join "`n")))
    }
    ```

    Wait for its PASS before rerunning the native suite. Stages 04–06 remain
    **BLOCKED** pending owner repair, native acceptance, approved capacity runs and
    final integrated verification. No Git mutation, applied migration edit,
    production activation, or Phase 08 work occurred.

### Continuation update — verified installed cleanup predecessor

The previous repair command failed before its rollback transaction. Read-only
inspection of both preserved databases found the exact cause: its helper-body
predicate expected `2c4586c5...` but the installed helper has
`e6ecd8c6...`, and its trigger-absence predicate rejected the two enabled
execution-fence triggers. `e6ecd8c6...` is the exact predecessor pinned in
the successful `Recover-ExecutionFence.ps1` postcondition; the installed
function owners, ACLs, security-definer settings, fence bodies and trigger
targets match that committed state. The corrected wrapper requires those exact
hashes, owners, private ACLs and enabled trigger targets in both databases.

The proposed cleanup also needed column-level `SELECT` on exactly
`platform.company_profiles(company_id,business_name)` for the NOLOGIN private
test helper, and its dependency guard needed to recognize the migration role's
existing `CONNECT` dependency on **only** `hich_erp_test`. No table-wide read,
other-database dependency, broad grant or cascade is authorized. Read-only
evaluation of the exact pending dependency guards passed for 17 retained
synthetic fixtures. The corrected predecessor and applied-migration guards
passed read-only in both databases; the affected independent provisioning
guards passed 5/5; `git diff --check` passed. Full cleanup rollback and native
acceptance remain **unverified** until the owner runs the protected command.

The replacement owner-only wrapper is
`/tmp/phase07-stage0406/Repair-Phase07-NativeCleanup-VerifiedState.ps1`
(SHA-256 `526933b0ebc87690e4f91bff52586218650619c1cd93f46bde1ac9fe9c992725`).
It pins script 16 `e07f84899ef0a8fdfec10aec59bc5fa8176c2475eea1c658b307fab4771aa282`,
rollback SQL `bb52abb6cef6aff0b96547a649d2532c1fa829e250e0425ff50ab85f180983d4`,
and install SQL `bd85a9bd1ee9e5352e7afffd24709b9841b4240fd538f094e338119cd55341e5`.
It first runs complete scoped cleanup in a transaction ending in `ROLLBACK`,
checks fixture and credential fingerprints and predecessor restoration, then
installs only the two corrected isolated-test cleanup functions and the narrow
column grant. The earlier wrapper is superseded. No protected database edit
has been made by this continuation.

### Continuation update — fingerprint attestation correction

The owner ran the verified-state wrapper. Both database predecessor and
applied-migration checks passed, but the command stopped at the pre-repair
fingerprint, before rollback validation or installation: PostgreSQL rejected
`text || "char"` for `pg_default_acl.defaclobjtype`. The corrected wrapper
explicitly casts that field and every other catalog, enum and boolean
fingerprint operand to `text`. The fixture fingerprint executed read-only
against the preserved test database and returned a 64-digit digest. The
credential fingerprint parsed and typechecked read-only; its `pg_authid`
execution is restricted to the external administrator. The prior predecessor
and migration guards had already passed; no repair was committed.

The corrected wrapper is
`/tmp/phase07-stage0406/Repair-Phase07-NativeCleanup-ValidatedFingerprints.ps1`
(SHA-256 `7a7c0f5818cf8e60a499ec912f30c4f1cc92911f76d42e17d778710ceac3143f`).
It pins the same script 16, rollback SQL and install SQL hashes above and
retains complete scoped rollback validation before the test-only install.
Native acceptance, capacity evidence and final integrated verification remain
pending the protected repair.

### Continuation update — native migration fence diagnosis

The owner confirmed the corrected cleanup wrapper PASS. A focused native run
then reached live delivery but exposed retained synthetic fixtures older than
the provisioner key-file timestamp. The fixture recovery now selects only the
exact `04a00000-` synthetic company ID, `Phase07 native fixture` profile and
matching hostname, while excluding live worker claims. The first native case
then revealed that evicting an active Hikari issuer connection before its
network-timeout reset masked the database error. The issuer now marks its
single connection for eviction on normal close. The next run reached Flyway.

Flyway baseline hit SQLSTATE `42501`: the installed migration-history event
trigger's security-definer function called `to_regclass` on a tenant schema
before acquiring its scoped owner role. The additive, unapplied
`17_correct_provisioning_history_fence.sql` compares the DDL event object OID
against `pg_class`/`pg_namespace` instead. The first owner rollback validation
rejected an ambiguous `IF` expression with SQLSTATE `42601`; no correction was
installed. Both databases still have predecessor body
`70a70134270f638d12239956f20b6588bbcfe165717cd6c70e3f6cd9fdfe3e7d`,
the exact private owners/ACLs, and enabled history triggers. The corrected
predecessor and postcondition assertion blocks and function body parsed
read-only in both databases. The updated CI policy guards passed **9/9**.
The hash-pinned owner correction remains pending; native acceptance, capacity
and integrated verification are **not** claimed.

### Continuation update — exact Flyway history key

The owner reported PASS for the corrected history-fence installation in both
preserved databases. The next focused native migration reached Flyway's
generated history-table script and failed at its line 14 with SQLSTATE
`42501`, `Unapproved tenant migration command`. Inspection of the cached
Flyway PostgreSQL 12.11.0 class identified that statement as the single
`ALTER TABLE ... ADD CONSTRAINT "flyway_schema_history_pk" PRIMARY KEY
("installed_rank")` statement. The existing DDL start fence rejects every
`ALTER TABLE` tag. Additive, unapplied
`18_allow_exact_flyway_history_key.sql` permits only the exact generated
statement for the already fenced tenant migration session, preserving denial
of all other ALTER TABLE commands. Its strict predecessor and postcondition
blocks and trigger body parsed read-only in both databases; affected CI
guards passed **9/9**. The owner-only rollback-then-install wrapper is
`/tmp/phase07-stage0406/Correct-Phase07-HistoryKey.ps1` (SHA-256
`0fa036081ff4cc3701183ac5d461c8eccaf7bf724f6e78d24d73d5e13e0052b2`),
pinning the script at
`1a45f8b537051d4606936bd59e2ecb8fe47a159851f5f471dc69607e279b7ba8`.
Its owner execution is pending. No native acceptance or capacity PASS is
claimed.

### Phase 07 final-acceptance continuation — 2026-12-13 UTC

This update supersedes the earlier pending-install notes above: the owner
reports the latest administrator repairs passed. Native fixture
corrections now restore the exact synthetic hostname before cleanup, select the
second purchased product before its activation, attest ingress only after
registry reservation, and hold both worker paths at migration until external
ingress attestation completes. The dedicated-UID child now uses only
world-readable temporary copies of dependency jars; `/home/vscode` is not
traversable by UID 10003. Its focused native test passes **1/1**.

The latest complete native run reports **14 tests, 1 failure and 1 error**.
The host-reassignment teardown and overlapping-product cases pass. The
remaining concurrent-worker case exposed an actual PostgreSQL race, not a
fixture-only failure: two independent tenant preparations concurrently issue
`GRANT CONNECT` against the same `pg_database` ACL and one fails with
`tuple concurrently updated`. `infrastructure/postgres/tenant_security_capabilities.sql`
now serializes that database-wide ACL update with a transaction-scoped,
database-keyed advisory lock. The preserved `hich_erp_test` installation still
has the old function body; no owner/admin installer was available here to
apply the updated capability. Do not retry native acceptance until the owner
applies that function update to TEST. No applied migration was changed.

Affected Node CI guards pass **9/9**; workspace `mvn -o -B -ntp
-DskipTests test-compile` passes. The approved 100-user
capacity scenarios and final integrated Maven verification remain BLOCKED
until the native concurrent-worker acceptance passes. Prior 34/30/48 evidence,
three stash records, applied migration checksums, and database recovery state
were not modified or re-collected.

### Phase 07 continuation — second shared-ACL race identified

The owner reported PASS for `Install-Phase07-DatabaseAclLock.ps1`. Independent
read-only inspection of `hich_erp_test` verified
`prepare_tenant_authority(uuid)` at body SHA-256
`f96545dbb2a82ba50d198f0b9598bad07f85ba191e521e99cca7db8b45eeed65`;
its owner, `SECURITY DEFINER`, `proconfig`, exact ACL and effective privileges
remain unchanged. After this install, native acceptance ran **14 tests: 13
passed, 1 failed, 0 errors**. The remaining concurrent-worker assertion
returned `BLOCKED` during activation.

A bounded reproduction captured the underlying PostgreSQL error:
SQLSTATE `XX000`, `tuple concurrently updated`, while granting `USAGE` on the
shared `tenant_admission` schema to a per-tenant runtime role inside
`manage_tenant_credential`. This is a second genuine shared-catalog ACL race,
not a fixture failure. The capability sources now use transaction-scoped
advisory locks for database ACL mutations and shared `tenant_admission`
schema/function ACL mutations, including credential staging, migration
configuration, runtime activation and revocation. No ACL grants were expanded.

Fresh hosted CI already installs these sources through administrator scripts
06 and 09 for both databases. The independent initialization guard now checks
those includes and the shared-lock placement; the affected Node guard suite
passes **9/9** and `git diff --check` passes. Corrected source hashes are
`tenant_credential_capabilities.sql`:
`a76b87c7606c3721e2fa5357aedaa9e68f10ed8ee6acf99ff85ffe26b09303b6`, and
`tenant_provisioning_capabilities.sql`:
`df28c1e3f9d4bd80cbbccc2e52ff20fc290a8d8d232322f90ca45fd2c7737ba2`.

The TEST-only rollback-then-install wrapper is
`/tmp/phase07-stage0406/Install-Phase07-SharedAclLocks.ps1` (SHA-256
`91f5a7ce6f114ffcdcdaad477a3740a4ae68ed85420ef65969eef5a802cb9e34`).
It pins the actual installed predecessor body hashes, corrected source/body
hashes, function owner/security/configuration/ACL and effective grants. It
validates replacement and rollback before committing only the three corrected
functions in TEST. At this checkpoint, owner execution is pending:

```powershell
$path='/tmp/phase07-stage0406/Install-Phase07-SharedAclLocks.ps1'; if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -cne '91f5a7ce6f114ffcdcdaad477a3740a4ae68ed85420ef65969eef5a802cb9e34') { throw 'Installer SHA-256 mismatch; refusing to run.' }; & $path
```

At this checkpoint, native 14/14 acceptance, capacity smoke, approved 100-user
scenarios and final integrated Maven verification remain **BLOCKED** pending
this owner-only install. See the latest continuation below for subsequent
results. Applied migrations, database recovery, the prior 34/30/48 evidence and
three stash records remain untouched; no Git operation was performed.

### Phase 07 continuation — native pass; Redis prerequisite blocks capacity

The owner reported PASS for the hash-pinned shared-ACL installer. An independent
read-only connection to the preserved TEST database verified all four installed
capabilities at their pinned body hashes: `prepare_tenant_authority`,
`manage_tenant_credential`, `configure_migration_step`, and
`activate_tenant_attempt`. All retain the expected owner,
`SECURITY DEFINER`, `proconfig`, exact ACLs and effective EXECUTE privileges;
verification passed **4/4**.

Native acceptance then passed **14/14** (0 failures, 0 errors). The required
one-company capacity smoke did not produce an SLO result: after database fixture
setup, its Redis monitor failed to connect to `redis:6380` (resolved address
`172.18.0.2`, connection refused). No Redis process is running in this workspace,
and Docker CLI is unavailable here, so no service restart or container change
was attempted. The smoke report was not created. The approved 100-user scenarios
and final integrated Maven verification were not run because the required smoke
prerequisite is unavailable.

No migration, privilege, or Git state was changed. Resume capacity acceptance
only after the existing TLS Redis monitor endpoint is restored and reachable;
then require smoke PASS before running the approved 1/10/25-company scenarios
and one final integrated Maven verification.

### Phase 07 continuation — Redis restored; capacity gate fails

The owner reported PASS for the hash-pinned `Resume-Stage02FG.ps1` recovery
wrapper (SHA-256
`3304da5ef19317988626c22308ce6d9be0371d73e4f89cb1908d72ee7ca494c3`). The
preserved Redis service and volume were reused. The accepted Redis recovery
utility reapplied TLS/ACL runtime settings from the preserved credentials;
TLS login as the restricted identity passed, and the required credential/TLS
file manifest still matches **10/10**. The capacity monitor connected over TLS
and verified its ACL, 256 MiB `noeviction` policy and runtime memory limit.
No data flush, container recreation or TLS disablement occurred.

Native Phase 07 acceptance remains **14/14 PASS**. The post-recovery capacity
smoke completed 1,000 samples but **failed** its error-rate SLO: 626 rejected
operations (**62.6%**); read p95 127 ms, write p95 121 ms, overall p99 163 ms.
There was no observed data leakage/corruption or deadlock; successful and
observed writes both equaled 83. This is a workload SLO failure, not a Redis
connectivity failure.

The approved 100-user scenarios were attempted:

| Companies | Samples | Errors / rate | Read p95 | Write p95 | Overall p99 | Integrity |
| ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 1 | 60,000 | 34,754 / 57.92% | 105 ms | 105 ms | 135 ms | No leaks/deadlocks; writes matched |
| 10 | 60,001 | 30,339 / 50.56% | 1,053 ms | 1,055 ms | 1,263 ms | No leaks/deadlocks; writes matched |
| 25 | No completed report | PostgreSQL read timeout, followed by rejected post-run verification | — | — | — | Acceptance incomplete |

The 25-company run encountered SQLSTATE `08006` / `SocketTimeoutException`
while reserving a tenant connection, then `AccessDeniedException` during final
write verification; it produced no SLO report. Do not treat this as fixture-only
or a pass.

That failed run left one synthetic `Phase07 native fixture` company with its
test-mutated hostname and two modified catalog plans. A guarded cleanup restored
the exact hostname, removed only that synthetic fixture using the existing
fixture cleanup, and restored the V14 catalog baseline. Post-cleanup read-only
verification found zero Phase07 fixture companies, four available products with
provisioning disabled, eight draft plan versions and zero published versions.
No migration or implementation files were changed.

After fixture restoration and generation of the required TEST-only authenticator
certificates, the final integrated `mvn -o -B -ntp verify` passed: **830 tests,
zero failures, zero errors, zero skips; BUILD SUCCESS**. The earlier attempts
without fixture cleanup/generated test resources are superseded by this result.

**Overall Phase 07 acceptance: FAIL** because the smoke and 1/10-company SLOs
failed and the 25-company scenario has no completed result. The final Maven and
native acceptance pass do not override the capacity gate. No Git operation was
performed.


### Phase 07 final capacity diagnosis — 2026-12-13 (policy decision pending)

**Status: BLOCKED on owner resource-policy decision; local capacity acceptance remains FAIL.**
The accepted 14/14 native and 830/830 integrated results precede any capacity
correction and remain unchanged. No production code, applied migration, resource
limit, database privilege, Redis setting, or Git state was changed in this
continuation. Diagnostic instrumentation existed only in the disposable
`/tmp/phase07-stage0406/work/Backend` build and is not a source correction.

The baseline one-company smoke had 626/1,000 errors (62.6%), 2 tenant physical
connections, 1 generation, and a peak deployment queue of 4. The 600-second
one-company run had 34,754/60,000 errors (57.92%) with the same physical and
generation peaks. The ten-company run had 30,339/60,001 errors (50.56%), 20
physical connections, 10 generations, and a peak queue of 24. Redis memory stayed
below 1.3 MiB in these reports; zero evictions were reported. The captured
process CPU load averaged 2.2% for the long one- and ten-company runs; peak
cgroup memory was 2.75 GiB and 2.69 GiB, respectively. These data do not show
PostgreSQL server capacity, Redis memory, or JVM CPU exhaustion as the cause of
the one-company admission failures. They do not establish complete PostgreSQL
query-plan or lock telemetry for the unfinished 25-company run.

Four independent 12-second one-company diagnostics, using the identical
100-user/one-operation-per-second mix and unchanged production limits, recorded
measurement-window errors of 551, 544, 556, and 540 out of 1,000 samples. In the
three classified runs **every observed rejection including warm-up** was the local
per-company in-flight guard: 677/677, 695/695, and 671/671; global guard,
provider, authority binding, SQL work, and commit failure counters were zero. Counts differ
from measurement-window errors because the classifier includes warm-up. The
instrumented successful-path mean across 530 operations was 63.29 ms for
provider acquisition, 4.28 ms for authority binding, 0.43 ms for SQL work,
3.25 ms for commit and 12.91 ms for release. Provider components included
27.08 ms authorization, 17.09 ms validation, and 14.75 ms pool acquisition;
release included an 8.70 ms current-authority check. These are elapsed means
under contention, not standalone database query times or p95 values. The security
checks and reset were retained. At roughly 84 ms total slot occupancy, four
in-flight slots can complete at most about 48 operations/second for one company,
while the approved workload sends 100/second. A mean below 40 ms would be
required even before scheduling variation; the observed one-company error rate
follows from the local admission policy. The workload did not serialize or retry.

The 25-company case has an independent structural limit: both
`BoundedTenantConnectionProvider.MAX_GENERATIONS` and the applied V39
`platform.reserve_tenant_pool` function cap simultaneously live/draining
generations at 12, while the approved scenario concurrently operates 25
companies. Idle eviction permits churn but cannot provide 25 simultaneously
active generations. Its prior `08006` read timeout and failed post-run
reconciliation remain unresolved; the exact 25-company error distribution is
unmeasured. No 25-company PASS or complete integrity claim is made.

A bounded policy candidate for owner review is 12 local in-flight operations per
company and 25 deployment-wide generations, preserving 2 physical
connections/company, 24 physical deployment-wide, 64 queued acquisitions, and
the 2-second deadline. Twelve local slots provide measured mean concurrency
headroom for the one-company rate; 25 generations is the mathematical minimum
for 25 active companies. These are **proposed ceilings, not approved changes or
a predicted PASS**. The 25-generation correction requires an additive platform
migration and a matching Java constant; applied V39 must remain byte-identical.
After owner approval, implement the bounded changes, run focused regression and
a short smoke, and diagnose any remaining control-pool or database bottleneck
before repeating each failed capacity scenario. The separate overload test and
all security/tenant isolation assertions remain required. No owner-only Git
commands are recommended until the complete local capacity and final integrated
acceptance pass.


### Owner-approved bounded capacity policy — 2026-12-13

The owner approved raising local per-company in-flight operations from 4 to 12
and deployment-wide live/draining generations from 12 to 25. The approved
physical limits remain 2/company and 24 globally, with 64 queued acquisitions
and the 2-second acquisition deadline. The runtime and V48 additive platform
migration implement the new ceilings; applied V39 remains unchanged. Earlier
12-generation statements in the historical baseline describe the prior policy.
The approved SLOs, independent 25-company timeout/reconciliation investigation,
and complete capacity matrix remain acceptance gates.


### Bounded policy implementation and verification — 2026-12-13 (capacity FAIL)

The approved 12/25 change is implemented in `JdbcTenantResourceQueries`,
`BoundedTenantConnectionProvider`, additive platform V48, the capacity monitor,
and exact CI/unit guards. V48 replaced only `platform.reserve_tenant_pool` with
its prior role, login, guard-lock and two-generation/company checks intact and
its global generation threshold changed to 25. The restricted existing Flyway
migrator applied V48 to TEST and DEV; both validated platform 49 migrations and
billing 36 migrations. Applied V39 bytes and the 2/company, 24/global physical,
64 queue, and 2-second limits remain unchanged. The affected pool unit suite
passed 11/11 and the credential-pool CI guard passed 8/8. Its independent pinned
SHA assertion now reflects the already present three-line database ACL
serialization fix; the original 05 bootstrap hash assertion remains unchanged.

The first short post-policy one-company smoke **FAILED** with 558/1,000 errors
(55.8%), read p95 308.84 ms, write p95 328.95 ms and overall p99 456.24 ms;
peak tenant physical=2, generations=1 and queue=12. An instrumented disposable
build with the same 12/25 policy independently classified **680/680** failures
including warm-up as the local in-flight guard (554/1,000 measurement errors).
No provider, tenant SQL, commit, or global-admission failures were recorded in
that diagnostic. With 521 successful operations, mean physical-pool checkout
wait was 189.79 ms. Physical acquisition itself spent 3.20 ms in reset and
about 2.12 ms in connection verification/path setup; release spent 3.22 ms in
reset. The previously measured post-checkout current-authority validation
(~18.6 ms), bind (~4.3 ms), commit (~3.4 ms), release current-authority check
(~9.3 ms) and reset (~4.2 ms) occupy the two physical connections for roughly
40 ms/operation before business work. At the observed processing path, two
connections can complete only about 50 operations/second, versus 100/second
required. The 12-slot local limit therefore still rejects normal workload; a
higher local admission limit alone cannot increase physical throughput.
No further physical or queue policy change was made.

The independent short 25-company diagnostic provisioned all 25 synthetic
tenants, then reproduced SQLSTATE `08006` / socket read timeout in
`JdbcTenantConnectionAdmission.call` while reserving a physical connection.
A subsequent runtime-mediated write reconciliation was rejected, producing an
`INCOMPLETE` report. The 25-generation increase therefore did not resolve the
prior transport failure. The global physical budget is 24 while there are 25
active company pools; each pool can retain an idle physical connection and the
current pool manager does not evict a different company's idle physical session
on a new company's reservation. The 25-company test cannot establish its SLO
with that allocation behavior. This is a measured allocation conflict, not a
claim that PostgreSQL has exhausted its 100 server connections. The read-only
post-diagnostic check found zero synthetic companies, generations, physical
reservations, queue rows, budget claims, published plans or provisioning-enabled
products. Full V14 catalogue row equality remains to be rechecked.

The capacity harness now has a separate 25-company short diagnostic mode and
writes an explicit `INCOMPLETE` report on failure. Its final reconciliation uses
a new, short-lived, purpose-scoped TEST tenant login after closing runtime pools,
then checks all 128 owned marker rows and quantity/version equality. It does not
use runtime admission or retry workload requests. The first inspector attempt
using `SET ROLE` failed as expected because the migrator is not permitted to
assume the tenant owner; that attempt made no privilege change. The revised
restricted-login inspector succeeded in the subsequent one-company smoke:
70 successful writes matched 70 independently observed writes, with zero
leakage/corruption and deadlocks, but the smoke still **FAILED** at 613/1,000
errors (61.3%). This is a measurement of the unchanged physical throughput
limit, not capacity acceptance.

**Acceptance disposition:** local capacity **FAIL**; full 1/10/25-company
matrix and final integrated Maven verification on this source **NOT RUN** because
the required smoke did not pass. Prior 14/14 native and 830/830 integrated
results remain historical evidence only. Further policy change is expressly
outside the current owner approval. Any correction that relaxes approved
physical ceilings or security-check timing requires a separate owner decision;
no such change is inferred. Hosted CI, independent security review and
production-equivalent capacity validation remain external gates. No Git
mutation was performed. No owner staging/commit/push command is recommended
while acceptance is failing.


### Final short diagnostic correction and gate — 2026-12-13

The first 25-company diagnostic after independent-login reconciliation completed
with 63/63 write reconciliation, but the harness counted 1,042 samples in a
10-second measurement window because delayed warm-up requests were assigned by
actual execution time. The harness now assigns every tick to its scheduled
window, counts missed one-second ticks as explicit failures, and does not
launch catch-up requests for missed ticks. It records both scheduled rate and
dispatched operations; the read/write mix sequence is unchanged. This was a
test-harness correction, not a reduced workload or an altered SLO.

The one necessary short 25-company check after that correction produced exactly
**1,000 scheduled samples at 100/second**, with **172 missed ticks**, 669 errors
(66.9%), read p95 2,199.43 ms, write p95 2,137.31 ms and overall p99
2,449.31 ms. Successful and independently observed writes both equaled 75;
no leakage, corruption or deadlock was detected. Peaks were 25 generations,
24 physical reservations, 2 physical/company, 24 queued acquisitions and 29
PostgreSQL connections. The same physical reservation path produced SQLSTATE
`08006` in the two prior short 25-company diagnostics; this corrected check did
not log another socket timeout, but saturating 24 physical reservations and
missing 172 ticks still fails acceptance. Its complete report is retained at
`/tmp/phase07-stage0406/capacity-policy-diagnostic25/companies-25.txt` and
its execution log at `/tmp/phase07-stage0406/capacity-scheduler-diagnostic25.log`.
These are short diagnostics, not the approved 600-second scenario.

Affected native tenant isolation/deliberate overload tests passed **2/2** on
current source. Four affected tenant CI guard suites passed **21/21**.
Read-only installed-state verification in both databases confirmed V48 recorded
once, 25-generation enforcement and unchanged 24-global/2-company physical
checks. After the final checks, read-only inspection found zero synthetic companies,
physical reservations, generations, queue rows and budget claims; the TEST
catalogue retained four products, eight draft plans, zero published plans and
zero provisioning-enabled products. The final corrected one-company smoke
**FAILED** at 588/1,000 errors (58.8%), with exactly 1,000 scheduled samples,
no missed ticks, read p95 336.50 ms, write p95 308.67 ms, overall p99 398.70 ms,
peak 2 physical/1 generation/12 queued, and 97/97 independent write
reconciliation. Its report is `/tmp/phase07-stage0406/capacity-policy-smoke/companies-1.txt`
and execution log is `/tmp/phase07-stage0406/capacity-final-smoke.log`. The full capacity
matrix and final integrated Maven run remain gated behind smoke PASS.

Files modified by this bounded-policy continuation: `.github/scripts/tenant-credential-pools.test.mjs`,
`Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantResourceQueries.java`,
`Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProvider.java`,
`Backend/src/main/resources/db/migration/platform/V48__bounded_tenant_generation_capacity.sql`,
`Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java`,
`Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningFixture.java`,
`Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProviderTest.java`,
and this canonical handoff. All remain unstaged and uncommitted. The wider
pre-existing Phase 07 worktree remains intact.


**Final local status: FAIL / BLOCKED by the owner-preserved physical resource
policy and current security-check cost.** The 12/25 correction is installed,
but the measured physical service rate remains below the approved one-company
100-operation/second workload. The 25-company diagnostic saturates all 24
physical reservations, with 25 active generations, and fails despite completed
independent write reconciliation. No additional resource-policy change was
authorized; no physical-cap increase, queue increase, deadline extension,
security-check removal, workload reduction, or SLO change was made. Capacity
smoke never passed, so the approved 600-second 1/10/25 matrix and final
integrated Maven verification were correctly not run. The prior 830/830 Maven
and 14/14 native results predate this bounded-policy source; current focused
regressions are 11/11 pool unit, 2/2 native isolation/overload, and 21/21
affected CI guards. Final `git diff --check` passed. Owner review of a new
bounded throughput design or resource-policy decision is required before local
capacity acceptance can resume. No owner Git commands are supplied while local
acceptance is failing. Hosted CI, independent security review, and production
capacity certification remain unverified production gates.


### Physical resource architecture diagnosis — 2026-12-13 (policy proposal only)

**Status remains FAIL.** V48 and the accepted 12-in-flight/25-generation
correction are unchanged. This continuation made no production code, migration,
database policy, credential, container, or Git mutation. Timing/failure
instrumentation ran only from the disposable `/tmp/phase07-stage0406/work`
build. A trial SQL activity-state metric was removed from the permanent
capacity harness because the restricted inspector cannot see other sessions'
states; Hikari's own counters supplied the checked-out/idle evidence instead.
The permanent harness still compiled. Existing 11/11 focused pool tests, 2/2
native security/overload checks, and 21/21 affected CI guards are reused,
not misreported as newly run.

#### Exact short-run failure distribution and workload fidelity

| Diagnostic | Scheduled measurement samples | Measurement errors | All failures including warm-up | Classified causes across all 1,200 scheduled ticks |
| --- | ---: | ---: | ---: | --- |
| 1 company, 100 users | 1,000 | 559 (55.9%) | 684 | 684 local per-company in-flight rejection; zero other classified failures. |
| 25 companies, 100 users | 1,000 | 673 (67.3%) | 766 | 216 global in-flight admission rejection; 391 bounded-provider rejection; 159 missed one-second ticks. |

Both diagnostics scheduled exactly 100 operations/second for 2 seconds warm-up
plus 10 seconds measurement, with unchanged 80/20 read/write mix and no workload
retry. The one-company run dispatched all 1,200 ticks. The 25-company run
dispatched 1,041 and counted the remaining 159 missed ticks as errors rather
than sending late catch-up bursts. The 25-company provider's internal stage
counters recorded 47 caller acquisition timeouts, 37 transient Hikari checkouts,
9 post-checkout validation failures and 1 other pool-acquire SQL failure;
these internal counters can overlap a caller timeout and are **not** added to
the exact top-level distribution. Earlier short runs reproduced SQLSTATE
`08006` during `reserve_tenant_physical`; this instrumented run did not log a
new transport timeout. One-company writes reconciled 94/94; 25-company writes
reconciled 80/80 independently. Leakage/corruption and deadlock counters were
zero. Exact synthetic cleanup after both runs was read-only verified: zero
Phase07 companies, generations, physical reservations, queue rows, budget
claims, published plans or provisioning-enabled products.

#### Physical holding and idle capacity

The one-company run measured **516 completed physical holds**, mean **46.30 ms**,
p50 **45.55 ms**, p95 **60.30 ms**, p99 **72.56 ms**. Mean Hikari checkout wait
was **188.28 ms** with both per-company physical slots occupied. Post-checkout
client validation averaged 18.70 ms and post-commit current-authority check
9.65 ms; acquire/release session reset averaged 3.16/3.23 ms. Business SQL work
in the earlier phase profile averaged under 0.5 ms; the dominant time is
security/control and waiting, not the eight-row read or single-row update.
Little's law at the required 100 operations/second gives **4.63 concurrently
held physical connections on average** (100 x 0.04630), so at least **5** are
needed even with perfectly even arrivals. Applying the observed p95 hold to the
same rate gives 6.03, or **7** slots before burst and rotation margin. Two
physical slots cannot deliver the approved one-company rate with the measured
required path. Even eliminating both ~3.2 ms session resets would leave about
40 ms average hold, still above the 20 ms/operation ceiling imposed by two
physical slots. Session reset was not weakened.

For 25 companies, all **24** global physical reservations and all 25 generation
slots were reached. Across 11 one-second samples with the physical cap full,
Hikari reported **9–19 idle** and **5–15 checked-out** connections, with up to
11 callers awaiting a pool connection. The 434 completed physical holds averaged
**291.86 ms** (p50 273.01, p95 495.62, p99 615.90 ms) under central contention.
At that observed mean, 100 operations/second needs ~29.2 simultaneously held
connections, already beyond 24, even before idle reservations. The maximum
PostgreSQL connection count sampled was 29 against configured 100; server
connection exhaustion was not observed. The current Hikari pool has minimum
idle zero but no explicit idle timeout; the cached HikariCP 7.1.0 bytecode sets
a **10-minute** default. An active 25-company workload revisits each company
far more often than 10 seconds, so simply using Hikari's 10-second minimum idle
timeout would not reclaim those continuously reused idle reservations. Reclaiming
an idle reservation also requires confirmed physical closure under the existing
admission protocol; closing a borrowed or ambiguous session is not allowed.

#### Central control and other resources

One completed one-company operation made approximately **16 bounded central
control checkouts**: 8 operation-fence, 6 credential and 2 admission calls.
Across 516 completions, measured mean checkout waits were 2.54, 3.37 and
4.39 ms, respectively, on the single runtime control connection. In the
25-company run, provider authorization averaged 230.44 ms, post-checkout
validation 167.73 ms and release current-authority check 103.25 ms. This is
central control contention in addition to physical capacity pressure; a
physical-only increase is **not predicted to pass**. PostgreSQL plan/lock
telemetry for individual protected functions and PostgreSQL container RSS
remain unverified with the available restricted identity. Redis memory stayed
near 2 MiB, and the 25-company process CPU load averaged ~5%; neither was the
observed bottleneck. The measured application cgroup peak was ~2.55 GiB, but
`memory.max=max` and that cgroup does not establish PostgreSQL container
memory headroom. A read-only attempt to query `pg_backend_memory_contexts`
was denied; no privilege was expanded.

No production optimization was applied under the existing resource policy.
Shortening the existing session reset cannot bridge the one-company physical
hold gap. Removing or moving client authority checks without a reviewed
replacement would change their revocation timing, even though server bind and
commit fences remain; that was not treated as a safe automatic edit. Idle-only
on-demand eviction across local pools or replicas needs fair cross-process
coordination and confirmation of physical closure; unconditional eviction would
create repeated connection/login churn and is not a proven throughput fix.

#### One consolidated owner-review proposal (conditionally approved, not installed)

1. **Physical ceilings:** 8 connections/company across live/draining
generations, 56 physical connections deployment-wide. Eight provides one slot
above the 7-slot p95-rate estimate for the one-company case. Fifty-six covers
one hot company at 8 plus 24 other companies at their current 2 each; the
25-company case can retain two/company without exceeding the ceiling. Keep
25 generations, 12 in-flight/company, 64 queued acquisitions and the 2-second
acquisition deadline. Match the tenant role connection limit, Hikari pool,
Java guard and additive PostgreSQL functions; preserve V39/V48 bytes.
2. **Central control:** bound runtime control at 2 connections and reserve one
worker/control connection, raising the deployment-wide control ceiling from 2
to 3. Coalesce repeated client current/credential reads only through an
explicitly reviewed server-authority contract that preserves fresh bind and
commit checks. The 16 calls/operation and measured wait prove that physical
capacity alone is insufficient; neither a 2-connection control pool nor
coalescing is claimed to guarantee the SLO before focused smoke evidence.
3. **PostgreSQL and memory:** retain `max_connections=100`, shared buffers
128 MiB and work_mem 4 MiB. Worst reviewed ceilings are 56 tenant + 8 central
web + 4 worker + 3 control = 71 application connections. With 3 reserved server
slots and 12 maintenance slots, **14 further slots** remain. The physical
increase permits up to 32 more PostgreSQL backends than today. Require an
owner-supplied PostgreSQL container memory limit/peak RSS and observed
per-backend growth before installing the higher ceiling; do not infer memory
safety from the application cgroup or the 4 MiB work_mem setting.
4. **Fairness and recovery:** preserve company isolation, no shared tenant
login, immutable credential/transaction fencing and confirmed server-side
physical closure before capacity reuse. Admit new companies fairly; reclaim
only verified idle reservations from pools above their guaranteed floor before
rejecting a new company, including across replicas. Never evict active/draining
work, expand the queue or silently retry workload operations. Test cold pools,
rotation, overload, orphan recovery and 1/10/25-company workloads before
acceptance.

The project owner conditionally approved this complete policy on 2026-12-13:
8 physical/company, 56 physical globally, 2 runtime control connections and
1 dedicated worker control connection, retaining 12 in-flight/company,
25 generations, queue 64, deadline 2 seconds and the approved SLOs. Installation
requires verified PostgreSQL/container memory headroom. The workspace has no
Docker executable or host socket and exposes only its own cgroup; the restricted
database role cannot read backend memory contexts. The PostgreSQL container
limit, current usage, peak usage and per-backend growth are therefore **unknown**.
The owner was asked for read-only container memory data. No migration, runtime
limit, role limit, configuration or test change has been installed under this
conditional approval.

Subsequent owner read-only evidence: PostgreSQL container has no individual
memory cap (`memory.max=max`), cgroup current 175,161,344 bytes, peak
320,184,320 bytes, swap current 8,634,368 bytes and zero OOM kills. Docker
engine RAM is 3,962,327,040 bytes; Docker stats reported 68.01 MiB for the
verification PostgreSQL, 34.18 MiB for the default PostgreSQL and 19.42 MiB
for Redis. Workspace was reported at 1.604 GiB; this workspace's later cgroup
read was 2,298,712,064 bytes. Using the higher workspace reading, the engine
has at most approximately 1,287,226,982 bytes left after the PostgreSQL peak,
default PostgreSQL and Redis snapshots. This is only a snapshot subtraction:
other Docker consumers and backend growth are not measured, so it cannot be
treated as allocatable headroom. Dividing it across 32 possible additional
backends gives only a 40,225,843-byte gross ceiling per backend before any
other workload or safety reserve.

A pinned, read-only SQL probe of the verification database confirmed
`max_connections=100`, 3 superuser reserved slots, 0 other reserved slots,
`shared_buffers=128MB`, `work_mem=4MB`, `maintenance_work_mem=64MB`,
`temp_buffers=8MB`, 8 worker processes, 8 parallel workers and 2 parallel
workers per gather. `autovacuum_work_mem=-1` inherits maintenance memory.
`pg_backend_memory_contexts` was denied with SQLSTATE 42501 for the restricted
runtime role. A per-backend RSS measurement and contemporaneous all-container
Docker memory snapshot have been requested from the owner. The memory gate
remains open until those measurements establish a safe margin under the
approved 32-backend increase; no installation or capacity run is authorized
by the current measurements alone.

At the owner's direction, one bounded, pre-policy TEST diagnostic ran with
25 companies, 2 seconds warmup and 45 seconds at 100 scheduled operations/s.
It reached 29 TEST database connections, all 24 existing tenant physical
reservations and 25 generations; the workspace cgroup peaked at 2,559,647,744
bytes. Its 4,500 measured operations had 3,915 errors (87%), including 1,277
missed scheduled ticks. The 127 successful writes reconciled exactly; no
leakage/corruption or deadlock was reported. This is diagnostic evidence, not
acceptance or memory approval. The PostgreSQL host's simultaneous private and
shared backend memory measurements were requested while the workload was
active; they remain pending. The current limits were retained and the full
capacity matrix/integrated verification remain gated.

A second, shorter 25-company TEST workload was started while the owner-side
Docker monitor was reported running. It measured 1,000 operations over 10
seconds, 29 peak database connections, 24 peak physical reservations and
2,494,525,440 bytes peak workspace cgroup memory. Its 24 successful writes
reconciled, with no leakage or deadlock; SLO failed under current limits.
The owner reported that the Docker monitor captured **no active backend
samples**; PostgreSQL stayed near 152 MiB with a historical 305 MiB peak.
Therefore neither workload run supplies incremental backend private memory,
shared memory or contemporaneous PostgreSQL cgroup growth. No inference from
idle or historical container memory is accepted as proof of the 32-backend
increase. Further disconnected workload reruns are stopped.

**Consolidated infrastructure recommendation:** run one host-driven,
automated measurement in the same Docker execution context as the PostgreSQL
container and TEST workload. The host runner must start the existing bounded
TEST diagnostic, wait for its explicit `MEMORY_DIAGNOSTIC_ACTIVE` marker,
then sample at least once per second while backend count is at its peak:
`pg_stat_activity` backend count, each PostgreSQL backend's
`/proc/<pid>/smaps_rollup` Private_Clean+Private_Dirty, Shared_Clean+Shared_Dirty
and Pss, PostgreSQL cgroup `memory.current`/`memory.peak`, all-container
`docker stats` and engine/host available memory. Collect baseline and active
samples in that **same run** and require at least two samples with 24 bound
tenant backends before assessing growth. Use measured private-memory growth
for the 32 additional backends, count shared memory once, and retain at least
512 MiB engine headroom plus the 12 maintenance/14 general PostgreSQL slots.
If the existing machine cannot produce these correlated readings, move this
single diagnostic to an instrumented, production-equivalent Docker host;
select its memory size from the measured private-backend growth and reserve,
not from an arbitrary connection-limit increase. The conditionally approved
policy stays uninstalled until this gate passes. This is an owner-only Docker
host orchestration requirement; the workspace has neither Docker executable
nor socket, and the restricted database identity cannot read other backends'
memory contexts.

The owner-authorized coordinated runner is now implemented in
`infrastructure/postgres/tests/phase07-memory-gate.ps1`, with its bounded
workspace workload wrapper `phase07-memory-workload.sh`. The existing native
TEST capacity harness emits an active marker and confirms fixture closure; a
TEST-only cleanup entry point runs only after external timeout. The host
runner samples PostgreSQL `smaps_rollup` private/shared/PSS/RSS, cgroup memory,
swap and OOM counters, all Docker containers, workspace cgroup and Windows
free memory in one run. It writes `.phase07-memory-gate/report.json` with
correlated active samples and an explicit PASS/FAIL, reserving 512 MiB after
projecting 32 additional backends. The shell wrapper passed `bash -n` and
the modified Java harness compiled; PowerShell execution requires the owner
Docker host. No resource policy change has been installed pending a PASS
report. No further disconnected diagnostic was run.

The first owner execution of the host runner returned FAIL before workload
start (0.26 seconds elapsed): `Pinned verification PostgreSQL is not running`.
Its report has zero samples, null engine total and null summary. Consequently
it contains **no measured backend private/shared memory, PostgreSQL growth,
Docker headroom or 512 MiB reserve calculation**; this is a runner defect,
not evidence of memory insufficiency. Windows PowerShell 5.1 collapsed a
single-line Docker result to a scalar string, and indexing `[0]` read `t`
from `true`. The runner now returns a stable array from `Invoke-Docker` and
uses whole-result joins for every scalar Docker response. The full script
remains ASCII/CRLF and all Docker calls resolve explicitly to `docker.exe`.
No workload or recovery operation was triggered by the failed execution;
the corrected coordinated runner is the single next measurement action.

The next owner execution also failed before workload start, after 2.15 seconds,
with zero samples and null summary: POSIX `sh` rejected a CRLF PowerShell
here-string piped through `docker exec -i` (`sh: set: line 1: illegal option -`).
This is again runner transport failure, not memory insufficiency. The runner
now copies a validated LF/ASCII `phase07-memory-probe.sh` into PostgreSQL and
executes that file; workspace status uses a separate LF/ASCII POSIX helper,
and the workload remains an LF/ASCII Bash script. All inline `bash -lc`/
`sh -c` calls were removed. A unique run ID prevents stale marker reuse.
The workspace status helper passed its preflight, the workload wrapper passed
its no-workload preflight including Java compilation, and the PostgreSQL probe
passed local POSIX `sh -n` and execution in the accessible workspace shell.
The owner runner additionally runs `sh -n` on the copied probe **inside the
PostgreSQL container before starting the workload**, and fails without
starting capacity work if target-container preflight fails. No capacity or
Maven test was run during this correction; the memory gate remains open.

The latest owner report (`.phase07-memory-gate/report.json`, 2026-12-13
12:47 UTC) failed before workload start with
`awk: /proc/1/smaps_rollup: Permission denied`. It has zero samples and a null
summary. Syntax/transport preflight had passed, but PostgreSQL container
procfs permissions deny reading another process's memory map. This is an
**observability permission failure**, not proof that either the current or
approved physical policy exceeds available RAM. No active backend private or
shared memory, PostgreSQL growth, Docker headroom or 512 MiB reserve was
measured. Stop owner-side runner iterations; preserve all prior acceptance
evidence. No resource-policy change has been installed.

**One isolated verification route:** use an isolated Linux Docker host with
at least 12 vCPU and 32 GiB physical RAM, with a 16 GiB Docker allocation
if hosted under a VM/Desktop layer. Bound the workspace to 8 GiB,
verification PostgreSQL to 4 GiB and Redis to 256 MiB; retain the other
service allocations and leave at least 512 MiB of uncommitted Docker headroom.
These are verification-environment allocations, not a change to tenant
connection policy or a claim of measured minimum backend memory. Clone only
the authorized TEST fixture/bootstrap, preserving restricted identities,
TLS/ACLs and V48. Collect backend private/shared/PSS memory from a read-only
host-root `/proc/<hostpid>/smaps_rollup` collector scoped to the verification
PostgreSQL container, plus cgroup memory/swap/OOM and all-container usage.
The collector must launch and bracket the existing bounded 25-company TEST
workload itself, require correlated active samples at the current 24 physical
cap, and verify exact fixture cleanup. Host-side collection avoids changing
the PostgreSQL container's capabilities or security configuration.

Pass the memory gate only when the measured maximum private/backend and
PostgreSQL cgroup growth, counted with shared pages once, can cover 32
additional backends while retaining at least 512 MiB Docker headroom, no
new swap/OOM and adequate Windows/Linux host free memory. If it fails, size
the isolated host from the measured deficit and repeat there, not on the
current machine. The connection arithmetic remains 56 tenant + 8 central +
4 worker + 2 runtime control + 1 worker control = 71 application slots;
with PostgreSQL 100 connections, 3 reserved and 12 maintenance slots,
14 general slots remain. After a memory PASS, install the already approved
8/company, 56/global and 2+1 control ceilings with additive V49 migration,
matched runtime role and pool limits, fresh-bootstrap/CI guards and no change
to V48. Implement cross-process fair idle-only reclamation with confirmed
physical closure before capacity reuse, and reduce the measured 16 central
checkouts/operation by coalescing redundant round trips while retaining fresh
server bind/commit authority and credential fences. Run affected regressions
and short 1/25-company smoke first; only after smoke PASS run the approved
100-user 1/10/25-company, 120-second warmup and 600-second measured matrix,
overload/reconciliation checks and final integrated Maven verification once.
The 100 operations/second mix, deadlines, queue, isolation and SLOs stay
unchanged. This is a sequenced acceptance plan, not a waiver or PASS claim.

The connection budget is bounded at 71 application connections (56 tenant +
8 central + 4 worker + 2 runtime control + 1 worker control). PostgreSQL has
`max_connections=100`, `superuser_reserved_connections=3` and
`reserved_connections=0`; after 12 explicit maintenance slots, 14 general
slots remain (100 - 3 - 12 - 71). Increasing tenant physical capacity from
24 to 56 can add 32 live PostgreSQL backends. The existing runtime role limit
is 2 in V48's `reserve_tenant_pool` validation; an additive migration and role
provisioning update are required to align it with 8. No memory-safety
conclusion follows from connection-count arithmetic alone.

Capacity
smoke remains FAIL, so the full matrix and final integrated Maven verification
remain correctly gated. Hosted CI, independent adversarial review and
production-equivalent capacity remain external gates. No Git operation occurred;
no staging/commit/push commands are recommended while local acceptance fails.


#### Existing-host cgroup verification alternative (prepared, not yet measured)

The owner's latest instruction supersedes the requirement for `smaps_rollup`:
use aggregate cgroup accounting and controlled backend-count increases first.
A new 32 GiB host is not a measured necessity and is not required at this point.
The bounded runner now uses one-company and 25-company native TEST stages
(2-second warmup, 10-second measurement each, unchanged 100 users and cadence),
within current physical limits. It requires two correlated samples with two
tenant backends and two with at least 20 tenant backends. No applied migration
or resource policy changes are part of this measurement.

The POSIX probe reads cgroup memory.current, memory.peak, anon/file/shmem/kernel,
swap and OOM counters, and engine MemAvailable; it no longer opens smaps_rollup.
Aggregate charged memory includes shared pages once and is explicitly not
reported as private backend memory. The gate takes the larger incremental
per-backend growth from baseline-to-high and low-to-high samples, doubles it,
and applies a 4 MiB/backend minimum estimate. It projects 33 additional
backends (32 tenant plus one runtime control), then requires 512 MiB remaining
in both engine and Windows host memory with no PostgreSQL swap growth/OOM.
Engine headroom uses the smaller of actual MemAvailable and all-container
accounting corrected with PostgreSQL/workspace cgroup usage. A v2 JSON report
classifies runner execution, incomplete measurement and memory safety failures
separately; absent or flat growth fails closed. This is a bounded empirical
estimate for the approved representative workload, not a guarantee for arbitrary
SQL or a replacement for final capacity verification.

The changed Java harness compiled through the wrapper's no-workload preflight;
the cgroup-only probe ran successfully in the accessible workspace shell, and
POSIX/Bash syntax checks passed. No capacity workload, Maven tests or recovery
ran for this change. PostgreSQL cgroup collection and Windows PowerShell
execution remain unavailable to this agent (no Docker binary/socket or Windows
runtime). The existing report still records the prior smaps permission failure;
it does not yet validate this alternative. The memory gate and all acceptance
work dependent on it remain open. Preserve accepted focused/native/CI evidence
and V48; apply approved 8/56/2+1 policy, fair idle reclamation, checkout reduction,
focused regressions, smoke and full acceptance only in that order after a valid
memory PASS. If v2 reports a measured deficit, its minimum engine/host byte
requirements provide the sizing basis for an isolated deployment rather than
an arbitrary 32 GiB requirement.


#### Final recovery strategy: isolated Linux preparation (2026-12-13)

Windows diagnostic development and all local memory retries are stopped. The
latest owner report now fails on missing `cleanup.marker`, has two samples
and null summary. Its private run directory is unreadable to the workspace
identity; no access permissions or database state were changed to inspect it.
This is incomplete execution/cleanup evidence, not a memory PASS or hardware
sizing result. Earlier valid native, isolation, overload and CI evidence remains.

Preparation completed:
- `TenantRuntimeAuthority.Lease.activeAndCurrent()` defaults to both checks.
  `FencedRuntimeCredentialAuthority` performs one fresh fence/credential/key
  validation with ACTIVE required. The provider uses it before and after
  physical acquisition; release still checks current authority separately.
  This removes one redundant full validation at each borrow boundary, without
  caching a revocation decision or changing server bind/commit checks.
- Focused pool/authority Maven tests passed 19/19. The subsequent new regression
  specifically proves one fresh fence read and rejection of DRAINING/revoked
  authority: authority suite 9/9 PASS. Pool 11/11 evidence remains applicable.
  Independent affected credential/pool guard passed 8/8. No capacity or full
  Maven verification was run. Logs: `/tmp/phase07-preparation-focused.log`,
  `/tmp/phase07-combined-authority-test.log`, `/tmp/phase07-preparation-guards.log`.
- The SQL draft `infrastructure/phase07/pending/V49__bounded_physical_capacity.sql`
  is outside Flyway. It prepares 56/global, 8/company, 3/global control and
  83 non-reserved slots minimum (71 application + 12 maintenance), with V48's
  25-generation logic preserved. It is not a complete policy release: role
  issuance, Java configuration, fairness coordination and affected native/CI
  assertions must be prepared together before activation. Applied SQL bytes
  were not changed and no policy was installed.

Fair reclamation implementation contract for that release:
1. Keep the existing 64-entry global acquisition queue and 2-second deadline;
   use a bounded FIFO reclaim request associated with that queue token, not
   an extra unbounded request queue. One outstanding request per queued token.
2. Prefer idle reservations held by companies above two physical slots, then
   oldest idle ownership. Preserve an overall eight/company limit across
   processes and live/draining generations. Serve cold-company demand before
   allowing an already served company to reacquire reclaimed surplus.
3. The owning process rechecks local borrowers/waiters under the same lock
   used for checkout admission. Reclaim only an idle generation: mark it
   unavailable before closing its pool. If any borrower or waiter exists,
   decline the request without touching its connections. Never terminate an
   active backend, revoke a live credential or grant signaling privileges.
4. Keep the reservation charged until existing server-side PID/closure checks
   confirm quiescence. Release/acknowledge then wake the oldest eligible
   requester. Failed close, owner crash and unbound sessions retain their
   capacity; no TTL or heartbeat alone permits reuse. Preserve separate-JVM
   tests for active retention, idle-owner reclamation, FIFO/no starvation,
   generation draining and all global bounds. Owner polling must be bounded
   and measured against the central checkout savings.

One isolated environment is prepared under `infrastructure/phase07/isolated/`.
It uses fresh named volumes and synthetic data, the existing CI bootstrap
bodies (selected by exact names, no workflow actions), PostgreSQL 17 identities
and capability SQL through V48, the accepted cleanup correction 20, fresh
purpose-separated keys, and the existing Redis TLS/ACL installer. Data services
are on an internal Docker network with no published ports. Only trusted test
runner tooling has dependency-download egress; it has no Docker socket. The
host invokes Docker setup and cgroup observation. Production PostgreSQL TLS
connector code is unchanged; native TEST setup retains its existing explicit
isolated connector, restricted database identities and fixture host checks.
The environment is not a production deployment or new repository checkout.

Infrastructure: native Linux x86_64, cgroup v2, Docker Engine + Compose v2,
Python 3, OpenSSL, 8 vCPU, 16 GiB RAM and at least 100 GiB free SSD. Prefer an
existing host. The 16 GiB starting allocation is an experiment budget, not a
claim that memory safety has passed. Containers are bounded to 8 GiB trusted
runner, 4 GiB PostgreSQL and 384 MiB Redis (Redis data policy remains 256 MiB).
No swap allowance is added to those limits. No external hosting purchase is
authorized or performed. For an optional short rental, DigitalOcean's published
8 dedicated vCPU / 16 GiB CPU-optimized rate is USD 0.25/hour (2026-12-13),
so allow USD 1-2 for 4-8 hours, excluding tax, provider minimums, transfer and
retained storage. Reference: https://www.digitalocean.com/pricing/droplets .
A shared 8 vCPU / 16 GiB instance is listed at USD 0.14286/hour but introduces
CPU scheduling variability. Record host/image/CPU details with acceptance.

Deployment/transfer procedure (execute only on the disposable host; never point
at the current Docker project or existing volumes):

```bash
# In the current workspace: capture current tracked AND untracked source bytes.
# No Git operation is involved; do not transfer existing secrets or databases.
tar -C /workspace --exclude='./.git' --exclude='./.env' --exclude='./.env.*' \
  --exclude='./.codex' --exclude='./.agents' --exclude='./.aws' \
  --exclude='./.phase07-memory-gate' --exclude='./Backend/target' \
  --exclude='./infrastructure/phase07/isolated/state' \
  --exclude='node_modules' --exclude='__pycache__' \
  -czf /tmp/phase07-source.tgz .
sha256sum /tmp/phase07-source.tgz
# Copy /tmp/phase07-source.tgz via authenticated scp to the Linux host.
# Also retain its SHA-256 and existing evidence logs; never copy production data.

# On the Linux host as its authorized Docker user:
install -d -m 700 "$HOME/phase07-verification"
tar -xzf /path/to/phase07-source.tgz -C "$HOME/phase07-verification"
cd "$HOME/phase07-verification"
bash infrastructure/phase07/isolated/deploy.sh
```

`deploy.sh` rejects an existing state directory, an already active V49, or an
undersized host. It saves the original migration SHA-256 manifest, generates
fresh ephemeral credentials, starts the isolated project, executes bootstrap,
creates TLS/ACL fixtures and compiles the harness. Its host-driven `memory.py`
launches the bounded native TEST memory workload, correlates active markers
and backend counts with cgroup growth and actual Linux MemAvailable, and
requires exact fixture-close evidence. It writes `state/memory-report.json`
with explicit PASS/FAIL. It requires two low/high samples, the current
24-reservation peak, unchanged 100-user/100-operations/s cadence, successful
write reconciliation and zero leaks/deadlocks. It projects the larger of 33 additional
backends and the gap from the smallest proven high-stage tenant count to the
full 71-slot application budget, with twice the measured aggregate growth
(4 MiB minimum/backend),
retaining 512 MiB in both the host and PostgreSQL container. Incomplete
measurement, timeout, missing cleanup, swap growth or OOM cannot pass.
Timeout/failure retains all isolated volumes and diagnostics for inspection;
no automatic database restore, container removal or volume deletion occurs.

After memory PASS and completion of the policy release preparation, one Linux
command sequences installation and acceptance:

```bash
bash infrastructure/phase07/isolated/accept.sh
```

This is explicitly **not ready to execute to acceptance today**: it rejects
current two-connection Java configuration and missing cross-process reclaim
regressions rather than installing an inconsistent SQL-only release. After
preparation is complete it activates V49 only in this disposable source copy,
uses the restricted central migrator, runs affected native/unit tests and CI
guards, short one-company and 25-company smoke, the original 1/10/25-company
matrix (100 users, 120-second warmup, 600-second measurement each), final Maven
verify and restricted web execution boundary in that order. Every nonzero
exit stops the chain. Original latency/error/isolation/reconciliation limits
remain enforced by the existing harness. Final PASS is written only after all
commands succeed. The pending role-issuer/bootstrap update and fairness tests
must be included in the prepared release before this command is enabled.

Python and shell syntax checks, all extracted CI bootstrap shell bodies and
focused Java verification passed locally. Docker image build, Compose startup,
fresh SQL/bootstrap execution, Linux memory gate and acceptance are **not run**:
this workspace has no Docker executable/socket or isolated host access. Do not
claim those checks passed or request a deployment execution as a substitute
for finishing the policy/fairness preparation. No Windows file was changed in
this recovery step, no local diagnostic was run and no Git mutation occurred.

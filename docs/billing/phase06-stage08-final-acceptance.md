# Phase 06 Stage 08 — Final acceptance and CI/CD readiness

Status: **PASS — S08-ACCEPT-01; overall Phase 06 local development CLOSED (2026-12-03 UTC)**. Baseline Stage 07
S07-ACCEPT-01, commit `783f6cdb00810da1f7e63a83045218ea6db4a2a2`.
This stage closes local development only. Production release remains **NO-GO**.

## Acceptance policy and verification reuse

The roadmap's Stage 08 release requirements include live merchant, owner/legal/
operations and hosted CI evidence. The owner's explicit Stage 08 prompt authorizes
local closure while preserving those gates. No production criterion is reclassified
as satisfied. S07-REVIEW-01 keeps independent human code/security review mandatory
before production; automated verification is not that review.

This stage changes documentation only. The approved test strategy requires focused
and full Maven verification after application/test changes; no such change is
needed. Reuse Stage 07's full **584 executed/passed, zero failures/errors/skips,
53 suites**, BUILD SUCCESS / exit 0 (2026-12-03T09:55:30Z–10:09:55Z). All retained
XML reports were independently recounted and their aggregate hash matches the
[Stage 07 handoff](phase06-stage07-security-integration-verification.md):
`17fb29f420d7b4c7785f4f0718a1458a0545ef74286dac689c71cb2f920b96c0`.
This is reused Stage 07 evidence, not a new Stage 08 Maven run. No test, source,
configuration, workflow, migration or dependency changed; no Maven/container rebuild
is necessary. Fresh local Node guards and documentation/Git validation are required.

## Canonical local Stage 08 checklist

Persisted before closure. PASS in this checklist means the local review criterion
passed; it never means an open production gate passed.

| ID | Local acceptance criterion | Evidence | Result |
| --- | --- | --- | --- |
| S08-01 | Retain prior stage approvals, original-checklist history and narrow V15 exception | Canonical handoffs and stage reconciliation below | PASS |
| S08-02 | Reconcile every existing release checkbox without fabricating release clearance | R01–R34 below; 33 unchecked and one historical checked item preserved | PASS |
| S08-03 | Server pricing, ownership, immutable terms and order idempotency remain verified | Stage 02; Stage 07 S07-02/S07-09 | PASS |
| S08-04 | Checkout, exact callback boundary and independent retrieval remain verified locally | Stage 04A–D; Stage 07 S07-03–S07-08 | PASS |
| S08-05 | Allocation, renewal, expiry and current entitlement remain verified | Stage 05; Stage 07 S07-09–S07-13 | PASS |
| S08-06 | Phase 07 eligibility/readiness contract and unimplemented consumer dependencies explicit | BD-18 and Phase 07 scope below | PASS |
| S08-07 | Platform investigation/refund controls and disabled real execution retained | Stage 06; Stage 07 S07-14–S07-20/S07-22 | PASS |
| S08-08 | MFA, current permissions, tenant isolation and independent-human-review gate retained | Stage 07 S07-14/S07-15/S07-21; S07-REVIEW-01 | PASS |
| S08-09 | Financial concurrency, rollback and append-only evidence remain verified | Stage 07 S07-08/S07-09/S07-16–S07-21 | PASS |
| S08-10 | Backend CI retains Java 21, PostgreSQL/Redis and full Maven verification | backend-ci.yml source review; unchanged workflow | PASS |
| S08-11 | Fresh-database initialization, restricted identities, baselines and test certificates preserved | backend-ci.yml role/bootstrap/fixture/generation steps; Stage 07 migration evidence | PASS |
| S08-12 | Security CI and protected scanner/inventory/secret guards preserved | security-ci.yml and fresh Node guard run | PASS |
| S08-13 | Sonar duplication-only exact allowlist and strict independent assertion preserved | 27 literal paths; only sonar.cpd.exclusions; no remote result claimed | PASS |
| S08-14 | Production defaults, credentials and LIVE/refund restrictions remain safe | application.properties; PayHere configuration/refund provider; Stage 07 S07-22 | PASS |
| S08-15 | Applied migration/source integrity and retained report provenance verified | Baseline Git comparison; 53 report aggregate hash; pinned V15 evidence | PASS |
| S08-16 | Reuse verification under the documented docs-only policy; no unnecessary rebuild | billing-test-strategy; no application/test/workflow/configuration changes | PASS |
| S08-17 | All production, legal, commercial and operational gates remain open | G01–G13 below and business decision register | PASS |
| S08-18 | Distinguish local readiness from hosted CI, Sonar and external PayHere results | CI/CD disposition below; no remote command or deployment | PASS |
| S08-19 | Documentation links, release-checkbox preservation and Git/AGENTS validation pass | Local documentation/Git checks recorded below | PASS |
| S08-20 | Record conditional owner acceptance, local Phase 06 closure and Phase 07 scope-review readiness | S08-ACCEPT-01 after all mandatory local checks pass; no Phase 07 implementation | PASS |

## Reconciliation of existing stage baselines

| Stage | Canonical local disposition | Retained evidence |
| --- | --- | --- |
| 01 | Design artifacts remain the architecture baseline; runtime facts below supersede historical proposed-only statements. | Roadmap and architecture/security design documents. |
| 02 | Order implementation/regressions verified; historical commercial-incomplete wording retained. Populated upgrades and provider/commercial gates remain open, not invented as a new Stage 02 approval. | [Stage 02](phase06-stage02-billing-order-management.md): 426 Maven, 47 Node; its functionality is retained in Stage 07's 584-test run. |
| 03 | S03-ACCEPT-01, 38/38 approved reconstructed canonical scenarios. Original checklist remains unavailable; no historical search repeated. | [Stage 03](phase06-stage03-payment-simulator.md); documented replacement is not a functional/security waiver. |
| 04A | S04A-ACCEPT-01, 30/30. | [04A](phase06-stage04a-payhere-foundation.md), 490 Maven / 47 Node. |
| 04B | S04B-ACCEPT-01, 18/18. | [04B](phase06-stage04b-payhere-checkout-callback.md), 510 Maven / 47 Node. |
| 04C | S04C-ACCEPT-01, 24/24. | [04C](phase06-stage04c-payhere-reconciliation.md), 537 Maven / 47 Node; one-time V15 blank-EOF exception preserved checksum -2118006103, never a future edit permission. |
| 04D | Overall Stage 04 S04D-ACCEPT-01, 16/16 final checks; retained A/B/C 72/72. | [04D](phase06-stage04d-final-verification.md), 541 Maven / 47 Node. |
| 05 | S05-ACCEPT-01, 24/24. | [Stage 05](phase06-stage05-subscriptions-entitlements.md), 556 Maven / 47 Node. |
| 06 | S06-ACCEPT-01, 24/24; implemented but disabled real refund execution. | [Stage 06](phase06-stage06-billing-administration.md), 580 Maven / 47 Node. |
| 07 | S07-ACCEPT-01, 24/24 local; S07-REVIEW-01 preserves independent human review as production gate. | [Stage 07](phase06-stage07-security-integration-verification.md), 584 Maven / 47 Node. |

Counts are historical per-stage evidence, not additive unique test totals. Prior
checklists overlap; no aggregate unique-scenario count is manufactured.

## Existing production checklist reconciliation

R01–R34 identify the existing checkbox bullets in their unchanged document order
in [billing acceptance criteria](billing-acceptance-criteria.md). All 34 are reviewed;
its 33 unchecked production items and one checked historical fact remain unchanged.
Local implemented/tested behavior does not clear combined external/legal/production
requirements in those bullets.

| Release item | Existing criterion | Local evidence/disposition | Production requirement still open |
| --- | --- | --- | --- |
| R01 | Published immutable catalogue | Stage 02 catalogue/order tests; S07-02 | Approved purchaseable catalogue, prices and provisioning support. |
| R02 | Approved active customer/company/membership | Stage 07 identity/MFA/current permission regressions | Actual production identity and operator acceptance. |
| R03 | Server-owned plan/amount/currency/term/features | Stage 02 snapshots; S07-02/S07-12 | Approved commercial catalogue and finite caps. |
| R04 | Immutable owned order and idempotency | Stage 02; S07-02/S07-08/S07-09 | Production deployment and release approval. |
| R05 | Stage 02/03 do not grant real paid access | Historical checked item remains checked; simulator cannot allocate real paid periods | Later real billing paths remain release-gated. |
| R06 | No gated capability enabled prematurely | Default-off sandbox/production guards; real refunds unconditionally disabled | All applicable external/release approvals. |
| R07 | Reviewed prices/caps and provisioning eligibility | Server catalogue terms and BD-18 contract tested | Prices/caps and actual provisioning acceptance. |
| R08 | Fixed hosted action; no card storage | Stage 04 configuration/DTO tests; S07-03/S07-22 | Credentialed provider/browser/account verification. |
| R09 | Secrets server-side; environment isolation | Stage 04 configuration/redaction; S07-22 | Production secrets/network/key lifecycle review. |
| R10 | Strict bounded callback and exact CSRF exception | S07-04/S07-05 | External callback/edge traffic verification. |
| R11 | Backend corroborated paid confirmation | S07-04/S07-06/S07-10 | SEC-BUSINESS-002 and real merchant acceptance. |
| R12 | Duplicate/concurrent notifications and multiple payments | S07-06/S07-08/S07-10 | External provider behavior and operational disposition. |
| R13 | Unknown outcomes stay unresolved | S07-07/S07-18; durable leases/replay | Provider corroboration and operator resolution for actual cases. |
| R14 | SEC-BUSINESS-002 protocol approval | OPEN: MD5 selected-field compatibility is not raw-byte/HMAC equivalence | Explicit security-owner decision or compatible provider. |
| R15 | Checkout Referer/no-referrer compatibility | Fixed URLs and privacy policy preserved; external behavior unverified | Approved browser/provider/domain evidence. |
| R16 | Actual PayHere account/API capabilities | Controlled HTTP fixtures only; no merchant credentials/external transaction | Account/domain/IP/retry/limits/currency/retrieval/refund verification. |
| R17 | One order/period; UTC half-open validity | Stage 05; S07-09/S07-10 | Production release and actual consumer deployment. |
| R18 | 720 hours and early renewal preservation | Stage 05; S07-10/S07-11 | Production release/commercial acceptance. |
| R19 | Approved activation/provisioning-delay time policy | S05-ACCEPT-01 approves readiness start and no consumed pending time | Actual Phase 07 deployment/operations and remedies. |
| R20 | Current-writer entitlement; no legacy paid authority | S07-11/S07-12/S07-15; no positive allow cache | Production deployment validation. |
| R21 | Actual idempotent Phase 07 consumer | CONTRACT ONLY: BD-18 eligibility/readiness tested; provisioner not implemented | Dedicated identity/grants, tenant provisioning and end-to-end review. |
| R22 | Suspension, membership and payment stay distinct | S07-15/S07-19; membership revocation overrides period access | Production identity/security review. |
| R23 | Grace/refund/chargeback/plan/cancellation policies | Stage 02/05/06 approved local rules; no automatic period revocation | Remaining entitlement dispositions and commercial/legal approvals. |
| R24 | Immutable facts and least-privilege database | S07-09/S07-21; source/migration bytes unchanged | Production grants, audit preservation and populated upgrades. |
| R25 | Independent full refund authorization/reservations | Stage 06; S07-16–S07-19; real execution BLOCKED | Finite caps, methods, windows, fees, provider and role approvals. |
| R26 | Safe scoped bounded audited financial reads | Stage 06; S07-14/S07-15/S07-20 | Reviewed operational grants and production privacy/load acceptance. |
| R27 | No secrets/raw PII; approved retention/legal policy | Stage 04 redaction and S07-22; minimized evidence | Retention/privacy/legal invoice approvals. |
| R28 | Committed notifications versus actual delivery | Durable notification contract retained; queueing is not delivery | Unavailable delivery adapter, provider and SLA acceptance. |
| R29 | Real PostgreSQL/Redis/restricted integration | Stage 07 584 tests across 53 suites | Hosted CI and production infrastructure evidence. |
| R30 | Populated legacy V11/V15 upgrades | OPEN: fresh-database/checksum regression is not populated-upgrade evidence | Approved isolated populated fixtures and target upgrade verification. |
| R31 | Preserve existing Java/Node regressions | All 584 Stage 07 tests passed; fresh Stage 08 Node guards | Hosted CI execution. |
| R32 | Security CI/scanners and Sonar gates | Local guard/configuration review only; no exclusions/gates changed | Actual hosted Gitleaks/Trivy/backend and SonarCloud results. |
| R33 | Separate local/remote/provider evidence | Explicit provenance and OPEN external status throughout this handoff | Remote/provider execution must be independently recorded. |
| R34 | Runbooks, restore/rotation/monitoring and independent review | Stage 07 recovery procedures and local rollback/lease tests; S07-REVIEW-01 | Human review and Phase 12/operator restore/rotation/monitoring evidence. |

## CI/CD and SonarCloud disposition

- Backend CI: push/PR/manual triggers; read-only contents permission; Java 21;
  PostgreSQL 17 and Redis 7.4 services/health checks; separate development/test
  runtime and migration identities; masked ephemeral DB credentials; explicit
  central V1 baseline; tenant fixtures; clean then ephemeral authenticator certificate
  generation; final `mvn -B -ntp verify`. No test-skip flag replaces this gate.
- Security CI: Gitleaks history scan with redaction; protected Java/verified Trivy
  provisioning; fresh vulnerability databases; HIGH/CRITICAL exit-code gates;
  dependency/configuration and packaged-JAR inventory scanning; exact Node guard
  command. Its `-DskipTests package` is inventory packaging, not Backend CI's test gate.
- SonarCloud: repository automatic-analysis configuration has one property,
  `sonar.cpd.exclusions`, with exactly 27 immutable migration paths. The guard
  independently lists and compares all 27, rejects duplicates/wildcards and keeps
  issue/security/reliability analysis in scope. Four exact historical Gitleaks
  fingerprints remain independently asserted. No allowlist, threshold or workflow
  is edited. Actual hosted Sonar settings, analysis and quality-gate status are
  unverified; no automatic-analysis enablement or green remote result is claimed.
- Hosted readiness still needs actual repository secrets, branch protections and
  successful workflow/scanner runs. Backend CI's 15-minute job budget includes
  setup; Stage 07's local cached full run took 14m17s. Hosted duration is unverified;
  confirm runner timings rather than widening the budget without observed evidence.
  No deployment workflow or production secret/network readiness is asserted.

## Phase 07 provisioning scope and dependencies

Ready **for scope review only**, not implementation or deployment. Reuse BD-18 and
Stage 05's versioned durable outbox and readiness contract: schema version 1;
company/product/subscription identity; no PII/credentials; at most 25 claims,
45-second lease and token fencing; recheck current eligibility immediately before
idempotent company/product provisioning and again on acknowledgement. Existing
backoff is 10/20/40/80/160 seconds, five claims then DEAD_LETTER. No first paid time
is consumed before trusted readiness; existing activated periods are not reset.

The scope review must define the dedicated least-privilege consumer identity and
additive grants (never deploy migration credentials), safe tenant schema/connection
isolation, migration ownership, duplicate/out-of-order delivery and recovery,
retry/dead-letter operator policy, SLA/observability and end-to-end tests. Ordinary
runtime cannot claim/ack readiness. Actual tenant resources, consumer credentials,
provisioner, tenant migrations and readiness delivery are not implemented here.
Unsupported plan-change decisions remain fail closed; no limits are invented.

## Production release gates — all OPEN

| Gate | Required independent evidence/approval |
| --- | --- |
| G01 | Independent human code/security review, mandatory under S07-REVIEW-01; automated tests are not that review. |
| G02 | SEC-BUSINESS-002 protocol disposition; no raw-byte/HMAC equivalence claim for PayHere MD5. |
| G03 | External PayHere merchant/account/domain/IP/browser/referrer/callback/retrieval/refund verification and live readiness. |
| G04 | Approved catalogue/prices and finite order/payment/refund caps, eligible refund methods/windows/fees and provider capability. |
| G05 | Explicit reviewed financial role assignments and at least two authorized people; nine new permissions remain unassigned. |
| G06 | Populated legacy V11/V15 fixtures/backfills and actual target migration/history verification; old migration bytes retained. |
| G07 | Phase 12 deployment/network/TLS/DB/Redis/credential isolation and production privileges; shared runtime qualified-SQL limitation remains documented. |
| G08 | Phase 12 verified backups/restore, stale security-state reconciliation, independent audit, rotation, monitoring, RPO/RTO and operational acceptance. |
| G09 | Remaining business/security/privacy/legal approvals: terms, retention, tax, invoice numbering and manual entitlement disposition/remedies. |
| G10 | Phase 07 dedicated consumer identity/grants, actual idempotent tenant provisioning, readiness and end-to-end acceptance before activation deployment. |
| G11 | Successful remote Backend/Security CI, scanners, repository secrets and branch protection checks. |
| G12 | Actual SonarCloud analysis/issue dispositions and quality gate; exact exclusions do not establish remote success. |
| G13 | Actual notification delivery adapter/provider and approved operational SLA before promising delivery. |

LIVE payments and real refunds remain blocked. No gate is cleared by this local
closure; all unresolved business decision register entries remain in force.

## Verification and conditional closure

Fresh Node: **47/47 passed**, zero failures/skips/cancellations, exit 0;
`node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`,
log `/tmp/stage08-node.log`. Maven is deliberately reused, not rerun. No external
PayHere, remote CI, SonarCloud, deployment, container rebuild or Phase 07 work ran.
Documentation validation passed: all 53 relative Markdown file targets in the
six modified documents resolve; the 34 release checkbox blocks match HEAD exactly (33 open,
one historical checked); R01–R34 and S08-01–S08-20 are complete and unique. Log: `/tmp/stage08-doc-validation.log`. No remote URLs, hosted analysis or human
review were validated by this link check.
Git worktree/index whitespace and scoped-change review passed before the relevant
local commit. Backend sources/tests/resources, CI workflows/scripts, scanner
settings, infrastructure and compose configuration match the accepted Stage 07
baseline; retained Maven XML totals and aggregate hash independently match its
handoff. Applied migration bytes are unchanged; retained Flyway/least-privilege
verification and V15 checksum -2118006103 remain valid. No database mutation or
fresh/populated migration exercise was performed in Stage 08.

**Local acceptance: 20/20 PASS. S08-ACCEPT-01 is effective** under the owner's
conditional authorization because every mandatory local criterion passed. Overall
Phase 06 local development is closed. This does not approve production billing,
clear any G01–G13 gate, or rewrite historical Stage 02 commercial-incomplete status.
The original Stage 03 checklist remains unavailable; its approved 38-scenario
replacement remains canonical. No additional immutability exception is granted.

Defects corrected: stale current documentation claiming no provider/entitlement
implementation, obsolete boolean authority and schema-only billing history. No
new application, financial or security defect was identified; no functionality,
CI/scanner settings, tests or migrations were changed. All changes are documentation.

**Phase 07: READY for scope review only.** No provisioning implementation, deployment,
remote push or external verification was started. Production remains NO-GO; LIVE
payments and real refunds remain blocked. S07-REVIEW-01 remains binding.

The original unstaged AGENTS.md edit remains excluded (SHA-256
`aa9ff7979ae466c1a9896a0ef2d59ad2e9daaa96a2bd9eba051664574abb5b66`).

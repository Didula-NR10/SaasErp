# Phase 06 Stage 05 — Subscriptions and entitlements

Status: **PASS — S05-ACCEPT-01, local development closure (2026-12-03 UTC)**. Baseline Stage 04 PASS,
`4a105e1c2b69891c677efc6d4a5bf4774eae8f47`, Maven 541/541, Node 47/47.
The owner’s conditional S05-ACCEPT-01 approval is effective: every mandatory
local criterion passed. The relevant local commit is authorized; production
release and Stage 06 implementation remain unapproved.

## Approved policy and implementation

The Stage 02 defaults remain approved. The owner additionally approved PostgreSQL
UTC authority; half-open intervals; exactly 720 elapsed hours; initial activation
only after trusted ERP readiness; early renewal after the latest committed end,
including queued periods; late renewal at atomic activation on already-confirmed
ERP readiness; no grace; data/central billing access preservation; immutable
purchase terms; no mid-period upgrades; no automatic refund/chargeback entitlement
mutation; no positive entitlement cache; and no legacy-boolean paid grants.

Billing subscriptions are unique per company/product. Periods have unique order,
transaction and aggregate sequence bindings, composite ownership foreign keys and
immutable purchase terms/dates. Independently verified PAYHERE/SANDBOX payments
allocate once, in the payment confirmation transaction, with audit and durable
provisioning eligibility. Simulator money cannot grant periods. A pending first
period has no validity dates and consumes no paid time. Allocation/status endpoints
are POST/GET `/api/v1/billing/orders/{order}/subscription`, under existing purchase/
read permissions, Host/Origin, MFA, membership and CSRF boundaries. Order identity
makes allocation idempotent. Responses expose only period/product/plan/state/times.

After trusted readiness, compatible renewals start at max(database now, latest
allocated end). Queued periods do not replace the current plan. Temporary service
outages after activation do not modify dates. Expiration is derived on each writer
query, not a scheduler or Redis session flag. Billing permission exemptions remain
exactly read/purchase/cancel. Authentication remains distinct from paid authorization
so expired companies can renew. Six legacy platform authorization/membership/support
functions now require a current period rather than entitled=true. No legacy periods
are synthesized and the legacy boolean is never synchronized to paid state.

Boolean/quantity features, employee and storage limits are read from immutable
purchase snapshots, scoped to product and current interval. Server-side domain
callers supply trusted resulting usage; there is no browser usage-authority API.
Unknown products/features/limits, missing terms and negative totals fail closed.
There are no invented commercial feature mappings or usage counters. Until a
trusted usage-compatibility contract exists, entitlement-changing plan purchases
are rejected before payment. Identical entitlement terms may renew across catalogue
versions. A previously paid incompatible/undefined order is retained as REVIEW,
with its verified financial evidence; existing paid data is never deleted. Resource-
changing downgrades/upgrades are not silently approved. Actual ERP modules must use
the product/feature/limit port when implemented; generic company permissions do not
constitute an entitlement for every product feature.

No positive entitlement caching is introduced. Database failure propagates a safe
failure, never a cached allow. Refund/chargeback retrieval retains financial evidence
and order review while leaving already-allocated periods unchanged. Existing
account/company/membership suspension controls remain independent and authoritative.
Manual financial/entitlement resolution belongs to Stage 06 under separate approval.

## BD-18 provisioning contract (Phase 07 implementation remains excluded)

- Version 1 eligibility metadata: event ID, schema version, subscription/company
  and product identity. Eligibility is created with verified allocation. No PII,
  credentials or raw provider data is carried. This is paid eligibility, not an
  active entitlement or instruction to bypass Phase 07 authorization.
- Consumer pulls at most 25 events, claims by UUID and receives a fresh opaque
  lease token. Lease is 45 seconds. Consumer deduplicates event ID/schema version,
  calls billing.provisioning_eligibility(event,token) immediately before tenant
  work, and provisions the company/product idempotently. The check validates
  current lease, company/member/account, verified payment and product support;
  acknowledgement rechecks activation eligibility after the external work.
- Authentication is PostgreSQL EXECUTE authority over narrow functions. Ordinary
  runtime roles cannot list/claim/acknowledge provisioning. Local tests use the
  restricted test migrator as the trusted fixture authority only. Phase 07 must
  establish a dedicated least-privilege consumer identity and reviewed additive
  grants before real integration; migration credentials must not be deployed as
  service credentials. There is no public readiness HTTP endpoint/CSRF exception.
- Readiness acknowledgement requires event ID, current lease token, readiness
  result and correlation UUID. It rechecks company, purchaser membership/account,
  payment state and pending periods. Success assigns database-time validity once;
  replay of the same successful acknowledgement cannot reset/extend periods.
  Wrong/expired tokens fail. Failure never starts a paid clock or grants access.
- Retries use 10/20/40/80/160-second delays with at most five claims, then durable
  DEAD_LETTER. A failure response is RETRY; consumers must observe persisted state
  and stop automatic retries at the limit. New eligible events have distinct IDs;
  inactive generations and financial facts are retained. Operator recovery and
  SLAs need Phase 07/Stage 06 implementation, not invented delivery promises.
- External provisioning never shares a database transaction with billing. No
  tenant DDL, real provisioning worker or post-activation uptime extension exists.

## Canonical acceptance checklist

H = AuthenticationIntegrationTest; U = SubscriptionServiceTest;
D = DatabaseMigrationIntegrationTest. All referenced methods passed in the
fresh final full run. Canonical acceptance: **24/24 PASS**.

| ID | Requirement | Evidence | Result |
| --- | --- | --- | --- |
| S01 | Verified ownership, unique order allocation; unverified source rejected | H#stage05LegacyBooleanAndUnverifiedOrCrossTenantOrdersCannotGrantAccess; H#stage05VerifiedOrderWaitsForTrustedReadinessThenGrantsExactly720Hours | PASS |
| S02 | First activation requires trusted readiness; runtime cannot forge it | H#stage05VerifiedOrderWaitsForTrustedReadinessThenGrantsExactly720Hours | PASS |
| S03 | Exactly 720 hours; PostgreSQL time and half-open boundaries | H#stage05VerifiedOrderWaitsForTrustedReadinessThenGrantsExactly720Hours; H#stage05ExpiryIsAuthoritativeAndLateRenewalStartsNowWithoutLosingPortalAccess | PASS |
| S04 | Early renewal extends latest committed/queued end | H#stage05EarlyRenewalsQueueFromLatestCommittedEndAndConcurrentAllocationIsUnique | PASS |
| S05 | Late renewal starts at atomic activation on confirmed readiness | H#stage05ExpiryIsAuthoritativeAndLateRenewalStartsNowWithoutLosingPortalAccess | PASS |
| S06 | Duplicate/concurrent allocations have one period | H#stage05EarlyRenewalsQueueFromLatestCommittedEndAndConcurrentAllocationIsUnique | PASS |
| S07 | Purchased terms/dates immutable; catalogue updates not retroactive | H#stage05UndefinedDowngradeRejectedBeforePaymentAndAlreadyPaidOrderRetainedForReview; H#stage05VerifiedOrderWaitsForTrustedReadinessThenGrantsExactly720Hours | PASS |
| S08 | Undefined downgrade/upgrade compatibility rejected before payment | H#stage05UndefinedDowngradeRejectedBeforePaymentAndAlreadyPaidOrderRetainedForReview | PASS |
| S09 | Already-paid incompatible order preserved for audited review | H#stage05UndefinedDowngradeRejectedBeforePaymentAndAlreadyPaidOrderRetainedForReview | PASS |
| S10 | Legacy true alone grants nothing; no fabricated production periods | H#stage05LegacyBooleanAndUnverifiedOrCrossTenantOrdersCannotGrantAccess; migration inspection | PASS |
| S11 | Expiry blocks paid access without grace; billing/data preserved | H#stage05ExpiryIsAuthoritativeAndLateRenewalStartsNowWithoutLosingPortalAccess | PASS |
| S12 | No positive cache; database outage cannot grant | U#positiveDecisionIsNeverCachedAndDatabaseFailureCannotGrantAccess | PASS |
| S13 | Tenant/session/MFA/Host/membership boundaries retained | H#stage05LegacyBooleanAndUnverifiedOrCrossTenantOrdersCannotGrantAccess; H#stage05VerifiedChargebackPreservesPeriodButMembershipSuspensionStillDeniesAccess; full security regressions | PASS |
| S14 | Readiness replay, expired lease and wrong-token fencing | H#stage05ReadinessFailureDoesNotConsumeTimeAndStaleAcknowledgementCannotActivate | PASS |
| S15 | Outage/backoff/exhaustion retains unactivated paid time | H#stage05ProvisioningRetryExhaustionRetainsUnactivatedPaidPeriods | PASS |
| S16 | Allocation/audit failure rolls back financial/period/outbox state | H#stage05AllocationAuditFailureRollsBackPaymentPeriodAndOutboxThenRecovers | PASS |
| S17 | Readiness/audit failure rolls back activation and acknowledgement | H#stage05ReadinessAuditFailureRollsBackActivationAndAcknowledgementTogether | PASS |
| S18 | Refund/chargeback does not automatically mutate an active period | H#stage05VerifiedChargebackPreservesPeriodButMembershipSuspensionStillDeniesAccess; existing refund tests | PASS |
| S19 | No tenant DDL/provisioning or post-activation clock reset | H#stage05VerifiedOrderWaitsForTrustedReadinessThenGrantsExactly720Hours; H#stage05ReadinessFailureDoesNotConsumeTimeAndStaleAcknowledgementCannotActivate | PASS |
| S20 | Restricted tables/functions and preserved migration checksums | D#stage05SubscriptionsAreRestrictedAndProvisioningCannotBeForgedByRuntime; H#stage05ProvisioningEligibilityIsCurrentAndCannotBeQueriedByRuntime; Flyway regression validation | PASS |
| S21 | Actual catalogue features and limits; undefined decisions denied | H#stage05CatalogueEmployeeStorageLimitsAreEnforcedWithoutInventedValues; U#unknownOrUnauthorizedRequestsCannotQueryEntitlements | PASS |
| S22 | Verified money and period ownership cannot cross company/order | H#stage05LegacyBooleanAndUnverifiedOrCrossTenantOrdersCannotGrantAccess; composite FK inspection | PASS |
| S23 | Full Maven, Node architecture/security guards and Git checks | Final verification below | PASS |
| S24 | Approved policies/BD-18, production gates and conditional acceptance recorded | This handoff, decision register and roadmap | PASS |

## Verification and remaining work

Final full Maven: **556 executed, 556 passed, 0 failed, 0 errored, 0 skipped
across 50 suites**, BUILD SUCCESS / exit 0. Window: 2026-12-03T07:30:18Z to 2026-12-03T07:39:00Z.
Command from Backend: `MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' ./mvnw -o -B -ntp -DforkCount=0 verify`.
Fresh Surefire XML reports postdate the start; aggregate SHA-256 (sorted filename
plus newline plus bytes): `449d3144fe8187d2d8c4223292cded1fdd0fa0d1c4b69febf362a784e983b1cd`.
Log: `/tmp/stage05-final-full.log`. Previous reports were archived/removed
without Maven clean; dependencies, generated test resources and healthy services
were reused. No implementation changed after the final run began.

Final Node guards: **47/47 passed**, 0 failed/skipped/cancelled, exit 0:
`node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`.
Log: `/tmp/stage05-final-node.log`.

Focused history: initial 5 tests had 1 pass/4 failures from the subscription audit
target exceeding its column width; additive V35 corrected it. Affected 121-test
run had 109 passes, 1 failure and 11 errors because old security fixtures relied
on legacy entitled=true. Explicit synthetic verified purchase/readiness fixtures
corrected those assumptions while preserving assertions. The corrected run passed
49/49; final limit/service/architecture focus passed 17/17. The first full build
passed 555/555. Review then added the missing privileged pre-provision eligibility
contract; its focused test passed 1/1 and the final full run above verified all
changes. Earlier runs are not added to the final unique total. Logs:
`/tmp/stage05-focused.log`, `/tmp/stage05-auth-focused.log`,
`/tmp/stage05-corrected-focused.log`, `/tmp/stage05-final-focused.log`,
`/tmp/stage05-full.log`, `/tmp/stage05-eligibility-focused.log`.

Final evidence includes 90 authentication integration tests, 38 account-protection
tests, 37 migration integration tests and two new service tests, plus existing
architecture/tenant/payment/security regressions. Database checksum comparison
confirms applied platform/billing migrations match source; V15 remains -2118006103
(`/tmp/stage05-migration-integrity.log`). No earlier migration bytes changed;
no checksum repair or new immutability exception was used. Test fixtures are absent
from the packaged application. Final Git worktree/index whitespace validation,
relevant scope review and status inspection passed before the authorized commit.

**S05-ACCEPT-01:** Owner-approved policies and BD-18 are implemented and all
24 local acceptance criteria passed. Local Stage 05 closure and its relevant
commit are accepted. No production/security/financial gate is waived. No local
Stage 05 blockers remain. Undefined plan-change usage compatibility stays fail
closed; audited operational resolution remains separate Stage 06 scope.
AGENTS.md retains its original unstaged edit; no unrelated files are committed.

Migrations: billing V16/V17/V18/V19; platform V34/V35. V35 corrects the audit target
width discovered by the first focused run; earlier migration contents are preserved.
Modified scope: subscription service/repository/status API; restricted SQL models,
allocation, current entitlement and provisioning contracts; focused tests/fixtures;
canonical handoff, approved business policies, lifecycle, database tracking and roadmap.
The unstaged AGENTS.md edit remains excluded.

Production gates remain open: external PayHere verification; SEC-BUSINESS-002;
populated migration verification; Phase 12 deployment isolation; outstanding
business/security and provisioning-identity approvals; remote CI; SonarCloud.
LIVE remains blocked. No actual tenant provisioning, recurring charges, automated
refunds, proration or mid-period upgrades are included. Stage 06 has not started.

Next: **Stage 06 — Billing administration, reconciliation and refunds**, ready
for scope/decision review only. Role separation, refund limits and audited
resolution policy require approval before implementation. Stage 06 is not started.

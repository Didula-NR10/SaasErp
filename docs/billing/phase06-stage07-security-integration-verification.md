# Phase 06 Stage 07 — Security and integration verification

Status: **PASS — S07-ACCEPT-01, local development closure (2026-12-03 UTC)**. Baseline Stage 06 S06-ACCEPT-01,
commit `160209b6f31d0e393964612805649c052a4f8ac2`, Maven 580/580, Node 47/47.

## Review scope and coverage gaps

Reuse accepted Stage 02–06 component coverage. Four new tests cover actual
callback/HTTP retrieval through trusted readiness and paid authorization, positive
hardware-session HTTP billing reads with exact explicit permissions, and confirmed/
unknown refund effects across committed paid periods. Production implementation,
architecture, applied migrations, CI controls and security requirements are unchanged.
Controlled provider responses never contact PayHere; no commercial refund operation
or actual tenant provisioning is enabled. Existing PostgreSQL/Redis and caches are reused.

H = AuthenticationIntegrationTest; P = PlatformAdministratorAuthenticationIntegrationTest;
I = BillingAdministrationIntegrationTest; D = DatabaseMigrationIntegrationTest.
Canonical checklist persisted before closure: **24/24 PASS**. All referenced
local tests passed in the fresh final full run; historical component criteria
remain linked to their accepted handoffs.

| ID | Local acceptance criterion | Evidence | Result |
| --- | --- | --- | --- |
| S07-01 | Accepted baseline retained; applied migrations and AGENTS preserved | Baseline commit and Git checks; D#centralV1HistoryIsEitherPreservedSqlOrExplicitVerifiedBaseline | PASS |
| S07-02 | Server-owned order identity, published plan pricing and ownership | H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt; existing billing owner/pricing tests | PASS |
| S07-03 | Hosted checkout fixed environment and safe public response | PayHereBoundaryTest; PayHereConfigurationTest; H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt | PASS |
| S07-04 | Callback signature/merchant/order/amount/currency validation; unsigned ID never authority | H#stage04bSignedMismatchesInvalidSignaturesAndAmbiguousFormsCannotMutatePayments; H#stage04dCheckoutCallbackHttpRetrievalAndReplayHaveOneFinancialEffect | PASS |
| S07-05 | Callback authentication/CSRF exception exact host, method, content type and path | H#stage04bCallbackExceptionIsExactHostMethodTypeAndBodyBounded; AuthenticationConfig/PayHereCallbackSecurityConfiguration review | PASS |
| S07-06 | Independent retrieval identity, multiple payments, delayed/conflicting results | H#stage04cIdentityTermsAccountAndEnvironmentMismatchCannotConfirm; H#stage04dHttpMultiplePaymentsRemainReviewableAfterSignedCallback | PASS |
| S07-07 | OAuth expiry, shared rate budget and unresolved network failures | H#stage04dHttpFailureTokenExpiryAndUnauthorizedRecoveryPreserveDurableWork; H#stage04cSharedMerchantBudgetAllowsAtMostTwentyConcurrentRequests; PayHereMerchantClientTest | PASS |
| S07-08 | Payment/callback duplicates and concurrency have one financial capture | H#stage04bConcurrentCheckoutAndCallbackHaveOnePersistedOutcome; H#stage04cConcurrentCompletionHasOneCaptureAndRejectsStaleReplay | PASS |
| S07-09 | Capture, allocation, eligibility and audit rollback atomically | H#stage05AllocationAuditFailureRollsBackPaymentPeriodAndOutboxThenRecovers; H#stage04dHttpVerifiedEvidenceRollsBackThenLeaseRecoveryAppliesOnce | PASS |
| S07-10 | HTTP callback/retrieval through readiness grants exactly one 720-hour period; replay cannot extend | H#stage07HttpPaymentReadinessAndReplayPreserveOnePaidAccessGrant | PASS |
| S07-11 | Early/late renewal, expiry and half-open PostgreSQL time authority | Stage 05 S03–S06/S11 tests retained in fresh full verification | PASS |
| S07-12 | Immutable plan terms, incompatible downgrades and legacy true fail closed | H#stage05UndefinedDowngradeRejectedBeforePaymentAndAlreadyPaidOrderRetainedForReview; H#stage05LegacyBooleanAndUnverifiedOrCrossTenantOrdersCannotGrantAccess | PASS |
| S07-13 | Provisioning eligibility/readiness privilege, retry, replay and failure preserve unactivated time | H#stage05ReadinessFailureDoesNotConsumeTimeAndStaleAcknowledgementCannotActivate; H#stage05ProvisioningEligibilityIsCurrentAndCannotBeQueriedByRuntime; H#stage05ProvisioningRetryExhaustionRetainsUnactivatedPaidPeriods | PASS |
| S07-14 | Real hardware-attested HTTP session with exact explicit billing read permission | P#stage07ExplicitBillingReadPermissionAllowsOnlyItsExactHttpBoundary; P#stage06FinancialPermissionsAreNotImplicitInAdministratorRole | PASS |
| S07-15 | Company sessions cannot administer platform billing; current permission/MFA/Host checks retained | H#stage06CompanySessionCannotAccessPlatformFinancialAdministration; I#platformPermissionsHostSessionRevocationAndPaginationAreEnforced; platform/account-protection regressions | PASS |
| S07-16 | Refund request/approve/execute separation, fresh operation binding, revocation and version checks | I#independentApprovalFreshBindingAndRequesterCannotExecute; I#permissionWithdrawalAndMissingExecutionPermissionDenyEvenValidSessions; I#changedVersionAndExpiredApprovalCannotExecute | PASS |
| S07-17 | Full refund reservations, duplicate/concurrent requests/execution stay within captured balance | I#fullReservationReplayChangedDetailsAndImmutableTerms; I#concurrentRequestsAndExecutorsHaveOneFinancialOutcome | PASS |
| S07-18 | Unknown/stale/late refund recovery retains evidence and reservation; never blindly resubmits | I#uncertainOutcomeAndExpiredLeaseRetainReservationWithoutResubmission; I#stage07UnknownRefundRecoveryPreservesPaidAuthorityAndNeverResubmits | PASS |
| S07-19 | Successful or uncertain refund preserves committed period and current paid authority | I#stage07ConfirmedRefundPreservesCommittedPeriodAndCurrentPaidAuthority; I#stage07UnknownRefundRecoveryPreservesPaidAuthorityAndNeverResubmits; H#stage05VerifiedChargebackPreservesPeriodButMembershipSuspensionStillDeniesAccess | PASS |
| S07-20 | Investigations use existing queue and owned immutable evidence; cannot mark paid or extend terms | I#investigationUsesExistingReconciliationAndNeverConfirmsMoney; I#caseCannotResolveWithoutIndependentOwnedEvidence | PASS |
| S07-21 | Append-only audit, restricted database roles/functions, tenant routing and connection cleanup | D restricted identity/payment/subscription tests; I#runtimeCannotEditFinancialTablesOrUseInternalHelpers; TenantRoutingDatabaseIntegrationTest; TenantConnectionProviderTest | PASS |
| S07-22 | Credential/PII protection, production isolation, disabled real refunds and no tenant provisioning | PayHereRefundProviderTest#productionConstructionAndRealTransportCannotExecuteEvenInSandbox; PayHere configuration/redaction tests; H#stage07HttpPaymentReadinessAndReplayPreserveOnePaidAccessGrant | PASS |
| S07-23 | Fresh mandatory full Maven, Node guards and Git validation | Fresh full Maven/Node reports, unchanged production sources/migrations and final Git checks below | PASS |
| S07-24 | Threat review, recovery procedures, conditional acceptance and outstanding production gates recorded | This handoff; billing threat model and canonical security traceability; owner S07-ACCEPT-01 | PASS |

## Recovery and incident procedures

- Provider/network/authentication failure: preserve callback/retrieval evidence and
  financial facts; leave attempts unresolved. Use existing bounded reconciliation
  retries and shared 20/10-second Merchant API budget. After exhaustion, investigate
  the order through a permission-gated case; explicitly requeue via the existing
  worker with version/idempotency checks. Never mark paid manually or trust redirects.
- Refund timeout/crash: retain the full reservation, claim identity and immutable
  observations. Lease recovery moves stale submission to UNKNOWN; repeated execution
  keys do not resend. Late/conflicting evidence remains reviewable, without automatic
  success, resubmission or entitlement changes. Real refund execution stays disabled.
- Audit/database failure: roll back financial/allocation/outbox/approval writes together;
  restore database availability, inspect current durable state, then replay only the
  supported idempotent operation. A refund network result followed by database failure
  requires uncertainty recovery and independent investigation, never blind refund retry.
- Provisioning outage: keep first periods unactivated; no paid time is consumed. Observe
  existing five-claim backoff and dead-letter state. Only the future dedicated Phase 07
  identity may revalidate eligibility, provision idempotently and acknowledge readiness.
  Ordinary runtime cannot claim/ack; never deploy migration credentials as consumer
  credentials. Post-activation outages do not reset/extend time.
- Suspected credential compromise: keep LIVE/refunds blocked; contain checkout through
  reviewed configuration, preserve evidence, revoke affected platform/company sessions
  and credentials using existing controls, rotate secrets through the approved operator
  process, then reconcile known server-owned orders. No secrets/PII in incident logs.
- Backup/PITR restore: this local stage does not execute or certify production restoration.
  Keep ingress and old writers fenced; reconcile financial state with independent provider
  evidence and security revocation/grant state before reopening. Restored stale sessions,
  approvals and grants must not regain authority. Independent evidence/epoch/journal,
  tested backups, RPO/RTO and deployment isolation remain Phase 12/operations gates.

## Review and remaining gates

The local source review and automated guards are a separate verification pass over
accepted implementations, not an independent human/third-party security attestation.
Formal independent security approval and operational restore/rotation exercises remain
unverified. **Owner decision S07-REVIEW-01 (2026-12-03 UTC):** independent human
code/security review is mandatory for production, but does not block local Stage 07
acceptance. Complete all available local source review and automated verification;
never represent those as independent human review. The owner reconfirms conditional
S07-ACCEPT-01 and its local commit authorization after all mandatory local checks
pass. No production review requirement is waived. All applicable local billing controls
must have the evidence above. Canonical SEC-BUSINESS-002 remains unresolved: PayHere's
selected-field MD5 checksum does not meet its original-byte/HMAC requirement. No wording
or control is weakened to accommodate the provider.

Production gates: external PayHere/account/domain/IP/callback verification; SEC-BUSINESS-002;
finite commercial refund caps, eligible methods, windows, fees and provider capability;
reviewed financial permission assignments; populated migration verification; Phase 12
isolation/restore/independent audit; outstanding business/legal/security and Phase 07
provisioning-identity approvals; remote CI; SonarCloud. LIVE and real refunds stay blocked.
**Stage 08 — Final acceptance and CI/CD: READY for a separate local acceptance/CI-CD
review prompt; not started.** Its external/production dependencies remain open.
This does not mean production deployment readiness.

## Verification and closure

Focused: **4/4 passed**, 0 failed/errored/skipped, BUILD SUCCESS / exit 0.
Command from repository root, with the bounded Maven settings below:
`Backend/mvnw -f Backend/pom.xml -o -B -ntp -DforkCount=0 '-Dtest=AuthenticationIntegrationTest#stage07*,PlatformAdministratorAuthenticationIntegrationTest#stage07*,BillingAdministrationIntegrationTest#stage07*' test`.
Log: `/tmp/stage07-focused.log`. No correction/repeated focused run was needed.

Final full Maven: **584 executed, 584 passed, 0 failed, 0 errored, 0 skipped
across 53 suites**, BUILD SUCCESS / exit 0. Window:
2026-12-03T09:55:30Z to 2026-12-03T10:09:55Z. Command:
`MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' Backend/mvnw -f Backend/pom.xml -o -B -ntp -DforkCount=0 verify`.
Log: `/tmp/stage07-full.log`. Existing reports were archived/removed before the
run without Maven clean; all 53 XML report timestamps postdate the start.
Aggregate SHA-256 (sorted filename + newline + bytes):
`17fb29f420d7b4c7785f4f0718a1458a0545ef74286dac689c71cb2f920b96c0`.
No implementation/test/migration changed after the full run began. All 580
accepted baseline tests passed again, plus the four targeted integration additions.
Existing services and dependency caches were reused; no container/image rebuild,
service restart, dependency installation or external PayHere request occurred.
The long-running migration/permission and authentication suites showed continuous
progress and were not interrupted or restarted.

Final Node: **47/47 passed**, 0 failed/skipped/cancelled, exit 0:
`node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`.
Log: `/tmp/stage07-node.log`. No CI/scanner allowlist or security configuration changed.

Security findings: **no new local production-code defect identified**. Four genuine
integration coverage gaps were closed. Platform/source review and fresh automated
guards support local acceptance only. Independent human code/security review,
SEC-BUSINESS-002 and all production/external gates above remain mandatory and open.
Recovery procedures are documented; tested local recovery means rollback, lease,
retry/replay and readiness recovery, not a certified production backup/PITR exercise.
The shared runtime identity's qualified-SQL reach remains the existing documented
limitation; no claim of per-company database-role isolation is made. Server session/
permission/object and tenant connection boundaries remain enforced and tested.

Git whitespace, relevant staged/unstaged scope and migration/source integrity checks
passed before the authorized local commit. Production Java and every applied
migration are byte-unchanged from the baseline; Flyway/restricted-role regressions
passed. V15 remains -2118006103 (fresh Stage 06 privilege/integrity test).
AGENTS.md retains its original unstaged edit, SHA-256:
`aa9ff7979ae466c1a9896a0ef2d59ad2e9daaa96a2bd9eba051664574abb5b66`.

**S07-ACCEPT-01:** All 24 mandatory local criteria passed. The owner's conditional
local acceptance and relevant commit authorization are effective, with independent
review explicitly remaining a mandatory production gate under S07-REVIEW-01.
No local blockers remain; no requirement or production gate is waived. LIVE and
real refunds remain blocked. Nothing is pushed and Stage 08 is not started.

Modified scope: three existing integration test classes; this canonical handoff;
billing threat model, decision register, roadmap and security traceability. No
production implementation, migration, frontend, infrastructure or unrelated file
is changed. AGENTS.md remains excluded from the local stage commit.

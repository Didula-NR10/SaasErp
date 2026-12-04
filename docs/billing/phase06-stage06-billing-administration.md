# Phase 06 Stage 06 — Billing administration, reconciliation and refunds

Status: **PASS — S06-ACCEPT-01, local development closure (2026-12-03 UTC)**. Baseline Stage 05 S05-ACCEPT-01,
commit `8baab4a5e4b09fc5ec4b6607f4b2e7679c0c3c71`, Maven 556/556, Node 47/47.

## Implementation and boundaries

The nine new platform-scoped billing permissions remain deliberately unassigned.
Legacy V5 billing.read/manage grants do not authorize these routes. Restricted
administrative reads expose bounded sanitized orders/captures, subscription
periods, investigation cases, refunds and audit evidence. Cases reuse the Stage
04C queue and independent retrieval; resolution is enumerated and cannot confirm
money or extend paid periods. Stage 05 entitlement and Phase 07 provisioning
boundaries remain unchanged.

Full-refund requests reserve immutable verified capture amount/currency/company.
Requester, approver and executor permissions are separate; requester cannot
approve/execute. An approver with explicit execution permission may execute with
fresh operation-bound step-up. Current authorization, immutable operation digest,
versions and bounded approval validity are checked at the writer. Idempotency,
row locks, fencing tokens and durable attempts prevent duplicate financial effects.
Network work occurs after the claim commits. Unknown/crashed attempts retain
reservations; no automatic refund submission/retry exists. Audit/financial writes
share their database transaction. No commercial cap is invented.

Production refund construction is unconditionally disabled, independently of
configuration. The Merchant client also refuses real-network refund transport.
The [official Refund API](https://support.payhere.lk/api-&-mobile-sdk/refund-api)
full-refund JSON contract is exercised only with controlled responses,
reusing OAuth cache and shared rate limiting. Implemented local workflows are not
operational refund approval. LIVE remains blocked.

## Canonical acceptance checklist

Persisted before closure. I = BillingAdministrationIntegrationTest;
U = BillingAdministrationServiceTest; P = PayHereRefundProviderTest.
Canonical acceptance: **24/24 PASS**. Every referenced method passed in the
fresh final full run; retained Stage 04C/05 regressions also passed again. The new
HTTP tests are AuthenticationIntegrationTest#stage06CompanySessionCannotAccessPlatformFinancialAdministration
and PlatformAdministratorAuthenticationIntegrationTest#stage06FinancialPermissionsAreNotImplicitInAdministratorRole.

| ID | Criterion | Evidence | Result |
| --- | --- | --- | --- |
| S06-01 | Platform-only permissions, Host, hardware session and revocation | I#platformPermissionsHostSessionRevocationAndPaginationAreEnforced; existing platform HTTP security regressions | PASS |
| S06-02 | Bounded sanitized order/payment and subscription search | I#platformPermissionsHostSessionRevocationAndPaginationAreEnforced; I#realExecutionIsBlockedAndPublicResultHasNoInternalLeaseOrProviderIdentity | PASS |
| S06-03 | Audited case creation, assignment and bounded reads | I#investigationUsesExistingReconciliationAndNeverConfirmsMoney; I#caseCannotResolveWithoutIndependentOwnedEvidence | PASS |
| S06-04 | Reconciliation reuses worker, rate budget and generation fencing | I#investigationUsesExistingReconciliationAndNeverConfirmsMoney; existing Stage 04C tests | PASS |
| S06-05 | Enumerated evidence-backed resolution cannot mark money paid | I#investigationUsesExistingReconciliationAndNeverConfirmsMoney; I#caseCannotResolveWithoutIndependentOwnedEvidence | PASS |
| S06-06 | Only independently verified owned captures support full reservations | I#runtimeCannotEditFinancialTablesOrUseInternalHelpers; I#fullReservationReplayChangedDetailsAndImmutableTerms | PASS |
| S06-07 | Purchased refund terms immutable and amount server-controlled | I#fullReservationReplayChangedDetailsAndImmutableTerms | PASS |
| S06-08 | Idempotent requests reject changed operation details | I#fullReservationReplayChangedDetailsAndImmutableTerms | PASS |
| S06-09 | Concurrent requests and execution produce one attempt | I#concurrentRequestsAndExecutorsHaveOneFinancialOutcome | PASS |
| S06-10 | Full reservation cannot exceed captured balance | I#fullReservationReplayChangedDetailsAndImmutableTerms; I#uncertainOutcomeAndExpiredLeaseRetainReservationWithoutResubmission | PASS |
| S06-11 | Independent approval and requester execution prohibition | I#independentApprovalFreshBindingAndRequesterCannotExecute | PASS |
| S06-12 | Approver execution requires exact fresh step-up and execution permission | I#independentApprovalFreshBindingAndRequesterCannotExecute | PASS |
| S06-13 | Current requester/approver permission and session revocation | I#currentRequesterAndApproverAuthorizationAreRevalidated; I#permissionWithdrawalAndMissingExecutionPermissionDenyEvenValidSessions | PASS |
| S06-14 | Changed details/version and expired approval denied | I#changedVersionAndExpiredApprovalCannotExecute; I#independentApprovalFreshBindingAndRequesterCannotExecute | PASS |
| S06-15 | Official full refund contract, shared OAuth/rate limiter, no PII | P#controlledFullRefundReusesOAuthBudgetAndIgnoresMessagesAndCustomerData | PASS |
| S06-16 | Malformed, authentication, rate-limit and network uncertainty never blind-retries | P#malformedAuthenticationAndFailureResponsesRemainUnknownWithoutRetry; P#rateLimitAndMerchantMismatchPreventRefundNetworkCalls; U#networkIsOutsideDatabaseTransactionAndExceptionsBecomeDurableUnknown | PASS |
| S06-17 | Network outside DB transactions; atomic claim/completion | U#outerDatabaseTransactionsAreRejectedBeforeClaimOrNetwork; I#independentApprovalFreshBindingAndRequesterCannotExecute | PASS |
| S06-18 | Fenced completion/replay/crash recovery retains unknown reservation | I#uncertainOutcomeAndExpiredLeaseRetainReservationWithoutResubmission; U#concurrentReplayNeverResendsAndReturnsOnlyPublicFields | PASS |
| S06-19 | Audit failure rolls back reservation and consumed authorization | I#auditFailureRollsBackReservationAndStepConsumptionThenRecovers; I#completionAuditFailureRollsBackThenRecoversWithoutAnotherSubmission | PASS |
| S06-20 | Append-only audit and restricted DB helper/table privileges | I#runtimeCannotEditFinancialTablesOrUseInternalHelpers; I#auditFailureRollsBackReservationAndStepConsumptionThenRecovers; I#completionAuditFailureRollsBackThenRecoversWithoutAnotherSubmission | PASS |
| S06-21 | Refunds/chargebacks preserve paid periods; no provisioning/cancellation shortcut | I#adverseRetrievedEvidencePreventsRefundButPreservesPaidPeriods; Stage 05 retained integration evidence; Stage 06 SQL inspection | PASS |
| S06-22 | Real refunds, LIVE, partial/automatic execution blocked; no automatic role grants | P#productionConstructionAndRealTransportCannotExecuteEvenInSandbox; I#realExecutionIsBlockedAndPublicResultHasNoInternalLeaseOrProviderIdentity; V36 inspection | PASS |
| S06-23 | Applied migration integrity and mandatory full Maven/Node/Git verification | Final full Maven/Node/Git evidence below; unchanged prior migrations and pinned V15 checksum | PASS |
| S06-24 | Approved policies, unresolved gates and conditional owner acceptance recorded | Decision register, roadmap and this handoff | PASS |

## Verification and decisions

Final full Maven: **580 executed, 580 passed, 0 failed, 0 errored, 0 skipped,
53 suites**, BUILD SUCCESS / exit 0. Window: 2026-12-03T08:54:43Z to
2026-12-03T09:06:15Z. Command from repository root:
`MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' Backend/mvnw -f Backend/pom.xml -o -B -ntp -DforkCount=0 verify`.
Log: `/tmp/stage06-final-full.log`. Reports were archived/removed before the
run without Maven clean; all 53 XML report timestamps postdate the start.
Aggregate SHA-256 (sorted filename + newline + bytes):
`9479259a173982a658d6e88b20f8bd9f83b64e4f24278960064824e8691a3c51`.
No implementation/test/migration changed after this final run began.

Final Node: **47/47 passed**, 0 failed/skipped/cancelled, exit 0:
`node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`.
Log: `/tmp/stage06-final-node.log`. Existing services and dependency caches were
reused; no image/container rebuild or dependency installation was performed.

Final evidence includes 15 new PostgreSQL administration tests, three service
tests, four controlled provider tests, two additional actual HTTP session-boundary
tests, 37 migration tests and all existing architecture/security/tenant/payment
regressions. Focused passing evidence: 16/16 PostgreSQL/HTTP tests
(`/tmp/stage06-final-focused.log`), 7/7 unit/provider tests in
`/tmp/stage06-stable-focused.log`, and 3/3 correction tests
(`/tmp/stage06-correction-focused.log`). These are not added to the unique final
total. Earlier failures are retained in their logs: concurrent test generic
inference, Spring proxying of a final repository, synthetic account/cleanup
fixtures and one overbroad legacy-grant assertion. The first full run had
579 tests: 578 passed, one failed, no errors/skips (`/tmp/stage06-full.log`).
The corrected assertion explicitly enumerates all nine new permission codes;
legacy V5 billing.read/manage grants remain unable to authorize Stage 06 routes.
No assertion, security control or production gate was waived.

Review corrections: dedicated administration audit actions; adverse refund/
chargeback checks; bounded nested evidence; retained late/conflicting provider
observations; explicit investigation of verified captures through the existing
queue; and immutable owned proof for every case resolution. Corrections after
local migration application use additive V21–V24; applied V20 and all baseline
migration bytes remain unchanged. Final Flyway validation passed, restricted
runtime privileges passed, and V15 remains **-2118006103**. Populated production
migration verification remains a release gate. Git whitespace, staged scope and
working-tree validation passed before the authorized commit; AGENTS.md retains
its original unstaged edit (SHA-256
`aa9ff7979ae466c1a9896a0ef2d59ad2e9daaa96a2bd9eba051664574abb5b66`).

**S06-ACCEPT-01:** All 24 mandatory local criteria passed, making the owner's
conditional Stage 06 acceptance and relevant local commit authorization effective.
No local blockers remain. This is local development acceptance of implemented
but disabled financial execution, not operational refund or production approval.
New platform financial permissions remain unassigned; no legacy role grants
are expanded. Expired approvals fail closed; uncertain reservations require
investigation rather than automatic resubmission or entitlement alteration.

Modified scope: platform V36–V37; billing V20–V24; platform billing API/service/repository;
refund provider contract/adapter; exact platform billing route authorization;
focused verification; this handoff, decision register and roadmap. Existing
AGENTS.md edit remains unstaged and excluded from the stage commit.

Production gates remain: PayHere external verification (including real refund
capability/account binding); SEC-BUSINESS-002; populated migration verification;
Phase 12 deployment isolation; outstanding commercial/legal/business/security
and Phase 07 provisioning-identity approvals; remote CI; SonarCloud. Finite refund
caps, methods, windows and fees remain unresolved. Real execution and LIVE are
blocked. No automatic entitlement revocation, partial refund, recurring charging,
proration, tenant provisioning or unrelated UI is included.

Next: Stage 07 — Security and integration testing. **READY for a separate implementation prompt; not started.** Production gates
remain independent of local next-stage readiness.

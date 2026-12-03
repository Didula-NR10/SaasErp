# Phase 06 Stage 04C — PayHere Merchant retrieval and reconciliation

Status: **PASS — locally accepted S04C-ACCEPT-01 (2026-12-03 UTC)**. Baseline: S04B-ACCEPT-01,
`4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769`, 510 Maven tests, 47 Node guards.
The project owner authorized local closure and the relevant local commit after
all mandatory verification passes. Maven, Node and final Git validation passed;
S04C-ACCEPT-01 is effective. The owner explicitly authorized the one-time V15
formatting exception recorded below. No production gate or requirement is waived.

## Contract and implementation

Official [Retrieval API](https://support.payhere.lk/api-%26-mobile-sdk/retrieval-api)
reviewed 2026-12-03. OAuth and search use fixed sandbox HTTPS endpoints; redirects
are refused. Merchant credentials are distinct from the checkout secret. The
configured Merchant API merchant must equal the checkout merchant. The provider
response does not return a merchant ID: account context is the trusted credential
binding, TLS endpoint and SANDBOX token scope. Actual credential/account ownership
and provider behavior still require external merchant verification before release.
No real merchant credentials or provider requests are required for local tests.

`PaymentRetrieval` is a separate application port; the simulator gateway remains
unchanged. The client requests client_credentials, caches its token in memory with
single-flight refresh and an expiry safety margin accounting for request time.
An unauthorized token is evicted without an immediate retry loop. Credentials,
tokens, raw responses, customer and card details are not persisted or logged.
Responses have a total deadline, size cap, duplicate-field/trailing-JSON rejection
and exact decimal parsing. Only transaction ID, stored order reference, amount,
currency and documented transaction status survive parsing.

Every OAuth/search request consumes the same PostgreSQL-enforced rolling budget:
20 requests per 10 seconds per SANDBOX merchant, shared across workers, instances
and App IDs using this port. Denial makes no HTTP call. Provider 429, network,
authentication, malformed, missing and pending responses stay unresolved.
Envelope status is never treated as the individual payment status; API -2 may be
authentication failure. Only data[].status RECEIVED can support confirmation.
All returned transactions are preserved together. Multiple records, mismatched
identities/terms, refund states and chargebacks enter review without selecting an
arbitrary capture or changing entitlement. Existing captures are immutable.

Additive V14 introduces jobs, immutable sanitized retrieval evidence, a shared
request ledger and restricted functions. It extends the existing immutable
payment transaction table with an explicitly bound retrieval evidence source;
simulator source constraints remain enforced. LIVE cannot be recorded. V15 corrects discovery-clock timing and rechecks lease expiry after lock waits;
V14 was already applied and remains unchanged. Earlier applied
migrations remain unchanged. Runtime roles have no direct access to new tables;
only existing development/test runtime logins execute the narrow functions.

The worker discovers known unresolved PayHere attempts, including absent callbacks,
and claims one job before each network request, with at most five jobs per poll.
A durable 45-second lease and fresh token fence each claim. Callback inserts
increment the job generation. Completion atomically revalidates generation,
account, environment, order, amount, currency and state after HTTP. A callback
arriving during retrieval forces another lookup before confirmation. The worker rejects an enclosing database transaction before claiming work. PostgreSQL
transactions never span network requests. Retries use 10/20/40/80/160-second
backoff, at most five claims per generation; exhausted jobs remain reviewable.
A fresh notification can requeue a completed/exhausted job. There is no unbounded
polling or automatic refund. Later manual investigation remains Stage 06 work.

One independently retrieved matching RECEIVED transaction may be appended once,
using the existing provider/environment/transaction uniqueness and order/attempt
ownership constraints. Only an unexpired PENDING_PAYMENT order and PENDING/UNKNOWN
attempt become PAYMENT_VERIFIED/SUCCEEDED. Already verified evidence is idempotent.
Late or previously reviewed payments retain capture evidence and require review;
refunds/chargebacks preserve captures and move orders to PAYMENT_REVIEW. No
subscription, entitlement, tenant provisioning or access revocation occurs.
Receipt/evidence/capture/state/audit completion is one atomic database operation;
audit failure rolls it all back while preserving the recoverable job claim.

## Canonical acceptance checklist

H = AuthenticationIntegrationTest; P = PayHereMerchantClientTest;
W = PaymentReconciliationWorkerTest; D = DatabaseMigrationIntegrationTest.
All referenced methods passed in the fresh full run. Acceptance: **24/24 PASS**.

| ID | Requirement | Exact test evidence | Result |
| --- | --- | --- | --- |
| C01 | Secure account-bound sandbox configuration; LIVE/production blocked | P#merchantConfigurationRequiresMatchingSandboxFoundationAndIndependentCredentials | PASS |
| C02 | OAuth client credentials and fixed endpoints | P#oauthUsesClientCredentialsAndCachesUntilSafeExpiry | PASS |
| C03 | Token cache, expiry and single-flight concurrency | P#oauthUsesClientCredentialsAndCachesUntilSafeExpiry; P#concurrentRequestsUseSingleFlightTokenRefresh | PASS |
| C04 | Invalid token eviction and invalid scope/lifetime rejection | P#invalidTokenIsEvictedWithoutImmediateAuthenticationRetry; P#accountEnvironmentAndTokenLifetimeFailClosed | PASS |
| C05 | Bounded HTTP, no redirects and strict exact JSON | P#realHttpTransportRefusesRedirectsAndCapsResponseBody; P#malformedDuplicateAmbiguousAndUnboundedResponsesFailClosed | PASS |
| C06 | Shared 20/10-second budget including OAuth; 429 stays unresolved | H#stage04cSharedMerchantBudgetAllowsAtMostTwentyConcurrentRequests; P#rateLimitDenialConsumesNoNetworkAndProvider429RemainsUnresolved | PASS |
| C07 | Retrieval uses server-owned order reference, not callback ID | H#stage04cWorkerRetrievesOutsideDatabaseTransaction; W#workerUsesStoredOrderAndCompletesOutsideNetworkCallBeforeClaimingMore | PASS |
| C08 | Independent confirmation without entitlement | H#stage04cIndependentRetrievalConfirmsOnceWithoutEntitlementAndKeepsOwnerBoundary | PASS |
| C09 | Callback/retrieval replay creates one capture | H#stage04cIndependentRetrievalConfirmsOnceWithoutEntitlementAndKeepsOwnerBoundary; H#stage04cConcurrentCompletionHasOneCaptureAndRejectsStaleReplay | PASS |
| C10 | Multiple payments retained without arbitrary selection | H#stage04cMultiplePaymentsRetainEveryRecordWithoutChoosingCapture; P#allTransactionsAndDocumentedRefundStatusesAreRetainedWithoutCustomerData | PASS |
| C11 | Identity, order, amount, currency, merchant and environment mismatch | H#stage04cIdentityTermsAccountAndEnvironmentMismatchCannotConfirm | PASS |
| C12 | API envelope statuses differ from transaction statuses | P#envelopeStatusesNeverBecomeDeclinedPaymentOrCapture | PASS |
| C13 | Refund and chargeback evidence preserves captures/access | H#stage04cRefundsAndChargebacksPreserveOriginalCaptureAndCustomerAccess | PASS |
| C14 | Missing/pending/declined API results never fail payment; bounded backoff | H#stage04cMissingPendingAndUnavailableEvidenceRetryWithBoundedBackoff; P#envelopeStatusesNeverBecomeDeclinedPaymentOrCapture | PASS |
| C15 | Network/authentication/malformed responses remain unresolved | P#networkFailureAndRedirectNeverBecomeDefinitiveFailure; W#workerHasFiveClaimBoundAndPreservesUnavailability | PASS |
| C16 | Concurrent claims, expired leases and stale fencing | H#stage04cConcurrentClaimsLeaseRecoveryAndNotificationGenerationPreventStaleCapture | PASS |
| C17 | Callback generation revalidated after retrieval | H#stage04cConcurrentClaimsLeaseRecoveryAndNotificationGenerationPreventStaleCapture | PASS |
| C18 | Atomic audit rollback and safe recovery | H#stage04cAuditFailureRollsBackEvidenceCaptureStateAndCompletion; W#databaseCompletionFailureLeavesRecoveryToDurableLease | PASS |
| C19 | Late payment evidence without automatic grant | H#stage04cLatePaymentsAndReusedTransactionIdentityRemainReviewable | PASS |
| C20 | Transaction identity cannot move across orders/attempts | H#stage04cLatePaymentsAndReusedTransactionIdentityRemainReviewable | PASS |
| C21 | Company status ownership and tenant boundaries | H#stage04cIndependentRetrievalConfirmsOnceWithoutEntitlementAndKeepsOwnerBoundary; existing tenant/security regression suites | PASS |
| C22 | V14/V15, restricted privileges and immutable financial evidence | D#payHereReconciliationPreservesLeastPrivilegeAndImmutableEvidence | PASS |
| C23 | Network outside transactions; bounded durable worker | H#stage04cWorkerRetrievesOutsideDatabaseTransaction; W#workerUsesStoredOrderAndCompletesOutsideNetworkCallBeforeClaimingMore; W#enclosingTransactionIsRejectedBeforeClaimsOrNetworkRequests | PASS |
| C24 | Full Maven, architecture/security guards and Git validation | Actual final verification below; passing final Git checks after approved EOF correction | PASS |

## Verification and closure

Fresh full Maven: **537 executed, 537 passed, 0 failed, 0 errored, 0 skipped
across 49 suites**; BUILD SUCCESS / exit 0. Window: 2026-12-03T04:36:12Z to 2026-12-03T04:45:04Z.
From Backend: `MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' ./mvnw -o -B -ntp -DforkCount=0 verify`.
Fresh Surefire XML was aggregated after process exit. Aggregate SHA-256
(sorted report filename + newline + report bytes): `cd7a51cf00cfc722b9bc6020623a04ec5b389a507e7eb99ef0c1761d4b55da4c`.
Log: `/tmp/stage04c-full.log`. No implementation changed after the run began.
Only previous Surefire reports were removed; cached dependencies, generated test
resources and healthy containers were reused. No Maven clean or dependency
download was needed.

Node: `node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`: **47 executed, 47 passed, 0 failed/skipped/cancelled** / exit 0.
Log: `/tmp/stage04c-node.log`.

Focused history is retained honestly: the first run executed 20 tests, with
13 passed and 7 errored because newly discovered jobs were later than the claim
clock. V15 corrected this after V14 had applied. The next run executed 25 tests:
24 passed, 1 errored because a synthetic rollback fixture had a malformed SQL
delimiter. After fixing that fixture, the focused rollback/concurrent-completion
and worker rerun passed **6/6**. The final full run above covers all latest
implementation and test changes; earlier focused totals are not added to it.
Logs: `/tmp/stage04c-focused.log`, `/tmp/stage04c-focused-corrected.log`,
`/tmp/stage04c-final-focused.log`.

Defects corrected: discovery-clock timing; lease revalidation after lock waits;
exact-decimal parsing and request-time-aware token expiry; the rollback fixture
delimiter. Existing test assertions, privileges and security controls were
preserved. V14/V15 applied and Flyway validation passed; earlier migration
contents remain unchanged. Full evidence includes 74 authentication integration
tests, 36 migration integration tests, 11 Merchant client tests and four worker
tests, plus existing architecture, simulator, tenant and security regressions.

Final Git diff/index validation and scope inspection passed after the following
explicit owner exception, completing C24. The relevant 22-file scope excludes
AGENTS.md, secrets, credentials, generated output and temporary files.

**One-time V15 formatting exception — S04C-ACCEPT-01:** On 2026-12-03 UTC the
owner explicitly authorized removing only the extra blank EOF line from
V15__revalidate_payhere_discovery_clock_and_leases.sql. Exactly one terminal LF
byte was removed. SQL statements, version, filename, encoding and all other bytes
remain identical; SQL behavior is unchanged. Before/after per-line CRC32 values
both equal **-2118006103**, matching PostgreSQL billing.flyway_schema_history.
All other verified implementation and test bytes match the full-run snapshot.
The existing 537/537 Maven and 47/47 Node evidence remains valid; these suites
were not repeated for this formatting-only correction. This exception applies
only to this V15 blank line and authorizes no future applied-migration changes.

Modified scope: retrieval/reconciliation application ports and worker; JDBC
reconciliation adapter; PayHere Merchant client/configuration; additive V14/V15;
order state enum; application/example settings; focused client/worker/PostgreSQL
and migration tests; scoped fixture cleanup; this handoff and roadmap tracking.
The existing unstaged AGENTS.md edit is preserved and excluded from Stage 04C.

No production approval is granted. Gates remain: PayHere external merchant and
sandbox verification (including API account binding/permissions/allowlisting),
SEC-BUSINESS-002 and callback/browser security acceptance, populated migration
verification, Phase 12 deployment isolation, business/security approvals, remote
CI and SonarCloud. LIVE remains blocked. No subscription activation, provisioning,
automated refunds, push or Stage 04D implementation is authorized.

No local Stage 04C blockers remain. **Stage 04D: READY for a separate prompt**,
not started. S04C-ACCEPT-01 approves local closure and the relevant local commit
only. Do not push remotely or start Stage 04D.

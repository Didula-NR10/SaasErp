# Phase 06 Stage 04B — Sandbox hosted checkout and callback receipts

Status: **PASS — project-owner accepted local closure (S04B-ACCEPT-01,
2026-12-02 UTC)**. Accepted starting point:
S04A-ACCEPT-01 / `e5aff2ba725a95b0e8585b4901101c53ae290805`.
Canonical Stage 04B criteria B01–B18 are recorded below before closure.

## Scope and trust boundary

Company owners can request a hosted PayHere SANDBOX form for an existing,
server-priced order. `HostedPaymentService` uses existing authorization,
order/attempt models and the same idempotency table. A separate hosted-provider
capability reuses the Stage 04A checksum component without changing the
simulator gateway or adding unsupported retrieval methods.

The response contains a safe payment-attempt DTO, fixed sandbox action,
POST method and the 16 required public form fields. Contact details are
validated, returned only to their authenticated caller and not persisted.
Their digest binds checkout idempotency; they never select price or tenant.
Merchant secret, card fields and unsigned custom authority are never returned.
The browser must submit the form; no external provider call occurs on the
server during initiation. Browser return/cancel never confirms payment.

Official contract accessed 2026-12-02:
[PayHere Checkout API](https://support.payhere.lk/api-%26-mobile-sdk/checkout-api).
Required public fields and callback statuses follow that contract. The
checksum does not cover payment_id, custom fields, environment or freshness.
No provider event ID is invented. No merchant account, external tunnel,
public callback, sandbox payment or live payment was exercised.

## Endpoints and configuration

- `POST /api/v1/billing/orders/{orderId}/checkout`: current COMPANY_SESSION,
  purchase permission, exact Origin, CSRF and Idempotency-Key. JSON accepts
  firstName, lastName, email, phone, address, city and country only. Immutable
  order amount/currency and fresh provider reference come from the server.
- `POST /api/v1/billing/provider-notifications/payhere`: exact stateless callback
  security chain and CSRF exception. Configured HTTPS callback Host only;
  absent Origin is permitted for server-to-server delivery, or it must equal
  that configured origin. Cookies, authorization headers, query parameters,
  ambiguous lengths and wrong content types are rejected. No customer session
  or tenant context is restored. Existing Redis source quotas remain applied.
- Existing owner-bound order/attempt status APIs remain authoritative and
  do not expose callback bodies, unsigned payment identifiers or secrets.

Foundation settings remain disabled by default. New
`PAYHERE_CHECKOUT_ENABLED=false` must be explicitly enabled with the approved
SANDBOX foundation, development/test runtime, credentials and all three fixed
HTTPS URLs. notify-url must use the exact callback path above. LIVE is blocked
by configuration, the domain identity invariant and SQL reservation/receipt
functions. There is no simulator or production fallback.

The callback chain matches only the exact URI, servlet path and POST method.
The normal company's Host/Origin/session/CSRF chain is unchanged for every
other request. The global no-referrer, CSP and cache headers remain intact.
The form body is capped at 16,384 bytes before controller handling, including
unknown-length bodies. A strict UTF-8 percent decoder retains multiplicity,
rejects duplicate keys, malformed escapes/control characters and more than
32 fields. No raw-body message converter is used, avoiding body diagnostics.

Durable acceptance returns empty HTTP 200 only after the database operation
commits. Invalid requests return safe 400/403/404/413/415 responses; database
failure returns 503. Actual provider retry/ack semantics and hosted-browser
Referer/CSP behavior remain external release-verification gates.

## Persistence, ownership and transaction semantics

Additive billing V13 adds a nullable provider merchant binding to the existing
attempt table, plus a dedicated PayHere notification receipt table and two
restricted functions. Existing HMAC simulator receipt columns are not reused
with fabricated key IDs/timestamps. No applied migration is modified.

Checkout locks and re-authorizes the existing account/company/order, derives
amount/currency from its immutable snapshot, reserves one unresolved attempt,
and commits idempotency and audit atomically. Same request/key returns the
same attempt; changed request/key scope conflicts. Form issuance additionally
requires a still-PENDING, unexpired attempt; an idempotent retry cannot
regenerate a form after an unresolved callback or expiration. Provider reference is a
server-generated `ph-UUID`. Existing get-attempt functions enforce owner access.

Callbacks verify the configured merchant and original signed strings through
the accepted checksum component, then compare signed order/amount/currency
against the stored merchant/environment/attempt/order binding. Custom tenant
fields cannot choose a company. All SQL references use the central billing
schema. A valid notification records a receipt and financial/security audit
with any attempt update in one PostgreSQL operation; audit failure rolls back
all of them and identical delivery can safely retry.

Receipt identity is Hich-internal: attempt plus SHA-256 of normalized covered
facts and a digest of the **unsigned** payment reference. It is not a PayHere
event ID or authenticated transaction ID. Raw body/contact/card/custom values
are not stored. A payload digest is evidence only. Repeated semantic messages
create no extra receipt, state version or audit application. Distinct signed
statuses retain distinct evidence. Transaction-reference advisory locking and
order/attempt row locking serialize concurrent duplicates and conflicts.
Runtime roles have no direct table DML/read access; only restricted functions
are executable by the existing development/test runtime logins.

All receipts remain RECONCILIATION_REQUIRED. No PayHere financial transaction,
allocation, paid order, subscription or entitlement is created:

| Input | Attempt result |
| --- | --- |
| Initial pending status 0 | PASS |
| Success 2, failure -2 or cancellation -1 | UNKNOWN, awaiting identity corroboration |
| Chargeback -3, unsigned-reference conflict, contradictory nonpending status or late/closed order | REVIEW |
| Pending after UNKNOWN | UNKNOWN retained |
| Already REVIEW or SUCCEEDED | Existing state retained; no downgrade |

A different unsigned payment reference on the same attempt, or reuse of a
reference across attempts, is retained as conflicting evidence. It cannot
create a second financial effect or move receipt ownership. Stage 04C must
establish transaction identity and reconcile actual provider records before
any paid transition. Suspended/removed membership cannot initiate checkout;
recording a callback never grants that membership access.

## Canonical acceptance evidence

**H** = AuthenticationIntegrationTest; **P** = PayHereHostedPaymentProviderTest;
**D** = DatabaseMigrationIntegrationTest; **J** = JdbcBillingDeadlockRecoveryTest.
All referenced methods passed in the fresh full verification below.
Canonical acceptance: **18/18 PASS**.

| ID | Requirement | Exact evidence | Result |
| --- | --- | --- | --- |
| B01 | Server-owned pricing, identities and required public form fields | H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt; P#hostedCheckoutUsesReservedTermsAndOnlyRequiredPublicFields | PASS |
| B02 | Authentication, purchase permission and CSRF retained | H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt; existing session/permission regressions | PASS |
| B03 | Company/order ownership and safe status/secret boundaries | H#stage04bUnsignedPaymentReferenceCannotBeAllocatedAcrossAttempts; H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt | PASS |
| B04 | Checkout idempotency and one unresolved attempt | H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt; H#stage04bConcurrentCheckoutAndCallbackHaveOnePersistedOutcome | PASS |
| B05 | Exact callback method/Host/HTTPS/Origin, no session bypass | H#stage04bCallbackExceptionIsExactHostMethodTypeAndBodyBounded | PASS |
| B06 | Bounded unambiguous form parsing and safe errors | H#stage04bCallbackExceptionIsExactHostMethodTypeAndBodyBounded; P#parserRejectsDuplicatesInvalidUtf8AndUnboundedOrAmbiguousInput; P#parserPreservesFormTextAndMultiplicityWithoutAcceptingDuplicateKeys | PASS |
| B07 | Invalid signatures, merchant, order, amount or currency cause no payment mutation | H#stage04bSignedMismatchesInvalidSignaturesAndAmbiguousFormsCannotMutatePayments | PASS |
| B08 | Valid success stays unresolved, with no payment/entitlement | H#stage04bValidDuplicateCallbacksRemainUnresolvedAndNonEntitling | PASS |
| B09 | Five documented statuses handled conservatively | H#stage04bAllDocumentedStatusesAreSafeWithoutTransactionIdentityProof | PASS |
| B10 | Duplicate callback is durable and idempotent | H#stage04bValidDuplicateCallbacksRemainUnresolvedAndNonEntitling | PASS |
| B11 | Concurrent checkout and receipts have one outcome; cancellation race remains consistent | H#stage04bConcurrentCheckoutAndCallbackHaveOnePersistedOutcome; H#stage03CancellationAndCheckoutRacePreservesOrderLockingInvariants; J#confirmedDeadlockRetriesRolledBackStatementAndReturnsCommittedResult; J#repeatedDeadlockHasThreeAttemptLimit | PASS |
| B12 | Modified unsigned reference cannot become payment proof | H#stage04bValidDuplicateCallbacksRemainUnresolvedAndNonEntitling | PASS |
| B13 | Cross-attempt unsigned identity conflict and owner binding | H#stage04bUnsignedPaymentReferenceCannotBeAllocatedAcrossAttempts | PASS |
| B14 | Delayed/contradictory/older events cannot verify or downgrade orders | H#stage04bLateAndOutOfOrderCallbacksCannotVerifyOrDowngradeOrders | PASS |
| B15 | Receipt/state/audit rollback and safe retry recovery | H#stage04bAuditFailureRollsBackReceiptStateAndAuditThenRetrySucceeds; J#uncertainConnectionAndAuditFailuresAreNeverRetried; J#enclosingTransactionIsNotRetriedAsIndividualStatement | PASS |
| B16 | Restricted SQL privileges and additive migration integrity | D#payHereCheckoutAndReceiptFunctionsPreserveRestrictedSandboxPrivileges | PASS |
| B17 | Missing configuration and LIVE fail closed; simulator retained | P#checkoutConfigurationFailsWithoutEnabledFoundationOrCompleteUrls; P#contactAndAttemptIdentityFailClosedWithoutAllowingLive; existing simulator tests | PASS |
| B18 | Clean Architecture and tenant boundaries | Full affected architecture, security and tenant regression suites | PASS |

## Execution and handoff

Fresh final full Maven verification: **510 executed, 510 passed, 0 failed,
0 errored, 0 skipped across 47 suites**, BUILD SUCCESS / exit 0. This is the
required full run after the deadlock correction. Execution window:
2026-12-02T19:16:18Z to 2026-12-02T19:23:42Z. Fresh Surefire XML reports were aggregated after completion; report aggregate SHA-256 (sorted filename plus
newline plus file bytes): `0c6264fb37f27cfa5bba4edf2ed657c176257278de586c1b4648a83af60f7c53`.

From Backend: `MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' ./mvnw -o -B -ntp -DforkCount=0 verify`.
Only previous Surefire reports were removed before this run. No Maven clean,
dependency download, Docker rebuild/restart or test skip was required. This
fulfills the root AGENTS.md mandatory stage-completion verification policy;
it was not deferred to Stage 04D. The initial full run executed 506 tests:
505 passed, 1 failed, 0 errors/skips across 46 suites (exit 1). Failure:
H#stage03CancellationAndCheckoutRacePreservesOrderLockingInvariants exposed
SQLSTATE 40P01 during cancellation versus simulator checkout completion.
No failed result was deleted or represented as passing. Initial log:
`/tmp/stage04b-full.log`; original reports: `/tmp/stage04b-first-full-reports`.

After correcting confirmed-deadlock recovery, affected verification used the
same Maven environment/flags with `-Dtest=AuthenticationIntegrationTest,JdbcBillingDeadlockRecoveryTest,*ArchitectureTest verify`.
The affected run passed **81/81**, 0 failed/errored/skipped across five suites,
BUILD SUCCESS / exit 0: all 63 authentication PostgreSQL integration tests,
four new recovery tests and 14 architecture tests. Log:
`/tmp/stage04b-recovery.log`. The final full run above then verified the stabilized implementation without
a test filter. Final log: `/tmp/stage04b-final-full.log`. Node guards were
not repeated because no guard inputs changed.

Node: `node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`: **47 executed, 47 passed, 0 failed, 0 skipped, 0 cancelled** / exit 0.
Local log: `/tmp/stage04b-node.log`. Focused development verification separately
passed 16/16 tests, followed by 1/1 checkout replay regression; these are not
added to the fresh full-run total. The full and affected runs include the final callback
path, strict documented-field parser and checkout replay correction.

V13 applied and Flyway validation passed in PostgreSQL. The 35 migration
integration tests include the new restricted-function/table privilege test;
all 63 authentication integration tests include the nine Stage 04B scenarios.
Existing architecture, tenant isolation, session authorization, simulator
concurrency and audit regressions passed. V1–V12 remain unchanged.

The checkout replay defect was corrected: an idempotency replay can only issue
a form while its existing attempt is PENDING and unexpired. UNKNOWN/REVIEW or
expired attempts return conflict without creating another attempt.

The mandatory full run also exposed a confirmed database deadlock in the
existing cancellation/simulator-completion race: cancellation locks authorization
rows before the order, while completion holds the order before audit foreign-key
checks. JDBC now retries only PostgreSQL-confirmed deadlocks (SQLSTATE 40P01)
for cancellation, simulator completion and hosted receipt processing, at most
three attempts, outside an enclosing transaction. Each rejected function statement
has been rolled back atomically. No provider call, uncertain connection failure,
ordinary audit failure or incomplete outer transaction is retried. Four recovery
tests verify these boundaries; the unchanged PostgreSQL race assertion now passes.

**S04B-ACCEPT-01:** The project owner approved the implementation approach and
checkout replay correction and authorized local closure plus the relevant local
commit conditional on all mandatory verification passing. That condition is
satisfied by the results above and final Git validation. This decision is local
development acceptance only; no financial, architectural or security requirement
or production gate is waived. No implementation changed after this verification.
Final `git diff --check`, relevant diff/index review and Git status inspection
passed before the authorized local commit. AGENTS.md remains unstaged.

Modified scope: hosted application capability/repository/service; PayHere
adapter/configuration; checkout/controller advice; exact callback security
chain/boundary; provider identity validation; JDBC adapter; additive V13;
application/example settings; focused PostgreSQL/parser/configuration tests
and fixture cleanup; bounded confirmed-deadlock recovery and its tests; this handoff and relevant billing roadmap/API/database
tracking. The unstaged AGENTS.md efficiency edit is preserved, not part of
Stage 04B implementation. No frontend, dependency, Redis architecture or
Docker/container changes are required.

Production gates remain open: PayHere external/merchant verification;
SEC-BUSINESS-002 and hosted Referer/CSP/callback security acceptance; populated
migration verification; Phase 12 deployment isolation; business/security
approvals; remote CI and SonarCloud. No automatic duplication exclusions or
scanner exceptions are added for V13.

No local Stage 04B blockers remain. Stage 04C is **READY for a separate approved
implementation prompt**; it has not started. Retrieval, subscription activation
and tenant provisioning are not implemented. The owner authorized the relevant
local Stage 04B commit under S04B-ACCEPT-01. Do not push or begin Stage 04C.

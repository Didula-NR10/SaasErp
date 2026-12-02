# Phase 06 Stage 03 — Provider-neutral checkout and payment simulator

Status: **PASS — accepted with documented checklist replacement**.
Project-owner acceptance: **2026-12-02 UTC**, decision **S03-ACCEPT-01**.
The project owner explicitly approved local development closure and designated
the reconstructed 38-scenario checklist in section 3 as the **approved
canonical Stage 03 acceptance baseline**. All 38 scenarios passed; fresh
verification passed 454/454 Maven tests across 42 suites and 47/47 Node guards.
Sequential and concurrent PostgreSQL duplication tests, billing V11 integrity,
tenant isolation, security and Git diff validation passed. No production
payment defect was identified.

The original checklist could not be recovered after the documented searches.
Its historical unavailability remains recorded. The owner's replacement is an
explicit documentation exception, not a waiver of functional, financial,
architectural or security requirements. It resolves the former formal closure
blocker without claiming the unavailable original wording was verified.

**Stage 04: READY for the next local development prompt; not started.**
All external-provider, security and production release gates remain open.
Local acceptance is not production deployment approval; production release
remains **NO-GO**. See [owner decision](billing-business-decisions.md#stage-03-owner-acceptance--s03-accept-01).

## 1. Scope and delivered behavior

- Provider-neutral payment gateway port and in-memory simulator enabled only
  by explicit matching development/test configuration; disabled by default.
- Authenticated company checkout-attempt and attempt-status APIs. Reservation
  validates current permission, account/company/order binding and idempotency,
  and uses the immutable server-side order amount and currency.
- HMAC-SHA-256 over the exact payload and bound metadata, durable event inbox,
  leased worker claims and independent simulator retrieval before application.
- Matching simulated success records transaction evidence and changes the
  order to `SIMULATED_PAYMENT_VERIFIED`. It grants no subscription, entitlement
  or tenant resource. Distinct second successes require payment review.
- Runtime identities use narrowly scoped database functions and cannot
  directly read/write the payment evidence tables. There is no simulator
  event HTTP controller or client mark-paid operation.

Simulator provider records are in memory. After restart, durable receipts can
outlive their provider records; missing retrieval requires reconciliation and
cannot verify a payment. This is tested, not an external-provider guarantee.

## 2. Fresh verification provenance and exact totals

Work remained on `feat/billing-subscription`, base HEAD
`6c9d4f5b07bf1703b476f60af933b7c24db87893`, preserving its pre-existing
uncommitted changes. The verification follow-up, before owner acceptance,
changed only the authentication integration test file and this handoff. Application code, migrations, dependency/configuration
files, frontend and guards were not changed. No remote push was performed.

The focused regression command passed **2 tests, 0 failures/errors/skips**.
Then the documented full sequence ran from `/workspace/Backend`:

```sh
export MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC'
./mvnw -o -B -ntp -DforkCount=0 \
  '-Dtest=AuthenticationIntegrationTest#stage03DifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce+stage03ConcurrentDifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce' test
./mvnw -o -B -ntp clean
bash ../.github/scripts/generate-admin-test-authenticator-certificates.sh
./mvnw -o -B -ntp -DforkCount=0 verify
```

The full Maven command exited **0 / BUILD SUCCESS**, with no test selector,
exclusions or skip flags. Verify started at **2026-12-02T16:50:04Z** and
completed by **2026-12-02T16:58:53Z**. Cleaning build output before resource
generation prevents stale test reports from being counted. All 42 fresh
Surefire XML reports were inspected; their suite totals and independent
`<testcase>` element count both equal 454. Report mtimes span
**2026-12-02T16:51:25.857Z–2026-12-02T16:58:33.679Z**. No Failsafe report set is present.

| Evidence | Executed | Passed | Failed | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| Fresh full Maven, 42 suites | 454 | 454 | 0 | 0 | 0 |
| Fresh Node guards, 2 files | 47 | 47 | 0 | 0 | 0 |

Maven subsets already included in 454:

- `AuthenticationIntegrationTest`: 53, including 18 `stage03*` methods
  (two new tests over the 452-test baseline).
- `BillingPaymentServiceTest`: 5; `BillingServiceTest`: 6;
  `BillingMoneyTest`: 3; `BillingSimulatorConfigurationTest`: 4.
- `DatabaseMigrationIntegrationTest`: 34.
- `ArchitectureTest`: 4; `ModuleArchitectureTest`: 7;
  `TenantBoundaryArchitectureTest`: 3.
- `CrossTenantSecurityIntegrationTest`: 10;
  `TenantRoutingDatabaseIntegrationTest`: 21;
  `TenantRedisCacheIntegrationTest`: 9; `TenantConnectionProviderTest`: 53.

Fresh report-set SHA-256 (sorted XML filenames, each filename plus newline
followed by file bytes):
`d37d1499f240e5bac52fc6e05c939a2971125dccc17e5bfc4aee6278a8098dd2`.
Generated reports/logs/certificates are local artifacts and must not be committed.

From the repository root:

```sh
node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs
git diff --check
git status --short
```

Node exited 0: 47 passed, 0 failed/cancelled/skipped/todo. These are the only
two Node test files found outside dependencies. Java architecture coverage
adds 14 ArchUnit tests, already included in Maven totals. Guards retain the
27 exact duplication exclusions and four reviewed Gitleaks fingerprints;
billing V8–V11 are not duplication-excluded. Guard scanner fixtures do not
prove a fresh real Trivy/Gitleaks scan or remote quality-gate result.

Git whitespace validation passed and the existing modified/untracked working
tree was inspected. Nothing was staged, committed or pushed during the verification follow-up.
The owner subsequently authorized the local Stage 03 completion commit.
Earlier 431/452-test results are historical, not counted as fresh evidence.

### Regression design and fixture corrections

Both new tests use the existing owner login, simulator signing, event service,
restricted database contracts and independent retrieval. The sequential test
applies the first success before accepting the second event. The concurrent
test accepts two different event IDs and gives two independently claimed
receipts to synchronized workers, which reconcile the same transaction in
parallel. SQL assertions prove one transaction and 123.45 LKR total, one
order/attempt version increment, two distinct APPLIED receipts referencing the
same provider transaction, original transaction/receipt identity, and exactly
one verification audit plus one duplicate audit. The duplicate is an audited
receipt, not an additional financial capture.

Both tests check SUCCEEDED / SIMULATED_PAYMENT_VERIFIED, unchanged notification
counts and false entitlement, no effects on the other company's order, and a
cross-company payment-status 404. There is no allocation/subscription/outbox
implementation in Stage 03 to activate; no such functionality was added.
Runtime UPDATE/DELETE attempts still fail with PostgreSQL SQLSTATE 42501,
and the immutability trigger is asserted enabled during payment verification.

Early focused attempts exposed test-fixture issues, not a payment defect:
committed immutable transactions must be removed before their receipts in
teardown; rollback-only processing cannot be independently observed through
the separate migrator fixture connection. The final tests retain committed
processing and add migrator-only teardown, scoped to explicitly owned order,
account and company IDs. After all assertions, a cleanup transaction temporarily
disables only the transaction-table mutation trigger, deletes those synthetic
rows, and re-enables the trigger before commit; failure rolls back DDL and
DML together. No payment execution or assertion runs with that trigger disabled,
and no production migration, grant or trigger definition changes. One synthetic
transaction left by the first failed fixture teardown was recovered with the
same narrow transactional procedure before successful verification. No customer
data, database volume, schema or migration history was reset. A denied-write
assertion was also corrected to inspect SQLSTATE rather than Spring's wrapper
message. Earlier failed attempts are not included in the fresh green totals.

## 3. Approved canonical Stage 03 acceptance baseline (38 scenarios)

`PASS` means the named test executed successfully in the inspected XML and its
source contains the stated assertions. Rows are behavioral checks, not Java
method counts; several share a test. `UNVERIFIED` never means passed.
The project owner approved these reconstructed scenario IDs and wording as
the canonical replacement baseline under S03-ACCEPT-01.

Evidence keys (all method names below are exact):

| Key | Class and method |
| --- | --- |
| A | `AuthenticationIntegrationTest#stage03OwnerCheckoutAndSignedSimulatorEventsRemainNonEntitling` |
| B | `AuthenticationIntegrationTest#stage03SignedEventsRejectBadProofStaleTimestampAndInvalidCurrency` |
| C | `AuthenticationIntegrationTest#stage03IndependentRetrievalMismatchesCannotCreateVerifiedPayments` |
| D | `AuthenticationIntegrationTest#stage03UnknownReferenceAndRestartedSimulatorCannotVerifyPayment` |
| E | `AuthenticationIntegrationTest#stage03ProviderTimeoutPersistsUnknownAndBlocksBlindCheckoutRetry` |
| F | `AuthenticationIntegrationTest#stage03UnavailableRetrievalRemainsUnverifiedAndUncertain` |
| G | `AuthenticationIntegrationTest#stage03DefinitiveFailureAndCancellationDoNotVerifyOrders` |
| H | `AuthenticationIntegrationTest#stage03DistinctSuccessfulTransactionsArePreservedForReconciliation` |
| I | `AuthenticationIntegrationTest#stage03LateSuccessAfterCancellationOrExpiryIsPreservedForReconciliation` |
| J | `AuthenticationIntegrationTest#stage03LaterFailureAndCancellationCannotEraseVerifiedPaymentEvidence` |
| K | `AuthenticationIntegrationTest#stage03ConflictingEventIdentityCannotApplyPayment` |
| L | `AuthenticationIntegrationTest#stage03ConcurrentReceiptDuringProcessingIsIdempotent` |
| M | `AuthenticationIntegrationTest#stage03ConcurrentEventReceiptClaimsRecoverLeaseAndRejectStaleWorker` |
| N | `AuthenticationIntegrationTest#stage03ConcurrentCheckoutUsesOneAttemptAndRejectsKeyOrAttemptBypass` |
| O | `AuthenticationIntegrationTest#stage03CancellationAndCheckoutRacePreservesOrderLockingInvariants` |
| P | `AuthenticationIntegrationTest#stage03PaymentPersistenceFailureRollsBackAndCanBeSafelyRetried` |
| Q | `BillingPaymentServiceTest#disabledSimulatorAndUnauthorizedCompanyFailBeforeReservation` |
| R | `BillingPaymentServiceTest#unknownProviderCannotFallBackToSimulator` |
| S | `BillingSimulatorConfigurationTest#simulatorIsAbsentByDefault` and `#packagedApplicationDefaultsRequireExplicitEnvironmentInjectedSimulatorSettings` |
| T | `BillingSimulatorConfigurationTest#productionAndContradictoryEnvironmentConfigurationsFailClosed` and `#approvedDevelopmentAndTestConfigurationsEnableOnlyTheirMatchingEnvironment` |
| U | `BillingPaymentServiceTest#reservesBeforeExternalCheckoutAndRecordsProviderOutcome`; database reservation function review |
| V | `AuthenticationIntegrationTest#stage03DifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce` |
| W | `AuthenticationIntegrationTest#stage03ConcurrentDifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce` |

| # | Scenario / asserted result | Evidence | Result |
| ---: | --- | --- | --- |
| 1 | Checkout without CSRF returns 403. | A | PASS |
| 2 | Another company's order cannot be checked out (404). | A | PASS |
| 3 | Unauthorized company fails before reservation. | Q | PASS |
| 4 | Disabled gateway fails before reservation. | Q | PASS |
| 5 | Unknown provider cannot fall back to simulator. | R | PASS |
| 6 | Simulator absent by default; packaged defaults require environment configuration and contain no test key. | S | PASS |
| 7 | Matching development/test wiring succeeds; production and contradictory environments fail startup. | T | PASS |
| 8 | Checkout reserves first and passes the reserved server amount/currency through the gateway request. | U; A verifies matching 123.45 LKR success | PASS |
| 9 | Same key reuses the attempt without another gateway initiation. | A; `BillingPaymentServiceTest#idempotentReservationDoesNotCallGatewayAgain` | PASS |
| 10 | Concurrent same-key HTTP requests return the same attempt; one attempt, idempotency row and creation audit. | N | PASS |
| 11 | Different key cannot create a second unresolved attempt. | A, N | PASS |
| 12 | Reusing a payment key against a different order conflicts and creates no attempt. | N | PASS |
| 13 | Checkout/cancellation race permits only 201/409 or 409/200 and consistent persisted order/attempt counts. | O | PASS |
| 14 | Altered signed payload bytes are rejected. | A | PASS |
| 15 | Invalid signature is rejected without a receipt. | B | PASS |
| 16 | Six-minute stale signature timestamp is rejected without a receipt. | B | PASS |
| 17 | Signed unsupported currency is rejected without a receipt; attempt stays pending. | B | PASS |
| 18 | Exact accepted-event replay is deduplicated after processing and does not process again. | A | PASS |
| 19 | Same event ID with conflicting digest requires reconciliation, audits conflict and cannot create a transaction. | K | PASS |
| 20 | Duplicate receipt during blocked independent retrieval does not create a second claim/application; one pending audit, no transaction. | L | PASS |
| 21 | Concurrent identical receipt insertions yield one receipt, one original and one duplicate response. | M | PASS |
| 22 | Concurrent worker claims have exactly one winner. | M | PASS |
| 23 | Expired lease is reclaimable; stale worker cannot complete before or after the new owner. | M | PASS |
| 24 | Matching independently retrieved success creates transaction evidence, succeeds the attempt and verifies the simulated order. | A | PASS |
| 25 | Independent retrieval state mismatch yields REVIEW, pending order and no transaction. | A | PASS |
| 26 | Retrieval amount/currency mismatches require reconciliation and create no transaction. | C | PASS |
| 27 | Retrieval provider/environment mismatches require reconciliation and create no transaction. | C | PASS |
| 28 | Unknown provider order reference requires reconciliation without payment evidence. | D | PASS |
| 29 | Simulator restart/lost provider record yields UNKNOWN, pending order and no transaction. | D | PASS |
| 30 | Initiation timeout persists UNKNOWN/UNCERTAIN; same-key retry does not call gateway again and different key conflicts. | E; `BillingPaymentServiceTest#uncertainProviderInitiationIsPersistedAndCannotBeRetried` | PASS |
| 31 | Unavailable independent retrieval yields UNKNOWN/reconciliation, pending order and no transaction. | F | PASS |
| 32 | Definitive failed/cancelled events create no transaction and do not verify the order or change entitlement. | G | PASS |
| 33 | Distinct second successful transaction is preserved, creates review and does not grant entitlement. | H | PASS |
| 34 | Success after order cancellation/expiry preserves transaction evidence for reconciliation, keeps order cancelled/expired and attempt REVIEW. | I | PASS |
| 35 | Later failure/cancellation cannot erase a successful attempt or verified order state. | J | PASS |
| 36 | Synthetic persistence failure rolls back transaction, order/attempt changes, financial/security audit and notification changes; lease recovery retries safely. | P | PASS |
| 37 | Successful simulation leaves previously false entitlement false and exposes no simulator event route. | A, H, P | PASS |
| 38 | Different authenticated event IDs reporting the same successful transaction apply once and return the original transaction with `DUPLICATE_TRANSACTION`. | V, W: committed transaction/receipt/audit/version/downstream assertions | PASS |

**Approved canonical replacement baseline: 38/38 PASS.** The unavailable
original checklist remains historically unverified; its replacement was
formally accepted by the project owner on 2026-12-02. V/W close the different-event/same-transaction evidence gap;
row 18 still independently covers exact-event replay, and row 33 covers
distinct successful transactions.

Original-checklist recovery searched current docs and handoffs, tracked
planning-file names, `git log --all` message/content searches, and every
available historical billing-document revision (seven revisions found).
No original numbered 38-scenario list was recovered. Before owner acceptance,
this prevented formal reconciliation and closure was recorded as FAIL despite
green local verification. The project owner then explicitly accepted this
documented replacement as the canonical baseline (S03-ACCEPT-01); the exception
is recorded rather than silently substituting or inventing original wording.

## 4. Migration and database verification

Platform V33 and billing V8–V11 are additive source migrations. No migration
was edited during either closure pass. Earlier applied V8/V9 corrections remain additive:
V9 fixes event-claim ordering/result types; V10 qualifies `pa.attempt_number`
to correct PostgreSQL SQLSTATE `42702`; V11 binds receipts to known attempts
on ingestion and backfills matching existing receipts.

Actual local evidence:

- `DatabaseMigrationIntegrationTest#simulatedPaymentInboxIsIsolatedAndRuntimeAccessUsesOnlyScopedFunctions`
  passed and asserts billing versions 8, 9, 10 and 11, narrow grants,
  security-definer ownership/search path, denied direct writes and the
  immutable-transaction trigger.
- Its XML startup output records validation of 34 platform / 12 billing
  migration entries, platform current version 33 and billing current version
  11, with no pending billing migration. Counts include history/bootstrap
  entries; they are not claimed as 34/12 SQL migration files.
- A closure-time **read-only JDBC transaction** against `hich_erp_test`, using
  existing `hich_migrator_test` credentials, read V11 history:
  `V11__bind_payment_event_receipts_to_attempts.sql`, success `true`, checksum
  **399157395**. Independently calculated Flyway line-normalized CRC32 matches.
  The deployed `receive_simulated_payment_event` function body exactly equals
  the V11 source body. No credentials or payment payloads were printed.
- V11 source SHA-256:
  `bd1a061748e0276e3607f6d5fc2f8590e33a36f3b5c51ca5cd5c559cc92437d5`.
- The same read inspected actual `pg_constraint` definitions: all returned
  order, attempt, idempotency, receipt and transaction constraints are
  validated. These include positive amounts, LKR order/attempt/transaction
  currency, 2,592,000-second order term, state/expiry/version checks,
  account/company/order foreign keys, attempt/order composite foreign keys,
  actor/company idempotency primary key, event identity uniqueness,
  transaction identity uniqueness, receipt-to-transaction uniqueness,
  simulator environment checks and bounded claim/lease checks.
- The actual partial unique index
  `billing_one_unresolved_payment_attempt_per_order` covers CREATED,
  CHECKOUT_PENDING, PENDING, UNKNOWN and REVIEW. The transaction mutation
  trigger exists and is enabled (`tgenabled=O`). Concurrency tests N/O/M/L
  exercise the associated locking/deduplication invariants.

Constraint names are not stronger guarantees than their definitions:
`billing_attempt_amount_matches_order` is an order foreign key, not a SQL
amount-equality constraint. Snapshot copying and retrieval equality are
implemented in restricted functions and tested through matching/mismatching
flows. Receipt currency's table check requires uppercase syntax; the
restricted receive function separately requires LKR. Numeric columns have
scale two; strict extra-scale validation occurs before persistence.

This proves local deployed schema/history/contract checks and observed
behavior, not a fresh install or a populated prior-version upgrade during
closure. Billing V11's populated NULL-attempt receipt backfill is not directly
exercised by a pre-V11 upgrade fixture. The separate **platform V11/V15**
legacy account/membership backfill gates also remain unverified and must not
be confused with billing V11. Applied migrations/checksums must remain intact;
no Flyway repair, baseline, clean, role/grant change or unrestricted tenant
migration was performed. Maven clean removed build output only.

## 5. State consistency and security boundaries

Observed simulator state transitions remain consistent in the passing cases:

| Trigger | Attempt | Order | Payment evidence |
| --- | --- | --- | --- |
| Accepted initiation | PENDING | PENDING_PAYMENT | None |
| Uncertain initiation/retrieval unavailable | UNKNOWN | PENDING_PAYMENT | None; reconciliation required for retrieval |
| Matching success | SUCCEEDED | SIMULATED_PAYMENT_VERIFIED | Preserved transaction |
| Retrieval mismatch | REVIEW | PENDING_PAYMENT | No verified transaction |
| Definitive failure/cancellation | FAILED/CANCELLED | PENDING_PAYMENT | No transaction |
| Distinct second success | SUCCEEDED retained | SIMULATED_PAYMENT_REVIEW | Both distinct transactions preserved |
| Late success after cancel/expiry | REVIEW | CANCELLED/EXPIRED retained | Preserved for reconciliation |
| Failure/cancel after success | SUCCEEDED retained | SIMULATED_PAYMENT_VERIFIED retained | Existing evidence retained |
| Persistence failure | Prior PENDING retained | PENDING_PAYMENT retained | No partial payment/audit/notification commit |

No subscription/period activation or provisioning exists in this stage. Source
review found no subscription/entitlement grant in the simulator functions.
Tests show both false entitlement remains false and existing true entitlement
is not cleared by failed/late payments. Future subscription transitions,
expiry/renewal boundaries and replacement of legacy `auth_companies.entitled`
remain Stage 05/release work; they are not marked verified here.

Executed security evidence includes:

- Checkout CSRF and cross-company denial (A), authorization before persistence
  (Q), role/session/forged-company regressions in the 53 authentication tests,
  exact Origin/security headers and current-session revocation checks.
- `DatabaseMigrationIntegrationTest`: restricted runtime/migrator identities,
  denied DDL/history/audit mutation and role assumption, explicit central
  migration locations, migration-before-Hibernate ordering, no tenant startup
  migration, no PUBLIC/group function execution, and environment DB separation.
- `CrossTenantSecurityIntegrationTest` (10), routing DB tests (21), Redis tenant
  integration (9) and connection-provider tests (53): missing/closed context
  denies access, contexts cannot select another tenant/cache identity,
  simultaneous tenant operations stay isolated, and reused connections/workers
  select the proper tenant. Java architecture tests prevent raw-client bypass.
- Configuration tests reject production simulator wiring and contradictory
  logical environments. These tests prove application configuration behavior,
  **not actual Phase 12 deployment/network/credential isolation**. The same
  scoped simulator functions are executable by both development/test runtime
  logins in their respective configured databases; deployment segregation must
  still be independently verified before production.

No security control was disabled during test execution and no test was
skipped or removed. Test-owned teardown trigger handling is described above. Local results do not certify
GitHub Actions, SonarCloud, production infrastructure, browser/hardware or an
external payment provider.

## 6. Outstanding blockers, release gates and handoff

The technical regression blocker is resolved: V/W pass in the focused run
and fresh full verification; reconstructed coverage is 38/38. No production
payment defect or application correction was required.

The former checklist-availability blocker is resolved by project-owner
decision S03-ACCEPT-01 (2026-12-02). The approved replacement is canonical
for Stage 03; no local development closure blockers remain. The original
checklist remains unavailable and is not claimed as verified.

All existing production release gates remain open, including:

- **PayHere external verification**: merchant/sandbox eligibility and access,
  credentials, registered domain, callback/ack/retry semantics, retrieval,
  limits, currency and actual provider behavior. No provider call is claimed.
- **SEC-BUSINESS-002 / BD-04**: security-owner resolution of PayHere's MD5
  field checksum versus original-byte signature requirement. Simulator HMAC
  evidence does not resolve this conflict.
- **BD-05**: hosted checkout Referer behavior without weakening global
  `Referrer-Policy: no-referrer`; reviewed CSP/Host/CSRF callback boundaries.
- **Populated migration verification**: approved isolated platform V11/V15
  legacy fixtures, plus populated billing V11 receipt-binding upgrade evidence;
  local history validation does not prove those backfills.
- **Phase 12 deployment isolation**: independent production runtime/migration
  identities, no long-running migration credentials, environment/database/
  network/key separation, simulator exclusion, secrets, restore and audit
  preservation. Configuration unit tests are insufficient deployment evidence.
- Approved immutable commercial catalogue/price, finite provider/business cap,
  provisioning eligibility, entitlement authority and activation clock,
  subscription/refund/chargeback rules, legal invoice/PII retention, operational
  reconciliation/notification delivery and independent owner/security approval.
- Remote GitHub Actions, real security scanning and SonarCloud quality gate
  remain separately unverified by this local closure.

**Verification follow-up files (before owner acceptance):**

- `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java`
- `docs/billing/phase06-stage03-payment-simulator.md`

**Owner-acceptance documentation updated:** this handoff, the billing business
decision register, Phase 06 implementation roadmap, billing test strategy,
billing acceptance criteria and Stage 02 follow-up tracking. The local
completion commit also includes the existing verified billing implementation
and its required order/catalogue/session/migration/CI prerequisites, so the
accepted source and evidence are self-contained.

**Readiness for Stage 04: READY** for the next local development prompt.
Stage 04 implementation has not started. This readiness does not resolve
PayHere protocol/security/account prerequisites or authorize production use.
The owner authorized a local completion commit of the relevant verified
implementation, prerequisites and documentation; no remote push is authorized.
Stop here and await the Stage 04 implementation prompt.

## 7. Source locations

- [Billing API](../../Backend/src/main/java/com/saaserp/erp/platform/billing/api/BillingController.java)
- [Payment service](../../Backend/src/main/java/com/saaserp/erp/platform/billing/application/BillingPaymentService.java)
- [Event worker](../../Backend/src/main/java/com/saaserp/erp/platform/billing/application/PaymentEventWorker.java)
- [HMAC authenticator](../../Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/HmacPaymentEventAuthenticator.java)
- [Simulator gateway](../../Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/SimulatorPaymentGateway.java)
- [Billing V8](../../Backend/src/main/resources/db/migration/billing/V8__simulated_payment_attempts_and_event_inbox.sql)
- [Billing V9](../../Backend/src/main/resources/db/migration/billing/V9__fix_payment_event_claim_ordering.sql)
- [Billing V10](../../Backend/src/main/resources/db/migration/billing/V10__qualify_payment_attempt_number.sql)
- [Billing V11](../../Backend/src/main/resources/db/migration/billing/V11__bind_payment_event_receipts_to_attempts.sql)
- [Checkout integration tests](../../Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java)
- [Payment service tests](../../Backend/src/test/java/com/saaserp/erp/platform/billing/BillingPaymentServiceTest.java)
- [Database migration tests](../../Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java)
- [Simulator configuration tests](../../Backend/src/test/java/com/saaserp/erp/config/BillingSimulatorConfigurationTest.java)
- [Stage 02 handoff](phase06-stage02-billing-order-management.md)

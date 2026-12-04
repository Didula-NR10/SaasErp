# Phase 06 Stage 04A — PayHere provider foundation

Status: **PASS — project-owner accepted local development closure**. Canonical acceptance baseline: A01–A30
below, retained from the project owner's Stage 04A request. Stage 03 remains
accepted under S03-ACCEPT-01. No Stage 04B implementation is authorized by this
handoff and no production payment acceptance is enabled.

## Owner acceptance — S04A-ACCEPT-01

The project owner formally approved Stage 04A local development closure on
2026-12-02 UTC, including additive billing V12 and the concurrent receipt
correction. Acceptance is based on 490/490 fresh Maven tests across 45 suites,
47/47 Node guards, canonical A01–A30 coverage of 30/30 and successful Git
validation. This closes local Stage 04A acceptance; it does not waive any
functional, financial, architectural or security requirement.

All production release gates below remain open. No production deployment,
external payment acceptance, remote push or Stage 04B implementation is
approved by this decision. Stage 04B is READY for a separate prompt only.
The owner authorizes the verified Stage 04A local completion commit using the
message recorded below; the pre-existing AGENTS.md edit remains excluded.

## Scope and provider contract

Four infrastructure classes provide typed configuration, fixed checkout
endpoints, backend checksum generation/verification and candidate status
mapping. They do not register a `PaymentGateway` or simulator event
authenticator, access persistence, perform HTTP calls or publish events. The
existing application, simulator, tenant/session boundaries, state machine,
Redis and frontend are unchanged. Billing V12 is the sole additive migration,
required to correct an existing claim-limit concurrency defect found during
mandatory regression. All previously applied migrations are unchanged.
Merchant Retrieval API OAuth
credentials and transport are deferred to Stage 04C.

Official references accessed 2026-12-02:

- [Checkout API](https://support.payhere.lk/api-%26-mobile-sdk/checkout-api):
  checkout and notification field checksums, exact checkout endpoints and five
  notification status codes.
- [Retrieval API](https://support.payhere.lk/api-%26-mobile-sdk/retrieval-api):
  separate OAuth credentials; multiple payments may match a merchant order.
- [Sandbox](https://support.payhere.lk/sandbox-and-testing): independent
  sandbox deployment; documentation access is not account verification.

Published protocol was accessible. No merchant credentials, provider requests,
external tunnel, sandbox account or actual payment were used.

## Configuration and diagnostics

`app.billing.payhere.*` binds to `PayHereProperties`. Environment settings in
`.env.example` are placeholders/empty credentials only; inject them into the
backend process, never copy real values into tracked files or client config.
The existing Compose/container environment is not rebuilt or changed.

| Setting | Default / rule |
| --- | --- |
| `PAYHERE_ENABLED` | `false`; disabled configuration needs no credentials and creates no checksum bean. |
| `APP_RUNTIME_ENVIRONMENT` | Existing default is `production`; explicitly set `development` or `test` to enable sandbox primitives. |
| `PAYHERE_MODE` | `SANDBOX`; `LIVE` metadata exists, but enabled LIVE is rejected while release gates remain open. |
| `PAYHERE_MERCHANT_ID` / `PAYHERE_MERCHANT_SECRET` | Empty by default; required when enabled. Server-only and redacted from diagnostics. |
| `PAYHERE_CHECKOUT_ENDPOINT` | Empty selects fixed mode endpoint. Optional exact assertion only; cannot override destination. |
| `PAYHERE_NOTIFY_URL`, `PAYHERE_RETURN_URL`, `PAYHERE_CANCEL_URL` | Optional foundation metadata. Fixed server configuration only; HTTPS, no user-info/query/fragment, default HTTPS port, normalized URI. Required reviewed URLs and public callback readiness belong to Stage 04B. |

Enabled foundation requires a `development` or `test` runtime and SANDBOX.
Production runtime, LIVE or unknown runtime fail closed. No switch represents
business/security approval and no fallback selects simulator or live endpoints.
Sandbox endpoint is `https://sandbox.payhere.lk/pay/checkout`; LIVE metadata
is exactly `https://www.payhere.lk/pay/checkout`. No endpoint comes from a
request, tenant custom parameter or Host header.

Configuration errors do not echo credentials or attach URI parsing errors.
Properties and checksum `toString()` redact credentials; the secret has no
public accessor. Actuator remains web-exposed only for health/info, and
`env`/`configprops` explicitly use `show-values=never`. Deployment operators
must preserve these settings and existing secret/actuator access boundaries.

## Checksums, input validation and trust limitations

Checkout compatibility formula:

```text
UPPERCASE(MD5(merchant_id + order_id + amount + currency + UPPERCASE(MD5(merchant_secret))))
```

The infrastructure component consumes the existing `CheckoutRequest`; a later
application adapter must supply immutable server-priced order terms. Returned
`CheckoutFields.amount` is the exact hashed decimal string, with two fractional
digits and no grouping/rounding. UTF-8 and uppercase hexadecimal are explicit
and locale independent. Local policy is positive LKR up to the existing schema
cap, at most two input fractional digits, and the existing bounded ASCII order
reference convention. These are Hich restrictions, not invented PayHere limits.

Notification compatibility formula:

```text
UPPERCASE(MD5(merchant_id + order_id + payhere_amount + payhere_currency + status_code + UPPERCASE(MD5(merchant_secret))))
```

`verifyCallback` takes decoded fields with multiplicity retained. Each signed
required field and `md5sig` must occur exactly once, be nonempty and bounded.
Signature encoding is exactly 32 uppercase hexadecimal characters; decoded
16-byte digests use `MessageDigest.isEqual`. Decimal text is preserved verbatim
for hashing and separately parsed/validated with `BigDecimal`. Signs, exponent,
grouping, whitespace, unsupported currency, precision/amount overflow and
unknown status codes fail safely. Signature generation is backend-only.

**This is a field checksum, not a signature over original request bytes.** It
covers no environment, freshness, event ID, `payment_id` or custom fields.
It cannot prove those unsigned values or authorize a financial transition.
`SignedFields` includes only covered fields and has no payment/tenant/event
identity. It is deliberately not the simulator's `VerifiedPaymentEvent`.
Later stages must enforce transaction identity binding, replay/conflict
handling, current ownership, independent retrieval and reconciliation before
using unsigned fields for financial decisions. No provider event ID is invented.
Form parsing/body limits, exact public route/CSRF/Host review and network
transport remain Stage 04B/04C work. Browser returns never verify payment.

Status candidates are `2 -> SUCCEEDED`, `0 -> PENDING`, `-1 -> CANCELLED`,
`-2 -> FAILED`. `-3` is CHARGEBACK and explicitly requires reconciliation;
requesting a financial state candidate throws rather than silently discarding
it. No state transition is performed, so a callback cannot downgrade success,
activate/extend subscriptions or provision tenants. MD5 is confined to this
provider compatibility component, not internal authentication or general crypto.

## Canonical acceptance checklist

Evidence keys: **C** = `PayHereConfigurationTest`; **H** = `PayHereChecksumTest`;
**B** = `PayHereBoundaryTest`. Method names below are exact. PASS means the referenced assertions executed in the fresh full Maven run;
no external-provider or production release evidence is inferred.

| ID | Acceptance requirement | Evidence | Result |
| --- | --- | --- | --- |
| A01 | Disabled provider starts safely | C#disabledProviderStartsWithoutCredentialsOrGateway | PASS |
| A02 | Enabled provider rejects missing credentials | C#enabledProviderRejectsMissingCredentials | PASS |
| A03 | Invalid configuration fails safely | C#invalidConfigurationFailsWithoutEchoingCredentials; C#configuredRedirectsAreFixedHttpsWithoutUserInfoQueryOrFragment | PASS |
| A04 | Sandbox endpoint selected correctly | C#sandboxEndpointIsFixedAndFoundationHasNoPaymentGatewayOrEventAuthenticator | PASS |
| A05 | LIVE endpoint correct without gate bypass | C#liveEndpointMetadataIsCorrectWhileEnabledLiveRemainsBlocked | PASS |
| A06 | Untrusted endpoint rejected | C#untrustedEndpointOverridesAreRejected | PASS |
| A07 | Credential-safe diagnostics | C#configurationDiagnosticsRedactCredentialsAndProvideNoPublicSecretAccessor; C#packagedDefaultsDisableProviderAndNeverShowActuatorConfigurationValues | PASS |
| A08 | Independent known-answer checkout vector | H#checkoutMatchesIndependentKnownAnswer; H#checksumUsesExplicitUtf8ForOpaqueMerchantSecret | PASS |
| A09 | Deterministic checksum | H#checkoutIsDeterministicAndReturnsTheExactHashedAmount | PASS |
| A10 | Exact monetary formatting | H#checkoutFormatsExactTwoDecimalsWithoutGroupingOrRounding | PASS |
| A11 | Locale independent | H#checkoutFormattingIsIndependentOfDefaultLocale | PASS |
| A12 | Invalid amount rejected | H#checkoutRejectsInvalidAmountsIncludingPrecisionAndSchemaOverflow | PASS |
| A13 | Unsupported currency rejected | H#checkoutRejectsUnsupportedCurrency | PASS |
| A14 | Required fields validated | H#checkoutRejectsMissingAndMalformedRequiredFields; H#allRequiredCallbackFieldsAreSingleValuedAndBounded | PASS |
| A15 | Valid independent callback vector accepted | H#validIndependentCallbackSignatureReturnsOnlySignedFields | PASS |
| A16 | Wrong signature rejected | H#incorrectCallbackSignatureIsRejected | PASS |
| A17 | Changed signed amount rejected | H#modifiedSignedAmountIsRejected | PASS |
| A18 | Changed signed currency rejected | H#modifiedSignedCurrencyIsRejected | PASS |
| A19 | Changed signed status rejected | H#modifiedSignedStatusIsRejected | PASS |
| A20 | Changed signed order rejected | H#modifiedSignedOrderIsRejected | PASS |
| A21 | Merchant mismatch rejected | H#incorrectMerchantIdentityIsRejected | PASS |
| A22 | Missing/malformed/ambiguous signature rejected | H#missingMalformedAndNonCanonicalSignatureIsRejected; H#allRequiredCallbackFieldsAreSingleValuedAndBounded | PASS |
| A23 | Original signed amount text preserved | H#originalAmountRepresentationIsVerifiedWithoutNormalizingSignedText; H#callbackRejectsNonDecimalOrInvalidAmountRepresentations | PASS |
| A24 | Five documented statuses mapped safely | H#documentedStatusesMapToCandidatesWithoutChangingTheStateMachine; H#chargebackCannotBeSilentlyMappedToAFinancialTransition | PASS |
| A25 | Unknown status rejected | H#unknownAndAmbiguousStatusesNeverDefaultToSuccess | PASS |
| A26 | Checksum has no financial mutation dependencies | B#checksumHasNoPersistenceOrFinancialMutationDependency; C#sandboxEndpointIsFixedAndFoundationHasNoPaymentGatewayOrEventAuthenticator | PASS |
| A27 | Unsigned fields do not become authenticated identity | H#unsignedPaymentAndCustomFieldsCannotBecomeAuthenticatedFinancialIdentity | PASS |
| A28 | Simulator unchanged | Existing BillingSimulatorConfigurationTest, BillingPaymentServiceTest and Stage 03 AuthenticationIntegrationTest regressions; AuthenticationIntegrationTest#stage04aPaymentClaimLimitRemainsBoundedAcrossRepeatedConcurrentWorkers | PASS |
| A29 | Tenant/architecture boundaries unchanged | Existing ArchitectureTest, ModuleArchitectureTest, TenantBoundaryArchitectureTest, CrossTenantSecurityIntegrationTest; B | PASS |
| A30 | Production gates enforced | C#sandboxCredentialsCannotEnableTheProductionRuntime; C#liveEndpointMetadataIsCorrectWhileEnabledLiveRemainsBlocked; C#packagedDefaultsDisableProviderAndNeverShowActuatorConfigurationValues | PASS |

Independent fixtures use merchant `1000000`, order `ORDER-123`, and explicitly
synthetic secret `stage04a-synthetic-secret`. Expected strings were calculated
separately with Node `crypto.createHash('md5')` before writing the Java tests;
tests contain literal expected digests, not expectations generated by the
implementation under test. Checkout amount `1000.00` expects
`E9760C693FBF8226DBDA0A8E9BCE9F3C`; successful callback expects
`A64A9930BF986E1EE1E0F77FBAB67469`. Additional original-text and UTF-8 vectors
are retained in the test source. These are protocol fixtures, not merchant data.

## Required regression correction: billing V12

The first complete Stage 04A Maven run exited **1**: 489 executed, 488 passed,
0 failures, **1 error**, 0 skips. All 35 PayHere tests passed. The existing
`stage03ConcurrentDifferentEventIdsForSameSuccessfulTransactionApplyOnlyOnce`
failed because `claim(worker, 1)` returned two receipts. This is a required
billing concurrency regression, not a waived or unrelated production gate.
The original assertion remains unchanged.

V9 used a limited, row-locking IN subquery as the UPDATE predicate. The
observed concurrent query exceeded the requested batch size. Additive
`V12__materialize_payment_event_claim_candidates.sql` explicitly materializes
the candidate set once and joins the update to those locked IDs. This makes
the limit independent of predicate re-evaluation, retaining SKIP LOCKED,
lease/retry semantics, fixed search_path, ownership and exact runtime grants.
No table, index, status, financial transition or earlier checksum is changed.
See [PostgreSQL CTE materialization](https://www.postgresql.org/docs/17/queries-with.html#QUERIES-WITH-CTE-MATERIALIZATION).

A supplementary PostgreSQL test,
`AuthenticationIntegrationTest#stage04aPaymentClaimLimitRemainsBoundedAcrossRepeatedConcurrentWorkers`,
uses 16 receipts and four rounds of four concurrent one-item claims. It
asserts exactly one distinct receipt per worker, persisted lease identities,
claim_count=1, an empty remaining queue, pending order/attempt and no payment
transaction. The prior duplicate-success and stale-lease tests remain required.
The narrowed migration privilege test also explicitly requires applied V12.
Corrective and fresh full-run outcomes will be recorded below; the initial
failure is retained as execution history rather than hidden.

## Verification, modified files and release gates

**Canonical acceptance coverage: 30/30 PASS. Actual local blockers: none.**

Focused offline verification passed **44 tests** (35 new and 9 existing
simulator/payment regressions), with 0 failures/errors/skips, exit 0. Then
the final full offline verification ran after the corrective change stabilized (the initial failed run is retained above):

```sh
# From Backend; existing generated test certificates and dependency caches retained
MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' \
  ./mvnw -o -B -ntp -DforkCount=0 verify
# From repository root
node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs
git diff --check
git status --short
```

| Fresh execution | Executed | Passed | Failed | Errors | Skipped | Exit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Full Maven, 45 suites | 490 | 490 | 0 | 0 | 0 | 0 |
| Node guards, 2 files | 47 | 47 | 0 | 0 | 0 | 0 |

Maven ran **2026-12-02T18:00:56Z–2026-12-02T18:09:42Z**. Counters and independent
XML testcase counts agree. Only the generated Surefire reports were cleared
before full verification; no Maven/database clean, dependency download, Docker
rebuild or service restart was required. All fresh reports postdate the run
start. The 454 accepted baseline tests are retained with 36 added tests (35 PayHere tests and the bounded-claim regression):
PayHereChecksumTest 24, PayHereConfigurationTest 10, PayHereBoundaryTest 1.
The full run includes real PostgreSQL/Redis, 34 migration tests, all 54
authentication integration cases, simulator and tenant/security regressions,
and the existing 14 architecture tests. Node recorded 0 cancelled/todo tests.
No test was skipped or removed. These results are local, not remote CI or
actual Trivy/Gitleaks/SonarCloud/provider verification.

Sorted filename-plus-newline/file-byte XML report-set SHA-256:
`34f1417430bab1c83ce0bfd0ef759f6efe3f98ac0c69c154c7acd5da3b1bcd81`. Generated reports remain untracked build artifacts.

The only migration addition is billing V12, the bounded-claim correction
justified above; no applied migration was modified and no scanner exclusion
was added. The targeted correction run passed four PostgreSQL integration
tests with no failures/errors/skips. Billing V11 is unchanged from accepted checksum
**399157395**, source SHA-256
`bd1a061748e0276e3607f6d5fc2f8590e33a36f3b5c51ca5cd5c559cc92437d5`;
fresh Flyway validation and the migration suite passed. Populated prior-version
backfill verification remains a separate gate. Documentation links and
`git diff --check` passed. Changes were reviewed for scope and credential
leakage; no real secrets or generated artifacts were added. The discovered claim-limit concurrency defect was corrected by V12; no
remaining financial, tenant-isolation or security defect was found in this
local verification.

Modified files (Stage 04A and the mandatory regression correction):

- `Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere/`:
  PayHereProperties.java, PayHereFoundationConfiguration.java, PayHereChecksum.java,
  PayHereStatus.java.
- Matching test package: PayHereConfigurationTest.java, PayHereChecksumTest.java,
  PayHereBoundaryTest.java.
- `Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java`
  and `platform/identity/AuthenticationIntegrationTest.java` under the same test root.
- `Backend/src/main/resources/db/migration/billing/V12__materialize_payment_event_claim_candidates.sql`.
- `Backend/src/main/resources/application.properties` and `.env.example`.
- `docs/billing/`: phase06-stage04a-payhere-foundation.md (canonical),
  phase06-implementation-plan.md, billing-architecture.md,
  payment-provider-integration.md, billing-database-design.md.

The pre-existing uncommitted AGENTS.md efficiency update is preserved and is
not a Stage 04A implementation change. No generated output, credentials,
frontend/Compose/Redis changes or dependency additions are included.

Production gates remain **open**: PayHere merchant/sandbox external verification,
SEC-BUSINESS-002 and approved protocol/referrer/host/CSRF behavior, populated
platform V11/V15 and billing V11 upgrade fixtures, Phase 12 deployment isolation,
business/security approvals, remote CI and SonarCloud. No local checksum result
closes these gates or authorizes production payments. Live mode remains disabled.

**Stage 04B: READY for a separate scoped local development prompt.** External
callback/hosted-checkout acceptance still requires the documented security and
provider gates; this does not authorize payment acceptance, external exposure
or real credentials. Stage 04B was not started. Stage 04C retrieval remains
separate and unimplemented. No commit or remote push was performed during
verification; S04A-ACCEPT-01 subsequently authorizes the local completion
commit only. No remote push is authorized.

Owner-authorized local completion commit after reviewing/staging only Stage
04A files (exclude
the pre-existing AGENTS.md edit):

```sh
git add -- .env.example Backend/src/main/resources/application.properties Backend/src/main/resources/db/migration/billing/V12__materialize_payment_event_claim_candidates.sql Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java \
  Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere \
  Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere \
  docs/billing/phase06-stage04a-payhere-foundation.md \
  docs/billing/phase06-implementation-plan.md docs/billing/billing-architecture.md \
  docs/billing/payment-provider-integration.md docs/billing/billing-database-design.md
git commit -m "feat(billing): add PayHere provider foundation and checksum verification"
```

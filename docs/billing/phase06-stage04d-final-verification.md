# Phase 06 Stage 04D — Final PayHere integration verification

Status: **PASS — S04D-ACCEPT-01 (2026-12-03 UTC); overall Stage 04 local development PASS**. Baseline:
`fb97a211266f106815f3d0ff52ac25e7d30ea79f`, S04A/S04B/S04C accepted,
537/537 Maven, 47/47 Node guards and 72/72 implementation acceptance criteria.
All mandatory local checks passed. The owner’s conditional S04D-ACCEPT-01
authorization is effective for Stage 04D, overall Stage 04 local development
closure and the relevant local commit. No production approval is granted.

## Consolidated Stage 04 evidence

| Accepted scope | Canonical acceptance | Evidence |
| --- | --- | --- |
| 04A — provider foundation/checksums | A01–A30, 30/30 | [Stage 04A handoff](phase06-stage04a-payhere-foundation.md) |
| 04B — checkout and callback receipts | B01–B18, 18/18 | [Stage 04B handoff](phase06-stage04b-payhere-checkout-callback.md) |
| 04C — independent retrieval/reconciliation | C01–C24, 24/24 | [Stage 04C handoff](phase06-stage04c-payhere-reconciliation.md) |

The accepted implementation baseline totals **72/72**. Stage 04D adds the final
16 verification checks below; these overlap existing controls and are reported
separately rather than described as 16 new independent business scenarios.
Historical approvals, test totals and the narrowly authorized V15 EOF exception
remain intact. No previous stage checklist or release gate is replaced.

## Cross-component gap and changes

Existing tests already covered signatures, pricing, object ownership, parser
failures, OAuth caching, missing/declined/pending responses, multiple payments,
refunds/chargebacks, bounded retry, rate limits, concurrency, leases, audit rollback,
tenant isolation and environment guards. Their evidence is reused and refreshed
by the mandatory full regression run, without duplicating those unit scenarios.

The missing boundary was a complete checkout/callback → actual Merchant HTTP
client/OAuth/JSON parsing → worker → PostgreSQL financial confirmation flow.
Four focused tests now cover that boundary:

- Confirmation and replay: an invalid signature cannot mutate payment state;
  a valid callback stays UNKNOWN until independently retrieved. Callback hints
  differ from the retrieved transaction ID and confer no authority. Duplicate
  callbacks do not cause another lookup; later distinct receipt evidence can
  trigger retrieval without creating another capture.
- Recovery: real loopback HTTP 503, token expiry and HTTP 401 remain unresolved;
  durable retries refresh authentication and eventually confirm exactly once.
- Multiple transactions: every returned payment is retained as sanitized evidence,
  with review and no arbitrary capture or entitlement.
- Rollback: after successful HTTP retrieval, a synthetic financial-audit failure
  rolls back evidence/capture/state. Expired-lease recovery reuses the safe token
  cache, retrieves again and applies one financial effect and audit.

`PayHereMerchantHttpFixture` exists only under test sources. It translates the
client's asserted fixed SANDBOX URI to an ephemeral loopback HTTP server and
uses the real JDK transport and Merchant client. It validates HTTP methods,
Basic/Bearer authentication, grant body and server-owned order query. No production
endpoint, TLS, authentication, CSRF, configuration or architecture is changed.
No real provider credentials, external PayHere call or physical payment is used.
The happy flow also verifies unchanged database schemas, no entitlement grant
and no customer/token/secret values in persisted retrieval records.

Production defects found/corrected: **none**. The change closes a genuine test
coverage gap. No applied migration or production implementation is modified.

## Canonical Stage 04D verification checklist

H = AuthenticationIntegrationTest; P = PayHereMerchantClientTest;
D = DatabaseMigrationIntegrationTest. All 16 verification checks passed; all
72 accepted implementation criteria are retained and their referenced tests
passed in the fresh full run.
Existing A/B/C evidence links above define the reused component coverage.

| ID | Verification requirement | Exact evidence | Result |
| --- | --- | --- | --- |
| D01 | Accepted baseline and all 72 implementation criteria retained | A01–A30/B01–B18/C01–C24; fresh execution of their referenced test methods | PASS |
| D02 | Server-owned pricing, checkout identity and company ownership | H#stage04bCheckoutUsesServerTermsAndIdempotentOwnerBoundAttempt | PASS |
| D03 | Signature and signed merchant/order/amount/currency checks precede mutation | H#stage04bSignedMismatchesInvalidSignaturesAndAmbiguousFormsCannotMutatePayments; H#stage04dCheckoutCallbackHttpRetrievalAndReplayHaveOneFinancialEffect | PASS |
| D04 | Complete HTTP-to-database independent confirmation; unsigned callback ID is not proof | H#stage04dCheckoutCallbackHttpRetrievalAndReplayHaveOneFinancialEffect | PASS |
| D05 | Duplicate/concurrent delivery and completion have one financial effect | H#stage04dCheckoutCallbackHttpRetrievalAndReplayHaveOneFinancialEffect; H#stage04bConcurrentCheckoutAndCallbackHaveOnePersistedOutcome; H#stage04cConcurrentCompletionHasOneCaptureAndRejectsStaleReplay | PASS |
| D06 | Multiple payments, conflicting identity/terms and delayed notifications remain safe | H#stage04dHttpMultiplePaymentsRemainReviewableAfterSignedCallback; H#stage04cIdentityTermsAccountAndEnvironmentMismatchCannotConfirm; H#stage04bLateAndOutOfOrderCallbacksCannotVerifyOrDowngradeOrders | PASS |
| D07 | OAuth expiry, invalidation and concurrent token caching | H#stage04dHttpFailureTokenExpiryAndUnauthorizedRecoveryPreserveDurableWork; P#concurrentRequestsUseSingleFlightTokenRefresh | PASS |
| D08 | Shared Merchant API budget and rate-limited recovery stay bounded | H#stage04cSharedMerchantBudgetAllowsAtMostTwentyConcurrentRequests; P#rateLimitDenialConsumesNoNetworkAndProvider429RemainsUnresolved | PASS |
| D09 | HTTP/network uncertainty remains unresolved and durably recoverable | H#stage04dHttpFailureTokenExpiryAndUnauthorizedRecoveryPreserveDurableWork; P#networkFailureAndRedirectNeverBecomeDefinitiveFailure | PASS |
| D10 | Financial evidence/state/audit rollback and lease recovery across real HTTP | H#stage04dHttpVerifiedEvidenceRollsBackThenLeaseRecoveryAppliesOnce | PASS |
| D11 | Tenant/status ownership, account access and connection boundaries preserved | H#stage04cIndependentRetrievalConfirmsOnceWithoutEntitlementAndKeepsOwnerBoundary; full tenant/security regression suites | PASS |
| D12 | Least-privilege functions/tables and immutable transaction evidence | D#payHereCheckoutAndReceiptFunctionsPreserveRestrictedSandboxPrivileges; D#payHereReconciliationPreservesLeastPrivilegeAndImmutableEvidence | PASS |
| D13 | Applied migration bytes/checksums retained, including V15 | HEAD comparison plus all 15 applied billing checksums; V15 -2118006103; full Flyway regression validation | PASS |
| D14 | SANDBOX isolation; LIVE/production blocked; exact callback security exception | P#merchantConfigurationRequiresMatchingSandboxFoundationAndIndependentCredentials; H#stage04bCallbackExceptionIsExactHostMethodTypeAndBodyBounded; accepted foundation configuration regressions | PASS |
| D15 | No activation/provisioning, credential/PII exposure or weaker security | H#stage04dCheckoutCallbackHttpRetrievalAndReplayHaveOneFinancialEffect; accepted redaction/configuration guards; production/security files unchanged | PASS |
| D16 | Full Maven/Node/Git evidence, conditional owner acceptance and release gates recorded | Final commands/results below; S04D-ACCEPT-01 conditional until all pass | PASS |

## Verification and closure

Focused: `./Backend/mvnw -f Backend/pom.xml -o -B -ntp -DforkCount=0 '-Dtest=AuthenticationIntegrationTest#stage04d*' test`
with the bounded Maven memory settings used by preceding stages: **4/4 passed**,
0 failed/errored/skipped, BUILD SUCCESS / exit 0. Log: `/tmp/stage04d-focused.log`.
Node guards: **47/47 passed**, 0 failed/skipped/cancelled, exit 0, using
`node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`.
Log: `/tmp/stage04d-node.log`.

Read-only comparison against PostgreSQL billing.flyway_schema_history confirms
all 15 local applied billing checksums match the source. V15 is **-2118006103**.
`git diff HEAD --exit-code -- Backend/src/main/resources/db/migration` passes.
Log: `/tmp/stage04d-migration-integrity.log`. This does not replace populated
legacy/production migration verification; that separate release gate remains open.

Fresh full Maven: **541 executed, 541 passed, 0 failed, 0 errored, 0 skipped
across 49 suites**, BUILD SUCCESS / exit 0. Window: 2026-12-03T05:16:36Z to 2026-12-03T05:23:59Z.
From Backend: `MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC' ./mvnw -o -B -ntp -DforkCount=0 verify`.
The single full run used no test filter/skip. Previous Surefire reports were
removed before it; compiled classes, dependencies, generated test resources and
healthy services were reused. No clean, download, container rebuild or restart
was needed. All fresh XML reports postdate the run start. Aggregate SHA-256
(sorted report filename + newline + bytes): `b43d2ed925d3d1c378fc548465706da52fb2168aa1ec23acf322eded98ca3367`.
Log: `/tmp/stage04d-full.log`. The full run includes all 78 authentication
integration tests, 36 migration tests and the existing architecture, tenant,
security, provider and concurrency regressions. Focused 4/4 is not added to 541.

No production Java/resource/migration bytes changed from the accepted baseline.
The test-only HTTP fixture is absent from the packaged application JAR. Git
working-tree/index whitespace validation, relevant diff review and scope/status
inspection passed before the local commit. AGENTS.md remains unchanged/unstaged.

**S04D-ACCEPT-01:** All owner-specified mandatory local criteria passed. The
conditional approval now accepts Stage 04D and overall Stage 04 local development
closure, including the relevant local commit and roadmap update. Coverage is
**72/72 implementation criteria plus 16/16 final verification checks**. No
security, financial, architectural or production requirement is waived. There
are no local Stage 04D blockers. All production gates below remain outstanding.
The approved Stage 04C V15 EOF exception remains historical and is not reused.

Modified files: AuthenticationIntegrationTest.java; test-only
PayHereMerchantHttpFixture.java; this canonical handoff; implementation roadmap;
billing acceptance tracking. The pre-existing AGENTS.md edit is preserved and
excluded from the commit. No dependency, container, production Java, schema,
security configuration, applied migration, allowlist or scanner changes are made.

## Production gates and next stage

All production gates remain open: external PayHere merchant/sandbox verification
(including credential-account binding, API permissions, allowlisting, callback
retry/ack and browser behavior); SEC-BUSINESS-002 and outstanding security
acceptance; populated migration verification; Phase 12 deployment isolation;
business/security approvals; remote CI and SonarCloud. LIVE remains blocked.
No production payment, external provider review or remote verification is claimed.

Next roadmap stage: **Phase 06 Stage 05 — Subscription and entitlement**. It is
next for scope/decision review, not started or authorized for implementation here.
Activation timing and early/late renewal rules (BD-10/BD-11), entitlement-writer
integration and applicable business/security policies must be approved before
implementing the corresponding behavior. No subscription activation, tenant
provisioning, automated refund, push or next-stage implementation is included.

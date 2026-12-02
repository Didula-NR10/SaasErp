# Phase 06 Stage 02 — Billing database and order management

Status: implementation and regression verification for this handoff are
complete, but Stage 02 remains incomplete and is not commercial-billing ready.
This stage does not
implement PayHere communication, callbacks, payment success, subscriptions,
refunds or tenant provisioning.

## 1. Implemented functionality

- Added additive platform migrations `V29`-`V32` and billing migrations
  `V2`-`V7`.
- Added central billing order, idempotency-reservation, payment-attempt
  foundation and financial-audit-detail persistence.
- Added owner-only company permissions:
  `company.billing.read`, `company.billing.purchase`, and
  `company.billing.cancel`.
- Added Java domain/application/infrastructure/API packages under
  `com.saaserp.erp.platform.billing`.
- Added order create, retrieve, bounded list and cancel APIs.
- Added exact LKR `NUMERIC(12,2)` and Java `BigDecimal`/minor-unit semantics.
- Added PostgreSQL transaction/concurrency-enforced idempotency reservations.
- Reused existing company-session authorization, audit and notification
  contracts. No simulated or PayHere provider operation is reachable.
- Corrected the public catalogue SQL result contract and repository mapping;
  the public plans endpoint now returns populated plans without the prior
  `product_code` result-mapping failure.
- Added administrator publication and retirement through the existing
  cryptographic WebAuthn step-up flow. The authorization is single-use,
  operation-bound, version-bound and audited.
- Allowed an authorized owner of an active but non-entitled company to reach
  billing purchase/renewal flows. Non-billing ERP permissions still require an
  active entitlement.

## 2. Migration versions and schema changes

### Platform V29

`Backend/src/main/resources/db/migration/platform/V29__billing_order_authorization_and_audit.sql`

- Adds three company billing permissions.
- Grants them only to `OWNER`.
- Extends the existing security-audit action/target constraints for billing
  order and payment-attempt evidence.
- Replaces `platform.record_security_audit` while preserving the existing
  Phase 04/05 action allowlist and adding billing actions.
- Uses the existing migration-bootstrap attributed-actor pattern.

### Platform V30-V32

- V30 narrowly exempts `company.billing.read`, `company.billing.purchase`, and
  `company.billing.cancel` from the company-entitlement gate. It also permits
  eligible non-entitled company sessions to reach billing. Existing account,
  membership, host, session, MFA and permission checks remain required;
  non-billing company permissions still require entitlement.
- V31 explicitly defines the public product and plan function result columns,
  including `product_code`, to match the JDBC repository contract. It also
  implements plan publication/retirement through the existing platform
  authorization and verified WebAuthn step-up records, bound to the exact
  operation and plan-version UUID and consumed atomically with the state
  transition.
- V32 corrects the MFA enrollment-token function to use the post-V15
  `membership_status='ACTIVE'` field. The first full run exposed that the V30
  replacement still referenced the removed `company_memberships.active`
  column. V30 was preserved and V32 additively replaces the function; both the
  affected account-protection tests and the full suite now pass.

### Billing V2

`Backend/src/main/resources/db/migration/billing/V2__billing_orders_and_idempotency.sql`

Creates:

- `billing.orders`
- `billing.order_idempotency`
- `billing.payment_attempts`
- `billing.financial_audit_details`

The order table stores account/company ownership, immutable catalogue
references, product/plan snapshot fields, exact amount/currency, 30 x 24-hour
term, feature snapshot, lifecycle state, version and expiry. It supports only
`PENDING_PAYMENT`, `CANCELLED`, and `EXPIRED` in Stage 02.

The payment-attempt table is a persistence foundation only. It contains no
payment command, provider credentials, successful state-producing application
endpoint or public runtime mutation. Runtime identities cannot directly modify
billing tables.

### Billing V3

`Backend/src/main/resources/db/migration/billing/V3__billing_order_idempotency_reservation.sql`

- Allows `order_id` to be null while a `CREATE_ORDER` idempotency reservation
  is in-flight.
- Adds the reservation binding constraint.
- Replaces `billing.create_order` with transaction-safe key reservation
  semantics. Concurrent identical create calls must wait or reuse the same
  reserved/committed order and must not create duplicate financial/audit/outbox
  effects.

### Billing V4-V7

- V4 additively replaces `billing.cancel_order`. Expiry now commits the order
  state, version, idempotency record, and one financial audit detail. The
  previous exception-based flow rolled those changes back.
- V5 changes the order-read functions to `VOLATILE`, consistent with their
  authoritative authorization helper, which locks current account,
  membership, company, session, and permission rows.
- V6 replaces both read functions with explicit `text` casts for PostgreSQL
  `varchar`/`char` table columns, matching the declared table-function result
  types. Without these casts PostgreSQL rejected the query at runtime with
  `structure of query does not match function result type`.
- V7 additively replaces `billing.create_order` after a positive HTTP
  integration request exposed an invalid `pg_catalog.coalesce(jsonb,jsonb)`
  call in V3. PostgreSQL `COALESCE` is SQL syntax, not a catalog-qualified
  function. V7 changes only that expression and preserves V3 authorization,
  idempotency reservation, order snapshot, audit, and outbox behavior.

These are additive migrations; no applied migration was edited. V4, V6, and
V7 each have an individually reviewed exact-path duplication-only Sonar
exclusion because they necessarily replace immutable database functions. The
independent strict Node.js allowlist was updated in the same change; SQL
reliability, security, and maintainability analysis remain enabled.

## 3. Database privilege state

Migration identities retain DDL and migration-history ownership. The runtime
identity has:

- `USAGE` on the `billing` schema.
- `EXECUTE` only on `billing.create_order`,
  `billing.get_order`, `billing.list_company_orders`, and
  `billing.cancel_order`.

The runtime identity has no direct `SELECT`, `INSERT`, `UPDATE`, or `DELETE`
privilege on billing tables. Direct attempts to insert/update/delete orders,
attempts, idempotency rows or financial audit details fail. The functions run
as the migration-owner role with explicit session/authorization binding.

The migration functions recheck:

- current platform authentication session;
- account/company/session versions;
- active account, email verification and membership;
- active company and entitlement for non-billing ERP permissions (billing
  permissions are the explicit entitlement-independent exception);
- exact company and requested permission;
- exact host; and
- order object ownership.

No new database-wide `CREATE`, `SET ROLE`, migration-history write or public
privilege is introduced.

## 4. Permission and authorization behavior

Platform V29 maps all three billing permissions to company `OWNER` only.
`ADMIN`, `MANAGER`, `CASHIER`, and `EMPLOYEE` do not receive purchase/read/
cancel authority. Other explicit grants require separate future authorization.

Company session, membership and permission checks remain authoritative.
An active paid entitlement is not required for the three owner-only billing
permissions; all other company permissions remain entitlement-gated.
The create DTO includes a company identifier, but `AuthorizationService`
requires it to match `SessionGrant.companyId()` before the database function
executes. A browser-supplied role or UUID never grants access.

Cross-company reads/lists/cancels are rejected. Removed/suspended memberships
and suspended/disabled accounts remain denied by existing writer/session
checks.

## 5. API contracts

All routes use `/api/v1`.

### Create

`POST /api/v1/billing/orders`

- CSRF required.
- `Idempotency-Key` required, 16-128 allowed characters.
- JSON `{ "companyId": "...", "planVersionId": "..." }`.
- Returns `201`.
- No amount, currency, period, paid state or entitlement field is accepted.

### Retrieve

`GET /api/v1/billing/orders/{orderId}`

- Authenticated company session and `company.billing.read`.
- Object owned by the session account/company.
- No persistence entity or feature snapshot is exposed.

### List

`GET /api/v1/billing/companies/{companyId}/orders?page=1&size=20`

- `company.billing.read`.
- Page 1-based, 1-100 size, offset maximum 10,000.
- Current company/account only.

### Cancel

`POST /api/v1/billing/orders/{orderId}/cancel`

- `Idempotency-Key` required.
- JSON `{ "expectedVersion": 1 }`.
- `company.billing.cancel`.
- Rejects stale version, cancelled/expired state and unresolved attempt
  activity. No customer or admin mark-paid endpoint exists.

The existing API filter's CSRF/CORS/Host/Origin/session protections apply.
No callback CSRF exemption was added.

## 6. Monetary precision

Catalogue `price_minor_units` is an exact bigint minor-unit field. Java derives
`LKR` `BigDecimal` amounts by moving the decimal point two places and setting
scale 2 with no rounding. PostgreSQL stores `NUMERIC(12,2)`.

The implementation rejects:

- zero and negative amounts;
- unsupported currency;
- excess fractional scale;
- negative or unrepresentable catalogue amounts;
- amounts above the configured limit;
- catalogue periods other than exactly 30 days;
- missing or draft/retired/unpublished plans;
- products that do not support provisioning;
- missing/caller-supplied authoritative prices.

`app.billing.order-limit-minor-units` is required for development order creation.
There is no default production limit. The test profile has an explicit synthetic
limit of 1,000,000 minor units. This is a test limit, not an approved
commercial or PayHere transaction limit.

`app.billing.order-expiry-hours` defaults to a 24-hour test/development
order lifetime; production policy remains an unresolved approval item.

## 7. Immutable purchase snapshot

At order creation, the database copies:

- account and company;
- product and stable code;
- plan family and code;
- published plan-version identifier;
- plan name;
- exact positive LKR amount;
- 2592000-second term;
- feature snapshot.

Later catalogue updates cannot alter an existing order. Direct runtime updates
of immutable snapshot terms are denied.

## 8. Transaction and concurrency design

Order creation occurs in one PostgreSQL transaction:

1. validate and recheck session/permission;
2. reserve or reuse an account/company/operation/idempotency key row;
3. load and validate the exact published catalogue version;
4. insert immutable order;
5. bind the reservation to the order;
6. insert one financial-audit detail;
7. insert one existing-platform notification request.

External provider calls do not occur.

Billing V3 makes the idempotency key reservation visible before the order
exists, so a concurrent loser waits and returns the winner's order only if the
canonical account/company/operation/plan representation is identical. Changed
payload or key reuse raises a conflict.

Cancellation also uses operation-scoped idempotency, expected version and an
order row lock. Expired orders become `EXPIRED` when cancellation encounters
the deadline and retain a separate audit reason.

## 9. Payment-attempt foundations

`billing.payment_attempts` exists with unique attempt number/provider
reference constraints and amount/currency matching references, but no Stage 02
application can create or complete an attempt. Provider identity/environment
and credentials are not configured. No successful transaction or entitlement
state is possible in this stage.

## 10. Audit and notification behavior

Order create/cancel/expire operations add existing
`platform.security_audit_events` rows and a `billing.financial_audit_details`
row in the same transaction. The detail contains no full PII, provider secret,
password, card data or raw callback.

Order-created/cancelled notifications reuse
`platform.notification_deliveries` through
`platform.enqueue_stage06_notification`. The existing delivery port is
unavailable and `processNext()` does not deliver; queued state is not reported
as delivery.

## 11. Test evidence

The billing HTTP tests use the real test-profile runtime identity, PostgreSQL,
Redis-backed MFA sessions, MockMvc, owner authorization, and database
functions. The serialized fixture is restricted to `hich_erp_test` /
`hich_migrator_test`, uses the seeded non-provisionable `mobile_shop` product
and test-only synthetic LKR prices, and restores the seeded provisioning flag.
Scoped cleanup removes only fixture-owned plans and dependent billing rows.
These synthetic prices are not normal development or production catalogue
prices.

The catalogue publication integration test uses the existing test-only
synthetic cryptographic authenticator, exercises administrator authorization
and real WebAuthn step-up, and verifies rejection when the required
operation-bound proof is absent or mismatched. It does not rely on a boolean
verification claim or direct test bypass. The public catalogue regression
exercises the populated public HTTP endpoint and verifies the returned plan
fields.

The initially unexpected root-level files were inspected individually: 22
zero-byte files with Mermaid-fragment-like names were created within the same
short time window. Shell history contained Mermaid `-->` lines corresponding
to several filenames; the likely cause is that those lines were interpreted
by the shell as redirection syntax, creating empty files. Only those confirmed
empty artifacts were removed individually. Legitimate implementation and
documentation files were preserved.

### Completed verification

- Targeted catalogue, administrator-publication, billing and migration tests:
  **9 passed, 0 failed/errors**. These include the public catalogue HTTP
  mapping, actual publication authorization, and an authorized non-entitled
  owner purchase while confirming non-billing access remains denied.
- After V32, targeted `AccountProtectionIntegrationTest` and the catalogue
  migration-contract test: **39 passed, 0 failed/errors**.
- Established offline sequence: Maven `clean`, ephemeral administrator test
  certificate generation, then `./mvnw -o verify`: **426 Java tests passed,
  0 failures, 0 errors, 0 skipped**. This includes 24 platform-administrator
  authentication tests, 35 authentication integration tests, 38 account
  protection integration tests and 33 migration integration tests.
- Exact security guard command
  `node --test .github/scripts/security-ci.test.mjs .github/scripts/provision-ci-tools.test.mjs`:
  **47 passed, 0 failed, 0 skipped**. The exact CPD allowlist and Gitleaks
  fingerprint assertion both passed. No CPD exclusions were added for V30,
  V31 or V32.
- `git diff --check` passed.

No Maven executions overlapped. The full verification ran without a database
reset or volume reset. The earlier failed full run (426 tests, with two
account-protection failures) exposed the V30 stale-column reference described
above; it was corrected additively in V32 and the full clean verification was
rerun successfully.

Still outstanding release gates:

- Populated V11/V15 legacy migration tests and data backfills have not run. The
  available test migrator has no database `CREATE`/`CREATEDB` privilege and
  there is no approved isolated pre-V11/pre-V15 database fixture. Shared
  development databases/volumes were not reset or modified for this purpose.
- PayHere external sandbox/merchant verification and compatibility decisions
  remain outstanding; no payment-provider transaction was performed.

These populated V11/V15 migration tests and PayHere external verification
remain explicit release gates. Stage 02 is not commercially complete, and this
historical Stage 02 scope does not include payment processing. Stage 03 has
since been implemented separately; see the [Stage 03 handoff](phase06-stage03-payment-simulator.md)
for its independent verification and remaining limitations.

## 12. Remaining limitations

- PayHere sandbox and merchant access are unverified.
- `SEC-BUSINESS-002` remains unresolved for PayHere MD5 compatibility.
- Global referrer policy remains `no-referrer`.
- Production transaction limit, production order expiry and legal terms remain
  unapproved.
- No subscription activation, entitlement grant, payment success or tenant
  provisioning exists.
- No actual refund or partial-refund behavior exists.
- Populated V11/V15 migration fixtures were not executed in this worktree.
  A fresh disposable database with a pre-V11/pre-V15 snapshot is required.

## 13. Source locations

- [BillingController.java](/workspace/Backend/src/main/java/com/saaserp/erp/platform/billing/api/BillingController.java)
- [BillingService.java](/workspace/Backend/src/main/java/com/saaserp/erp/platform/billing/application/BillingService.java)
- [BillingRepository.java](/workspace/Backend/src/main/java/com/saaserp/erp/platform/billing/application/BillingRepository.java)
- [JdbcBillingRepository.java](/workspace/Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/JdbcBillingRepository.java)
- [Platform V29](/workspace/Backend/src/main/resources/db/migration/platform/V29__billing_order_authorization_and_audit.sql)
- [Platform V30](/workspace/Backend/src/main/resources/db/migration/platform/V30__allow_entitlement_independent_billing_sessions.sql)
- [Platform V31](/workspace/Backend/src/main/resources/db/migration/platform/V31__catalogue_result_contract_and_step_up_publication.sql)
- [Platform V32](/workspace/Backend/src/main/resources/db/migration/platform/V32__align_mfa_token_membership_status.sql)
- [Billing V2](/workspace/Backend/src/main/resources/db/migration/billing/V2__billing_orders_and_idempotency.sql)
- [Billing V3](/workspace/Backend/src/main/resources/db/migration/billing/V3__billing_order_idempotency_reservation.sql)
- [Billing V4](/workspace/Backend/src/main/resources/db/migration/billing/V4__commit_expired_order_cancellation_outcomes.sql)
- [Billing V5](/workspace/Backend/src/main/resources/db/migration/billing/V5__allow_locked_authorization_in_order_reads.sql)
- [Billing V6](/workspace/Backend/src/main/resources/db/migration/billing/V6__cast_order_read_results_to_text.sql)
- [Billing V7](/workspace/Backend/src/main/resources/db/migration/billing/V7__fix_create_order_feature_snapshot_coalesce.sql)

## 14. Stage 03 follow-up

The Stage 02 migration summary above remains limited to platform V29-V32 and
billing V2-V7. Subsequent Stage 03 work added platform V33 and billing V8-V11;
these migrations are additive and do not alter the applied Stage 02 history.
Billing V8 adds simulator-only attempts, an authenticated event inbox and
immutable retrieval-verified transaction evidence. V9 corrects the event
claim/result contract. V10 fixes an ambiguous `attempt_number` reference in
the reservation function. Stage 03 records only explicitly enabled
development/test simulations and does not create subscriptions, grant paid
entitlements, implement PayHere, or provision tenants. The Phase 06 release
gates for populated V11/V15 migration fixtures and external PayHere
verification remain outstanding.

Stage 03 local development closure was subsequently accepted by the project
owner on 2026-12-02 under S03-ACCEPT-01: the reconstructed 38-scenario
checklist is the approved canonical replacement for the unavailable original.
Stage 03 is PASS (Maven 454/454, Node 47/47, checklist 38/38); Stage 04 is
READY for its next development prompt, with all production gates preserved.
See the [Stage 03 handoff](phase06-stage03-payment-simulator.md).

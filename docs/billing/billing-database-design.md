# Billing database design

Status: Stage 05 is accepted; Stage 06 administration is locally accepted under S06-ACCEPT-01. Earlier proposed
relation/sequence descriptions below are historical; the canonical
[Stage 05 handoff](phase06-stage05-subscriptions-entitlements.md) records current
billing V16–V19 and platform V34–V35 additions. Applied migrations remain immutable.

## Schema ownership and references

- Use the existing PostgreSQL database and dedicated `billing` schema.
- Reference `platform.accounts(id)`, `platform.auth_companies(id)` and the
  immutable `platform.catalog_plan_versions(id)` / family/product IDs using
  explicit foreign keys. Do not copy identity, membership or catalog tables.
- Do not place financial rows in tenant schemas or put card credentials in
  PostgreSQL, Redis, logs or the browser.
- Keep tenant migration locations separate and explicit. No recursive tenant
  Flyway execution or Hibernate DDL.
- Financial mutation uses the restricted migration-owned schema plus
  narrow runtime function/column grants. Runtime cannot change schema,
  Flyway history, published catalog or append-only audit.

## Proposed relation set

Use the entity definitions and retention/authorization boundaries in the
[domain model](billing-domain-model.md). Initial table set:

1. `billing.orders`
2. `billing.payment_attempts`
3. `billing.provider_notification_inbox`
4. `billing.payment_transactions`
5. `billing.payment_disputes`
6. `billing.subscriptions`
7. `billing.subscription_periods` (the entitlement record)
8. `billing.invoices` (only after invoice legal/sequence policy is approved)
9. `billing.refund_requests`
10. `billing.refund_transactions`
11. `billing.reconciliation_runs`
12. `billing.reconciliation_cases`
13. `billing.financial_audit_details` (FK to existing platform audit)
14. `billing.outbox_events` (Phase 07 and billing integration)

No `billing.receipts` table initially; render a receipt DTO/document from
verified payment transaction and immutable invoice/order facts. No general
ledger, adjustment/credit table, tax table, discount table or recurring
mandate table until separately approved.

## Type and constraint conventions

| Fact | Proposed PostgreSQL representation and rule |
| --- | --- |
| IDs | `uuid`; internal values never derived from customer text. |
| Time | `timestamptz`; persist UTC instants. Validity intervals are half-open `[valid_from, valid_until)`. Do not trust provider dates without verified timezone semantics. |
| Currency | `char(3)` or constrained `varchar(3)` with exact uppercase ISO code; initial checkout permits only `LKR`. |
| Amount | `numeric(12,2) NOT NULL CHECK (amount > 0)`. Schema upper representable value is `9,999,999,999.99`; production cap is the lower finite approved business/provider cap. Reject extra fractional digits; never cast from float. |
| Idempotency | Store SHA-256 digest, not raw key; unique scope includes actor, company, operation and resource/payload binding. Same key/different digest is `409`. |
| Provider IDs | Bounded text, exact provider/environment namespace, unique constraints for merchant `order_id`, payment ID and known refund reference. Do not trust callback values before reconciliation. |
| State | `varchar` with explicit `CHECK`; state changes through compare-and-set transition, expected version and controlled transaction. |
| Snapshot | Typed immutable purchase columns; bounded JSONB only for a versioned feature snapshot if typed columns cannot represent Phase 05 data. Validate schema and size. |
| Amount totals | Order and transaction totals cross-check snapshot amount/currency. Refund totals cannot exceed confirmed capture after accounting for pending/unknown approved requests. |

Schema maximum is technical, not a plan price or a claim that PayHere accepts
that amount. Official provider maximum transaction amount for this merchant,
fees and account-specific limits remain unverified. Until the owner and
provider confirm a finite lower operational cap, live checkout is disabled.

## Table keys and indexes

- `orders`: PK; FK account/company/plan version; unique `(company_id,
  requester_id, idempotency_digest)`; indexes `(company_id, created_at DESC,
  id)`, `(requester_id, created_at DESC)` and state/expiry for bounded
  dashboard processing.
- `payment_attempts`: PK; FK order; unique `(order_id, attempt_number)`,
  `(provider_code, environment, provider_order_id)`, and scoped idempotency.
  Partial unique index permits at most one `CREATED`, `CHECKOUT_READY`,
  `PENDING` or `UNKNOWN` attempt per order.
- `provider_notification_inbox`: PK; unique
  `(provider_code, environment, raw_body_digest)`; worker index on
  `(processing_state, next_attempt_at, received_at)`; bounded claim lease.
  Never make network request within a row-lock transaction.
- `payment_transactions`: PK; FK order and attempt; unique provider,
  environment and `payment_id`; index by company/order/time. Do not impose
  one transaction per order: duplicate successful payments must be recorded
  and reconciled, while one order may produce at most one subscription period.
- `payment_disputes`: FK verified transaction; provider reference unique
  when present; index unresolved cases.
- `subscriptions`: unique `(company_id, product_id)` for the supported
  initial one-subscription-per-company/product model; version lock for renewal
  serialization.
- `subscription_periods`: unique `order_id`, FK subscription/payment/plan
  version; unique period sequence; `valid_from < valid_until` when active;
  index `(company_id, product_id, valid_from, valid_until, state)` for current
  entitlement check.
- `invoices`: unique legal/public invoice number only after local
  numbering policy; FK order; immutable issue snapshot.
- `refund_requests`: unique request idempotency; indexed by company/state,
  transaction/time. Store amount and currency snapshot.
- `refund_transactions`: FK refund request and payment; unique provider
  refund ID when known; multiple attempt IDs remain separately visible.
- `reconciliation_runs`: provider/environment/time and state index.
- `reconciliation_cases`: index open state/assigned officer and provider
  reference; unique deduplication fingerprint for one discrepancy.
- `financial_audit_details`: PK/FK existing append-only
  `platform.security_audit_events(id)`, no duplicate event identity.
- `outbox_events`: unique `(aggregate_id, aggregate_version, event_type)`,
  worker claim index; payload contains references and minimal event facts,
  not provider secrets or billing contact PII.

The actual index set must be checked with query plans at representative
volumes; no unbounded export/report query is acceptable.

## Financial mutation boundaries and privilege model

- Use separate administrator, migration and runtime identities as in
  `SEC-DATA-001`. Migration identity owns DDL. Runtime receives only exact
  `EXECUTE`/column-level rights required by reviewed functions and no
  superuser, schema creation, role alteration, history write or direct
  financial delete.
- Reuse platform `record_security_audit` and its append-only constraints.
  Add a narrowly granted billing event/detail function and allowlisted
  action/target codes in an additive migration. Record actor, company,
  permission, correlation, operation digest and state versions; omit secrets,
  raw callback, card data and full PII.
- Order, transaction, subscription period, refund and audit/outbox writes
  that represent one internal operation commit atomically. External PayHere
  HTTP calls occur between short DB transactions and are reconciled.
- Outbox enqueue is in the transaction which creates the eligibility event.
  Worker claim/lease update and delivery result use bounded transactions;
  replay is controlled by event ID.
- Use a stable lock order: order, attempt UUID order, payment transaction,
  subscription, periods; refund path locks payment transaction before refund
  requests in UUID order. Workers do not hold DB locks while calling providers.
- All callback and lookup decisions use the PostgreSQL writer. No Redis
  lock substitutes for constraints or row locks.
- Do not use global grants, `PUBLIC` privileges, unrestricted `SECURITY
  DEFINER`, unqualified `search_path`, runtime DDL, `baselineOnMigrate`,
  Flyway repair/clean or direct table grants to bypass state functions.

## Billing contact and retention

PayHere checkout requires name/email/phone/address/city/country fields.
Validate them and use only for the chosen order. If invoice/legal evidence
requires retaining them, store a versioned, minimized billing-contact
snapshot with approved encryption/key access and a reviewed retention/legal
hold policy. Do not copy unnecessary profile fields into provider payloads.
Never retain full callback form content, full card data or raw provider
responses. Masked card number and cardholder data in PayHere retrieval
responses are not needed for Hich invoices; discard unless a separately
approved, lawful use exists.

Retention durations, invoice document requirements, financial record retention
and right-to-erasure/legal hold remain unresolved. Do not create a cleanup job
until those policies are approved.

## Existing entitlement compatibility issue

Stage 05 replaces legacy boolean-based paid authority with the restricted
current-writer period contract. Sessions retain current identity/security checks;
billing read/purchase/cancel remain available without a paid period. No legacy
flag is synchronized or backfilled into a paid grant. New periods reference
verified order/transaction ownership and immutable purchased limits/features.
Phase 07 readiness is a separate restricted, leased acknowledgement; actual
provisioning is not implemented here.

## Migration sequencing

Historical Stage 01 scan: billing V1 only created the schema; platform was V1–V28.
The first proposed billing tables would follow V1 only after reading target
history and verifying there is no version/name/checksum conflict. A platform
migration may be needed for entitlement authorization and explicit permissions;
it must be independently sequenced and tested. This is a design dependency,
not an authorization to write the next migration.

Required tests include fresh install, upgrade from existing platform state,
preserved migration checksums, seeded V11/V15 legacy backfills, restricted
runtime grants, cross-schema FKs, and real transaction/concurrency tests.
See [test strategy](billing-test-strategy.md).

## Phase 06 Stage 02 implemented migration history

- Platform V29 adds `company.billing.read`, `company.billing.purchase`, and
  `company.billing.cancel`; only the `OWNER` company role receives them.
  V29 also adds the billing audit action/target allowlist and replaces
  `platform.record_security_audit` without changing prior action semantics.
- Billing V2 creates `billing.orders`, `billing.order_idempotency`,
  `billing.payment_attempts`, and `billing.financial_audit_details`.
  It also creates session-bound catalogue-validated order, get, list and
  cancel functions and revokes direct runtime table/function mutation.
- Billing V3 changes `order_idempotency.order_id` to nullable and adds an
  additive row-reservation/cancellation binding. It replaces
  `billing.create_order` so concurrent identical create requests converge on
  one database-owned order reservation and one audit/outbox effect.

No applied migration was edited. Target databases must still verify their
actual Flyway history and role ownership before deployment.

## Phase 06 Stage 03 payment simulator migrations

- Platform V33 adds a bounded billing-audit action allowlist and a restricted
  audit-writer function for simulator payment events.
- Billing V8 adds simulated checkout attempt states and expiry, idempotency
  bindings, a bounded durable authenticated-event inbox with leased claims,
  immutable independently verified simulated-transaction evidence, and
  session-bound checkout/status functions. Runtime identities have no direct
  table access; simulator functions are granted only to development/test
  runtime identities.
- Billing V9 additively replaces the event-claim query with valid
  `LIMIT ... FOR UPDATE SKIP LOCKED` ordering and casts its result contract to
  the declared text columns. V8 remains immutable after application.
- Billing V10 additively replaces simulated-attempt reservation to qualify the
  `attempt_number` column, which otherwise conflicts with the function's
  output-column name in PL/pgSQL.

Billing V11 subsequently binds matching event receipts to attempts on receipt
and backfills existing matches. Stage 04A mandatory regression then exposed a
claim-limit concurrency defect; additive billing V12 materializes candidate
IDs once before UPDATE. It changes no tables, indexes or earlier migrations.
The [Stage 04A handoff](phase06-stage04a-payhere-foundation.md) records the
observed failure, correction and regression evidence.

These migrations do not add PayHere communication, subscription periods,
entitlement grants or tenant provisioning. PayHere signature compatibility
and populated V11/V15 migration gates remain open.

## Stage 04B PayHere sandbox persistence

Additive billing V13 binds PayHere attempts to the configured merchant and
adds a restricted notification receipt inbox with semantic deduplication.
Reservation and receipt functions preserve ownership, audit atomicity and
unresolved-payment guards; only SANDBOX is accepted. No verified PayHere
transaction, subscription or entitlement is created. The [Stage 04B handoff](phase06-stage04b-payhere-checkout-callback.md)
records the canonical schema/receipt trust boundary and verification evidence.
All prior migrations, including V11 and V12, remain unchanged.

## Stage 04C independent PayHere reconciliation

Billing V14 adds durable jobs, immutable sanitized retrieval evidence and a
shared Merchant API request budget. Existing payment transactions retain their
uniqueness/ownership constraints with an explicit simulator-or-retrieval source
binding; PayHere is restricted to SANDBOX. V15 corrects discovery clock and lease
validation after V14 was applied. No prior migration is edited. The
[Stage 04C handoff](phase06-stage04c-payhere-reconciliation.md) records acceptance
and evidence. PAYMENT_VERIFIED/PAYMENT_REVIEW never grant entitlement.

## Stage 06 administration additions

Platform V36 installs unassigned billing permissions; V37 adds the dedicated
financial administration audit action. Billing V20 adds restricted cases,
immutable full-refund reservations, approvals, fenced execution attempts,
append-only administration evidence and idempotency receipts. V21 adds bounded
provider evidence reads, dedicated audit linkage and adverse refund/chargeback
evidence checks. V22 preserves independent provider observations (including late
or conflicting responses) and moves affected financial orders to review without
altering paid periods. V23 queues already-verified captures for explicit audited
investigation through the existing reconciliation worker. V24 requires immutable
order-owned capture/retrieval evidence for case resolution. These follow applied migrations additively; no checksum
repair or applied migration edit is authorized. Runtime has only narrow function
EXECUTE grants, never direct table writes or access to internal step-up helpers.
Real provider execution and LIVE remain blocked.

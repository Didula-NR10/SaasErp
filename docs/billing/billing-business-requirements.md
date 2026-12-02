# Billing business requirements

Status: owner-review requirements remain proposed. Stage 02 order management
and Stage 03 simulator-only payment processing are implemented; neither
implements PayHere communication, subscription activation or tenant
provisioning. These requirements supplement the canonical security
requirements and do not change the existing Phase 05 catalogue or account
lifecycle.

## Purpose and scope

Provide a central customer/company workflow to select an eligible published ERP
plan, create a server-priced order, pay through PayHere's hosted checkout, and
view resulting payment and subscription records. Preserve central financial
history in PostgreSQL's existing `billing` schema. Later Phase 07 provisioning
consumes an explicit paid eligibility contract; Phase 06 does not create tenant
schemas or activate ERP modules.

Initial proposal: LKR only, one 30-day subscription period per successful
eligible purchase, manual renewal, and no automatic recurring charges. Prices,
taxes, discounts, invoice law/format, payment caps and entitlements are not
invented. Phase 05 currently has only unconfigured draft plans and products
marked not supported for provisioning; therefore there are no currently
purchaseable plans.

## Actors and business authority

- **Customer account holder:** manages own account-level billing history.
- **Company owner or explicitly delegated billing staff:** views and initiates
  purchase for a company only when current membership and a dedicated
  `company.billing.*` permission authorize it.
- **Platform billing officer:** performs explicitly granted financial
  investigation and refund/reconciliation actions; no tenant ERP access.
- **Platform administrator/super administrator:** only separately granted
  platform financial operations; role name alone is not authority.
- **Auditor:** read-only, redacted, bounded financial/audit access.
- **PayHere:** external payment processor; its callback and browser redirect
  are untrusted input until verified.
- **Phase 07 provisioner:** consumes a durable eligibility event, rechecks
  current entitlement, and provisions idempotently under separate controls.

No company or platform role receives billing authority through a frontend
claim. Exact role mappings are pending owner approval and are default-deny.

## Functional requirements

| ID | Requirement |
| --- | --- |
| BR-01 | Show only currently available products and published, immutable plan versions from the Phase 05 catalogue. A missing, draft, retired, unpriced or unsupported product is unavailable, never a zero-priced offer. |
| BR-02 | Validate account, current company membership, company status, permission, plan publication and provisioning eligibility before creating an order. Derive account/company from current server authority; reject client substitution. |
| BR-03 | Price, currency, billing period, feature/limit snapshot and version come from the authoritative catalogue. An order saves an immutable snapshot. Never accept amount, discount, tax, paid status or entitlement from the browser. |
| BR-04 | Create an immutable billing order and one or more bounded payment attempts with actor/company/action/payload-bound idempotency and expected-version concurrency. A retry with changed payload conflicts. |
| BR-05 | Redirect the customer using PayHere-hosted form checkout. Hich never receives card number, CVV, bank password, bank OTP or raw card authentication credentials. |
| BR-06 | Process provider notifications asynchronously from a durable inbox. Browser success/cancel pages read Hich's own order state; they never mark an order paid. |
| BR-07 | Only a verified provider outcome matched to the server's merchant environment, unique attempt/order, exact amount and currency can create a payment transaction or paid entitlement. Unknown outcomes remain pending/review and are reconciled. |
| BR-08 | Record each successful payment once, preserve all later contradictory/duplicate events, and open an exception for multiple successful captures rather than silently granting another period or overwriting history. |
| BR-09 | Issue subscription periods only through a defined transactionally consistent activation decision. Use half-open UTC intervals and enforce exact expiry at request time. |
| BR-10 | Customers can view owned orders, payment outcomes, invoices/receipts and subscription status. Expiry blocks ordinary ERP operations but does not delete company or customer data. |
| BR-11 | Use manual renewal initially. A failed/pending/cancelled attempt can be retried under bounded rules; an unresolved attempt cannot be replaced in a way that risks duplicate charges. |
| BR-12 | Admins can inspect bounded reconciliation cases and initiate authorized refunds. A request is not evidence that the provider processed a refund. Keep execution and settlement states separate. |
| BR-13 | Record customer-facing payment/approval/refund notices through the existing notification delivery contract and its transactional database row. Enqueued is not delivered; delivery is currently unavailable. |
| BR-14 | Produce a durable Phase 07 eligibility event from the same database transaction as the verified entitlement state; consumers deduplicate and recheck current eligibility. |

## Business invariants

1. `billing` records are central and PostgreSQL is the financial source of
   truth. Redis is not a payment ledger, lock authority or entitlement source.
2. Every order references exactly one immutable published plan version in the
   initial product; multi-item orders require a later approved extension.
3. A valid provider notification can prove only the facts authenticated by
   its documented protocol. It does not establish company membership,
   authorization, customer intent or permission to refund.
4. Payment success is distinct from subscription activation, provisioning
   completion, tenant existence and ERP access.
5. Account state, company state, membership, catalogue availability,
   subscription, entitlement and provisioning status stay separate.
6. Financial history is append-only/compensating; a later failure, refund,
   chargeback or status message never edits a verified capture into history
   that it did not have.
7. Manual renewal creates no recurring PayHere mandate. Do not collect or
   store any card token or use the Recurring API in the initial release.
8. A dispute, refund, grace period, access restriction, cancellation and
   period-start behavior follow only an approved written business policy.

## Initial customer journey

The future customer journey requires a verified, approved, active account and
an authorized company before billing. Stage 03 currently provides an
authenticated simulator-attempt/status path, not a hosted checkout form,
PayHere callback or subscription grant. In the future flow, customers choose
an available product and published
`planVersionId`; the backend loads price and terms, presents a server-computed
summary, accepts billing contact data and commits the immutable order. A
separate authorized payment-attempt request returns a constrained PayHere
hosted-form submission. PayHere collects payment credentials and posts its
notification to the configured server endpoint. Hich verifies and reconciles
the provider event, then shows status from Hich's database when the browser
returns.

An accepted payment creates one verified payment transaction. The agreed
activation policy creates a 30-day subscription period and durable Phase 07
eligibility event. If provisioning fails, the purchase remains recorded and
the integration is retried/investigated; paid time impact is an explicit
owner decision, not an implicit scheduler behavior.

## Non-functional requirements

- Versioned `/api/v1` DTO contracts, current Spring Security sessions, CSRF,
  exact approved Origin/Host, no sensitive response caching and bounded
  pagination/body size.
- Positive LKR amounts stored in PostgreSQL `NUMERIC(12,2)` and Java
  `BigDecimal`; two fractional digits, no float. Reject extra precision
  rather than silently rounding. Schema representable maximum is
  `9,999,999,999.99`; the actual checkout ceiling is the smaller of this,
  an owner-approved cap and PayHere's confirmed account limit. Production
  checkout is disabled until those finite limits are approved.
- Redacted correlated audit, structured monitoring, append-only financial
  evidence, explicit operator reconciliation and documented retention.
- Existing restricted runtime/migration identities and isolated
  `platform`, `billing` and tenant schemas remain.
- Successful documented behavior must be independently tested; simulator,
  provider contract, sandbox and live acceptance are separate evidence.

## Out of scope

No taxes/rates, price points, discount policy, free trials, automatic billing,
card-on-file/tokenization, customer collection of payment credentials,
tenant provisioning, accounting/general ledger, financial advice, regulatory
certification, or application implementation is approved by this design.

See [business decisions](billing-business-decisions.md) for all unresolved
owner choices.

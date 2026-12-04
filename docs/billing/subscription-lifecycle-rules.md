# Subscription lifecycle rules

Status: Stage 02 and Stage 05 development policies are owner approved. The
[Stage 05 handoff](phase06-stage05-subscriptions-entitlements.md) records the current
implementation, exact approval and verification. Historical proposals below are
subordinate to the approved policy section that follows. These rules do not change
the existing customer account, membership, company or Phase 05 catalogue
lifecycles.

## Approved Stage 05 policy clarification

The first paid clock starts only after trusted provisioning readiness. Existing
ready-company late renewals start at atomic database activation; early renewals
start after the latest committed paid-through end, including queued periods.
Validity is half-open UTC and exactly 720 hours. No free grace applies. Expiry
denies ERP operations while central renewal access and data remain. Purchased
terms are immutable. Unsupported plan changes fail before payment; paid conflicts
remain reviewable. No automated refund/chargeback entitlement mutation, positive
cache or legacy-boolean paid authority is permitted. BD-18 has the explicit
versioned, privileged, leased and idempotent contract in the canonical handoff;
actual tenant provisioning remains Phase 07. Older 'proposed/undefined' activation,
grace and renewal text below is retained as design history, not an open choice.

## Independent lifecycle dimensions

Do not compress these independent states into one `active` flag:

1. **Account:** existing Phase 05 status, mandatory verified email and
   administrator approval. Only an active, verified account may purchase.
2. **Company/membership:** current company state and authorized active
   membership; checked for each request and callback application.
3. **Catalog:** product and immutable plan version must be published,
   purchasable, priced, and explicitly eligible for provisioning.
4. **Order:** commercial purchase intent and immutable snapshot.
5. **Payment attempt/transaction:** provider checkout outcome and immutable
   money evidence.
6. **Subscription period:** purchased entitlement interval and current
   validity.
7. **Provisioning:** Phase 07 tenant/resource creation state; distinct from
   payment and subscription.
8. **Notification:** queued/delivered/failed delivery; never the authority
   for payment or entitlement.

## Order and payment attempt states

| Aggregate | State | Allowed transition and guard |
| --- | --- | --- |
| Order | `PENDING_PAYMENT` | Created only from current authorized company, approved account and purchasable published plan. Immutable order snapshot. |
| Order | `PAID` | Only in the transaction applying one verified successful capture; unique order-to-period constraint prevents duplicate grants. Multiple captures create an exception and do not create extra periods. |
| Order | `CANCELLED` | Customer/operator action only while no successful or unknown attempt exists; records actor/reason. Never cancel a confirmed paid order by overwrite. |
| Order | `EXPIRED` | Only after deadline and no unresolved or successful attempt; request-time checks remain authoritative. |
| Order | `REVIEW` | Provider mismatch, duplicate capture, contradictory/out-of-order evidence or unknown provider result; no entitlement from this state. |
| Attempt | `CREATED` | Unique Hich order reference, server amount/currency, fixed provider environment. One unresolved attempt per order. |
| Attempt | `CHECKOUT_READY` | Server-generated hash/form fields; no merchant secret persisted or disclosed. |
| Attempt | `PENDING` | Documented pending outcome or notification received but not independently verified. Not paid. |
| Attempt | `UNKNOWN` | Timeout/contradiction leaves external charge outcome unknown. Blocks a replacement attempt until reconciled. |
| Attempt | `SUCCEEDED` | Exact payment ID, order, amount, currency, merchant and environment verified; PayHere lookup returns matching successful record where lookup is available/required. |
| Attempt | `FAILED` / `CANCELLED` / `EXPIRED` | Only verified/definitive outcome or expiry with no unresolved provider result. Customer may start a bounded new attempt. |
| Attempt | `REVIEW` | Checksum, identity, amount/currency/state mismatch or multiple successful payments. Requires a case; never infer success from a browser. |

Use expected-version compare-and-set, PostgreSQL uniqueness and row locking.
Never rely only on a Redis lock or application-memory state.

## Payment processing rules

1. Validate membership, order ownership, order snapshot and attempt state at
   the PostgreSQL writer.
2. Persist an exact bounded notification inbox record before asynchronous
   processing. Deduplicate raw-body digest and, after verification, provider
   payment ID. Duplicate delivery returns the existing result.
3. Verify the provider-specific checksum, merchant and environment. With
   PayHere, checksum alone does not authenticate the raw request or payment
   ID; use the documented retrieval API to corroborate a unique Hich-generated
   order ID and exact payment ID/amount/currency/status when enabled.
4. Apply only a final, consistent successful result. Pending/cancelled/failed
   results cannot grant entitlement. An out-of-order failure after verified
   success is retained as evidence and cannot roll back a capture.
5. A second distinct successful provider payment for an order is a duplicate
   capture. Record both; create a reconciliation/refund case; never issue a
   second subscription period automatically.
6. A valid late success for an expired/cancelled order is still a financial
   fact. Mark it `REVIEW`; do not silently discard or grant ERP access.
7. Notifications, provider lookup, audit and eligibility event use durable
   transactions/outbox. External HTTP does not occur inside a database
   transaction.
8. Customer receipt/order status is based on Hich's verified database state,
   not provider browser redirect or client-supplied callback.

## Subscription period rules

- Approved product term: exactly 720 elapsed hours, not a calendar month.
  Store UTC instants and compute the end as `start + Duration.ofDays(30)`
  (2,592,000 seconds) in Java or an equivalent timezone-independent
  calculation. Define validity as `valid_from <= authoritative_now <
  valid_until`.
- An active period is effective only if its status permits entitlement and
  the interval contains the current trusted PostgreSQL instant. Check on each
  access/session-authority decision. A scheduler can send notices or update
  reporting projections but cannot be the only expiry control.
- Early renewal extends from the later of current valid period end and the
  approved activation instant; it must not truncate paid time.
- Late renewal starts at atomic PostgreSQL activation time on confirmed ERP
  readiness. Client/browser and unverified provider dates cannot select it.
- Each verified order produces at most one period. `UNIQUE(order_id)` and
  transaction-level locking make concurrent duplicate callbacks/renewals
  idempotent.
- Mid-period upgrades and proration are excluded. No free grace applies.
  Unsupported/incompatible plan changes fail before payment; already-paid
  conflicts remain reviewable without data deletion. Refund/chargeback events
  never automatically mutate paid periods. Trial, manual resolution and other
  unapproved commercial behaviors remain excluded.
- Customer cancellation initially means only no new charge is attempted
  (manual renewal); whether the already-paid period remains active and any
  notice/renewal behavior requires owner approval. No recurring mandate.
- Company/account suspension and membership removal remain independent
  platform lifecycle controls. Billing history is retained; no suspended
  account/company is silently reactivated by payment.

### Approved activation and provisioning timing

Payment verification, paid eligibility, period start, resource provisioning
and first ERP access are separate events. The repository has no transactional
boundary spanning central PostgreSQL and tenant provisioning. Phase 06 must
write a durable eligibility event; Phase 07 consumes it idempotently and
rechecks current authority.

The approved clock begins after trusted provisioning readiness. Pending periods
have no validity dates and consume no paid time during provisioning outages.
Existing ready-company renewals do not normally require new provisioning. Early
renewals queue after the latest committed end; late renewals activate atomically
using PostgreSQL time. Temporary outages after activation do not reset or extend
periods. Received, verified, readiness and activation timestamps remain separate.
The authenticated/idempotent BD-18 acknowledgement contract is documented in the
canonical Stage 05 handoff. Actual tenant provisioning remains Phase 07.

## Refunds, disputes and reconciliation

- Refund lifecycle is separate from captured-payment lifecycle. An authorized
  refund request cannot change transaction history or subscription by itself.
- A provider response indicating refund requested/processing is not a
  completed refund. Record every provider reference and state.
- Because PayHere documents no refund idempotency key and timeout may hide a
  successful external action, `UNKNOWN` requires lookup/operator
  reconciliation before retry.
- Partial refunds remain disabled pending confirmation because PayHere API
  and general refund documentation conflict. Full-refund eligibility per
  payment method also requires account-level confirmation.
- Refund, chargeback, dispute and failed provisioning impacts on periods,
  renewal, access and account balance are owner decisions. Do not
  automatically revoke an already active period based on an unverified
  callback.
- Reconciliation exceptions include unknown payment/refund result, amount or
  currency mismatch, missing callback, stale status, duplicate capture,
  chargeback, unmatched provider ID and delayed provisioning. Every case has
  an owner, evidence digest, bounded state transition and resolution audit.

## Notifications

Queue order-created/payment-pending/payment-succeeded/payment-failed/refund
status and renewal/expiry notices only from committed domain events. The
recipient is resolved from current account/company relations. Notification
content contains no secrets, card data or full provider callback. Queueing
is not delivery; current delivery adapter is unavailable. Failure to deliver
cannot roll back a payment or entitlement. Retries are bounded and
idempotent; notification outage is observable.

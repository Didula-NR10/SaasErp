# Payment provider integration

Stage 04C implements SANDBOX Merchant OAuth, bounded independent retrieval and
transactional reconciliation. The [canonical Stage 04C handoff](phase06-stage04c-payhere-reconciliation.md)
records credential binding, multiple-payment review, rate limits, leases and
verification. External merchant verification and production gates remain open.

Stage 04B now generates sandbox hosted forms and accepts bounded, verified
field-checksum callbacks into unresolved receipt evidence. No external payment
is confirmed without Stage 04C transaction-identity corroboration. The
[Stage 04B handoff](phase06-stage04b-payhere-checkout-callback.md) is canonical
for the exact route, identity limitations, statuses and verification.

Stage 04A now implements configuration and PayHere compatibility primitives
only; it performs no provider communication. The [Stage 04A handoff](phase06-stage04a-payhere-foundation.md)
is canonical for settings, independent checksum vectors, A01–A30 evidence and
unsigned-field limitations. MD5 compatibility validation is not financial
authority or resolution of SEC-BUSINESS-002. LIVE mode remains blocked;
Merchant Retrieval API credentials/transport are implemented in Stage 04C;
real credentials and external provider behavior remain release gates.

Status: Stage 03 implements only an internal development/test simulator.
PayHere remains the intended external provider, but no account or
communication has been tested. Official PayHere knowledge-base pages below
were inspected on 2026-12-01. The project owner reports that live merchant
approval and sandbox registration are currently unavailable. The official
documents establish published protocol details, not account-specific
entitlement or successful connectivity.

## Provider strategy and environments

Use the provider-neutral application port. The internal simulator is wired
only when explicitly enabled in development/test and refuses production
runtime configuration. It has no HTTP control/event route. Its signed events
use HMAC-SHA-256 over length-framed protocol, key ID, environment, timestamp
and exact payload bytes; it is not PayHere's protocol and does not satisfy the
PayHere `SEC-BUSINESS-002` compatibility decision. The intended PayHere hosted
checkout adapter is not implemented. Keep future checkout, lookup and refund
capabilities separate. Initial business policy is manual renewal; do not
create an automatic recurring mandate or use the PayHere Recurring API.

Environments are hard-separated:

| Environment | Checkout URL | Credentials/data rules |
| --- | --- | --- |
| Internal simulator | No PayHere URL. | Test-only bean and isolated test PostgreSQL; no provider secrets or production endpoint. |
| PayHere sandbox | `https://sandbox.payhere.lk/pay/checkout` | Distinct sandbox merchant/app credentials and isolated sandbox-labelled records. The official sandbox documentation says payments are simulated and sandbox does not convert to live. |
| PayHere live | `https://www.payhere.lk/pay/checkout` | Separate live credentials, approved registered domain and verified public callback. Live merchant approval and IP allowlisting are owner/provider gates. |

Startup fails closed when the simulator is enabled with a production runtime,
invalid environment, missing/short HMAC key or invalid key ID. The simulator
cannot be reached through a customer-facing HTTP control/event endpoint.

## Official documentation and verified facts

1. [Checkout API](https://support.payhere.lk/api-&-mobile-sdk/checkout-api)
   - Hosted HTML form POST and redirect checkout; PayHere hosts card entry.
   - Merchant ID, domain-specific Merchant Secret and merchant-domain approval
     are prerequisites. Merchant Secret is not sent to the browser.
   - Checkout `hash` is documented as uppercase MD5 over concatenated
     `merchant_id`, `order_id`, formatted `amount`, `currency` and uppercase
     MD5 of `merchant_secret`; documentation says server-side only.
   - Notification fields are form-urlencoded. The page lists `status_code`
     values `2` success, `0` pending, `-1` canceled, `-2` failed and `-3`
     chargeback.
   - The notification checksum (`md5sig`) is uppercase MD5 over
     `merchant_id`, `order_id`, `payhere_amount`, `payhere_currency`,
     `status_code`, and uppercase MD5 of `merchant_secret`.
   - The checksum does **not** cover the raw body or all callback fields;
     notably `payment_id` is not included in the documented formula.
     The documentation also says the browser return URL receives no payment
     status; the callback updates the merchant database instead.
   - Checkout initiation troubleshooting says the registered domain must be
     used and a Referer must be present. This conflicts with current
     `Referrer-Policy: no-referrer`; see the release blocker below.
2. [Retrieval API](https://support.payhere.lk/api-&-mobile-sdk/retrieval-api)
   - OAuth Merchant API offers a GET lookup by merchant `order_id` at
     `/merchant/v1/payment/search?order_id=...`.
   - Successful-payment data includes provider `payment_id`, merchant
     `order_id`, date, status, currency/amount and masked payment method
     details. Do not retain unnecessary customer/card fields.
   - PayHere explicitly says it does not validate merchant `order_id`
     uniqueness and lookup may return one or more successful payments.
     Hich must issue a unique provider order reference for every attempt and
     match the returned exact payment ID, order, amount, currency and status.
   - Retrieval statuses include `RECEIVED`, refund-requested/processing/
     refunded and `CHARGEBACKED`; response codes distinguish found/no-record/
     declined. The date's timezone semantics are not documented in the
     reviewed page; do not use it as an activation clock until confirmed.
   - Live Merchant API access requires allowlisted domain and provider
     approval of the server IP. The docs state a maximum of 20 requests in
     10 seconds for `/merchant/v1/`.
3. [Refund API](https://support.payhere.lk/api-&-mobile-sdk/refund-api)
   - OAuth Merchant API documentation lists POST
     `/merchant/v1/payment/refund`, payment ID and description, optional
     partial amount, and response statuses `1`, `0`, `-1` with a refund
     reference in the response when available.
   - Live API access has domain/IP allowlisting requirements. The page does
     not document an idempotency key for refund calls.
4. [Refund Process](https://support.payhere.lk/refund-process)
   - The general refund article says PayHere supports full card refunds,
     not partial refunds; non-card methods require manual merchant refund.
     It describes instant vs delayed refund handling and possible delays
     while funds are recovered.
   - This conflicts with the Refund API page's partial-amount example.
     Partial refund capability, method eligibility and status semantics are
     unverified for this merchant. Default design capability is full-refund
     only until PayHere confirms otherwise in writing and a sandbox/account
     test succeeds.
5. [Sandbox & Testing](https://support.payhere.lk/sandbox-and-testing)
   - Sandbox payments are simulated; the sandbox is separate from live and
     cannot be converted to a live account. Documentation is not evidence
     that this project can currently create an account.
6. [Recurring API](https://support.payhere.lk/api-&-mobile-sdk/recurring-api),
   [Recurring Billing](https://support.payhere.lk/recurring-billing), and
   [Subscription Manager API](https://support.payhere.lk/api-&-mobile-sdk/subscription-manager-api)
   document recurring and merchant-managed recurring subscriptions. These
   are explicitly outside initial manual-renewal scope. Their available
   sandbox/live options and effects require separate review if the business
   later chooses recurring charges.

## Hosted checkout flow

The following is a future PayHere flow; Stage 03 currently has no hosted
checkout form, browser redirect, callback route, subscription or entitlement
activation. The simulator reserves an attempt, records a simulated pending
checkout, and later processes internally generated signed events against an
independent simulator-side record.

1. Hich validates current company membership/permission, account status,
   published plan version and exact server price; it creates order and
   attempt in one PostgreSQL transaction.
2. Hich formats LKR to exactly two decimal places using a locale-independent
   `BigDecimal` string, computes the documented checkout hash with the
   environment-specific Merchant Secret, and returns a fixed PayHere action
   URL plus allowlisted form fields to the browser.
3. The browser submits the form to PayHere. The form carries order ID,
   items/summary, currency, amount and required billing-contact fields. The
   Hich page must never host card fields. `hash` does not reveal the Merchant
   Secret and must not be described as a secret.
4. `return_url` and `cancel_url` are fixed server-configured URLs derived from
   a reviewed company/public origin mapping. Never accept arbitrary URLs.
   `notify_url` is the single configured public callback, not a customer
   supplied value.
5. On browser return, the frontend requests order status from Hich. No
   query parameter, fragment, redirect or success page can authorize a
   payment transition.

Do not pass extra customer fields, card data, Hich session cookie or CSRF
token to PayHere. PayHere-required billing contact fields may contain
personal data; use the approved minimized snapshot and do not include it in
logs or payment metadata unless a provider field is required and reviewed.

## Notification verification boundary and known limitation

Parse only `POST application/x-www-form-urlencoded`, enforce a small body
limit before parsing, reject duplicate required fields, malformed encoding,
ambiguous values and unexpected canonical forms. Use the exact received field
strings in the checksum computation; do not reformat the amount before
verifying. Compare expected/supplied checksum in constant time and accept only
the documented uppercase hexadecimal form after provider-specific validation.

Then verify:

1. configured merchant ID and exactly one provider/environment/credential
   binding; sandbox and live never share order IDs or credentials;
2. provider order ID maps to an existing, non-expired attempt and immutable
   order; company/account authority comes from Hich's current database;
3. notification currency and amount exactly equal the stored order/attempt;
4. the callback payment ID is corroborated by the PayHere Retrieval API for
   that unique order ID, if that capability is available, and returned
   payment ID, amount, currency and `RECEIVED` status match;
5. unique constraints and transaction locks ensure a single application,
   while duplicate payment IDs and out-of-order states remain visible;
6. verified successful outcomes are reconciled before entitlement, audit and
   outbox commit.

PayHere documents a shared-secret MD5 checksum, **not** a modern
cryptographic MAC, HMAC, signed raw request body or freshness nonce. Its
formula omits payment ID and other callback fields. Constant-time comparison,
TLS, strict parsing, merchant/environment binding, unique order references,
retrieval reconciliation, durable inbox deduplication, low privilege and
monitoring are compensating controls, not cryptographic equivalence.

| Callback `status_code` | Normalized handling |
| --- | --- |
| `2` | Candidate success only. Verify checksum and all bindings, then corroborate the exact payment ID/order/amount/currency and successful retrieval record before applying a capture. |
| `0` | Pending; retain attempt as pending and reconcile later. No capture or entitlement. |
| `-1` | Canceled outcome; preserve callback evidence and close only when consistent with current attempt/provider lookup. No entitlement. |
| `-2` | Failed outcome; preserve evidence and close only when consistent. No entitlement. |
| `-3` | Dispute/chargeback signal; create or update an investigation case from corroborated provider evidence. Do not overwrite or delete the original capture. |
| Any other value | Reject or quarantine as an unknown provider state; never map to success. |

The reviewed Checkout API page does not specify a signed timestamp, provider
event ID, callback IP allowlist or retry/ack contract. Do not invent these.
Use Hich's receive time only as an internal timestamp; do not call it provider
event time. Treat an unmatched/late success as a recorded financial exception
for reconciliation, never discard it and never infer company entitlement from
it alone.

### Blocking compatibility conflict

Existing canonical `SEC-BUSINESS-002` requires webhook signatures over
original bytes. PayHere's documented `md5sig` does not satisfy this wording.
Do not silently alter that canonical requirement or state that MD5 is an
equivalent signature. The security owner must either approve a narrowly
documented provider-specific amendment/exception and residual-risk acceptance,
or select a provider contract that meets the requirement. Until that decision,
PayHere production callback integration is blocked.

The global response policy currently emits `Referrer-Policy: no-referrer`;
PayHere Checkout docs warn its registered-domain request may need Referer.
Do not relax policy globally. Security/frontend owners must verify a
checkout-only origin-only referrer approach against both browser behavior and
PayHere domain checks, without path/query leakage. If this cannot be proven,
PayHere checkout remains blocked under the existing browser privacy policy.

## Retrieval, reconciliation and refund capability

Use the documented order-ID lookup for exceptional/unknown outcomes and
scheduled reconciliation of known local attempts, respecting provider rate
limits and allowlisting. The retrieval API returns only successful payments
for an order; no bulk date-range ledger endpoint was verified here. Reconcile
from bounded known order IDs and operator-approved portal exports until
additional official capability is confirmed.

PayHere Merchant API credentials are separate restricted secrets from the
Checkout Merchant Secret. Keep OAuth client secret/access token in server
secret configuration; never put them in React, logs or database payloads.
Token acquisition and provider calls use fixed official HTTPS URLs, no
arbitrary URL and bounded response sizes/timeouts. Live endpoint access needs
account/domain/IP approval and is unverified.

Do not automatically retry a refund after a timeout because the docs do not
establish provider-side idempotency. Record `UNKNOWN`, retrieve/reconcile
provider status, then permit a new attempt only after the outcome is known.
An HTTP response or `REFUND REQUESTED` is not the same as a completed customer
refund. Track requested/processing/refunded states separately. Non-card manual
refunds, partial refunds, refund fees and entitlement effects require owner
approval and provider confirmation.

## Contract and release verification still required

- Confirm merchant eligibility, exact account requirements, domain approval,
  accepted currencies/amount limits, supported payment methods, refund and
  retrieval API permissions, IP allowlisting, callback retries and callback
  response semantics directly with PayHere.
- Obtain official sandbox registration and test hosted checkout, server
  notification, duplicate/delay/order behavior, lookup, refunds and returned
  statuses on a publicly reachable TLS callback. Current owner reports say
  sandbox access is unavailable; no communication has been tested.
- Verify the site's CSP/form-action, `Referrer-Policy`, callback Host,
  provider origin, browser return and exact CSRF exception.
- Record official-document revision/date and account-specific evidence at
  implementation; documentation may change.

No PayHere integration, sandbox test, live merchant approval or actual
provider communication is claimed by this design.

# Billing API contracts

Status: order, simulator attempts and Stage 04B sandbox hosted checkout/
callback receipt routes are implemented; see the [canonical Stage 04B handoff](phase06-stage04b-payhere-checkout-callback.md).
Existing Spring Security uses `/api/v1`, native Redis-backed sessions,
default CSRF protection, exact Host validation and a default-deny route chain.
All responses are DTOs, `Cache-Control: no-store`, and use the established
generic error envelope with correlation ID. Valid PayHere receipts remain
unresolved until independent Stage 04C retrieval. Existing owner-bound status
responses can report PAYMENT_VERIFIED or PAYMENT_REVIEW. No entitlement or tenant
is granted; retrieval is an internal worker, with no new public authority route.

## Stage 05 subscription APIs

POST/GET /api/v1/billing/orders/{orderId}/subscription allocate idempotently by
verified order identity and read the owned period. Existing company purchase/read
permissions, Host/Origin/session/MFA and CSRF controls apply. POST accepts no paid,
readiness, validity or limit fields. The safe response is
{id,product,planVersionId,state,validFrom,validUntil}; missing owned periods return
404, unverified/unsupported allocation conflicts return 409. Pending first periods
have null dates. Provisioning claim/readiness functions are internal privileged
contracts and have no public HTTP route. See the
[Stage 05 handoff](phase06-stage05-subscriptions-entitlements.md).

## Customer/company billing APIs

Company routes require a current `COMPANY_SESSION`, same approved company
hostname, CSRF token on mutations, exact Origin, and an explicit current
company billing permission. The service derives the account/company from the
session and separately rechecks requested company ownership; a path UUID is
never authorization.

| Method / route | Request and response | Permission, idempotency and audit |
| --- | --- | --- |
| `GET /api/v1/catalog/products` and `/products/{code}/plans` | Existing public catalogue response; published versions only. | Public read; availability is not purchase eligibility; no billing effect. |
| `POST /api/v1/billing/orders` | JSON: `{companyId,planVersionId}`. `Idempotency-Key` required. Response `201 {id,companyId,planVersionId,productCode,planCode,planName,amount,currency,subscriptionTermSeconds,state,version,createdAt,expiresAt}`. | `company.billing.purchase`; authenticated company must match request, and owner membership must be active. Published/provisionable plan and configured test limit are authoritative. Client cannot send price/paid/entitlement fields. |
| `POST /api/v1/billing/orders/{orderId}/cancel` | JSON: `{expectedVersion}` and `Idempotency-Key`. Response returns the current order DTO. | `company.billing.cancel`; stale version, expired state and any unresolved payment attempt are rejected. No paid/refund state can be changed. |
| `POST /api/v1/billing/orders/{orderId}/payment-attempts` | No body. `Idempotency-Key` required. Response `201 {id,orderId,attemptNumber,provider,state,amount,currency,version,createdAt,expiresAt}`. | `company.billing.purchase`; reserves one simulator attempt and records its outcome. Provider references are not exposed. An unresolved attempt blocks another attempt. The simulator requires explicit dev/test configuration. |
| `POST /api/v1/billing/orders/{orderId}/checkout` | Contact-only JSON plus Idempotency-Key; 201 returns attempt DTO, fixed SANDBOX action, POST and 16 required public fields. No secret/card fields. | Current purchase permission, CSRF, exact Origin/company/order ownership; server derives terms and reference. Reuse is refused after uncertainty or attempt expiry. |
| `GET /api/v1/billing/orders/{orderId}/payment-attempts/{attemptId}` | Current attempt status DTO. | `company.billing.read`; attempt and order ownership checked against the current session. |
| `GET /api/v1/billing/orders/{orderId}` | Safe status DTO: order/attempt state, amount/currency, plan snapshot labels, times, next action. | `company.billing.read` or account's own `account.billing.orders.read`; ownership on every query. Never expose callback payload, merchant config or unrelated company. |
| `GET /api/v1/billing/companies/{companyId}/orders` | Bounded page, default 20/max 100, 1-based page. | `company.billing.read`; authenticated company must match path and object ownership is enforced. |

The Stage 03 implementation has no provider return/cancel URL, browser
checkout form or simulator HTTP endpoint. The future provider return/cancel URLs point to a fixed approved frontend route.
They accept no state-changing status parameter. The frontend calls the
authenticated order-status endpoint to display current server state. No
`POST .../mark-paid` endpoint exists.

## Provider notification boundary

| Method / route | Input and output | Required security boundary |
| --- | --- | --- |
| `POST /api/v1/billing/provider-notifications/payhere` | `application/x-www-form-urlencoded`, bounded to 16 KiB, UTF-8/ASCII-safe values. Required documented fields include `merchant_id`, `order_id`, `payment_id`, `payhere_amount`, `payhere_currency`, `status_code`, `md5sig`; only exact documented optional fields are parsed. Empty 200 after durable receipt commit; actual provider retry/ack compatibility remains an external gate. | No customer session and no CORS. Exempt CSRF only for this exact POST route. Strict duplicate-field/malformed-encoding handling, route-specific body cap, Host/merchant/environment binding, bounded source quota, durable inbox insert before acknowledgment. Never trust IP alone. Do not persist or log the full callback or optional card fields. |

PayHere documentation specifies URL-encoded POST notifications, but does not
document callback retry/ack status semantics in the reviewed page. Proposed
behavior is: commit a bounded inbox record, then acknowledge durable
acceptance; duplicates that map to an already durable record also acknowledge.
Transient database failure returns a retryable failure only after verifying
PayHere's actual retry contract. Malformed/permanently invalid messages are
rejected and audited without changing financial state. Provider retry behavior
must be confirmed in sandbox/with PayHere before deploying this response
policy.

The existing global JSON mutation bound does not bound form bodies. Implement
the proposed limit at the exact callback parser and edge/proxy. Avoid changing
global CSRF, CORS or `no-referrer` settings.

## Platform billing administration APIs

These are protected by a current hardware-attested platform session on the
approved admin origin plus exact platform permission. They remain unavailable
until platform billing role mappings and platform-scoped step-up/approval are
reviewed and implemented.

| Method / route | Request / response | Permission and controls |
| --- | --- | --- |
| `GET /api/v1/platform/billing/orders` | Bounded filters `q,status,companyId,from,to,cursor,size`; safe summary page and total/cursor. | `platform.billing.orders.read`; no tenant data; audit reads/exports. |
| `GET /api/v1/platform/billing/reconciliation/cases` | Bounded status/provider/date/assigned filters and page. | `platform.billing.reconcile.read`; redacted provider evidence. |
| `POST /api/v1/platform/billing/reconciliation/runs` | `{provider,environment,orderIds?,from,to,expectedVersion?}` with bounded explicit scope and `Idempotency-Key`; returns run ID/state. | `platform.billing.reconcile`; no arbitrary URL; audit; provider API rate limiter. |
| `POST /api/v1/platform/billing/refunds` | `{paymentId,amount,currency,reasonCode,expectedVersion,stepUpId}` plus idempotency header; returns request ID and `REQUESTED`. | `platform.billing.refund.request`; validate captured balance and permission; step-up binds payment, amount, currency, company, reason and expected state. |
| `POST /api/v1/platform/billing/refunds/{refundId}/approve` | `{expectedVersion,stepUpId,dualApprovalId}`; returns `APPROVED` only when distinct authorized approver succeeds. | `platform.billing.refund.approve`; requester != approver; exact-operation approval and current grants rechecked at execution. |
| `POST /api/v1/platform/billing/refunds/{refundId}/execute` | `{expectedVersion,approvalId}` plus idempotency header; returns `SUBMITTED`, `UNKNOWN` or provider-confirmed state. | `platform.billing.refund.execute`; requester/approver separation; call provider outside DB transaction; no blind retry on unknown result. |
| `POST /api/v1/platform/billing/reconciliation/cases/{caseId}/resolve` | `{expectedVersion,resolutionCode,notesReference,stepUpId,approvalId?}`; bounded enumerated resolution, not arbitrary money editing. | `platform.billing.reconcile.resolve`; sensitive resolutions require operation-bound step-up/independent approval per approved threshold policy. |

No endpoint exposes merchant secrets, entire provider payloads, unmasked
payment-card data, arbitrary provider URLs, or direct tenant schema access.

## Common transport, validation and error contract

- Mutating customer requests use JSON DTOs, CSRF, exact Origin and `Idempotency-Key`.
- Provider notification alone uses form encoding and its exact CSRF exception.
- `400` malformed/duplicate field/invalid DTO; `401` no valid session;
  `403` permission/CSRF/Host/Origin; `404` inaccessible object under
  non-enumerating policy; `409` stale version, duplicate conflicting key or
  invalid transition; `413` body too large; `429` quota; `503` required
  PostgreSQL/Redis/provider state unavailable; `500` generic correlated
  failure. External provider uncertainty returns a non-success pending/
  `UNKNOWN` state, never a success-shaped fallback.
- Every list is cursor/page bounded (default 20, maximum 100 as a proposed
  common limit); exact filters and sort fields are allowlisted.
- Existing API quotas are 300 per server-observed source and 120 per current
  company/account per 60 seconds. Callback and outbound provider quotas need
  route-specific reviewed limits; do not trust unvalidated forwarded IP.
  PayHere Merchant API's own documented limit is 20 requests per 10 seconds.
- Every financial mutation includes correlation, durable idempotency,
  expected state/version, transactional audit and notification/outbox where
  applicable. PII and provider references are minimized in logs.

See [permission matrix](billing-permission-matrix.md) for the full authority
model and [provider integration](payment-provider-integration.md) for the
specific PayHere wire contract.

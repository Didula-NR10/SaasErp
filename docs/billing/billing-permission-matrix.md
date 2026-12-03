# Billing permission matrix

Status: proposed explicit permissions, not granted to existing role names.
Current platform/company permissions remain authoritative; new permission
records and routes require additive migration and application enforcement.
Default is deny.

## Permission definitions

| Permission | Scope | Allowed operation | Sensitive step-up / second control |
| --- | --- | --- | --- |
| `company.billing.read` | One company | List/read own orders, verified payment summaries, subscription and invoices. | Sensitive export is audited; bounded pagination. |
| `company.billing.purchase` | One company | Create an order from an eligible published plan and initiate hosted checkout. | Current owner/delegate grant, active membership/company and fresh CSRF; no platform privilege. |
| `account.billing.orders.read` | One authenticated account | Read own order and payment status without broader company access. | Object ownership; no administrative fields. |
| `platform.billing.orders.read` | Platform-wide, read only | Search/filter bounded orders, verified transactions and sanitized evidence. | Hardware-attested platform session; audit sensitive search/export. |
| `platform.billing.reconcile.read` | Platform-wide | View reconciliation runs and cases, redacted provider evidence. | Current platform session and audit. |
| `platform.billing.reconcile` | Platform-wide | Start bounded lookup/reconciliation and add evidence; cannot edit money. | Operation-bound step-up for sensitive/replay operations. |
| `platform.billing.reconcile.resolve` | Platform-wide | Resolve enumerated case with evidence reference and resolution code. | Step-up; dual approval for a resolution that can change entitlement/refund status, subject to owner-approved thresholds. |
| `platform.billing.refund.request` | Platform-wide | Request refund against verified captured transaction within remaining balance. | Fresh operation-bound step-up; requester identity and reason. |
| `platform.billing.refund.approve` | Platform-wide | Approve or reject a pending refund request. | Must differ from requester; fresh step-up; same exact transaction/amount/currency/reason/version. |
| `platform.billing.refund.execute` | Platform-wide | Submit an approved refund to fixed provider adapter and record result. | Prefer independent executor from requester/approver; current authorization rechecked immediately before send; exact approval bound to payload. |
| `platform.billing.policy.manage` | Platform-wide | Change approved non-financial billing policy, such as a future cap or operation threshold. | WebAuthn step-up, change reason, before/after audit and configured dual control for global/high-impact setting. No merchant secrets in policy API. |
| `platform.billing.audit.read` | Platform-wide | Read immutable financial/security audit. | Auditor role, redacted output, access audit. |
| `platform.billing.provider.configure` | Platform-wide configuration authority | Reference selected environment/secret handle and allowlisted endpoint config. | Break-glass/separate configuration role, independent approval, step-up, secret-manager access and rotation audit. No secret value in application DTO or audit. |

These are capabilities, not implied current roles. Suggested role mapping
(`billing_viewer`, `billing_operator`, `billing_refund_requester`,
`billing_refund_approver`, `billing_executor`, `billing_policy_admin`,
`security_auditor`) is a proposal only. The owner must assign named personnel,
separation-of-duty rules, thresholds, access reviews and incident revocation
before enabling operations.

## Phase 06 Stage 02 implementation

Platform V29 grants `company.billing.read`, `company.billing.purchase`,
and `company.billing.cancel` only to the `OWNER` company role. It does not
grant billing authority to `ADMIN`, `MANAGER`, `CASHIER`, or `EMPLOYEE`.
Later role mappings require separate owner approval and migration changes.

## Authority matrix

| Actor | Public catalog | Company purchase/read | Platform-wide payment data | Reconcile | Request refund | Approve refund | Execute refund | Provider/policy config |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Anonymous visitor | Published public catalog only | No | No | No | No | No | No | No |
| Customer account, no authorized company | Published public catalog only | Own account order status only if expressly granted | No | No | No | No | No | No |
| Active company owner/delegate | Published public catalog | Yes, for current authorized company only | No | No | No | No | No | No |
| Company employee without billing grant | Published public catalog | No | No | No | No | No | No | No |
| Platform billing viewer | As public | No company purchase | Read-only, filtered | Read-only | No | No | No | No |
| Platform billing operator | As public | No company purchase | Bounded data | Yes, assigned scope | No unless separate grant | No | No | No |
| Refund requester | As public | No company purchase | Minimum necessary | As separately granted | Yes | No | No | No |
| Independent approver | As public | No company purchase | Minimum necessary | As separately granted | No | Yes, not own request | No | No |
| Refund executor | As public | No company purchase | Minimum necessary | As separately granted | No | No | Only approved request | No |
| Policy/config admin | As public | No | Minimum necessary | No by default | No | No | No | Explicitly scoped; separate secret-manager authority |
| Auditor | As public | No | Read-only redacted | Read-only | No | No | No | No |
| PayHere callback | None | None | No account access | No | No | No | No | May insert a bounded inbox record only |
| Background worker | None | None | Minimum required rows | Only assigned jobs | No | No | Only previously approved job | No direct policy authority |

## Enforcement rules

- Company access is checked from a current server session, active membership,
  and explicit permission on each request. Company UUID in a path or request
  body is never sufficient. Do not accept client role names.
- Platform-wide permissions require a current `PlatformSessionPrincipal` on
  the exact admin host, recent verified WebAuthn step-up for sensitive
  mutation, current permission version, and audit. A company session cannot
  be promoted into a platform session.
- The notification has no user identity; it cannot execute customer or
  platform APIs. It only creates an inbox item; a separate worker validates
  it against immutable server data.
- Refund request, approval and execution use different authorized principals
  where applicable. Requester != approver, and the executor should be a third
  actor for high-value refunds. Thresholds and whether a second approval is
  mandatory for every refund remain an owner decision; until set, safest
  default is no production refunds.
- Step-up authorization binds operation, order/payment, company, exact
  amount/currency, reason, expected aggregate version and a short expiry.
  Recheck permission, account state, approval and version immediately before
  mutation/provider send. A reusable "recent login" is not sufficient.
- Administrative search has pagination/filters and a bounded query plan;
  no broad unbounded CSV export, cross-tenant read or secret disclosure.
- Policy and permission changes are prospective, versioned, audited and
  delivered through the existing platform authorization contract. Permission
  revocation takes effect on the next authoritative check and invalidates
  pending step-up approvals as required by their operation binding.

## Audit fields

Record actor account/platform session, permission and scope, action, target
IDs, request/correlation ID, reason code, operation digest, expected and
resulting versions, step-up/approval references, outcome, trusted time and
provider/environment references where needed. Never include secret values,
raw notification bodies, access tokens, card data, full billing-contact PII
or arbitrary operator notes in audit. For read/export events, capture filters
and result count without copying financial PII.

## Stage 06 implementation status

The nine Stage 06 platform billing permission codes are installed without
role/user grants. Legacy V5 `platform.billing.read/manage` grants remain historical
and do not authorize any Stage 06 route; each new function requires its exact
Stage 06 permission.
`platform.billing.subscriptions.read` is separate from order reads. Existing
company sessions cannot access `/api/v1/platform/billing/**`. Approved two-person
policy: requester cannot approve or execute; approver may execute only with
explicit execution permission and fresh operation-bound step-up. Every refund
requires independent approval; no amount-based waiver exists. Commercial caps
are not invented, and real execution remains blocked. Role assignments remain a
reviewed operational action rather than a migration side effect.

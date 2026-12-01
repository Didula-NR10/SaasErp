# Platform API contracts

Status: proposed contracts; customer registration still uses the existing
authentication route. Platform customer-administration and policy routes are
not implemented; Stage 05 company membership routes are partially implemented.
Prefix
is `/api/v1`. Use JSON DTOs, consistent error envelopes, native server-side
sessions, CSRF for state changes, exact configured Origin/Host, `Cache-Control:
no-store` for sensitive responses, and server-side authorization on every
request and target object. All platform-admin routes are restricted to
`admin.hich.com` and a current hardware-attested platform session. Company
sessions never authorize these routes.

Common error shape: `{ "code": "<stable-code>", "message": "Request could not be completed", "correlationId": "<id>" }`.
Do not reveal account existence, internal SQL, token state, security evidence
or secrets. Use RFC-style validation fields only when safe.

## Account registration and approval

| Method and route | Authority / request | Success and key behavior |
| --- | --- | --- |
| `POST /api/v1/auth/register` | Anonymous, exact company/public identity origin as configured; form contract retained or reviewed DTO; `{email,password}`. | `202 Accepted` generic result for valid new/duplicate identities. Enforce existing password screening/rate limits. Read policy from the PostgreSQL writer; policy unavailable is `503` and no account is created. Always start unverified. No membership/session. |
| `POST /api/v1/auth/email-verification/complete` | Anonymous purpose-bound token submission. | `204` on consumed valid token; state becomes `PENDING_ADMIN_APPROVAL` or `ACTIVE` only by immutable registration snapshot and remaining security rules. Invalid/expired/replayed token gets generic failure. |
| `GET /api/v1/platform/customers` | `platform.accounts.read`; query `q,status,emailVerified,createdFrom,createdTo,cursor/page,size,sort`. | `200` paginated `CustomerSummary[]` plus count metadata; bounded page size; only approved sortable/filterable fields; no password/session/token fields. |
| `GET /api/v1/platform/customers/{accountId}` | `platform.accounts.read`; UUID path. | `200 CustomerDetail` with profile, lifecycle, verified timestamp, registration policy version/snapshot, security posture summary and company membership summaries authorized for platform view. `404` for inaccessible/unknown per enumeration policy. |
| `GET /api/v1/platform/customer-registrations/pending` | `platform.accounts.read`; filter/search and bounded pagination. | `200` with verified accounts currently `PENDING_ADMIN_APPROVAL`, pending count and pagination. Count and page use consistent snapshot; no unbounded export. |
| `POST /api/v1/platform/customer-registrations/{accountId}/approve` | `platform.accounts.approve`; body `{expectedVersion,idempotencyKey}`; fresh platform session, step-up policy evaluated by the server. | `200 {accountId,status:"ACTIVE",version,decisionId}`. Only verified pending state; transactional state/audit/outbox. `409` stale or invalid transition; repeated same idempotency key returns same outcome. |
| `POST /api/v1/platform/customer-registrations/{accountId}/reject` | `platform.accounts.reject`; body `{expectedVersion,idempotencyKey,reasonCode}`. | `200 {accountId,status:"REJECTED",decisionId}`. Reason from allowlist; no arbitrary sensitive text. Same locking, audit and outbox contract; generic external notification. |
| `POST /api/v1/platform/customer-registrations/bulk-approve` | `platform.accounts.approve.bulk`; `{accountIds:[UUID],expectedVersions:{...},idempotencyKey,stepUpAuthorizationId,dualApprovalId}`. Bound list (proposed maximum 50); fresh operation-bound platform step-up and independent approver. | `200 {decisionId,approved:[UUID...]}` only on all-or-none success. Duplicates/oversized list `400`; stale item `409`; all target states rechecked and locked in sorted order. No filter-based “approve all”. |

Account list responses never include password hashes, token data, recovery
secrets, authentication secrets, cookie/session IDs, internal storage
credentials, raw attestation evidence, or full audit payloads.

## Registration policy

| Method and route | Authority / request | Success and key behavior |
| --- | --- | --- |
| `GET /api/v1/platform/registration-policy` | `platform.registration.policy.read`. | Proposed only: `200 {manualApprovalRequired,version,updatedAt,updatedBy}`. The protected database read function exists; no HTTP route is exposed. |
| `PUT /api/v1/platform/registration-policy` | `platform.registration.policy.manage`; `{manualApprovalRequired,expectedVersion,idempotencyKey,stepUpAuthorizationId,dualApprovalId?}`. | Proposed only. No policy mutation function or HTTP route is granted until fresh platform-scoped step-up and session provisioning can be enforced. |

The independent second approval on policy changes is recommended and required
if adopted by the approved permission/operations policy; it is not represented
as an existing Phase 04 platform capability. Platform-specific step-up and
dual-approval endpoints must be implemented before these requests are exposed.

The Hich administration portal must provide a permission-gated registration
policy settings view backed by these APIs. It reads the current value/version
from the server, presents an explicit enable/disable confirmation, obtains the
required step-up, submits the expected version, and displays the committed
result. It must not treat a local toggle, browser cache, optimistic UI state or
application configuration as authoritative. A successful database commit
changes the decision for subsequent registrations without application
redeployment or restart; already-created registrations retain their snapshots.

## Company and commercial catalogue contracts

| Method and route | Authority / request | Success and controls |
| --- | --- | --- |
| `GET /api/v1/platform/companies` | `platform.companies.read`; bounded search/status/subdomain/product filters and pagination. | `200 CompanySummary[]`; company administrative, subscription and provisioning states are distinct. |
| `GET /api/v1/platform/companies/{companyId}` | `platform.companies.read`. | `200 CompanyDetail`; no tenant ERP rows or secrets. |
| `POST /api/v1/platform/companies` | `platform.companies.manage`; allowlisted business/profile fields, owner account ID, requested product, subdomain. | `201`; validate account eligibility, normalized label and supported product; reserve label atomically; does not provision ERP or grant entitlement. Idempotency required. |
| `PATCH /api/v1/platform/companies/{companyId}/status` | `platform.companies.manage`; `{expectedVersion,status,reasonCode,idempotencyKey}`. | `200`; distinct status machine; sensitive suspension/reactivation may require step-up and dual approval. |
| `GET /api/v1/catalog/products[/{code}]` | Public read DTO; bounded page. | `200`; only available products, availability is not entitlement. |
| `GET /api/v1/catalog/products/{code}/plans` | Public read DTO; bounded page. | `200`; published versions only; drafts and unconfigured plan families are excluded. |
| `GET /api/v1/catalog/products/{code}/plans/comparison` | Same public published-plan projection. | `200`; no payment or entitlement side effects. |
| `GET /api/v1/platform/catalog/products` and `GET /api/v1/platform/catalog/plans` | `platform.catalog.read`; bounded page and optional product filter. | `200`; includes admin-only availability, drafts and version/revision metadata; requires a current platform session. |
| `PATCH /api/v1/platform/catalog/products/{productId}` | `platform.catalog.manage`; `{expectedVersion,displayName,description,displayOrder}`. | `200`; metadata only; availability and provisioning support are not client-writable. |
| `POST /api/v1/platform/catalog/plans/{planId}/versions` | `platform.catalog.manage`; `{expectedLatestVersion}` and `Idempotency-Key`. | `201`; creates an unconfigured `DRAFT` version; idempotent and optimistic-concurrency checked. |
| `PATCH /api/v1/platform/catalog/plans/versions/{versionId}` | `platform.catalog.manage`; expected revision, exact minor-unit price/currency, period, limits, support tier and typed feature allocations. | `200`; draft only; no float values; unset differs from explicit unlimited. |
| `POST /api/v1/platform/catalog/plans/versions/{versionId}/publish` or `/retire` | `platform.catalog.publish`, current platform session and platform-scoped fresh step-up. | Currently fails closed with `503` because platform-scoped step-up is not implemented. Published terms are immutable; purchase/payment/entitlement remains Phase 06. |

## Platform, membership, dashboard and audit

| Method and route | Authority / request | Success and controls |
| --- | --- | --- |
| `GET /api/v1/company/members` | Current company session with `company.members.read`; optional `search,status,role,page,size`. | Implemented: bounded page (maximum 100), email search and status/role filters; response includes company membership-state counts. |
| `GET /api/v1/company/invitations` | Current company session with `company.members.read`; optional `search,page,size`. | Implemented: pending invitations only, bounded page and counts. |
| `POST /api/v1/company/invitations` | `company.members.invite`, JSON `{email}`, `Idempotency-Key`. | Implemented: queues a fixed `EMPLOYEE` invitation with a 24-hour expiry and encrypted outbox delivery; raw token is never returned. |
| `DELETE /api/v1/company/invitations/{invitationId}` | `company.members.invite`. | Implemented: company-bound pending invitation revoke and audit; no cross-company lookup. |
| `POST /api/v1/company/invitations/accept` | Anonymous request with CSRF; JSON `{email,password,token}`. | Implemented: password + invitation token + active verified account; when MFA is required, membership remains `PENDING_ENROLLMENT` with no session/permissions until existing MFA enrollment completes. |
| `POST /api/v1/company/members/{accountId}/transitions/step-up` and `/step-up/{stepUpId}/verify` | Current company permission for the operation; operation-bound WebAuthn step-up. | Implemented for suspend/reactivate/remove. |
| `POST /api/v1/company/members/{accountId}/transitions` | `{operation,expectedStatus,stepUpId}`, `Idempotency-Key`. | Implemented: creates existing independent dual-approval request. |
| `POST /api/v1/company/members/{accountId}/transitions/approvals/{approvalId}/approve` | A distinct current authorized company actor, exact operation and approver step-up. | Implemented: approves the operation; target cannot be requester or approver. |
| `POST /api/v1/company/members/{accountId}/transitions/approvals/{approvalId}/apply` | Requester and approved operation. | Implemented: transactionally rechecks status, owner invariant, digest and approval; audit/outbox and membership version fence are atomic. |
| `/api/v1/company/members/{accountId}/role-change...` | `company.roles.manage`, exact role change and existing WebAuthn/dual-approval flow. | Implemented adapters reuse `CompanyRoleAssignmentService`; no alternate authorization path. |
| Company ownership transfer | Not exposed. | Deferred until target acceptance and independent approval can be bound to one atomic operation. |
| `GET /api/v1/platform/administrators` | `platform.admins.read`; filter and pagination. | `200` safe administrator summaries. |
| `POST /api/v1/platform/administrators/invitations` | `platform.admins.invite`; `{email,roleCode,idempotencyKey}`. | `202`; purpose-bound, expiring invitation; hardware enrollment required before admin access. |
| `PATCH /api/v1/platform/administrators/{accountId}/roles` | `platform.admins.roles.manage`; `{expectedVersion,roles,stepUpAuthorizationId,dualApprovalId}`. | `200`; exact allowlist, independent approval, cannot remove final required super-admin without recovery procedure. |
| `POST /api/v1/platform/administrators/{accountId}/sessions/revoke` | `platform.admins.sessions.revoke`; `{reasonCode,idempotencyKey}`. | `204`; durable revocation and audit before success; no raw session identifier accepted from a customer. |
| `GET /api/v1/platform/companies/{companyId}/memberships` | `platform.companies.read` for platform directory metadata, or company-scoped permission at company origin for actual membership management. | Separate platform and company contracts; platform role does not imply tenant membership authority. |
| `GET /api/v1/platform/dashboard` | `platform.dashboard.read`; bounded `from/to` and timezone. | `200` metrics with `available`/source timestamps. Revenue/subscription metrics require Phase 06; active ERP/provisioning metrics require Phase 07; unavailable is not zero. |
| `GET /api/v1/platform/audit-events` | `platform.audit.read`; bounded cursor/time/action/actor/target filters. | `200` redacted paginated audit DTO; immutable data, access itself audited; no secrets or unbounded exports. |
| `GET/POST /api/v1/platform/support/tickets` | Read: `platform.support.read` scoped to assigned/permitted cases; create/customer view uses ownership. | Customer sees own tickets only; replies append-only; no impersonation or direct tenant database access. |
| `POST /api/v1/support/tickets` | Authenticated customer; bounded subject/category/description/priority. | Creates an account-owned ticket; optional company metadata is derived from the authenticated context. |
| `POST /api/v1/support/tickets/{ticketId}/replies` | Authenticated ticket owner. | Appends a customer-visible reply only; internal notes are excluded. |
| `POST /api/v1/platform/support/tickets/{ticketId}/status` | `platform.support.manage`; expected version and step-up ID. | Validated lifecycle transition only. |
| `POST /api/v1/platform/support/tickets/{ticketId}/assign` | `platform.support.manage`; expected version and eligible support account. | Reassigns only to an account holding support management authority. |
| `GET /api/v1/platform/notifications/status` | `platform.notification.read`. | Returns queue and permanent-failure counts without provider secrets. |
| `POST /api/v1/platform/notifications/process` | `platform.notification.manage`. | Processes at most one queued item per call using the unavailable/provider adapter. |
| `GET /api/v1/announcements` | Public. | Returns only published, unexpired, `ALL_CUSTOMERS` announcements. |
| `POST /api/v1/platform/announcements` | `platform.announcements.manage`. | Creates a draft plain-text announcement. |
| `POST /api/v1/platform/announcements/{id}/publish` | `platform.announcements.publish`; expected version. | Publishes a draft with optional expiration. |

## Status, idempotency and concurrency rules

Use `400` invalid DTO/filter; `401` no valid session; `403` permission,
step-up, CSRF, origin or host failure; `404` non-disclosing inaccessible object;
`409` state/version/idempotency conflict; `429` quota; `503` required
PostgreSQL/Redis/provider unavailable; `500` generic correlated unexpected
failure. Do not turn infrastructure failures into successful-looking empty
lists or policy defaults.

Every mutating administrative API requires a correlation ID, idempotency for
retryable effects, expected state/version, canonical operation-bound step-up
where required, and transactionally coupled audit. External notification
delivery uses the outbox and is retried independently; the API does not claim
email delivery at enqueue time.

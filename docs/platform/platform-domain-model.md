# Platform domain model

Status: proposed Phase 05 model; lifecycle/policy foundations, partial Stage 04
catalogue and partial Stage 05 membership workflows are implemented, while
administrator session provisioning, platform-scoped step-up and ownership
transfer remain incomplete. Preserve existing `platform.accounts`,
authentication/session records, role/permission data, security notifications
and audit event structures. Domain objects do not depend on Spring, JDBC, JPA
or API DTOs.

## Identity and customer lifecycle

`CustomerAccount` is the existing platform account identity (UUID and
normalized unique email), extended with an explicit lifecycle state,
`emailVerifiedAt`, security version and registration provenance. Password
credentials and MFA secrets remain inside the Phase 04 identity/security
boundary and are never exposed in this model's API response.

States proposed for lifecycle behavior:

- `PENDING_EMAIL`: registered, not yet verified; cannot authenticate or own a
  company.
- `PENDING_ADMIN_APPROVAL`: email verified and policy snapshot requires a
  platform decision; cannot authenticate or own a company.
- `ACTIVE`: email verified; allowed to use customer self-service subject to
  the rest of Phase 04 security and explicit resource permissions.
- `REJECTED`: administrative rejection; no authentication; terminal absent a
  separately approved appeal/re-registration workflow.
- `SUSPENDED`: temporary administrative/security restriction; no sessions or
  company authority.
- `CLOSED`: customer account closed subject to approved retention/legal
  handling; no authentication.

The historical database states were `PENDING`, `ACTIVE`, and `DISABLED`.
Platform migration V11 maps `PENDING` to a restricted lifecycle state and
`DISABLED` to `SUSPENDED`; no pending or disabled account is activated.

`RegistrationDecisionSnapshot` captures the policy version and manual
approval boolean read atomically when a new registration is inserted. It is
immutable for that registration. A policy change affects only registrations
ordered after the change; it never activates, rejects, suspends or otherwise
rewrites existing accounts.

`RegistrationApproval` is a one-time platform decision over one
`PENDING_ADMIN_APPROVAL` account. It records actor, target, action, result,
time, correlation, expected account version and optional bounded reason code.
The security audit stream is authoritative evidence; this record or equivalent
append-only audit fields may be used for decision queryability, not as a second
authorization source.

`RegistrationPolicy` is a singleton platform setting: `manualApprovalRequired`
(default `true`), monotonically increasing version, changed timestamp and
actor. Policy reads are writer-authoritative and uncached. Missing, malformed,
stale/unavailable policy state means registration cannot proceed.

## Company and membership

`PlatformCompany` has UUID, normalized reserved subdomain label, public/legal
business profile, contact and billing-contact references, address/country,
currency/timezone, administrative status and timestamps. Do not copy ERP
inventory, sales, staff or customer-business records into `platform`.

`CompanyMembership` is the authoritative account/company relationship and
contains the role, MFA policy and lifecycle state. V15 replaces the legacy
`active` boolean with `PENDING_ENROLLMENT`, `ACTIVE`, `SUSPENDED` and `REMOVED`;
legacy false rows map to `SUSPENDED` so the migration never adds authority.
`OWNER` remains a company role on this row; no second ownership record can
contradict it. Last-owner protection remains transactional in role changes and
member transitions.

V15 invitations are company-bound, single-use, 24-hour employee invitations.
The target role is fixed to `EMPLOYEE`; a target must have an active,
email-verified account and prove its password along with the opaque token.
When the company's or account's MFA policy requires a factor, acceptance
creates only a `PENDING_ENROLLMENT` membership. That state grants no session or
company permissions. The existing restricted MFA enrollment flow activates
it only after factor enrollment; password-only access remains denied. Role
changes reuse existing operation-bound WebAuthn step-up and independent
dual-approval. Ownership transfer is not implemented because no atomic target
acceptance plus independent-approval workflow exists.

Subdomain reservation has a unique normalized label and a reservation state
(`RESERVED`, `ACTIVE`, `HELD`, `RELEASED`). Labels are ASCII lowercase DNS
labels, validated independently of schema identifiers. Routing resolves a
stored company UUID/hostname mapping; no client string maps to a PostgreSQL
schema. Release/reuse requires reviewed quarantine and anti-takeover policy.

## Product and plans

`ErpProduct` has stable internal UUID, immutable machine code, display
metadata, availability (`DRAFT`, `AVAILABLE`, `DISABLED`), order and version.
`Plan` groups a product's commercial plan family. `PlanVersion` is immutable
after publication and owns exact-decimal or integer-minor-unit amount,
currency, duration, feature/limit snapshot and lifecycle (`DRAFT`,
`PUBLISHED`, `RETIRED`). Features are entitlement data, not executable module
creation. Existing published purchase terms are not rewritten.

Platform V14 implements four stable product identities (`mobile_shop`,
`salon`, `bookshop`, `vehicle`) and Plus/Premium plan families as unconfigured
drafts. It stores price in integer minor units, ISO currency, duration,
employee/storage limits with explicit unlimited flags, support tier and
typed feature values. No prices, limits, support tiers or feature allocations
are seeded. Current product records explicitly deny provisioning support;
catalogue presence is not a claim that the vertical is implemented.

Subscription/payment state belongs to Phase 06 billing. Tenant provisioning,
schema state and ERP activation belong to Phase 07. Phase 05 catalog metadata
cannot itself confer paid entitlement or provision a vertical.

## Administration, notification and support

`PlatformAdministrator` is an existing account plus an active platform-scoped
role and a hardware-attested admin session; it is not a company membership.
Invitations, role changes, session revocation and recovery use the Phase 04
platform security boundary and proposed least-privilege permissions.

`NotificationOutboxEvent` represents a transactional request to send a
purpose-specific notification. Reuse the current security-notification
foundation; expand its kinds/adapter rather than creating a parallel event
system. A queued event is not evidence that an external provider delivered it.
Tokens remain hashed at rest and are not included in logs, audit records or
ordinary notification text.

`SupportTicket` is a minimal customer-owned platform record with status,
priority, assigned support identity and append-only replies. Support authority
does not imply tenant data access or impersonation.

## Key invariants

1. Account status, email verification, policy snapshot, MFA/security policy,
   membership and session authority are separate facts.
2. Account activation requires verified email and all current security
   requirements; manual approval is additionally required only when the
   immutable registration snapshot says so.
3. Company, entitlement and provisioning status are separate from customer
   account state.
4. Policy changes never mutate existing registrations/accounts.
5. Only current platform session plus explicit platform permission authorizes
   platform decisions.
6. Tenant IDs, subdomains, product codes, prices, roles and status fields from
   clients never establish authority.
7. All account security-state transitions invalidate old authority through
   current PostgreSQL state/security versions; no stale Redis allow cache.

# Platform domain model

Status: proposed Phase 05 model; not implemented. Preserve existing
`platform.accounts`, authentication/session records, role/permission data,
security notifications and audit event structures. Domain objects do not
depend on Spring, JDBC, JPA or API DTOs.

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

The existing database states are only `PENDING`, `ACTIVE`, and `DISABLED`.
Stage 03 must map `PENDING` to the new restricted lifecycle without granting
access, map `DISABLED` only through reviewed explicit semantics, and use an
additive migration. There is no assumption that historical verified/pending
records exist. A migration must not turn old pending records active.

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

`CompanyOwnership` and `CompanyMembership` explicitly relate account/company
identity and lifecycle/role. Initial owner membership follows account
eligibility, company authorization and security checks; account approval alone
does not create membership. Membership/invitation acceptance uses the existing
Phase 04 role/approval controls and increments the relevant security version.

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

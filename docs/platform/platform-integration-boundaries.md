# Platform integration boundaries

Status: proposed Phase 05 contracts around the existing modular monolith. No
new service, database, schema-per-customer database, GraphQL layer or
authentication service is introduced.

## Module ownership

| Capability | Owner and allowed integration | Explicit boundary |
| --- | --- | --- |
| Customer identity, verification, registration approval and account recovery | Existing `platform.identity`/planned `platform.account` domain and application use cases; use identity repository and token/security-notification ports. | No duplicate identity store. No API/controller or other module directly edits account rows. Registration policy is a platform-domain policy persisted in `platform`. |
| Platform authorization and admin lifecycle | Existing `platform.authorization` and `platform.identity` platform-session foundations; expose application ports for current permission, attested session, step-up and independent approvals. | Current foundation has no trusted attestation verifier or full session provisioning; until delivered, deny. Company authorization cannot satisfy platform permission. |
| Audit | Existing `platform.audit` application contract and append-only PostgreSQL writer. | Every security-sensitive state transition commits an event in the same transaction; separate independent preservation/retention is an operations requirement. |
| Notification | Existing security notification/outbox contract; add safe event kinds and delivery adapter behind an application port. | Enqueue is not delivery. Keep token generation, email rendering and provider credentials isolated; no secret in audit/logs. |
| Company, membership, invitations and subdomains | Planned `platform.company` module with explicit application contracts to identity and authorization; company business metadata remains platform-owned. | Never access another module's repositories; never turn subdomain into schema name; use Phase 04 membership and role-change security controls. |
| Product and plan catalogue | Planned `platform.catalog` with product/plan-version query and command contracts. | Catalog facts cannot activate billing entitlements or execute unsupported vertical code. |
| Billing and subscriptions | Phase 06 billing module consumes immutable plan-version IDs and later creates authoritative payment/subscription/entitlement records. | Phase 05 must not process payments, trust browser confirmation or assert live revenue/subscription metrics. |
| Tenant provisioning and ERP activation | Phase 07 provisioner receives explicit entitlement-eligible contract only after verified payment and eligibility. | No recursive unrestricted Flyway location, client schema selection, or ERP activation in Phase 05. |
| Tenant ERP data | Tenant schema and ERP modules in Phases 08–09. | Platform admin/support/catalog APIs do not query or expose inventory, sales, employees or tenant customers. No generic impersonation. |
| Frontend | React/Vite public site, customer portal and separate admin portal consume versioned REST DTOs. | Browser roles, localStorage, policy flags, payment and tenant identifiers are untrusted; backend validates every decision. |

## Registration policy and transaction boundary

The registration application use case obtains the authoritative policy and
persists the account, immutable snapshot and verification outbox event in one
PostgreSQL transaction. Implement the policy read and mutation using a
repository port; infrastructure performs fully qualified platform-schema SQL
or invokes a restricted database function. The caller cannot supply a policy
value or version for registration. Do not cache policy in Redis or process
memory.

The policy mutation is ordered against concurrent registrations by the
singleton policy row lock and expected version. For each registration, the
saved snapshot is the only approval decision input after commit. A later policy
change never edits existing registration rows or account lifecycle state.

Email verification consumes the existing purpose-bound token mechanism and
calls the account lifecycle application operation. It does not call an admin
approval endpoint, create membership, or issue session authority. Approval or
rejection requires a separate application operation and platform authorization
context; audit and notification writes use the same transaction manager.

## Authentication and tenant boundaries

Continue ADR-0004 native Spring Security sessions backed by Spring Session
Redis. PostgreSQL remains the writer authority for account state, role,
permission, security version, revocation and session evidence. Exact
`admin.hich.com` host and hardware evidence are required for platform admin;
no client role claim, company session or cached allow can cross that boundary.

An active customer account is not a company membership. A company membership
is not an entitlement. An entitlement is not a provisioned tenant. Company
subdomain mapping resolves only a previously reserved company UUID; the
existing UUID-derived tenant schema identifier remains the only approved
schema derivation. Tenant context is bound only after current authorization
and closed/reset with the existing connection-pool isolation rules.

## Transactional outbox and external effects

Use PostgreSQL transactions for state plus durable audit and outbox records.
Email/provider delivery is an asynchronous, idempotent external effect and
cannot participate in the database transaction. Workers claim events using
bounded leases/retries, redact logs, deduplicate by event ID and surface
permanent failure for operator action. Verification links are one-time,
purpose/host/address-bound and never treated as approval.

Payment provider messages and settlement are Phase 06. Provisioning commands
and tenant DDL are Phase 07. No notification or catalog event can bypass
verified payment, entitlement or provisioning eligibility.

## Deployment and failure boundaries

Keep platform migration in `db/migration/platform`, billing migration in
`db/migration/billing`, and future tenant migration locations explicit and
restricted per existing database migration guidance. Runtime gets only
necessary DML/function privileges; migration identity owns DDL. Application
startup fails if required central migrations fail. Policy read and authority
outage denies registration/policy changes/approval with explicit error and
correlation; no fallback to `public`, stale Redis or local configuration.

The React admin portal, secure admin RP/attestation verifier, real email
provider, independent immutable audit export, production grants, payment and
tenant provisioning are external integration/release gates, not assumed
available from interface definitions.

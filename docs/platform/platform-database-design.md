# Platform database design

Status: design baseline; the repository contains platform migrations V1-V28.
Stage 03 added the lifecycle/policy foundation through V13, Stage 04 added V14
catalogue tables, and Stage 05 added membership lifecycle/invitations and
platform-management foundations through V28. Published plan administration
remains blocked on platform session/step-up support. Company operations and
dashboard queries remain unimplemented.
Central PostgreSQL is one database with separate `platform` and `billing`
schemas and schema-per-company tenant schemas. Repository billing migration
history ends at V1, which creates the schema only. Actual target database
history must be checked before proposing or executing a migration. Continue
with additive migrations only. Never edit applied migrations or use `clean`,
a broad migration location, or runtime DDL.

## Existing records to retain

| Existing relation | Current use | Phase 05 treatment |
| --- | --- | --- |
| `platform.accounts` | UUID, unique normalized email, password hash, lifecycle status, email/MFA/privilege flags, security version and creation time. | Retain identity. V11 adds constrained lifecycle states and `email_verified_at`; V11 records immutable policy snapshots separately. |
| `platform.auth_companies`, `company_memberships`, `authentication_sessions` | Central company authority/session ledger foundations. | V15 replaces `company_memberships.active` with `membership_status` (`PENDING_ENROLLMENT`, `ACTIVE`, `SUSPENDED`, `REMOVED`); migration maps legacy false rows to `SUSPENDED` so no authority is added. Do not treat these as provisioned tenant schemas or billing records. |
| `authorization_roles`, `authorization_permissions`, `authorization_role_permissions`, `platform_account_roles` | Scoped permissions and platform grants. | Add explicit platform permission rows and role mappings through controlled migration/function. Never add wildcard permissions. |
| `platform_administrator_sessions` | Fail-closed hardware-attested admin authorization foundation. | Preserve restrictions; do not grant direct runtime table access. |
| `security_audit_events`, `security_notifications`, token and approval records | Append-only audit and transactional security notification primitives. | Reuse with additive action/kind/permission changes and narrow functions. Audit each policy/decision and enqueue notification in the business transaction. |

## Proposed additions / extensions

All types below are PostgreSQL types. UUID primary keys use application-generated
random UUIDs or the project's approved generator. Timestamps are `timestamptz`.
Every runtime grant must be narrow, reviewed and tested with the restricted
runtime identity.

| Relation / fields | Constraints and indexes | Purpose |
| --- | --- | --- |
| `platform.registration_policy` — `singleton boolean PK CHECK(singleton)`, `manual_approval_required boolean NOT NULL DEFAULT true`, `version bigint NOT NULL CHECK(version>0)`, `updated_at timestamptz NOT NULL`, `updated_by uuid FK accounts` (nullable only for migration bootstrap). | V11 inserts the default-on row. Runtime table DML is denied. A policy mutation function and API are not yet available because platform-scoped fresh step-up/session provisioning is incomplete. | Current central prospective-only registration policy. |
| `platform.registration_policy_history` — `version bigint PK`, `manual_approval_required boolean NOT NULL`, `actor_id uuid FK accounts NULL` (only for migration bootstrap), `changed_at timestamptz NOT NULL`, `correlation_id uuid NOT NULL`, `change_kind` constrained to bootstrap/change. | Append-only trigger; unique monotonically increasing version; insert only in the same restricted function/transaction as policy update. | Durable before/after policy-value history; captures the new value and distinguishes migration bootstrap from an administrator change. |
| `platform.account_registrations` — `account_id uuid PK/FK accounts`, `policy_version bigint NOT NULL FK registration_policy_history`, `manual_approval_required boolean NOT NULL`, `registered_at timestamptz NOT NULL`. | V11 makes snapshots immutable; V12 requires every new registration to include a hashed verification token and encrypted outbox delivery; V13 constrains the snapshot value to its history version. | Distinguishes registration-time policy from current policy. |
| `platform.platform_companies` — `id uuid PK`, business name, optional registration details, contact/billing contact, address, country, currency, timezone, normalized subdomain, administrative status, `version bigint`, timestamps. | Unique normalized subdomain; CHECK ASCII DNS label and approved length; controlled country/currency/timezone validation; no schema-name column sourced from user. | Platform-facing company profile and administration state. |
| `platform.company_subdomain_reservations` — label PK, company UUID nullable/unique FK, state, reserved/release/hold timestamps, actor, version. | Atomic unique reservation; check states/timestamps; indexed expiry/hold worker query. | Reservation history and quarantine; no automatic unsafe label reuse. May be combined with company if history and hold semantics remain enforceable. |
| `platform.company_ownership` — company/account FKs, state, effective timestamps, version. | At least one active owner enforced transactionally; unique active owner membership as selected; ownership transfer records distinct parties. | Ownership lifecycle without conflating global platform roles. |
| `platform.platform_products` — UUID, unique stable code, display metadata, availability, sort order, version/timestamps. | Code immutable after publication; CHECK availability; optimistic update by version. | Centrally managed product catalogue. |
| `platform.platform_plans` and `platform.platform_plan_versions` — plan UUID/product FK; version ID, state, exact minor-unit amount or `numeric` with fixed scale, ISO currency, duration, feature/limit snapshot JSONB/schema, timestamps. | Unique `(plan_id, version_number)`; immutable published terms; CHECK positive duration and valid currency/amount; no binary float. | Plan catalogue only; purchases and subscriptions are Phase 06. |
| V14 `platform.catalog_products`, `catalog_plan_families`, `catalog_plan_versions`, `catalog_features`, `catalog_plan_features`, `catalog_support_tiers` | Stable supported product codes and Plus/Premium families are seeded; all draft prices/features/limits remain unset. Prices use integer minor units and ISO currency codes; explicit `unlimited` flags distinguish unlimited from unset. Published versions and feature allocations are immutable. | Catalogue definitions only; no invented commercial terms and no entitlement or provisioning effects. All currently seeded product families remain unsupported for provisioning. |
| V14 `platform.catalog_operation_audit_details` | Append-only detail rows reference the existing immutable security audit event; runtime has no direct table DML. | Correlates catalogue changes with actor, operation, result version, request digest and security correlation ID. |
| V15 `platform.company_invitations` — target account/email, company, `EMPLOYEE` target role, inviter and membership version, token and idempotency digests, status, timestamps. | Unique token digest and idempotency scope; 24-hour maximum expiry; one pending invitation per company/email; pending/expiry indexes; runtime has only non-secret column reads. Acceptance locks company, invitation, account and inviter membership and revalidates current authorization. | Single-use employee invitation; no user-selected role or cross-company membership grant. |
| V15 `platform.company_invitation_outbox` — invitation/company, recipient, delivery host, encrypted token delivery and timestamps. | Unique invitation; bounded encrypted payload; pending delivery index; runtime cannot read or mutate directly. | Transactional invitation delivery request; token is never returned from the API or stored in plaintext. |
| `platform.ownership_transfers` — not implemented in V15. | No transfer API or ownership mutation is exposed; existing OWNER role remains authoritative and last-owner invariant is retained. | Defer transfer until target acceptance, independent approval and role update can commit atomically. |
| `platform.support_tickets`, `platform.support_replies` — customer account/company reference, status, priority, assignee, subject/body, author and created time. | Replies append-only; owner/assignee indexes; field-size constraints; customer ownership check in queries. | Minimal support, no tenant data access. |

### Account-state migration and historical rows

Do not silently overload `email_verified` as approval. Extend the account
status/check constraint to represent `PENDING_EMAIL`,
`PENDING_ADMIN_APPROVAL`, `ACTIVE`, `REJECTED`, `SUSPENDED`, and `CLOSED`
(or use a normalized lifecycle column while preserving the original field
compatibly). Existing `PENDING` rows remain restricted until reviewed;
unverified rows map to `PENDING_EMAIL`. A historical verified pending row, if
found, remains non-active and requires explicit reviewed disposition. Existing
`ACTIVE` accounts remain active; existing disabled accounts are not silently
reclassified as rejected/suspended. Backfill must be idempotent and count
before/after states for operator review.

V11 replaces the existing V3 email-verification behavior with
policy-snapshot-aware transitions, token single-use, state locks,
security-version updates, session revocation and notification semantics. V12
removes the legacy tokenless registration path and restricts policy reads to
platform authorization. V13 enforces that policy snapshots match the exact
append-only policy-history value and version. Never edit earlier migrations. Policy mutation is
deliberately unavailable until platform-scoped fresh step-up/session
provisioning can be enforced.

## Atomicity and concurrency

- Registration and policy change serialize on the singleton policy row. The
  registration transaction reads it `FOR SHARE` (or equivalent explicit
  lock), snapshots its value/version, inserts the account and verification
  outbox event, then commits. Policy management updates the same row
  `FOR UPDATE`, audits the before/after/version and commits. PostgreSQL
  serialization means a registration observes exactly one policy version.
- A database outage, missing row, duplicate singleton corruption or failed
  policy function returns a service-unavailable/fail-closed result; it never
  assumes manual approval disabled.
- Email verification locks the account/token, atomically consumes the
  purpose-bound token, updates `email_verified_at`, and transitions only from
  `PENDING_EMAIL` to `PENDING_ADMIN_APPROVAL` or `ACTIVE` based on the saved
  registration snapshot. It never consults today's policy to rewrite a past
  registration.
- Approval/rejection locks the target account and expected version, rechecks
  verified email and `PENDING_ADMIN_APPROVAL`, applies one terminal decision,
  increments security version, revokes any sessions if present, records audit,
  and inserts an outbox event in the same transaction. Concurrent or repeated
  transitions return conflict or idempotent same-result semantics; no double
  audit success/notification.
- Bulk approval locks a bounded, explicit ordered set. The operation must
  match the step-up/dual-approval digest and expected account versions.
  Stale/invalid member means rollback the entire bounded batch, not partial
  activation. Retry is idempotency-keyed and cannot broaden the original set.
- Company ownership, subdomain, plan publication and invitation mutations use
  unique constraints, expected versions and transaction locks, not
  check-then-insert logic.

## Audit, notifications and database grants

Audit records include actor, target, action, outcome, timestamp, correlation,
policy version/decision ID and a non-sensitive reason code. Do not audit
passwords, verification tokens, message bodies, full payment data or
authenticator secrets. Audit rows remain append-only using existing database
controls. The existing security-audit row does not currently have a metadata
field for old/new values; add a constrained `REGISTRATION_POLICY_CHANGED`
action for correlated actor/target/outcome evidence and use the append-only
`registration_policy_history` row for exact old/new policy values/version.
Add explicit approval, rejection and bulk-decision audit action support
through an additive migration. Policy changes, approvals, rejections, bulk
outcomes and denied attempts are auditable.

Verification, approval and rejection outbox inserts commit atomically with
account state. Runtime may execute only narrowly scoped functions or explicit
column grants required by the accepted implementation; it must not directly
edit policy, roles, audit history, platform-admin sessions or migration
history. Migration identity owns DDL and migrations. Add explicit test
assertions for both allowed and denied grants. Do not grant public access,
schema creation, broad `EXECUTE`, runtime `UPDATE` on policy, or wildcard
object privileges.

## Phase boundaries

`platform` holds customer/company identity, platform policy, catalogs,
administrative audit, invitation/support and non-commercial status. `billing`
owns payments, webhook events, invoices and subscription/entitlement records
in Phase 06. Tenant schemas hold ERP business records and are provisioned only
under Phase 07 controls. No customer data is moved into a separate database.
Retention periods and legal deletion/hold behavior remain owner/legal
decisions; define them before implementation rather than inventing durations.

## Phase 06 billing design boundary

The proposed central billing design is documented in the
[Phase 06 billing design set](../billing/phase06-implementation-plan.md).
The repository currently has no billing tables or Java billing implementation;
V1 creates only the `billing` schema. Orders, payment attempts, verified
transactions, subscription periods, refunds and integration outbox belong in
that schema after target Flyway histories, checksums and runtime grants are
verified. Do not select a future version based only on the repository file
list.

The current authentication repository uses
`platform.auth_companies.entitled` when creating and restoring sessions. This
existing boolean is not a billing ledger or a sufficient subscription
authority. Before paid ERP access is enabled, an additive, restricted
current-writer authorization contract must check an active
`billing.subscription_periods` record, current company membership/status and
the exact validity interval. Do not synchronize the boolean asynchronously,
treat a payment callback as a tenant activation, or let the old flag grant
access after expiration/revocation. Tenant resource provisioning and
cross-schema recovery remain Phase 07 responsibilities.

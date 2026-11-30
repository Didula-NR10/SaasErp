# Platform database design

Status: proposed schema design only. No migration is created or executed.
Central PostgreSQL is one database with separate `platform` and `billing`
schemas and schema-per-company tenant schemas. Existing platform migration
history ends at V9; billing history ends at V1. Future platform migration
version is expected to start at V10, subject to checking all branches and
deployment histories immediately before implementation. Never edit applied
migrations or use `repair`, `clean`, a broad migration location, or runtime DDL.

## Existing records to retain

| Existing relation | Current use | Phase 05 treatment |
| --- | --- | --- |
| `platform.accounts` | UUID, unique normalized email, password hash, `PENDING/ACTIVE/DISABLED`, email/MFA/privilege flags, security version and creation time. | Retain identity. Add constrained lifecycle and registration-policy snapshot fields or an FK to a registration record. Extend security-version trigger to every security-relevant state transition. |
| `platform.auth_companies`, `company_memberships`, `authentication_sessions` | Central company authority/session ledger foundations. | Extend via reviewed lifecycle/business data only; do not treat these as provisioned tenant schemas or billing records. |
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
| `platform.registration_policy` — `singleton boolean PK CHECK(singleton)`, `manual_approval_required boolean NOT NULL DEFAULT true`, `version bigint NOT NULL CHECK(version>0)`, `updated_at timestamptz NOT NULL`, `updated_by uuid FK accounts` (nullable only for migration bootstrap). | Exactly one row, inserted by migration with approval required. Update only through a restricted policy function; no runtime table DML. `version` increments exactly once per effective change. | Current central prospective-only registration policy. |
| `platform.registration_policy_history` — `version bigint PK`, `manual_approval_required boolean NOT NULL`, `actor_id uuid FK accounts NULL` (only for migration bootstrap), `changed_at timestamptz NOT NULL`, `correlation_id uuid NOT NULL`, `change_kind` constrained to bootstrap/change. | Append-only trigger; unique monotonically increasing version; insert only in the same restricted function/transaction as policy update. | Durable before/after policy-value history; captures the new value and distinguishes migration bootstrap from an administrator change. |
| `platform.account_registrations` — `account_id uuid PK/FK accounts`, `policy_version bigint NOT NULL FK registration_policy_history`, `manual_approval_required boolean NOT NULL`, `registered_at timestamptz NOT NULL`, `email_verified_at timestamptz`, `verification_consumed_at timestamptz`. | Snapshot value must match the referenced history version; immutable after insert; index `(manual_approval_required, registered_at)` only if operational query needs it. | Distinguishes registration-time policy from current policy. Could instead add snapshot columns to accounts if no separate registration history is needed; select one representation in implementation, do not duplicate. |
| `platform.platform_companies` — `id uuid PK`, business name, optional registration details, contact/billing contact, address, country, currency, timezone, normalized subdomain, administrative status, `version bigint`, timestamps. | Unique normalized subdomain; CHECK ASCII DNS label and approved length; controlled country/currency/timezone validation; no schema-name column sourced from user. | Platform-facing company profile and administration state. |
| `platform.company_subdomain_reservations` — label PK, company UUID nullable/unique FK, state, reserved/release/hold timestamps, actor, version. | Atomic unique reservation; check states/timestamps; indexed expiry/hold worker query. | Reservation history and quarantine; no automatic unsafe label reuse. May be combined with company if history and hold semantics remain enforceable. |
| `platform.company_ownership` — company/account FKs, state, effective timestamps, version. | At least one active owner enforced transactionally; unique active owner membership as selected; ownership transfer records distinct parties. | Ownership lifecycle without conflating global platform roles. |
| `platform.platform_products` — UUID, unique stable code, display metadata, availability, sort order, version/timestamps. | Code immutable after publication; CHECK availability; optimistic update by version. | Centrally managed product catalogue. |
| `platform.platform_plans` and `platform.platform_plan_versions` — plan UUID/product FK; version ID, state, exact minor-unit amount or `numeric` with fixed scale, ISO currency, duration, feature/limit snapshot JSONB/schema, timestamps. | Unique `(plan_id, version_number)`; immutable published terms; CHECK positive duration and valid currency/amount; no binary float. | Plan catalogue only; purchases and subscriptions are Phase 06. |
| `platform.company_invitations` — token digest, company/target email/role, creator, expiry, consumed/revoked timestamps, version. | Unique digest; one-purpose, one-company, single use; target role allowlist; indexes for pending company and expiry. | Employee/company membership invitations if no existing reusable record exists. |
| `platform.ownership_transfers` — company, source/target owner, status, operation digest, requester/approver, expiry, timestamps. | Distinct participants; locked company/owner rows; only one active transfer per company. | Multi-party controlled ownership transfer. |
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

The existing V3 email-verification function sets an account to `ACTIVE`.
Before any verification route is exposed, an additive migration must replace
that behavior with policy-snapshot-aware transitions and preserve token
single-use, state locks, security-version updates, session revocation and
notification semantics. Never edit V3.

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

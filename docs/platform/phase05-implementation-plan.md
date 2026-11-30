# Phase 05 — Platform management implementation plan

Status: Stage 01 design proposal. Nothing in this document implies that the
planned features are implemented, tested, or approved for production. Review
and accept this design before starting Stage 02.

## Context and reuse

The current backend is a Java/Spring modular monolith. PostgreSQL has
independent `platform` and `billing` migration streams; central migrations
currently end at platform V9 and billing V1. Preserve those histories and use
the restricted platform migrator for future platform changes. Stage 01 creates
no migration.

Reuse the Phase 04 account identity and PostgreSQL security-version fencing,
native Spring Security/Spring Session Redis sessions, exact-host checks,
platform authorization decision function, hardware-attested platform session
foundation, operation-bound step-up and dual-approval primitives, security
audit writer, account security-notification outbox, and existing quota
mechanisms. The Phase 04 code does not yet provide a customer lifecycle/API,
email delivery, platform-admin attestation verifier/session provisioning,
platform-scoped step-up/dual-approval workflow, company management, catalog,
support module, or provisioning/billing implementation. Keep these gaps
fail-closed and do not duplicate foundations.

Existing registration inserts a unique normalized email as `PENDING`, with
`email_verified=false`, no company membership, and no session. Existing account
states are currently constrained to `PENDING`, `ACTIVE`, and `DISABLED`.
Account email verification is not exposed as a complete customer flow; the
current database token routine's activation behavior must be replaced by the
Phase 05 state machine before verification is exposed. Authentication continues
to require an active, verified account and all Phase 04 factors/policies.

## Stage sequence

Each stage is a gated implementation batch. Exact class names below are
proposed locations, not a requirement to create one class per line. Keep domain
types framework-free, repository ports in application, persistence behind
infrastructure adapters, and REST DTOs separate from persistence records.

| Stage | Scope and dependencies | Proposed files/modules and data | Required verification and exit gate |
| --- | --- | --- | --- |
| 02 — Platform administrator lifecycle and security | First implementation stage; requires reviewed hardware attestation/provider metadata, admin origin/RP ownership, secure bootstrap and named independent operator approval. | Extend `platform/identity` and `platform/authorization` application/domain ports; add admin invitation/session provisioning, recovery, role grant/revoke and platform step-up/dual-approval adapters; additive platform migration for admin invitations/role constraints/functions only after DBA review. | Unit tests for invitation/state/assurance; PostgreSQL integration tests for attestation denial, role/session revocation, exact admin host, expiry, grants and atomic role changes; negative cross-company/session tests; race/replay tests; ArchUnit and migration privilege tests. No real admin login until evidence verification exists. |
| 03 — Customer and company management | Depends on Stage 02 admin authorization. Registration approval policy is required before exposing verification/registration completion. | Extend `platform/identity` into account lifecycle; add `platform/company` application/domain/API; platform tables for policy, immutable registration snapshot, company/profile/ownership/subdomain and account decisions. | Verify email separately from approval; policy race and fail-closed tests; account transition and session fence tests; subdomain uniqueness/reservation races; customer/company list authorization and pagination. No ERP provisioning or automatic tenant schema creation. |
| 04 — Product catalogue and versioned plans | Depends on Stage 02 authorization; company references may be read from Stage 03 contracts. | Add `platform/catalog` domain/application/API and platform product, plan and immutable plan-version records. Billing purchase records remain Phase 06. | Version publication/retirement invariants, optimistic locking, disabled-product behavior for existing customers, no unsupported product provisioning, DB/API permission tests. No prices or feature allocations are invented by this design. |
| 05 — Membership, invitations and ownership | Depends on admin security and Stage 03 company/membership identity. Reuse Phase 04 company role change/step-up/dual-approval semantics; do not expose an unreviewed alternate path. | Extend central membership/invitation ports and platform company API; add invitation/ownership-transfer records only where existing tables cannot represent them. | Single-use/expiry/concurrency tests; owner invariants; target/requester/approver separation; role-change session-version fencing; cross-company denial. Tenant memberships do not give platform authority. |
| 06 — Platform APIs, dashboard and operational foundations | Depends on lifecycle, catalog and membership contracts; billing/provisioning metrics remain explicitly unavailable. | Platform API read models, dashboard aggregation, audit query, generic notification template/delivery adapter, and minimal support-ticket module if accepted. | Permission/object checks, aggregate accuracy, cursor/page bounds, no tenant business-data access, transactional outbox and retry/idempotency tests, audit redaction. No fabricated Phase 06/07 metrics. |
| 07 — Final integration, security and acceptance | Depends on Stages 02–06; no stage can waive Phase 04 controls. | Stabilize contracts, run forward-only migration review, deployment/secret/runbook and operator evidence; only additive corrections. | Full Maven verification, PostgreSQL privilege/migration tests, security negative/race/outage/browser tests, documentation and permission review, isolated security assessment. Release only against accepted criteria and explicit Phase 06/07 boundaries. |

### Stage 02 work breakdown

1. Validate trust ownership for `admin.hich.com`, RP ID, TLS, supported
   hardware-backed authenticators, trusted metadata, attestation policy and
   first-super-admin bootstrap. Until then, deny platform sessions.
2. Implement invitation and lifecycle use cases with purpose-bound, expiring,
   single-use tokens and independent recovery controls.
3. Implement exact platform permission grants and revoke/session invalidation
   through platform authorization-owned functions. No browser role claim or
   company session is an admin credential.
4. Bind sensitive operations to canonical digests and fresh platform
   step-up; use distinct authorized identities for operations requiring dual
   approval. Preserve audit correlation and fail closed on PostgreSQL/Redis
   failures.

### Stage 03 work breakdown: registration approval

1. Add the singleton platform registration policy with a database-inserted
   default of `manual_approval_required=true`. Every registration reads it from
   the PostgreSQL writer; there is no configuration-file, Redis, or
   process-local fallback.
2. In one transaction, lock/read the policy and persist a registration-time
   policy version/boolean snapshot with the new account. Policy mutation takes
   a conflicting row lock. Therefore a registration is ordered wholly before
   or after a concurrent policy change and cannot observe a mixed setting.
3. Always require email verification. With manual approval enabled, verified
   registrations transition to `PENDING_ADMIN_APPROVAL`; with it disabled,
   activation is permitted only after email and all existing security
   requirements. Verification never grants a session, company membership,
   entitlement, or ERP access by itself.
4. Add explicit approval/rejection actions for verified pending accounts.
   Record the actor, target, policy snapshot, outcome and correlation in the
   durable audit stream; enqueue approved/rejected notification events in the
   same transaction. Rejection is terminal unless a separately reviewed
   appeal/re-registration policy is approved.
5. Add a controlled bulk-approval path using an explicit bounded set of
   account IDs, an operation digest, fresh qualifying platform step-up,
   permission distinct from single approval, all-or-none row locking, and
   independent dual approval. A proposed initial maximum is 50 accounts per
   operation; this is a security limit to validate, not an approved business
   policy. Never bulk-approve by an unbounded “all matching” query.
6. Preserve every existing account's state when policy changes. Backfill old
   pending records using a fail-closed migration plan; never infer approval
   from email verification or silently activate historical accounts.

## Architecture and API sequence

The customer-registration flow belongs to the existing platform identity
boundary. Its domain/application policy is called by the existing registration
use case; persistence remains in `platform` schema. The admin portal consumes
versioned `/api/v1/platform/...` APIs only after an attested platform session
and current PostgreSQL permission decision. The React portal is not an
authority source.

All writes use DTO allowlists, CSRF and exact-origin protection, current
platform authorization, optimistic/concurrency checks, correlated audit and
idempotency where retries can repeat effects. API controllers call application
ports, never JDBC/JPA infrastructure. Tenant schemas and company-origin
authorization are not used for global platform operations.

## Decision register

| Classification | Decision |
| --- | --- |
| Approved architecture to preserve | ADR-0001–0004; modular monolith, schema-per-company, central `platform`/`billing`, native server sessions, database-authoritative security and Phase 04 controls. |
| Implemented evidence observed | Platform account/authentication schema and pending-only registration; MFA/security-notification foundation; database-backed company authorization, platform session authorization gate, operation-bound authorization/dual approval foundation, audit and quotas. Code/test definitions were inspected, not executed for this Stage 01 task. |
| New proposal requiring review | Default-on manual customer approval, registration-time policy snapshot, platform-scoped approval/policy permissions, customer lifecycle states, company/catalog/support contracts and bounded atomic bulk approval. |
| Unresolved business/operations | Actual admin roles and owners; policy-change/bulk dual-approval requirement; bulk maximum; rejection/appeal and retention policy; verification expiry/resend; required company fields; reserved subdomain inventory/reuse interval; final prices, taxes, plans, quotas and support SLAs. |
| Deferred | Payment and subscription execution (Phase 06), verified webhooks, tenant schema provisioning and activation (Phase 07), ERP business data (Phases 08–09), full React integration (Phase 10), penetration/performance/browser verification (Phase 11), production operations and recovery (Phase 12). |

## Stage 02 prerequisites

- Owner/security review of this Stage 01 design and the proposed permission
  names/matrix.
- Approved admin-origin/RP and hardware-attestation trust policy plus a
  secure, audited first-admin bootstrap procedure.
- Named owners for platform authorization, identity, migration approval,
  email provider, audit preservation and production operation.
- Separate approval of the suggested 50-account bulk cap and all unresolved
  business decisions before those values become runtime policy.
- No migration or source implementation is authorized by this planning
  document.

# Phase 05 platform acceptance criteria

All criteria are proposed release gates. Phase 05 is not accepted by
documentation completeness alone. Each criterion requires automated evidence
and applicable owner/security review. Preserve all Phase 04 criteria.

## Registration policy and lifecycle

| ID | Acceptance criterion |
| --- | --- |
| P5-ACC-01 | A fresh platform migration creates exactly one policy row with manual approval enabled. Missing, duplicate, malformed or unavailable policy state fails registration closed without creating an account or returning success-shaped output. |
| P5-ACC-02 | Registration snapshots policy version/value atomically; every new account requires email verification. No registration path creates a session, membership, entitlement or tenant. |
| P5-ACC-03 | With manual approval enabled, valid email verification moves only to `PENDING_ADMIN_APPROVAL`; only an authorized platform action can activate or reject. With policy disabled, activation may occur only after email verification and every existing security requirement. |
| P5-ACC-04 | Policy changes require exact platform permission, hardware-attested platform session, fresh policy-operation-bound step-up, CSRF/exact origin and audit. Direct runtime SQL updates and company-session requests are denied. |
| P5-ACC-05 | Concurrent registration and toggle serialize and record either the complete old or new policy. The policy change is prospective: accounts in active, pending-email, pending-approval, rejected, suspended and closed states are unchanged. |
| P5-ACC-05a | The platform administration portal can read and change the policy at runtime; a committed change affects subsequent registrations without redeployment/restart, while the UI reflects server version/state and never grants authority through local state. |
| P5-ACC-06 | Single approval/rejection verifies email, target state, permission, expected account version and actor; duplicate/replayed/stale/invalid transitions cannot create duplicate activation, audit success or notification. |
| P5-ACC-07 | Bulk approval accepts only a bounded explicit UUID/version list and operation digest, requires distinct independent approval, and is all-or-none. Any invalid/stale target aborts the transaction. |
| P5-ACC-08 | Verification, approval and rejection enqueue safe notification outbox events atomically with state. Provider outages are visible, retries are deduplicated and queued is never reported as delivered. |
| P5-ACC-09 | Registration, approval and rejection are audited with actor, target, action, outcome, timestamp, correlation and policy/security version; secrets and sensitive content are absent. Audit writes are append-only and unauthorized queries are denied. |
| P5-ACC-10 | Pending dashboard count, filters, search and pagination are authorized, bounded, consistent with returned records and do not leak unverified or unauthorized account data. |

## Platform management

| ID | Acceptance criterion |
| --- | --- |
| P5-ACC-11 | No platform administrator can authenticate until trusted hardware attestation and secure platform-session provisioning are available; company role/session never substitutes for platform authority. |
| P5-ACC-12 | Role/permission mappings are explicit and least-privilege. Platform administrators, support, billing, operators and auditors do not receive unrestricted tenant ERP data or impersonation. |
| P5-ACC-13 | Customer/company/list/detail APIs enforce object/function permissions, safe DTOs, bounded search/page sizes and non-enumerating errors. No secrets, persistence entities or tenant business records are exposed. |
| P5-ACC-14 | Subdomain reservation normalization, reserved labels, unique constraint and concurrency tests prevent duplicate/unsafe routing; no client-supplied subdomain becomes a database schema identifier. |
| P5-ACC-15 | Company, membership, invitation and ownership state machines preserve last-owner, distinct-approver, single-use, expiry, cross-company and session-version invariants. |
| P5-ACC-16 | Published plan versions and purchase terms are immutable; financial values are exact decimal/minor units; catalog availability alone neither grants entitlement nor revokes existing paid access. |
| P5-ACC-17 | Dashboard reports Phase 06/07-dependent metrics as unavailable until authoritative billing/provisioning sources exist; it does not fabricate zeroes or infer entitlement from browser state. |
| P5-ACC-18 | Audit read access, notification retries, support ownership and data minimization are verified. Support officers cannot impersonate customers or query tenant business tables. |
| P5-ACC-19 | Migration tests prove restricted runtime cannot modify schema, role grants, policy, audit history or migration history except through specific reviewed functions/grants. Migrations are additive and preserve prior checksums. |
| P5-ACC-20 | Existing Phase 04 authentication, MFA, recovery, authorization, quotas, CSRF/origin, session revocation, tenant isolation and architecture tests remain enabled and pass with new functionality. |
| P5-ACC-21 | A real PostgreSQL upgrade test seeds valid Phase 04 account rows before V11 and verifies every row: `PENDING` plus verified email maps to `PENDING_ADMIN_APPROVAL`; `PENDING` plus unverified email maps to `PENDING_EMAIL`; `DISABLED` maps to `SUSPENDED`; existing valid `ACTIVE` rows remain active; `email_verified_at` is set to `created_at` only for verified legacy rows. Assert V11's account-security-version trigger side effect for every row touched by its full-table backfill, plus uniqueness, constraints and foreign keys. No unverified or disabled account gains authority. Do not edit V11 to make the test pass. |
| P5-ACC-22 | A real PostgreSQL upgrade test seeds representative legacy membership rows before V15 and verifies `active=true` maps to `ACTIVE`, `active=false` maps to `SUSPENDED`, account/company/role relationships are preserved, and the migration's controlled trigger behavior leaves security-version values unchanged. No inactive membership becomes active and no existing active membership is lost. Verify constraints, uniqueness and session-authority consequences. Do not edit V15 to make the test pass. |

## Completion evidence

Acceptance requires focused unit tests, real PostgreSQL integration and
privilege tests, HTTP authorization/CSRF/origin tests, concurrency/replay
tests, architecture tests, API contract checks and the repository Maven
verification. Browser/hardware, production database/Redis grants, email
provider, backup/restore and independent penetration evidence are separately
recorded; absent evidence is not described as passing. Phase 06 payment and
Phase 07 tenant provisioning remain outside Phase 05 acceptance.

P5-ACC-21 and P5-ACC-22 are required legacy-upgrade regression criteria for
the Phase 06 migration/test plan; they remain outstanding until populated
pre-V11/pre-V15 PostgreSQL fixtures prove the exact existing backfills.

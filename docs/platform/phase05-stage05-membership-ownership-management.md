# Phase 05 Stage 05 — Membership and ownership management

Status: partial implementation. Company membership lifecycle, employee
invitations, member directory APIs and controlled member/role changes are
implemented. Ownership transfer, employee-capacity enforcement and outbox
delivery remain deferred. Stage 05 is not a production-release approval.

## Implemented

- V15 replaces the ambiguous membership `active` flag with
  `PENDING_ENROLLMENT`, `ACTIVE`, `SUSPENDED` and `REMOVED`. Legacy inactive
  memberships migrate to `SUSPENDED`; session authorization requires `ACTIVE`.
- Company-bound employee invitations expire after 24 hours, are single-use,
  store token digests, and enqueue encrypted delivery payloads. Idempotency,
  inviter revalidation and acceptance are enforced by restricted database
  functions.
- When company MFA is required, invitation acceptance creates a
  `PENDING_ENROLLMENT` membership. That state cannot authorize ERP sessions;
  existing MFA enrollment activates membership and the account security
  version fences stale sessions.
- Company APIs provide searchable, paginated member and invitation lists,
  membership counts, invitation creation/revocation/acceptance, and
  step-up/dual-approval-controlled member transitions and role changes.
- Mutations revalidate company authority, preserve the last-owner invariant,
  prevent self-transition, audit outcomes, and invalidate sessions when
  membership state or role changes. Company membership grants no platform
  authority.
- Database access uses restricted functions and column-limited reads; runtime
  has no direct invitation or membership lifecycle DML.

## API outline

- `GET /api/v1/company/members`
- `GET /api/v1/company/invitations`
- `POST /api/v1/company/invitations`
- `DELETE /api/v1/company/invitations/{invitationId}`
- `POST /api/v1/company/invitations/accept`
- `POST /api/v1/company/members/{accountId}/transitions/...`
- `POST /api/v1/company/members/{accountId}/role-change/...`

Member transition and role-change operations use explicit company permissions,
operation-bound WebAuthn step-up and independent dual approval. A company
session cannot satisfy platform authorization.

## Verification

- `AccountProtectionIntegrationTest` — 38 tests passed, including invitation
  acceptance, pending enrollment, MFA activation, and cleanup.
- `AuthenticationIntegrationTest` — 24 tests passed.
- `MembershipOperationTest` — 1 test passed.
- `DatabaseMigrationIntegrationTest` — 27 tests passed, including V15
  migration execution and privilege assertions.
- Full offline `clean verify` ran 363 tests: 362 passed; the unrelated
  `CrossTenantSecurityIntegrationTest` failed during Spring configuration
  discovery. Running that class alone reproduces the discovery failure.
- Excluding that class, all remaining 362 tests passed. Maven then failed in
  Spring Boot repackaging with `Cannot allocate memory`; a reduced-memory
  package retry could not discover the main class. Full packaging
  verification remains unresolved in this environment.

## Blockers and deferred work

- Platform administrator session provisioning and platform-scoped step-up
  remain unavailable. This stage does not expose customer registration policy
  administration or grant platform permissions.
- Ownership transfer is not exposed: it requires an atomic target-acceptance
  workflow with independent approval and explicit session/ownership fencing.
- Employee-capacity enforcement requires an approved capacity source and
  transactional reservation semantics; it is not inferred from catalogue
  drafts or client input.
- Invitation delivery is written to the encrypted outbox, but a delivery
  worker, retries and operational monitoring are not implemented here.
- The dedicated test database was used for V15 migration verification. No
  development or deployment migration history was changed.

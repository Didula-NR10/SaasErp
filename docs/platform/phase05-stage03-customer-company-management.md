# Phase 05 Stage 03 — customer and company management

Status: partial implementation. The customer lifecycle and registration-policy
foundation is present; Stage 03 is not complete or accepted.

## Implemented

- Platform V11 adds a default-on manual-approval policy, append-only policy
  history, immutable per-account registration snapshots, email verification
  timestamps, explicit lifecycle states, decision/audit vocabulary, and
  customer/company profile foundations.
- Registration locks the policy row and atomically creates a pending-email
  account, the immutable policy snapshot, a purpose-bound verification token,
  and an encrypted notification outbox event.
- Email verification is separate from administrator approval. It transitions
  a manually gated registration to `PENDING_ADMIN_APPROVAL`; automatic
  activation is possible only for a registration whose immutable snapshot
  disables manual approval.
- V12 removes the tokenless registration behavior and gates policy reads
  behind the current platform-session authorization function. V13 binds policy
  snapshots to the exact append-only history value and version.
- Account approval/rejection/suspension/reactivation has a database decision
  function with permission, expected-version, row-state, idempotency, audit
  and notification checks. It is not exposed through an HTTP endpoint.
- Legacy `PENDING` and `DISABLED` states are migrated without activating
  pending or disabled accounts. Password resets retain account security
  version fencing.

## Verification evidence

- `DatabaseMigrationIntegrationTest`, `IdentityPolicyTest`, and
  `CompanyAuthenticationProviderTest`: 36 tests passed.
- `AuthenticationIntegrationTest` and `AccountProtectionIntegrationTest`:
  59 tests passed.
- Full suite: 362 tests passed with no failures or errors. The combined
  `clean verify` process hit memory allocation failure during Spring Boot
  repackaging; a separate clean package with tests skipped succeeded using a
  smaller heap after the test run.
- Production-source compile passed with offline Maven.
- The tests use PostgreSQL 17 and the test database's restricted runtime and
  migration identities. The local test-only Flyway history was repaired after
  the uncommitted V11 schema was corrected; no deployment migration history
  was modified.

## Blocking work and acceptance gaps

- Platform administrator session provisioning and platform-scoped fresh
  step-up are not implemented. Therefore policy mutation and privileged
  approval APIs/portal controls remain unavailable; runtime policy is currently
  immutable after bootstrap.
- Customer listing/search/count/pagination, customer profile APIs, approval
  and rejection HTTP routes, controlled bulk approval, and outbox delivery
  processing are not implemented.
- Company registration, management, safe subdomain reservation workflow and
  company dashboard APIs are not implemented.
- Tests do not yet demonstrate runtime policy toggling, transaction races
  against a policy change, real administrator approval/rejection, bulk
  operations, portal behavior or external email delivery.

Do not claim Phase 05 Stage 03 completion until the blockers are resolved and
the complete Maven verification and applicable browser/security acceptance
gates pass.

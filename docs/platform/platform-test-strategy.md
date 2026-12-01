# Phase 05 test strategy

The Stage 01 design was documentation-only. Stage 03 adds lifecycle/policy
foundation tests, Stage 04 adds catalogue service, PostgreSQL migration/
privilege and public/admin route coverage, and Stage 05 adds membership state,
invitation and restricted MFA-enrollment coverage. Remaining items below are required
before Phase 05 acceptance. Use current JUnit/Spring/MockMvc, PostgreSQL and Redis test
infrastructure, migration/privilege fixtures and ArchUnit rules. Keep tests
focused on new behavior and preserve the complete Phase 04 suite.

## Test layers

| Layer | Scope and cases |
| --- | --- |
| Domain unit | Registration snapshot and lifecycle transition matrix; email verification separate from admin approval; no transitions from rejected/closed; company/entitlement/provisioning separation; subdomain normalization/reserved labels; plan version immutability; ownership and invitation invariants. |
| Application unit | Use-case permission requirements, fail-closed policy port, expected-version checks, idempotency and DTO allowlist; notification/audit interaction occurs exactly once; exceptions are surfaced rather than defaulted. |
| Catalogue unit/API | Page and product-code bounds; public responses contain available products only and never present drafts as purchase terms; platform session/permission required for admin paths; unsupported currencies and invalid draft fields rejected. |
| PostgreSQL migration/privilege integration | Apply every pending platform migration with restricted migrator; test singleton default/checks, FKs/unique/check constraints, version triggers, audit immutability, outbox writes, approved function behavior, runtime direct-DML denial, no history access, no cross-schema grants and no modified V1–V9 checksums. |
| PostgreSQL transaction integration | Real concurrent transactions against registration/policy row; email verification versus approval; two approvals; reject versus approve; bulk overlaps; invite accept races; subdomain collision; owner transfer races. Assert committed rows, not mocked ordering. |
| Stage 05 membership integration | Legacy `active` migration mapping; no runtime table DML; invitation target/email/company/role/expiry checks; idempotency; atomic acceptance/replay rejection; pending MFA enrollment grants no session; factor enrollment activates; suspension/removal fences sessions; dual approval enforces target/requester/approver distinction and last-owner invariant. |
| HTTP/Spring security integration | Exact host/origin, CSRF, platform session hardware evidence, permissions, role removal/current state, idempotency, status codes, generic errors, quotas, no-cache headers, DTO fields and inaccessible IDs. Company session, anonymous, wrong host and stale Redis authority must fail. |
| Notification/audit integration | State/audit/outbox atomic commit and rollback; deterministic deduplication; retries; provider failure; no token/secret in stored plaintext, logs, audit or DTO; rejection/approval notification template correctness. |
| Architecture | Domain independence, API-to-application dependency, application port/infrastructure direction, no platform persistence access from other modules, no tenant schema side door, no dependency from account management to billing/provisioning implementations. |
| Browser/operator (later gate) | Real admin origin/RP, supported hardware authenticator/attestation, WebAuthn/CSRF/session behavior, actual email delivery, production PostgreSQL/Redis ACLs and operational audit preservation. Record separately; Maven cannot establish these. |

## Mandatory registration-policy cases

1. New default install has policy `true`; registration gives a pending
   unverified identity and immutable version snapshot.
2. Email verification with manual approval enabled results in
   `PENDING_ADMIN_APPROVAL`, no session or membership. It does not activate.
3. Toggle to false, then register and verify: activation only follows all other
   requirements. Existing pending/rejected/suspended/active accounts are
   byte-for-byte unchanged except separately permitted audit metadata.
4. Toggle to true, then register and verify: pending admin approval.
5. Toggle around registration using transaction barriers: every account uses
   exactly one committed policy version; no TOCTOU gap.
6. Missing row, duplicate singleton, PostgreSQL outage, stale replica
   configuration, corrupted policy version or permission function failure
   causes explicit failure with no account/outbox side effect.
7. Unauthorized user, company admin, platform session at wrong host, session
   missing hardware evidence, stale account version, no permission, or
   self-issued forged client field cannot modify policy or activate account.
8. Email verification token wrong purpose, account, address, host, version,
   expired, consumed, replayed or brute-forced cannot verify or activate.
9. Concurrent approve/approve and approve/reject results in at most one
   successful transition and exactly one corresponding terminal notification.
10. Bulk list modification, duplicate IDs, missing account, one stale version,
    unverified target, replayed digest, same requester/approver, expired
    approval and cap overflow fail with no partial state change.
11. Notification insert failure rolls back the state transition; external
    email provider outage after commit retries without duplicate state or
    sensitive information leakage.
12. Policy mutation function and approval endpoints generate correlated
    audit success/denial, exact policy history (including old/new version and
    value), and preserve append-only database invariants.

## Compatibility, regression and performance

- Keep all existing tests for authentication registration uniqueness,
  compromised-password fail-closed behavior, account quotas, session current
  checks, MFA/recovery, authorization, role assignment, dual approvals,
  connection isolation and migration grants.
- Add migration upgrade tests from V9, not only clean-install tests. Explicitly
  fixture historical `PENDING`, `ACTIVE` and `DISABLED` accounts and verify no
  automatic activation/rejection. Re-run test migration with the same history
  and verify no data loss/checksum repair.
- Test pagination bounds, stable ordering under concurrent insert, search
  normalization, indexed pending-account query plan at representative volume,
  and dashboard aggregates. Avoid unsupported/excessive load targets until
  product scale is specified.
- Run Maven verification as defined by repository instructions after
  implementation; offline mode is preferred when dependencies are available.
  Stage 01 itself intentionally runs no Maven command.

## Failure and observability assertions

Use bounded timeouts and deterministic barriers, not sleeps, for races. Assert
database rollback/commit and resulting audit/outbox rows. Required PostgreSQL,
Redis, rate limiter, platform authority or step-up dependency failure denies
protected operations explicitly; never accept default values, stale cache,
partial bulk success or success-shaped fallback. Correlation IDs must connect
API, audit, and outbox without logging secrets.

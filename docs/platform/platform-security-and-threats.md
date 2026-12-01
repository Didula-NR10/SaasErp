# Platform security and threat extension

This Phase 05 proposal supplements, never replaces, [ADR-0004](../adr/0004-authentication-and-session-architecture.md),
[Phase 04 security requirements](../security/security-requirements.md),
[the threat model](../security/threat-model.md), and the [acceptance criteria](../security/security-acceptance-criteria.md).
Existing controls remain mandatory. Threats below are future-feature scenarios,
not claims of exploitable current routes.

## Registration approval policy threat register

| Threat / impact | Prevention | Detection and containment | Required regression evidence |
| --- | --- | --- | --- |
| T-APP-01: default disabled, missing, stale or attacker-modified policy permits unauthorized auto-activation. | Migration seeds enabled; only restricted policy function can change it; every registration reads writer; no cache/fallback; explicit `platform.registration.policy.manage`, attested session and step-up. | Alert on denied/missing/invalid policy reads and policy change; fail registration `503` without account insert. | DB unavailable/missing/duplicate policy denies; runtime direct DML denied; client flag ignored; restart/cache cannot alter decision. |
| T-APP-02: policy-toggle/registration race snapshots the wrong policy. | Shared/exclusive lock on singleton; atomic snapshot with registration; monotonic expected version. | Audit version/value and correlation. | Barrier-controlled concurrent registration/toggle yields exactly old or new snapshot; no mixed account state. |
| T-APP-03: administrator bypasses email verification or approves wrong/stale account. | Separate verification and approval states; only verified pending state is approvable; permission/object checks, expected security version, row lock, operation-bound step-up as adopted. | Audit every success/deny; alert repeated invalid transition attempts. | Unverified, rejected, active, suspended, wrong target, stale version, company session and missing permission all deny. |
| T-APP-04: bulk approval broadens, replays or partially commits. | Explicit bounded UUID/version list; digest; idempotency; distinct second approver; deterministic row locking, all-or-none. | Record batch digest/count/outcome without sensitive payload; alert abnormal batch size/frequency. | Modified list, duplicate IDs, expired/replayed approval, stale one row, oversized batch and concurrent approval all reject atomically. |
| T-APP-05: policy disabled silently activates old pending/rejected/suspended accounts. | Policy is prospective only; immutable registration snapshot; policy function never updates accounts. | Audit before/after policy and assert zero target-account mutations. | Toggle test with mixed account states proves no account/session/membership changes. |
| T-APP-06: verification, approval or rejection notification leaks data or is spoofed/replayed. | Hashed purpose-bound tokens, safe templates, outbox event in state transaction, no approval links that directly activate by GET. | Delivery retries/deduplication and provider failure alerts; never log tokens/body. | Replay, wrong purpose/account/email/host, failed email provider, duplicate outbox event and token-log redaction tests. |
| T-APP-07: support/admin role grants customer or tenant authority through IDOR/mass assignment. | Explicit platform permissions and DTO allowlists; no generic impersonation; tenant records excluded from support routes. | Audit denied object access and role changes. | Cross-customer IDOR, forged role/status/policy fields and support access to tenant business data deny. |

## Wider Phase 05 threat treatment

- **Unauthorized platform administration / privilege escalation:** exact
  `admin.hich.com`, verified hardware attestation/metadata, PostgreSQL current
  permission and account-version checks, least privilege, secure first-admin
  bootstrap, operation-bound step-up, independent approval, session
  revocation. A signed-MDS trust-policy foundation exists, but enrollment,
  provisioning and platform session authorization are not connected; all
  administrator access remains denied.
- **Account enumeration / false mailbox ownership:** generic registration and
  verification responses, bounded source/account limits, equivalent
  duplicate-safe behavior, purpose-bound tokens, no directory exposure to
  customers and independent verification of email ownership.
- **Broken function/object authorization and mass assignment:** explicit
  method-level permission and target-state checks, DTO allowlists, no
  persistence entity exposure, current authority at commit and negative
  per-role/per-object tests.
- **Company/subdomain takeover and routing confusion:** canonical ASCII
  normalization, globally unique reservation, reserved-name inventory,
  controlled hold/reuse, exact host mapping to company UUID, no user string to
  schema conversion and no arbitrary Host/forwarded-header authority.
- **Concurrent state changes, duplicate operations and replay:** row locking,
  unique constraints, optimistic versions, idempotency records, transaction
  digest and append-only audit. Required PostgreSQL unavailable means deny.
- **Plan/price or entitlement manipulation:** exact decimal/minor-unit values,
  immutable published plan snapshots, server-owned purchase terms; Phase 06
  verifies payment and owns entitlement. Phase 05 catalogue cannot activate
  paid access.
- **Stage 04 catalogue manipulation:** platform authorization is rechecked in
  database functions; runtime has no direct catalogue-table DML; draft
  revisions and expected product versions serialize changes; published plan
  terms and feature allocations are trigger-immutable; public readers exclude
  drafts. No current product is marked provisionable, and publish/retire
  operations stay fail-closed until platform-scoped step-up exists.
- **Unauthorized ownership transfer / invitation abuse:** company-bound
  single-use 24-hour invitation, encrypted transactional delivery, active
  inviter revalidation, exact `EMPLOYEE` role, account/password/email checks,
  no session or permissions before required MFA enrollment, replay rejection,
  independent approval for member state transitions, no self-promotion, no
  last-owner removal, and membership version/session invalidation. Ownership
  transfer remains unavailable until target acceptance and independent
  approval are atomic.
- **Support misuse / tenant data disclosure:** customer-owned ticket filtering,
  assigned scope, no impersonation, no direct tenant reads, redacted audit and
  access review.
- **Audit/notification integrity:** state and audit/outbox commit together;
  append-only security events; independent preservation and retention remain
  Phase 12 operational requirements.

## Mandatory inherited controls and residual risks

Argon2id, native Spring Security server sessions, Redis, host-bound
authentication, PostgreSQL-authoritative authorization, WebAuthn, restricted
TOTP/recovery, CSRF, exact Origin, restrictive CORS, session expiry/revocation,
step-up, independent dual approval, transaction-bound operation digests,
correlated audit, rate limits, fail-closed storage and DB least privilege all
remain in force. A valid stolen session cookie may replay within the existing
architecture's bounds; Phase 05 does not claim proof-of-possession. A compromised
shared application process remains a separate trust risk.

Do not expose a customer registration approval or platform-policy route until
the Phase 02 platform admin lifecycle and platform-scoped step-up/dual-approval
capabilities are complete, verified and authorized. Penetration testing and
production assurances remain Phase 11/12.

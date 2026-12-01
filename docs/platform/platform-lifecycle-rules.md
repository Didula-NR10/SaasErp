# Platform lifecycle rules

Status: proposed Phase 05 rules. Existing Phase 04 authentication and account
security requirements remain mandatory. No client-supplied state, role,
tenant, approval flag or paid status is authoritative.

## Customer registration and approval

1. Registration validates normalized identity, password, compromised-password
   screening and existing throttles; it creates no session, membership,
   entitlement or tenant.
2. The singleton policy is read from the PostgreSQL writer in the same
   transaction that inserts the account and immutable registration snapshot.
   Default is `manual_approval_required=true`. Missing, unavailable, duplicate
   or invalid policy state fails registration closed.
3. Every new account begins `PENDING_EMAIL`. The verification token is
   purpose/address/account-version-bound, expiring, single-use, stored as a
   digest, and rate-limited. Email verification records ownership but does not
   decide administrator approval.
4. If the registration snapshot requires manual approval, verification moves
   only to `PENDING_ADMIN_APPROVAL`. Only a currently authorized
   administrator may transition this verified state to `ACTIVE` or `REJECTED`.
5. If the snapshot does not require manual approval, verification may move to
   `ACTIVE` only when every other existing account-security check passes.
   Auto-activation confers no company membership, ERP entitlement, paid
   subscription or tenant access.
6. A policy toggle applies prospectively according to PostgreSQL commit order.
   Registrations concurrent with the toggle serialize on the policy row and
   record either the complete old or complete new policy version.
7. Existing active, pending, rejected, suspended and closed accounts keep
   their current state on policy change. Approval is an explicit separate
   operation, not a side effect of switching the policy off.
8. Rejection is terminal by default. A future appeal or correction flow must
   be separately authorized, audited and approved; it cannot silently erase
   rejection history.

## Account state transitions

| From | To | Preconditions and effects |
| --- | --- | --- |
| `PENDING_EMAIL` | `PENDING_ADMIN_APPROVAL` | Valid one-use verification token and snapshot requires approval; atomic token consume, timestamp, audit and verification notice. No authentication. |
| `PENDING_EMAIL` | `ACTIVE` | Valid verification token, snapshot disables manual approval, and all mandatory security checks pass. Increment security version and notify. |
| `PENDING_ADMIN_APPROVAL` | `ACTIVE` | Explicit `platform.accounts.approve`, current attested admin session, verified email and expected version; transactional audit/outbox; session invalidation. |
| `PENDING_ADMIN_APPROVAL` | `REJECTED` | Explicit `platform.accounts.reject`, same authority and expected-state check; bounded reason code, transactional audit/outbox, no login. |
| `ACTIVE` | `SUSPENDED` | Explicit authorized security/account action with reason, required step-up/dual approval; revoke current sessions/version-fence. |
| `SUSPENDED` | `ACTIVE` | Explicit authorized review; recheck email and all security policy; audit and session version bump. Never use as an approval shortcut. |
| `ACTIVE`/`SUSPENDED` | `CLOSED` | Customer-initiated or authorized closure, identity verification, legal/retention handling and session revocation. |
| `REJECTED`/`CLOSED` | Any state | No direct transition. A separately approved, explicit recovery/re-registration process must preserve history and cannot reuse an old verification token. |

Account suspension is not company suspension. A customer can be active while a
company is suspended or without a company. Company status is not subscription
status; subscription is not tenant provisioning; entitlement is not tenant
schema existence. Each belongs to its owning lifecycle/module.

## Approval, bulk operations and policy changes

Single approval/rejection must read current state and lock the account, compare
the expected security version, verify email, confirm the platform permission,
then update one allowed transition. An operation is successful exactly once.
Duplicate identical idempotency keys return the stored result; a different
request using the same key is rejected.

Bulk approval is restricted to an explicit list of distinct account UUIDs and
versions with a bounded cap (50 is a proposal subject to security review).
Bind the exact sorted list and expected states to a fresh step-up and an
independent approver's dual approval. Lock all rows in stable UUID order and
commit all or none. Changed, missing, unverified, rejected, already-active or
otherwise invalid rows abort the entire operation. Never expand a stored
search filter at execution time or allow partial success disguised as full
success.

Global policy changes require `platform.registration.policy.manage`, a
hardware-attested platform session, and fresh step-up bound to old/new value
and expected policy version. Persist an append-only policy-history row with
the exact value/version and a correlated security-audit event in the same
transaction. A separate approver is recommended; make that
requirement explicit in the approved platform permission policy before
implementation. The database policy function atomically validates authority,
version, operation digest, writes the new version and audit event. It does not
update account registrations, memberships or session states.

## Company, membership and catalogue rules

- V15 uses one authoritative membership state: `PENDING_ENROLLMENT`, `ACTIVE`,
  `SUSPENDED`, or `REMOVED`. Legacy `active=false` rows are migrated to
  `SUSPENDED`, never to an authority-bearing state. Session and authorization
  queries require `ACTIVE`; status changes increment the membership security
  version and invalidate old sessions.
- An invitation is company-bound and expires within 24 hours. It is fixed to
  `EMPLOYEE`, stores only a token digest, and queues encrypted delivery in the
  same transaction. Acceptance locks the company, invitation, account and
  inviter membership; checks active/verified account state, target email,
  expiry, one-use status and the inviter's current invite permission/version;
  then consumes the invitation and creates membership atomically.
- When account/company policy requires MFA, invitation acceptance creates
  only `PENDING_ENROLLMENT`. Existing MFA registration is narrowly allowed for
  that state; only successful factor enrollment changes the membership to
  `ACTIVE`. Password-only sign-in and company authorization are not allowed
  while enrollment is pending.
- Role changes reuse existing Phase 04 step-up/dual-approval and atomic
  company authorization. Suspend, reactivate and remove transitions require
  fresh step-up, independent dual approval, expected state and distinct
  requester/approver/target. Preserve no self-transition, last-owner
  protection and security-version invalidation.
- Ownership transfer is not exposed. The existing OWNER role remains
  authoritative; a dedicated operation must bind target acceptance and
  independent approval atomically before transfer APIs can be added.
- Subdomain labels are normalized and reserved atomically against a global
  unique key. No user label becomes a schema identifier. Hold/quarantine
  abandoned labels until an owner-approved reuse policy exists.
- Product and plan versions use optimistic concurrency. Published plan terms
  are immutable. Disabling catalogue availability prevents new purchase only;
  it does not disable existing entitlement or provisioning.
- Account, company, entitlement and provisioning state transitions have
  separate owners and explicit allowed transitions. Phase 05 does not trigger
  tenant provisioning.

## Notifications and audit

Enqueue verification, approval, rejection, suspension, recovery and security
notifications in the same transaction as the corresponding state change.
Use safe, versioned templates and opaque purpose-bound links; no secrets or
full internal rejection reasons in email. Delivery may retry and must
deduplicate by event identity. Provider failure is visible/alerted and does not
roll back an already committed decision; queued is not delivered.

Audit policy old/new values, actor, permission, target, version, result,
reason code and correlation. Audit denied decisions and bulk summary without
logging raw token, password, sensitive message or hidden tenant business data.
Audit is append-only and subject to independent preservation requirements.

## Catalogue release boundary (Stage 04)

- The public catalogue reads only available product metadata and published
  plan versions. Drafts are never public; missing product/plan configuration
  is unavailable, not a fabricated zero price or feature set.
- Product and plan-family identities are stable. Draft edits require the
  current revision and are serialized with a row lock; duplicate draft
  creation is idempotency-keyed. Integer minor units avoid floating-point
  prices and ISO currency codes are validated.
- Publication must validate all required pricing, period, support-tier,
  limits and implemented feature definitions. Published terms and feature
  allocations cannot be edited or deleted; retirement is a separate
  state-only transition.
- Product availability does not establish entitlement. Disabled products do
  not revoke existing paid access, and company product assignment is rejected
  unless the product is explicitly supported for provisioning.
- Current seed records are unconfigured and none of the four ERP products is
  declared provisioning-supported. Payment, entitlement and tenant creation
  remain Phase 06/07 responsibilities.
- Catalogue administration functions recheck the exact platform permission
  in PostgreSQL. HTTP routes require a platform-session authority which the
  current application cannot issue. Publication/retirement remain unavailable
  until platform-scoped step-up is implemented; company-scoped grants are not
  substitutes.

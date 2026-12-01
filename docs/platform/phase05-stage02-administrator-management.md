# Phase 05 Stage 02 — Platform administrator security

Status: partial implementation; Stage 02 is not complete and is not approved
for production use. This document records the bounded trust-verification
foundation that exists and the implementation gates that remain.

## Implemented trust foundation

- V20–V24 implement additive trusted bootstrap, administrator credentials,
  invitation, login challenge, platform session, step-up and independent
  registration-policy dual-approval database functions. HTTP routes expose
  bootstrap enrollment, password-plus-WebAuthn login options/assertion,
  policy request/approval and administrator invitation acceptance.

- The backend uses the maintained `webauthn4j-metadata` 0.31.11 module,
  matching the already installed WebAuthn4J core. FIDO Metadata Service
  signatures and the configured X.509 root chain are verified by that library;
  authenticator attestation certificate paths also use WebAuthn4J with
  revocation checking enabled.
- The MDS endpoint is fixed to `https://mds.fidoalliance.org/`. The HTTP client
  rejects redirects, applies connection/request timeouts, and limits response
  size. No user-controlled endpoint is accepted.
- A configured MDS root certificate is required before metadata can authorize
  an authenticator. `PLATFORM_FIDO_MDS_ROOT_CERTIFICATE` is empty by default;
  absent trust configuration produces an empty trust-anchor repository and a
  rejecting assurance policy.
- Signed metadata must be current, advance monotonically in PostgreSQL, contain
  exactly one entry for the AAGUID, include certified status and metadata trust
  roots, and identify hardware-only key protection and one unambiguous
  internal/external attachment hint. Revoked, compromised, uncertified,
  backup-eligible, backup-state, zero-AAGUID and unknown authenticators are
  rejected. The attachment classification is derived only from signed FIDO
  metadata, not client hints.
- The platform WebAuthn manager supports a restricted set of certificate
  attestation formats. It does not register `none` attestation or permit
  self-attestation. A custom registration assurance verifier requires
  authenticator UV and delegates AAGUID/backup-flag assessment to the metadata
  policy.
- Additive platform migration V10 creates a monotonic metadata snapshot
  function and seeds explicit administrator permission codes. Permission
  changes remain append-only audited; migration seed events use a null actor
  marker rather than attributing them to a user.

## Configuration and fail-closed behavior

Set `PLATFORM_FIDO_MDS_ROOT_CERTIFICATE` to an operator-managed file containing
the single trusted FIDO MDS root certificate. The web application must not
download or select its own trust root. The configured origin list must include
the exact HTTPS administrator origin before any future administrator route is
reachable. No trust root or physical security key is bundled in the repository.

The verifier and WebAuthn manager are now integrated with additive V20–V24
administrator bootstrap, credential, login-challenge and session functions.
Physical hardware acceptance remains a release gate. No administrator access
should be enabled by manually inserting a session row or bypassing the
application verifier.

## Stage 02 work still required

- Secure one-time super-administrator bootstrap and controlled invitations;
  enrollment tokens must be target-bound, short-lived, single-use and delivered
  through the existing notification outbox.
- Platform-scoped credential storage, registration/authentication challenges,
  login completion, Redis session binding, session provisioning, revocation
  and current-session authority mediation.
- Platform-scoped operation-bound step-up and independent dual approval for
  privileged grants, recovery and other sensitive operations.
- Role grant/revoke invariants, recovery workflow, audit/outbox integration,
  permission-checked APIs and administrator dashboard surfaces.
- PostgreSQL/Redis integration tests for those flows, transaction races,
  replay, revocation, exact-host behavior and runtime grants.
- A genuine signature-verified synthetic MDS/attestation fixture and authorized
  browser/hardware tests. Current unit tests use mocked signed-metadata
  boundaries; they do not prove external key or built-in platform authenticator
  compatibility.
- Production confirmation of `admin.hich.com` ownership, the approved MDS root,
  metadata update operations, independent operator staffing, recovery,
  penetration assessment and deployment grants.

## Verification evidence

The trust-policy unit tests cover freshness, metadata rollback, certification
and compromise status, hardware-bound metadata, attachment classification,
backup flags and missing trust configuration. The PostgreSQL migration test
checks V10's permission mapping, runtime grants and monotonic metadata function.
Passing these checks does not make the unfinished administrator lifecycle
available or satisfy the Stage 02 acceptance criteria.

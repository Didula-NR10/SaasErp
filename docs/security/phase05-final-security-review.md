# Phase 05 final security review

## Scope and evidence

This correction review inspected the administrator HTTP controllers, downstream
services, Spring Security filter chain and session repository, PostgreSQL
functions/grants in V1–V24, and installed Spring Security WebAuthn 7.2.0 and
WebAuthn4J 0.31.11.RELEASE bytecode with `javap`. The earlier 378-test result did
not establish administrator authentication correctness. It is superseded by the
executed regression evidence recorded below.

No V1–V24 migration, security scanner, Docker configuration or unrelated business
module was changed. Corrections use additive V25–V28. Existing worktree changes
were preserved; no commit, push, merge or Phase 06 work was performed.

## Redis session concurrency correction

The independent 401-test verification exposed a production persistence race in
`concurrentConsumptionHasExactlyOneWinner`; it was not caused by a shared mock
session. The complete Surefire trace reaches `RedisSessionMapper.getRequired`,
`RedisSessionRepository.findById`, and the real session filter's `commitSession`.
Installed Spring Session 4.2.0 bytecode confirms the interleaving:

1. Both requests load independent snapshots of the same pre-authentication Redis hash.
2. The PostgreSQL challenge update admits exactly one request.
3. The winner rotates its session with Redis `RENAME`.
4. The losing request's immediate attribute cleanup or last-access flush uses
   unguarded `HSET` on the retired key. This recreates an incomplete hash without
   `creationTime`, `maxInactiveInterval` and/or `lastAccessedTime`.
5. The filter resolves that original session ID during response commit; the
   mapper rejects its missing metadata and the request throws instead of returning 401.

`platform/identity/infrastructure/AtomicRedisSessionRepository.java` implements
Spring Session's repository contract with one Lua operation covering the source
key existence check, creation/rotation, delta write and expiration. A missing
source is an explicit stale-snapshot result; it cannot create or resurrect a
key. Unexpected Redis, serialization and mapping failures still propagate.
`config/HttpSessionConfig.java` retains real Redis, immediate persistence, the
existing namespace/hash encoding, the standard Spring Session filter and secure
cookie serializer. Its cookie resolver prevents a losing response from reissuing
a retired ID over the winner's cookie. `AuthenticationConfig.java` delegates
session-repository configuration to this focused configuration class.

The existing concurrent test now uses a test-only barrier after real Redis
session loading so both requests definitely overlap. It still requires exactly
one 200 and one 401, and also checks one database administrator session, a usable
rotated cookie, no old cookie from the loser, and deterministic late writes after
rotation and deletion. No exception is swallowed, requests are not serialized,
and no test or migration was removed or changed to bypass the race. All 401 existing tests are retained. Applied migrations V1–V28 are unchanged
by this correction.

## Confirmed findings and corrections

All findings below were confirmed in source. Production hardware/browser
compatibility is a separate acceptance gate.

| Finding and root cause | Correction and actual source locations | Regression evidence in `PlatformAdministratorAuthenticationIntegrationTest` |
| --- | --- | --- |
| Client boolean established step-up success; options were placeholder JSON | `PlatformAdminController`, `PlatformAdminService`, and `PlatformAdminCeremonies` now issue random native WebAuthn assertions and verify signatures, origin, RP and UV. V25 links each challenge to the session/account, the session credential and the existing permission/target/details/expiry row. The details digest includes expected state. Runtime execution of the old boolean function is revoked. | `cryptographicStepUpRequiredAndBooleanClaimRejected`, `failedStepUpCannotReplay`, `stepUpIsBoundToTheAdministratorSession` |
| Bootstrap/invitation accepted declared key, digest, format and AAGUID as hardware evidence | `PlatformAdminCeremonies` generates registration challenges after checking an operator authorization or invitation, binds the normalized email and server-generated account to the HTTP session, and invokes the existing strict `WebAuthnManager`. Only verified evidence supplies the key, ID, counter, AAGUID, attestation format and digest. Trusted metadata, certificate chains, UV, device-bound assurance and rejection of self/none attestation remain required. V27/V28 restrict issuance and completion; old raw completion functions lose runtime access. | `trustedEnrollmentDerivesHardwareProperties`, `invitationEnrollmentVerifiesAttestationAndLogin`, `untrustedSelfAttestationRejected`, `runtimeCannotCallObsoleteVerificationOrRawEnrollment`; trusted first-administrator initialization and HTTP enrollment run in `@BeforeAll` |
| Custom login never rotated the servlet session and manually published context inside a database transaction | `PlatformAdminLoginService` commits verified database state before invoking Spring's `ChangeSessionIdAuthenticationStrategy` and explicitly saving a fresh context with `HttpSessionSecurityContextRepository`. `PlatformSessionContext` is serializable for Redis. Failure clears authentication and pending state; synchronous publication failures revoke the completed database session. Session binding is random and absent from HTTP responses. | `genuineAssertionRotatesSessionAndRejectsOldCookie`, `invalidSignatureConsumesChallengeAndCreatesNoSession` |
| Verification exceptions rolled back login challenge consumption | A separate `REQUIRES_NEW` transaction commits atomic challenge consumption before parsing/verifying the assertion. Signature verification, credential updates and session creation share the subsequent transaction. The same durable consumption model applies to enrollment and step-up. PostgreSQL finalizers reject replay and expire ceremonies. | `invalidSignatureConsumesChallengeAndCreatesNoSession`, `successfulChallengeCannotReplay`, `concurrentConsumptionHasExactlyOneWinner`, `expiredChallengeCannotAuthenticate`, `failedStepUpCannotReplay` |
| Counter was reset to zero, credential save threw, SQL fabricated increments, and stored attestation was empty | `PlatformAdminLoginService` reconstructs the native record from persisted verified attestation and its current counter. `UserCredentialRepository.save` persists the verified update with a compare-and-set under credential locks. V25 removes fabricated increments; V28 persists original registration evidence needed by the installed assertion adapter. Positive counters must increase; zero-to-zero remains valid. Legacy declaration-only credentials are ineligible. | `signatureCounterCannotRegress`, `authenticatorWithoutCountersCanLoginRepeatedly`, `concurrentCredentialUpdatesCannotAcceptTheSamePositiveCounter`, all genuine-assertion tests |
| Only one recent credential was allowed | Login options include all eligible registered credentials. The assertion ID must belong to the challenge snapshot and a current eligible credential for the same account. The verifier receives the restored allowlist and compares the verified user handle with the account's binary UUID handle. | `eitherOfTwoQualifyingAuthenticatorsCanLogin`, `revokedCredentialCannotFinishExistingChallenge` |
| Restored administrator sessions checked only hostname; logout did not revoke their database authority | The explicit `IdentityRepository` contract now validates administrator sessions against PostgreSQL on restoration and revokes them on logout. `SessionAuthorityFilter` fails closed for stale/revoked credentials/accounts/sessions. V25/V28 strengthen the SQL authorizer and require persisted registration evidence. | `revokedCredentialInvalidatesRestoredSession`, `logoutRevokesDatabaseAndRedisSession` |
| Independent policy approval omitted the approver's operation digest | V25 preserves distinct requester/approver, expected-version and fresh-apply requirements and additionally compares the approver step-up details with the approval request. Controller SQL orchestration moves into `PlatformAdminService`. | `registrationPolicyRequiresIndependentApprovalAndFreshOperationBoundAssertions` exercises request, self-approval rejection, different-operation rejection, independent approval and HTTP application |
| Real database paths had unsupported `Instant` bindings, missing role-audit attribution and inconsistent session timestamps | `PlatformAdminService` binds JDBC timestamps. V26 captures one session time to satisfy the exact eight-hour constraint. V28 attributes verified enrollment grants to the new account without disabling audit triggers and refuses existing-account takeover. Sensitive request/principal `toString` methods are redacted. | Trusted bootstrap setup, invitation/login, session-fixation and independent-policy HTTP tests |

The modified source files are under
`Backend/src/main/java/com/saaserp/erp/platform/administration/`,
`platform/authorization/domain/PlatformSessionContext.java`,
`platform/identity/application/IdentityRepository.java`,
`platform/identity/infrastructure/{JdbcIdentityRepository,SessionAuthorityFilter}.java`
and `config/AuthenticationConfig.java`. Additive SQL lives in
`Backend/src/main/resources/db/migration/platform/V25__*` through `V28__*`.

## Integration-test boundaries

The dedicated suite exercises the actual MVC/security filters, CSRF, HTTPS host
and origin checks, JSON endpoints, real PostgreSQL and real Redis sessions. Its
synthetic authenticator produces genuine EC signatures and packed attestations
under a strictly test-scoped CA. Cryptographic verification is not mocked.
The test CA/private key and trusted test AAGUID are unavailable to production
configuration. The test-only certificate verifier disables online revocation
because these synthetic certificates have no revocation service; production
certificate-path and FIDO metadata controls remain unchanged.

The multiple-authenticator test adds a signed synthetic credential fixture using
the restricted test migrator; both positive sessions are obtained through actual
HTTP login assertions. No positive administrator login depends on a directly
inserted database session. Existing narrow SQL-authorizer tests retain their
session fixtures and now include matching credential evidence.

The policy workflow enrolls and authenticates a second administrator through
HTTP. A trusted test operator assigns its independent approver role. The final
HTTP policy mutation is checked inside a rollback-only transaction so immutable
policy history and the shared test database's policy are preserved. No immutable
history trigger is disabled.

Unauthorized support status mutation remains covered by
`supportMutationRequiresAuthenticatedPlatformSession`; existing support scope,
company-session binding and least-privilege migration tests are preserved.

## Executed verification

| Executed run | Tests | Failures | Errors | Skipped | Outcome |
| --- | ---: | ---: | ---: | ---: | --- |
| Unchanged failing method, before correction | 1 | 0 | 0 | 0 | Passed once; the independently observed race was intermittent |
| Corrected failing method, each of five consecutive runs | 1 per run | 0 | 0 | 0 | Five BUILD SUCCESS results, with deterministic concurrent Redis snapshots |
| Complete administrator authentication class | 23 | 0 | 0 | 0 | BUILD SUCCESS |
| Complete offline `clean verify` after correction | 401 | 0 | 0 | 0 | BUILD SUCCESS |

All commands used:

```sh
cd /workspace/Backend
export MAVEN_OPTS='-Xms64m -Xmx768m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC'
# First, only the originally failing method; then five corrected-method runs:
mvn -o -B -ntp -DforkCount=0 -Dtest=PlatformAdministratorAuthenticationIntegrationTest#concurrentConsumptionHasExactlyOneWinner test
# After all five corrected runs passed:
mvn -o -B -ntp -DforkCount=0 -Dtest=PlatformAdministratorAuthenticationIntegrationTest test
# After the full class passed:
mvn -o -B -ntp -DforkCount=0 clean verify
```

The full clean verification retained all 401 tests, including the architecture,
restricted database privilege, tenant isolation, Redis, authentication and
administrator concurrency regressions. No failures, errors or skips remain in
the final run. This result supersedes the earlier incomplete resource-blocked
verification and the independent run with one administrator concurrency error.
No resource blocker occurred in this final run.

Retained execution logs: `/tmp/phase05-session-race-baseline.log`,
`/tmp/phase05-session-race-fixed-1.log` through `-5.log`,
`/tmp/phase05-session-race-class.log`, and
`/tmp/phase05-session-race-clean-verify.log`. Final per-class Surefire reports are
under `Backend/target/surefire-reports/`.

Changed files for this concurrency correction:

- `Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AtomicRedisSessionRepository.java`: atomic Redis creation, rotation, delta writes and expiry; stale snapshots cannot resurrect keys.
- `Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java`: Spring Session repository wiring and prevention of retired-cookie reissuance.
- `Backend/src/main/java/com/saaserp/erp/config/AuthenticationConfig.java`: delegates session persistence wiring to the focused configuration.
- `Backend/src/test/java/com/saaserp/erp/platform/administration/PlatformAdministratorAuthenticationIntegrationTest.java`: deterministic parallel session loading and stronger persistence/cookie assertions within the existing test.
- `docs/security/phase05-final-security-review.md` and `docs/platform/phase05-final-acceptance-report.md`: root cause and final verification evidence.

All applied migrations V1–V28, dependencies, Docker infrastructure and CI
configuration are unchanged by this correction. No tests were removed, disabled
or skipped, and no commit or push was performed.

## Acceptance gates and limits

- Genuine external security keys, platform authenticators/Windows Hello,
  browser compatibility, production metadata freshness and certificate
  revocation behavior require operator/hardware acceptance.
- Credentials enrolled through the former declaration-only path lack verified
  registration evidence and cannot authenticate. They require trusted operator
  recovery and fresh verified enrollment; their declared keys/AAGUIDs must never
  be backfilled as trusted evidence. Existing customer/business data is preserved.
- Runtime credentials cannot initiate first-administrator bootstrap. An operator
  must call the restricted bootstrap function using the authorized operator
  identity. Additional super-administrator assignment remains an independent
  operator responsibility, not a self-service invitation privilege.
- Java is the cryptographic trust boundary. PostgreSQL's narrowly granted
  finalizers enforce state/operation binding; they do not independently verify
  WebAuthn signatures or protect against a compromised application database role.
- Billing/subscriptions, tenant provisioning and Phase 06 remain outside scope.
  Provider delivery and production operational acceptance remain release gates.

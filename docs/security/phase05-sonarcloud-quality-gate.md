# Phase 05 SonarCloud Quality Gate Correction

## Duplication root cause and scope

The PR #5 analysis reported 19.4% duplicated lines. Sonar's duplication API identifies repeated PostgreSQL function bodies across versioned migrations: functions are intentionally redefined as authorization, lifecycle, audit, and cryptographic controls are hardened. Each Flyway migration is an immutable historical step. Editing an earlier body or extracting it into a mutable shared SQL include changes its checksum or makes old migration meaning depend on later files.

The CPD-only `sonar.cpd.exclusions` property therefore retains its original ten exact Phase 04 paths and adds only the fourteen exact Phase 05 migration files reported as participating in duplicate blocks. This does not exclude files from reliability, security, or maintainability analysis. No wildcard, broad SQL directory exclusion, migration edit, application-code exclusion, or quality-gate change is used.

| Exact added migration path | Reviewed duplicated definitions / reason |
| --- | --- |
| `Backend/src/main/resources/db/migration/platform/V10__platform_admin_authenticator_trust.sql` | `audit_authorization_change()` is repeated in V11 while the audit trigger contract is extended for new permissions. |
| `Backend/src/main/resources/db/migration/platform/V11__customer_registration_lifecycle_and_company_foundation.sql` | Audit trigger and audit-recording functions are carried forward and extended; customer registration/token functions are later replaced by V12 and V15. |
| `Backend/src/main/resources/db/migration/platform/V12__require_verification_delivery_for_customer_registration.sql` | `register_customer()` and registration-policy read behavior are redefined to require encrypted verification delivery and authenticated policy reads. |
| `Backend/src/main/resources/db/migration/platform/V14__product_catalog_and_versioned_plans.sql` | The audit-recording function is redefined for catalogue actions; Sonar also identifies repeated catalogue projection/query scaffolding within this immutable migration. |
| `Backend/src/main/resources/db/migration/platform/V15__membership_lifecycle_and_invitations.sql` | Audit, company-session authorization, MFA, account-token, and role-assignment functions are carried forward for the membership lifecycle and invitation security changes. |
| `Backend/src/main/resources/db/migration/platform/V17__secure_stage06_mutations.sql` | Initial support mutation bodies are retained historically; V18 replaces/hardens the support-ticket functions with session and assignment checks. |
| `Backend/src/main/resources/db/migration/platform/V18__harden_stage06_support_authorization.sql` | Hardened support function bodies repeat their V17 predecessors because changing their authorization contract is an additive migration. |
| `Backend/src/main/resources/db/migration/platform/V20__platform_administrator_bootstrap_enrollment_sessions_policy.sql` | Bootstrap, invitation, administrator-session, and policy mutation bodies are later replaced as credentials and WebAuthn ceremonies become bound to verified evidence. |
| `Backend/src/main/resources/db/migration/platform/V22__bind_platform_admin_login_credentials.sql` | Bootstrap and invitation completion functions are recreated to persist the raw credential ID in addition to its digest. |
| `Backend/src/main/resources/db/migration/platform/V23__registration_policy_independent_dual_approval.sql` | Policy request, approval, and apply functions are introduced/redefined for independent dual approval; V24/V25 harden these operations. |
| `Backend/src/main/resources/db/migration/platform/V24__harden_policy_approval_and_bootstrap.sql` | Policy request/apply and bootstrap functions repeat their predecessors to bind requests and step-up to exact operation details and prevent collisions. |
| `Backend/src/main/resources/db/migration/platform/V25__administrator_cryptographic_ceremonies.sql` | Administrator session, ceremony, step-up, enrollment, and policy-approval functions replace earlier trust-in-boolean flows with verified cryptographic ceremony state. |
| `Backend/src/main/resources/db/migration/platform/V26__administrator_session_timestamp_consistency.sql` | `create_platform_administrator_session()` is recreated to use one captured timestamp consistently with the database constraint. |
| `Backend/src/main/resources/db/migration/platform/V28__persist_verified_administrator_registration_evidence.sql` | Enrollment, credential eligibility, session lookup/authorization, and session creation functions are redefined to persist and require verified attestation evidence. |

The previous exact ten paths remain unchanged. At the end of Phase 05, the
security test contained a separately maintained literal 24-path expected list,
checked equality and uniqueness, and rejected wildcard paths; it did not
derive expected paths from the configuration or migration directory.

### Subsequent billing migration exclusions

The current configuration retains those 24 paths and adds only these three
individually reviewed billing migrations. Their duplicated function bodies are
necessary because applied Flyway migrations cannot be edited or refactored
without changing checksums or the upgrade path. The exclusion remains
`sonar.cpd.exclusions` only; reliability, security, and maintainability
analysis remain enabled.

| Exact added migration path | Duplication-only rationale |
| --- | --- |
| `Backend/src/main/resources/db/migration/billing/V4__commit_expired_order_cancellation_outcomes.sql` | Replaces immutable `billing.cancel_order` so expiry state, idempotency, and financial audit evidence commit together instead of being rolled back by an exception. |
| `Backend/src/main/resources/db/migration/billing/V6__cast_order_read_results_to_text.sql` | Replaces the immutable order read/list functions with explicit PostgreSQL text casts required to match their declared table-function result types. |
| `Backend/src/main/resources/db/migration/billing/V7__fix_create_order_feature_snapshot_coalesce.sql` | Replaces immutable `billing.create_order` to use SQL `COALESCE` syntax rather than the invalid `pg_catalog.coalesce` function call, preserving the existing transaction, authorization, idempotency, audit, and outbox logic. |

The independent Node.js guard now asserts all 27 exact paths literally,
including the original 24 plus these three billing paths. It checks exact
order, uniqueness, and wildcard absence without reading its expected list
from `.sonarcloud.properties`.

## Reliability findings and individual SonarCloud dispositions

The SonarCloud PR #5 issue API identified these rules:

- `plsql:DeleteOrUpdateWithoutWhereCheck` — V11 line 15 and V15 line 4.
- `plsql:CharVarchar` — V20 lines 87 and 94.

### V11 line 15 — accounts lifecycle backfill

Target: every existing row in `platform.accounts`. The pre-V11 status constraint allowed `PENDING`, `ACTIVE`, and `DISABLED`; V11 maps pending accounts to `PENDING_EMAIL` or `PENDING_ADMIN_APPROVAL` based on `email_verified`, maps `DISABLED` to `SUSPENDED`, and preserves every other status using `ELSE status`. It never promotes a pending or disabled account to active. The newly installed `account_security_changed` trigger increments `security_version` for every updated row, intentionally invalidating pre-existing account sessions so clients must reauthenticate against the new lifecycle state.

This is a one-time migration backfill required before the new status constraint is installed. It preserves account identity and credentials; the explicit state mapping is the only account status change. Existing migration integration tests establish the final lifecycle schema and application state constraints but do not seed legacy account rows before V11, so they do not independently execute/assert this backfill against populated legacy data.

**Recommended disposition:** accept this intentional full-table migration update (or mark it Won't Fix if that is the available SonarCloud disposition), not a code defect.

Ready-to-paste explanation:

> Intentional one-time Flyway backfill of every pre-existing platform.accounts row before replacing the legacy status constraint. PENDING maps only to PENDING_EMAIL or PENDING_ADMIN_APPROVAL according to persisted email verification; DISABLED maps to SUSPENDED; all other states are preserved. No account is activated. The new security-version trigger intentionally fences existing sessions so they must reauthenticate under the new lifecycle rules. Applied migrations are immutable, and this migration must transform all legacy rows before the new constraint is added.

### V15 line 4 — membership lifecycle backfill

Target: every existing row in `platform.company_memberships`. The old `active` boolean is the source of truth; V15 maps `true` to `ACTIVE` and `false` to `SUSPENDED`, adds the lifecycle constraint, then drops the old boolean. This preserves current authority exactly: false rows do not become active, and true rows remain active. The old membership security trigger watches `active`, not the newly added `membership_status`, and is replaced after the backfill.

This is a one-time full-table conversion required before dropping the legacy column. Existing `DatabaseMigrationIntegrationTest.membershipLifecycleMigrationRemovesLegacyBooleanAndProtectsInvitationSecrets` verifies the resulting schema and restrictions, but does not insert legacy rows before applying V15; it does not independently assert row-by-row backfill behavior.

**Recommended disposition:** accept this intentional full-table migration update (or mark it Won't Fix if available), not a code defect.

Ready-to-paste explanation:

> Intentional one-time Flyway conversion of every pre-existing company_memberships row before removing the legacy active column. The mapping is authority-preserving: active=true becomes ACTIVE and active=false becomes SUSPENDED, so no inactive membership gains access. The old column is dropped only after its value has been copied into the constrained lifecycle state. The migration is immutable and the full-table transformation is required for every existing membership.

### V20 line 87 — `details_digest char(64)`

Rule `plsql:CharVarchar` recommends Oracle's `VARCHAR2`; the repository database and migration syntax are PostgreSQL. `details_digest` stores a fixed-width 64-character lowercase SHA-256 hexadecimal digest. PostgreSQL `CHAR(64)` (`character(64)`) is a supported fixed-width type and blank-pads shorter input; the digest producers supply canonical 64-character hex values. Replacing it with `VARCHAR2` would be invalid PostgreSQL syntax. V20 is immutable and must not be edited.

**Recommended disposition:** mark False Positive (or the equivalent accepted disposition).

Ready-to-paste explanation:

> False positive: this migration targets PostgreSQL, not Oracle PL/SQL. The field stores a fixed-width, 64-character lowercase SHA-256 hexadecimal details digest; PostgreSQL CHAR(64) is intentional. VARCHAR2 is Oracle-specific and is not a valid PostgreSQL type. Do not alter the applied migration.

### V20 line 94 — `idempotency_digest char(64)`

This field likewise stores a fixed-width, canonical SHA-256 hex digest for the unique requester/idempotency key. PostgreSQL `CHAR(64)` is intentional; the `VARCHAR2` recommendation is Oracle-specific and invalid for this PostgreSQL migration. The functions that create administrator invitations validate token and idempotency digest input as exactly 64 lowercase hex characters before insertion. V20 is immutable.

**Recommended disposition:** mark False Positive (or the equivalent accepted disposition).

Ready-to-paste explanation:

> False positive: this migration targets PostgreSQL, not Oracle PL/SQL. The field stores a fixed-width, 64-character lowercase SHA-256 hexadecimal idempotency digest; PostgreSQL CHAR(64) is intentional and the application/database boundary validates canonical digest input. VARCHAR2 is Oracle-specific and invalid PostgreSQL syntax. Do not alter the applied migration.

## Manual SonarCloud actions and verification boundary

No SonarCloud issue status or project setting was changed remotely in this task. To apply the CPD correction to open PR #5 before the revised `.sonarcloud.properties` is active from the default branch, an authorized project administrator must set the exact 27 paths from that file at **Administration → General Settings → Analysis Scope → Duplication → Duplication Exclusions**. Do not substitute a wildcard. Individually review and accept the four issue dispositions above in the PR's SonarCloud issue list, then rerun analysis and verify both duplication and reliability gate conditions.

The repository-side Node.js guard suite and local diff checks are reported separately from this required remote SonarCloud rerun. No claim is made that the quality gate is now green.

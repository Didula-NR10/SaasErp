**Phase 07 Stage 00 is complete as a read-only audit.** The existing foundations support proceeding to an approved security design stage. They do **not** yet support enabling tenant provisioning or claiming database-enforced isolation against compromised shared runtime credentials.

No files, migrations, infrastructure or Git state were changed. Stage 01 has not begun.

**1. Executive summary**

The most important conclusion is explicit:

**Compromised shared runtime credentials can access another tenant schema wherever those credentials have privileges.** The shipped test configuration grants the same runtime login access to two tenant schemas. Fully qualified SQL can read both, regardless of the active tenant context or `search_path`.

Existing routing, membership checks, connection cleanup and cache namespacing provide substantial protection against application mistakes and unauthorized requests through supported application boundaries. They do not sandbox arbitrary SQL or compromised application code.

Phase 06 provides a strong reusable provisioning boundary: verified-payment allocation, a transactional outbox, bounded claims, lease tokens, retry exhaustion and readiness-gated subscription activation. Missing Phase 07 components include the dedicated execution identity, tenant registry, actual provisioning worker, migration orchestration, downstream fencing and recovery.

No confirmed Critical exploit was established in this audit. Several High findings are **verified architectural limitations or implementation gaps that must be resolved before provisioning exposure**, rather than demonstrated attacks against a deployed system.

**2. Existing architecture and authoritative sources**

| Area                 | Authoritative evidence and interpretation                                                                                                                                                                                                         |
| -------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Modular monolith     | [ADR-0001 (line 10)]\(/workspace/docs/adr/0001-modular-monolith.md:10): one Spring Boot application with explicit module boundaries.                                                                                                              |
| Database topology    | [ADR-0002 (line 9)]\(/workspace/docs/adr/0002-schema-per-tenant.md:9): one PostgreSQL database, one schema per company, separate platform/billing schemas. It explicitly warns that schemas alone do not guarantee security.                      |
| Dependency direction | [ADR-0003 (line 10)]\(/workspace/docs/adr/0003-clean-architecture.md:10): pragmatic Clean Architecture, application repository ports and infrastructure implementations.                                                                          |
| Authentication       | [ADR-0004 (line 7)]\(/workspace/docs/adr/0004-authentication-and-session-architecture.md:7): native Spring Security sessions backed by Redis; PostgreSQL is authoritative. Browser JWT/DPoP architecture was superseded.                          |
| Roadmap              | [Authoritative roadmap crosswalk (line 7)]\(/workspace/docs/security/security-requirements-traceability-matrix.md:7): Phase 07 includes tenant activation, stronger database privileges, separate tenant persistence and transaction fences.      |
| Phases 01–03         | Completed milestones in the crosswalk; current architecture, routing, pool-reset, cache and migration documents define their delivered boundaries.                                                                                                |
| Phases 04–05         | Authentication/MFA handoffs and [Phase 05 final acceptance (line 94)]\(/workspace/docs/platform/phase05-final-acceptance-report.md:94) establish the later implemented controls and retained release gates.                                       |
| Phase 06             | [Final acceptance (line 141)]\(/workspace/docs/billing/phase06-stage08-final-acceptance.md:141) and [subscription handoff (line 57)]\(/workspace/docs/billing/phase06-stage05-subscriptions-entitlements.md:57) define the provisioning contract. |

The repository’s `backendarch.txt` is a legacy proposed tree using `com.hich`; it is not authority over `AGENTS.md`, accepted ADRs or current source.

The existing **594/594 Java test evidence** is recorded in the [canonical checkpoint (line 890)]\(/workspace/docs/security/phase06-devsecops-git-checkpoint.md:890). Read-only Git comparison found no Backend changes between that implementation baseline and current HEAD. Those results are historical regression evidence, not verification of unimplemented Phase 07 behavior.

**3. Verified security controls**

“Verified” here means confirmed in source and, where noted, existing test definitions. No tests or live database privilege probes were executed during this audit.

| Control                             | Evidence                                                                                                                                                                                                                                                                                                                                                   |
| ----------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Canonical schema identifiers        | [TenantSchemaIdentifier (line 14)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/domain/TenantSchemaIdentifier.java:14) preserves all UUID bits and generates the fixed 39-character `tenant_<32 lowercase hex>` identifier. It does not derive schemas from subdomains.                                                                 |
| Missing context fails closed        | [TenantContextHolder (line 23)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/application/TenantContextHolder.java:23) rejects tenant switching inside an active scope; scopes are thread-confined and not inherited by asynchronous work.                                                                                               |
| Connection identity matches context | [TenantConnectionProvider (line 63)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/TenantConnectionProvider.java:63) checks the requested UUID against the current context before borrowing.                                                                                                                  |
| Runtime admission checks            | The provider checks exact login identity, role membership, dangerous role attributes and absence of database CREATE/TEMP privileges.                                                                                                                                                                                                                       |
| Pool cleanup                        | [PostgresSessionState (line 45)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/PostgresSessionState.java:45) requires an idle connection, executes `DISCARD ALL`, restores settings and verifies session state. Unsafe connections are evicted rather than ordinarily returned.                               |
| No public-schema fallback           | Tenant routing checks schema existence and privileges, then verifies the effective path. Metadata connections use a catalog baseline.                                                                                                                                                                                                                      |
| Tenant cache keys and bounded TTL   | [TenantCacheKey (line 14)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/cache/application/TenantCacheKey.java:14) uses the trusted current context. [RedisTenantCache (line 26)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java:26) writes value and expiration atomically.         |
| Current membership validation       | [SessionAuthorityFilter (line 86)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/SessionAuthorityFilter.java:86) revalidates the session through PostgreSQL before binding tenant context.                                                                                                                            |
| Host/Origin enforcement             | [HostPolicy (line 27)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/HostPolicy.java:27) requires one configured canonical Host, secure transport and the appropriate exact Origin.                                                                                                                                   |
| Default-deny routes                 | [AuthenticationConfig (line 157)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/AuthenticationConfig.java:157) explicitly permits supported boundaries and denies unmatched requests.                                                                                                                                                           |
| Secure cookies                      | [Cookie configuration (line 84)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/AuthenticationConfig.java:84) uses `__Host-HICHSESSION`, Secure, HttpOnly, `/` and SameSite Strict.                                                                                                                                                              |
| Administrator protections           | Later migrations revoke obsolete boolean/raw administrator entry points; [V25 (line 88)]\(/workspace/Backend/src/main/resources/db/migration/platform/V25__administrator_cryptographic_ceremonies.sql:88) also revokes ordinary runtime bootstrap initiation. Cryptographic enrollment, operation-bound step-up and independent approvals are implemented. |
| Financial authorization             | Verified retrieval, immutable transaction ownership, transactional allocation/audit/outbox and restricted readiness functions are present.                                                                                                                                                                                                                 |
| Migration separation                | [FlywayConfig (line 17)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java:17) uses separate exact platform/billing locations, validation, disabled clean, disabled automatic baseline and disabled schema creation.                                                                                                              |

**4. Security findings**

The stage references below use the proposed map in section 11.

**P07-01 — High — Verified shared-runtime isolation limitation**

- **Source:** [Tenant fixture grants (line 48)]\(/workspace/infrastructure/postgres/04_create_test_tenant_fixtures.sql:48), particularly the SELECT grants at line 74; [documented boundary (line 250)]\(/workspace/docs/architecture/connection-pool-isolation.md:250).
- **Implementation:** One runtime login has privileges in both tenant fixture schemas.
- **Consequence:** Stolen credentials can issue qualified SQL against either granted schema. Future DML grants would similarly permit corresponding cross-schema writes.
- **Mitigation:** Membership validation, context matching, restricted roles, schema validation and pool cleanup protect supported execution paths.
- **Required remediation:** Select and prove a database privilege model matching the credential-compromise threat model. Do not treat `search_path`, a caller-set tenant variable or a universally switchable role as authorization.
- **Stage:** 01 design; 02 implementation.
- **Evidence required:** Negative tests using actual tenant credentials and qualified SQL; role-switching, ownership, default-ACL and privileged-function abuse tests.

PostgreSQL separates schema name resolution from privileges; an authorized role can reference objects by qualified name. [PostgreSQL schema documentation](https://www.postgresql.org/docs/17/ddl-schemas.html).

**P07-02 — High — Verified migration-credential co-residency; compromise risk**

- **Source:** [Application configuration (line 17)]\(/workspace/Backend/src/main/resources/application.properties:17), [Flyway construction (line 17)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java:17).
- **Implementation:** The application configuration supplies both runtime and central migration credentials.
- **Consequence:** Application-process compromise can expose more powerful migration credentials, even though the runtime database role cannot assume the migrator role.
- **Mitigation:** Credentials are separate environment variables; migrators have restricted attributes and no database CREATE/TEMP privilege.
- **Required remediation:** Define controlled credential delivery and execution for privileged migration/provisioning work. Do not add tenant-provisioning credentials to ordinary web execution without an explicit trust-boundary decision.
- **Stage:** 01–02.
- **Evidence required:** Deployment secret-access matrix and process/identity verification showing which execution boundary receives each credential.

This does not imply that merely stealing the runtime database password also reveals environment variables.

**P07-03 — High — Verified tenant lifecycle and admission gap**

- **Source:** [Provider schema admission (line 36)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/TenantConnectionProvider.java:36), [company lifecycle tables (line 140)]\(/workspace/Backend/src/main/resources/db/migration/platform/V11__customer_registration_lifecycle_and_company_foundation.sql:140), [inactive tenant persistence boundary (line 3)]\(/workspace/docs/architecture/hibernate-tenant-routing.md:3).
- **Implementation:** Company administrative states and billing readiness exist, but there is no implemented tenant registry/provisioning state machine. Routing checks physical existence and ACLs, not a tenant/product `READY` state.
- **Consequence:** Enabling routing without additional admission controls could expose partially migrated or quarantined resources.
- **Mitigation:** Tenant persistence is deliberately not registered; no real provisioner exists.
- **Required remediation:** Establish a company-bound registry, separate product readiness and migration state, and fail-closed admission. Company ACTIVE, paid eligibility and tenant READY must remain distinct.
- **Stage:** 02–03, with routing in 05.
- **Evidence required:** Denial for absent, pending, failed, quarantined and mismatched registry states; central operations must continue without tenant context.

**P07-04 — High — Verified readiness-check mismatch; activation race risk unverified**

- **Source:** [Eligibility function (line 3)]\(/workspace/Backend/src/main/resources/db/migration/billing/V19__current_provisioning_eligibility.sql:3), [readiness acknowledgement (line 183)]\(/workspace/Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql:183).
- **Implementation:** Eligibility checks product availability/support. Acknowledgement checks lease, company, order and purchaser authority, but does not repeat that product check or verify a persisted tenant-resource generation. Authority rows checked through ordinary EXISTS predicates are not all locked through finalization.
- **Consequence:** State can change after eligibility succeeds. A trusted but faulty worker could start paid time after eligibility changes or report readiness without durable resource evidence.
- **Mitigation:** Narrow EXECUTE authority, token expiry, payment/account/membership checks and transactional activation/audit.
- **Required remediation:** Specify an atomic Phase 07 finalization fence with the approved current-eligibility policy and validated resource/migration generation. Use additive changes only.
- **Stage:** 01 design; 05 implementation.
- **Evidence required:** Product withdrawal, suspension and payment-review races between eligibility, resource completion and acknowledgement; false readiness must never consume paid time.

No live race or browser-exploitable bypass was demonstrated.

**P07-05 — High — Verified missing downstream fencing and recovery**

- **Source:** [Billing lease implementation (line 169)]\(/workspace/Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql:169), [explicit Phase 07 exclusions (line 151)]\(/workspace/docs/billing/phase06-stage08-final-acceptance.md:151).
- **Implementation:** Billing claims and acknowledgements are fenced. No implemented worker fences tenant DDL/migrations, records checkpoints, handles partial completion or quarantines uncertain resources.
- **Consequence:** A worker outliving its 45-second billing lease could continue privileged work after another worker takes over. Crash/retry handling could duplicate or damage partially created resources.
- **Mitigation:** Durable events, bounded retries, immutable financial evidence and stale acknowledgement rejection already exist.
- **Required remediation:** Company-level serialization, resource generation fencing, resumable checkpoints, explicit failure classification and quarantine.
- **Stage:** 03–04.
- **Evidence required:** Crash injection before/after each durable step; expired-worker rejection; concurrent events for the same company; recovery from partially applied migration chains.

Flyway transactions do not make an entire provisioning workflow atomic: migrations ordinarily commit individually, and some statements require nontransactional execution. [Flyway transaction handling](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/migration-transaction-handling).

**P07-06 — High — Verified shared Redis development configuration; production exposure unverified**

- **Source:** [Redis Compose configuration (line 87)]\(/workspace/compose.yml:87), [shared connection factory (line 14)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/RedisTenantCacheConfig.java:14), [session serialization (line 22)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java:22).
- **Implementation:** Development uses a shared password-protected Redis service; no command/key ACL separation is declared. Session persistence can use Java serialization.
- **Consequence:** Compromised shared Redis credentials can bypass key prefixes and affect other tenants or session storage. Malicious serialized session data introduces a further conditional deserialization risk; no gadget exploit was established.
- **Mitigation:** Context-derived cache keys, bounded TTLs, PostgreSQL session revalidation and no positive entitlement cache.
- **Required remediation:** Define command/key/channel ACLs and separate authentication, cache and worker authority where required, using the existing Redis service. Treat session storage as trusted security data.
- **Stage:** 01 design; 05/06 verification; deployment controls remain Phase 12.
- **Evidence required:** Actual ACL denial tests across namespaces and dangerous commands, session-tampering tests, transport and credential-scope verification.

Redis key patterns alone do not restrict whole-database commands; command permissions must also be constrained. [Redis ACL documentation](https://redis.io/docs/latest/operate/oss_and_stack/management/security/acl/).

**P07-07 — Medium — Verified hostname publication gap; proxy posture unverified**

- **Source:** [Reservations table (line 148)]\(/workspace/Backend/src/main/resources/db/migration/platform/V11__customer_registration_lifecycle_and_company_foundation.sql:148), [static HostPolicy (line 13)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/HostPolicy.java:13), [forwarded-header policy (line 101)]\(/workspace/Backend/src/main/resources/application.properties:101).
- **Implementation:** Database uniqueness and reservation states exist. No complete provisioning-to-host-publication lifecycle or enforced reserved-label service was found. Allowed origins are operator-configured.
- **Consequence:** Future onboarding could reserve privileged names incorrectly, publish an inconsistent company mapping or leave provisioned companies unreachable.
- **Mitigation:** Exact host allowlist, unique hostname/subdomain constraints, company-bound sessions and forwarded headers having no authority.
- **Required remediation:** Define reserved labels, ownership/reassignment rules and atomic publication. Establish the TLS/proxy/direct-backend boundary before exposure.
- **Stage:** 01 policy; 02 reservations; 05 routing.
- **Evidence required:** Concurrent reservation tests, privileged-label denial, mapping consistency, spoofed forwarded headers and direct-ingress tests.

**P07-08 — Medium — Potential resource-exhaustion risk**

- **Source:** [Cache value acceptance (line 26)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java:26), [shared pool limit (line 32)]\(/workspace/Backend/src/main/resources/application.properties:32), [bounded billing event listing (line 59)]\(/workspace/Backend/src/main/resources/db/migration/billing/V17__durable_verified_payment_eligibility.sql:59).
- **Implementation:** Keys, TTLs and claim counts are bounded; cache value size and provisioning-specific tenant/global resource budgets are not implemented.
- **Consequence:** Future workloads could monopolize connections, memory, storage or migration capacity.
- **Mitigation:** Existing request quotas, pool bounds, SQL timeouts and billing retry limits.
- **Required remediation:** Bound worker concurrency, operation duration, cache values and provisioning cost; define dead-letter replay budgets.
- **Stage:** 04 and 06.
- **Evidence required:** Noisy-neighbour and exhaustion tests; bounded failure/recovery evidence. Full k6 capacity work remains Phase 11.

**P07-09 — Medium — Verified architecture-test coverage blind spots**

- **Source:** [Package-based architecture rules (line 49)]\(/workspace/Backend/src/test/java/com/saaserp/erp/architecture/ArchitectureTest.java:49), [raw-client restrictions (line 27)]\(/workspace/Backend/src/test/java/com/saaserp/erp/architecture/TenantBoundaryArchitectureTest.java:27), [flat administrator service (line 21)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/administration/PlatformAdminService.java:21).
- **Implementation:** Layer checks depend on package names. Existing flat feature packages can contain services using JDBC without matching `..application..` rules.
- **Consequence:** Passing ArchUnit does not prove every class follows the intended layers or repository-port boundary.
- **Mitigation:** Module cycle/dependency rules and layered billing/identity components remain useful.
- **Required remediation:** Require explicit layers and nonempty boundary checks for the new tenant module; prohibit direct billing repository/infrastructure access. Do not initiate unrelated legacy refactoring.
- **Stage:** 01 design; 02–06 enforcement.
- **Evidence required:** Architecture tests that fail on deliberately introduced tenant-module boundary violations.

**P07-10 — Low — Verified evidence/documentation reconciliation gap**

- **Source:** [Historical Phase 04 status (line 3)]\(/workspace/docs/security/phase04-stage03-mfa-account-protection.md:3), [later final evidence (line 890)]\(/workspace/docs/security/phase06-devsecops-git-checkpoint.md:890).
- **Implementation:** Older partial/unverified statements coexist with later successful verification and owner decisions. No approved Phase 07 design/acceptance baseline exists yet.
- **Consequence:** Implementation could follow obsolete assumptions or treat historical test counts as Phase 07 acceptance.
- **Mitigation:** Later final handoffs and canonical checkpoints identify superseding decisions.
- **Required remediation:** Record the source hierarchy, owner decisions and Phase 07 acceptance baseline in its approved handoff.
- **Stage:** 01.
- **Evidence required:** Every mandatory criterion maps to current source, tests and an explicit evidence status.

**5. Existing database privilege matrix**

This matrix describes the **shipped development/test policy**, not independently inspected production ACLs.

| Identity                                        | Database/schema authority                                                  | Data/function authority                                                | Important restrictions                                                                        |
| ----------------------------------------------- | -------------------------------------------------------------------------- | ---------------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| `hich_dev` / `postgres` bootstrap administrator | Creates/configures roles, databases and initial schemas                    | Administrative authority                                               | Bootstrap tooling only; not an application identity                                           |
| `hich_migrator_dev`                             | CONNECT to development database; owns central schemas                      | DDL/DML and owner authority over owned objects/functions/history       | NOINHERIT; no superuser, CREATEDB, CREATEROLE, replication, BYPASSRLS or database CREATE/TEMP |
| `hich_migrator_test`                            | Corresponding test access; owns tenant fixtures                            | Owner authority over test central schemas and fixtures                 | Same restricted attributes; no cross-environment connection authority                         |
| `hich_runtime`                                  | NOLOGIN privilege group; USAGE on central schemas                          | Explicit identity/object grants and reviewed function EXECUTE grants   | No blanket DDL or financial-table authority                                                   |
| `hich_runtime_dev`                              | Development CONNECT; inherits runtime group                                | Explicit runtime privileges and environment-specific billing functions | Cannot assume migrator/provisioner roles; no database CREATE/TEMP                             |
| `hich_runtime_test`                             | Test equivalent; USAGE on fixtures 501/502                                 | SELECT on both routing probes                                          | Fixture 503 is inaccessible; 504 intentionally absent                                         |
| `hich_provisioner`                              | NOLOGIN placeholder                                                        | No implemented consumer/provisioning grant set                         | Not currently a usable provisioning service identity                                          |
| PUBLIC                                          | Application database/schema/default privileges revoked by bootstrap policy | New objects require explicit grants                                    | Not an application access path                                                                |

Sources: [role definitions and memberships (line 21)]\(/workspace/infrastructure/postgres/00_create_roles.sql:21), [database/schema/default ACLs (line 120)]\(/workspace/infrastructure/postgres/configure_application_database.sql:120), [fixture privileges (line 33)]\(/workspace/infrastructure/postgres/04_create_test_tenant_fixtures.sql:33).

Default privileges are creator-specific. Any future tenant owner/provisioning creator needs its own reviewed defaults; central migrator defaults do not automatically protect objects created by another role.

**6. Actual tenant isolation guarantees and limitations**

The supported application path establishes:

- Current account, company, membership and session authority before context binding.
- Canonical tenant identity and context-matched connection acquisition.
- No missing-context or public-schema fallback.
- Verified connection cleanup before reuse.
- Tenant-prefixed cache operations.

It does **not** establish:

- Isolation from qualified cross-tenant SQL using shared authorized credentials.
- Isolation from a compromised JVM holding multiple credentials.
- Redis credential isolation through prefixes.
- Admission based on actual tenant/product provisioning readiness.
- An active tenant Hibernate persistence unit.

A catalog-only metadata connection still has its login’s privileges. Its `search_path` does not revoke qualified access.

Granting one login permission to assume every tenant role would preserve the credential-compromise problem. PostgreSQL explicitly controls role switching through membership SET options. [PostgreSQL SET ROLE](https://www.postgresql.org/docs/17/sql-set-role.html).

RLS is a possible design component, not an automatic solution: owners and bypass-capable identities require special consideration, and a caller-controlled tenant setting cannot alone authenticate arbitrary SQL. [PostgreSQL row security](https://www.postgresql.org/docs/17/ddl-rowsecurity.html).

**7. Billing integration contracts to preserve**

| Boundary                 | Existing contract                                                                                                                                                                                                                             |
| ------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Payment notification     | Bounded exact callback boundary, parsed/verified provider signature and durable receipt handling; browser return is not payment authority.                                                                                                    |
| Independent confirmation | Merchant retrieval validates ownership, amount, currency and transaction reference before verified payment.                                                                                                                                   |
| Allocation               | [V17 allocation (line 6)]\(/workspace/Backend/src/main/resources/db/migration/billing/V17__durable_verified_payment_eligibility.sql:6) binds one period to its order/transaction; allocation, audit and eligibility creation commit together. |
| Provisioning event       | Version 1, event/subscription/company/product identity; no credentials, PII or raw provider payload.                                                                                                                                          |
| Claim                    | At most 25 listed events; fresh token; 45-second lease; bounded attempts.                                                                                                                                                                     |
| Eligibility              | Recheck immediately before work; paid eligibility is not active ERP authorization.                                                                                                                                                            |
| Activation               | Trusted readiness starts the initial period exactly once, using PostgreSQL time.                                                                                                                                                              |
| Duration                 | Exactly **720 elapsed hours**, half-open validity interval, no grace and no consumed pending time.                                                                                                                                            |
| Renewal                  | Compatible early renewal follows the latest committed/queued end; late renewal uses current database time on                                                                                                                                  |

**Phase 07 Stage 00 is complete. The repository provides a substantial security foundation, but tenant provisioning should remain disabled until its database authority, lifecycle and activation fences are designed and verified.**

**Compromised shared runtime credentials can access other tenant schemas wherever those credentials have grants.** The shipped test configuration explicitly permits reads from two tenant schemas. Tenant context and `search_path` do not prevent qualified cross-schema SQL.

No files were created or modified. No tests, migrations, installations or deployments were run.

**1. Executive summary**

The existing modular monolith, schema-per-company model, Hibernate, Flyway, Redis and Phase 06 billing contracts can be preserved.

The main pre-provisioning requirements are:

- Establish database-enforced tenant authority with a clearly bounded credential-compromise threat model.
- Define a tenant registry and resource-readiness lifecycle separate from company and subscription status.
- Introduce a dedicated, least-privilege provisioning identity.
- Fence provisioning side effects as well as billing acknowledgements.
- Make readiness finalization consistent with current eligibility and verified resource state.
- Define recovery for partial migrations, expired leases and ambiguous outcomes.

No confirmed Critical vulnerability was established by this source audit. The High findings below include verified architectural limitations and implementation gaps that must be resolved **before exposure**, rather than claims of an already exploitable provisioning endpoint.

**2. Existing architecture and source references**

| Area                | Authoritative evidence                                                                                 | Audit conclusion                                                                                                                        |
| ------------------- | ------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------- |
| Modular monolith    | [ADR-0001 (line 10)]\(/workspace/docs/adr/0001-modular-monolith.md:10)                                 | One Spring Boot application; retain explicit module contracts.                                                                          |
| Schema-per-company  | [ADR-0002 (line 9)]\(/workspace/docs/adr/0002-schema-per-tenant.md:9)                                  | One PostgreSQL database, tenant schemas, separate central schemas. ADR explicitly recognizes that schemas alone do not ensure security. |
| Clean Architecture  | [ADR-0003 (line 10)]\(/workspace/docs/adr/0003-clean-architecture.md:10)                               | Framework-independent domain, application repository ports, infrastructure adapters.                                                    |
| Authentication      | [ADR-0004 (line 7)]\(/workspace/docs/adr/0004-authentication-and-session-architecture.md:7)            | Native Spring Security sessions backed by Redis; PostgreSQL remains authoritative.                                                      |
| Numbered roadmap    | [Roadmap crosswalk (line 7)]\(/workspace/docs/security/security-requirements-traceability-matrix.md:7) | Phase 07 includes tenant activation, stronger database privileges and central-authority/tenant transaction fences.                      |
| Phase 03 foundation | [Hibernate routing handoff (line 3)]\(/workspace/docs/architecture/hibernate-tenant-routing.md:3)      | Routing infrastructure exists; tenant persistence is not activated.                                                                     |
| Phase 05 closure    | [Final acceptance report (line 94)]\(/workspace/docs/platform/phase05-final-acceptance-report.md:94)   | Backend regression closure does not approve hardware, delivery or production operations.                                                |
| Phase 06 boundary   | [Phase 07 prerequisites (line 141)]\(/workspace/docs/billing/phase06-stage08-final-acceptance.md:141)  | Durable eligibility/readiness contract exists; actual provisioner, credentials, tenant resources and migrations do not.                 |

I reviewed the available foundation documents, ADRs, Phase 04 handoffs, Phase 05 stage/final handoffs and Phase 06 stage/final acceptance records. The repository’s numbered roadmap authority is the crosswalk above. `backendarch.txt` is an older illustrative tree using `com.hich`; it is not the current package or implementation authority.

**3. Verified security controls**

“Verified” here means supported by inspected source and existing documented evidence. This audit did not rerun the tests.

- **Canonical tenant identity:** schemas derive from internal company UUIDs as `tenant_` plus 32 lowercase hexadecimal characters. No subdomain, employee identity or client schema string supplies the mapping. [TenantSchemaIdentifier.java (line 14)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/domain/TenantSchemaIdentifier.java:14)
- **Scoped context:** missing context fails closed; cross-tenant nesting and cross-thread scope closure are rejected. Context does not automatically propagate to workers. [TenantContextHolder.java (line 23)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/application/TenantContextHolder.java:23)
- **Connection admission:** requested tenant must match context; the provider checks the configured login, restricted role attributes, schema existence, `USAGE`, absence of `CREATE`, and effective search path. [TenantConnectionProvider.java (line 63)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/TenantConnectionProvider.java:63)
- **Pool cleanup:** idle-state checks, `DISCARD ALL`, driver/Hikari state synchronization, timeout restoration and verification precede reuse. Unsafe connections are evicted; cleanup failures do not trigger an availability fallback. [PostgresSessionState.java (line 45)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/PostgresSessionState.java:45)
- **Current membership authority:** restored sessions recheck PostgreSQL account, company, membership, versions, revocation and assurance before binding tenant context. [SessionAuthorityFilter.java (line 86)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/SessionAuthorityFilter.java:86)
- **Host and browser boundaries:** exact configured HTTPS hosts/origins, host-only secure cookies, CSRF, same-origin CORS and default-deny routes. [HostPolicy.java (line 27)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/HostPolicy.java:27), [AuthenticationConfig.java (line 143)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/AuthenticationConfig.java:143)
- **Administrator initialization:** later migrations revoke runtime access to obsolete raw enrollment/session functions and bootstrap initiation; cryptographic ceremonies replace browser-declared assurance. [Platform V25 (line 88)]\(/workspace/Backend/src/main/resources/db/migration/platform/V25__administrator_cryptographic_ceremonies.sql:88)
- **Tenant cache namespacing:** context-derived keys, bounded key components, explicit TTLs and atomic expiring writes. [TenantCacheKey.java (line 14)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/cache/application/TenantCacheKey.java:14)
- **Migration controls:** independent central Flyway locations, validation enabled, automatic baseline disabled, clean disabled and schema creation disabled. Hibernate uses `validate`, with open-in-view disabled. [FlywayConfig.java (line 67)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java:67), [application.properties (line 44)]\(/workspace/Backend/src/main/resources/application.properties:44)

**4. Security findings and severity**

Severity reflects the consequence if the affected capability is exposed or credential compromised. Status distinguishes current source facts from conditional risks and missing future functionality.

**P07-01 — High — Verified shared-runtime isolation limitation**

**Source:** [tenant fixture grants (line 48)]\(/workspace/infrastructure/postgres/04_create_test_tenant_fixtures.sql:48), [qualified-SQL limitation (line 250)]\(/workspace/docs/architecture/connection-pool-isolation.md:250).

**Implementation:** `hich_runtime_test` receives schema access and table `SELECT` for both fixture tenants.\
**Consequence:** stolen credentials can read either qualified table without using the routing provider. Future write grants would similarly permit cross-schema writes.\
**Existing mitigation:** membership checks, context matching, restricted grants, no runtime DDL and connection cleanup protect supported application paths.\
**Required remediation:** approve a database authority model whose effective privileges match the promised isolation boundary. A shared login able to assume every tenant role remains broadly privileged.\
**Proposed stage:** Stage 01 decision; Stage 02 privilege implementation.\
**Required evidence:** direct qualified-SQL and role-switching attacks using compromised runtime credentials, independently of application filters.

PostgreSQL distinguishes schema naming/search paths from object privileges; qualified references remain subject to the login’s grants. [PostgreSQL schema documentation](https://www.postgresql.org/docs/17/ddl-schemas.html)

**P07-02 — High — Verified credential co-residency; conditional compromise risk**

**Source:** [runtime and migration configuration (line 17)]\(/workspace/Backend/src/main/resources/application.properties:17), [Flyway construction (line 17)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java:17).

**Implementation:** the application configuration requires both runtime and central migration credentials.\
**Consequence:** application-process or configuration compromise can expose schema-owner credentials, beyond the authority of a stolen runtime login alone.\
**Existing mitigation:** separate credentials, restricted migrator attributes and database-creation denial.\
**Required remediation:** define controlled migration execution and credential lifetime. Do not deploy tenant provisioning/migration authority as ordinary web-runtime credentials. Preserve Flyway and the monolith.\
**Proposed stage:** Stage 01 credential-boundary design; Stage 02 implementation.\
**Required evidence:** deployed secret/identity inventory; negative runtime privilege tests; proof that the web runtime cannot obtain or assume provisioning authority.

**P07-03 — High — Verified missing tenant lifecycle/readiness boundary**

**Source:** [inactive tenant persistence foundation (line 5)]\(/workspace/docs/architecture/hibernate-tenant-routing.md:5), [schema admission check (line 36)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/TenantConnectionProvider.java:36), [company states (line 140)]\(/workspace/Backend/src/main/resources/db/migration/platform/V11__customer_registration_lifecycle_and_company_foundation.sql:140).

**Implementation:** company states and billing readiness exist, but no implemented tenant registry coordinates schema ownership, migration version, quarantine and product readiness. Routing checks physical availability and privileges, not such a registry.\
**Consequence:** future code could expose a partial or quarantined schema, or confuse company activation with ERP readiness.\
**Existing mitigation:** no production tenant persistence unit or provisioner is enabled; unknown API routes deny.\
**Required remediation:** separate company, tenant-resource, product-resource and subscription states; gate access on authoritative readiness.\
**Proposed stage:** Stages 01–03; persistence admission in Stage 05.\
**Required evidence:** partial, missing, failed and quarantined tenants deny; central billing remains accessible; one company retains one canonical schema.

**P07-04 — High — Verified readiness-check mismatch; activation race risk unverified**

**Source:** [current eligibility (line 7)]\(/workspace/Backend/src/main/resources/db/migration/billing/V19__current_provisioning_eligibility.sql:7), [readiness finalization (line 200)]\(/workspace/Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql:200).

**Implementation:** eligibility checks product availability/support. The readiness finalizer checks company, purchaser account/membership and order state, but does not repeat that product check or require persisted tenant-resource evidence. It locks billing rows, without an equivalent lock on every consulted authority row.\
**Consequence:** eligibility can change between checking and finalization; a trusted readiness assertion alone cannot prove actual resources. This audit did not execute the race.\
**Existing mitigation:** current lease token, payment checks, atomic period/audit updates, inaccessible runtime finalizers and no deployed consumer.\
**Required remediation:** define one final activation fence consistent with approved eligibility, resource generation and readiness evidence. Preserve replay semantics and existing paid periods.\
**Proposed stage:** Stage 01 contract clarification; Stage 05 finalization.\
**Required evidence:** product withdrawal, membership/company suspension and reversal races around finalization; no premature clock start or duplicate activation.

**P07-05 — High — Verified missing downstream fencing and recovery implementation**

**Source:** [45-second claims (line 169)]\(/workspace/Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql:169), [external-work boundary (line 80)]\(/workspace/docs/billing/phase06-stage05-subscriptions-entitlements.md:80).

**Implementation:** billing acknowledgements are fenced, but no tenant worker, durable migration checkpoints or downstream side-effect fence exists.\
**Consequence:** a future worker could continue DDL after its lease expires while a replacement worker starts. Billing token checks alone cannot undo duplicate or partial side effects.\
**Existing mitigation:** bounded billing claims, opaque tokens, retries and dead letters.\
**Required remediation:** idempotent company/product operations, durable progress, exclusive ownership, stale-worker rejection, bounded execution and quarantine/reconciliation. Do not silently extend the approved billing lease.\
**Proposed stage:** Stages 03–04.\
**Required evidence:** crashes after schema creation, between migrations and before acknowledgement; expired-worker overlap; duplicate/out-of-order events; safe recovery without deleting customer data.

**P07-06 — High — Verified development Redis boundary; production exposure unverified**

**Source:** [shared Redis configuration (line 87)]\(/workspace/compose.yml:87), [tenant cache wiring (line 15)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/RedisTenantCacheConfig.java:15), [session serialization fallback (line 22)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java:22).

**Implementation:** development Redis uses a shared password, without declared per-purpose ACL users. Tenant keys are namespaced; sessions share the connection factory and default to Java serialization when no serializer override exists.\
**Consequence:** compromised Redis credentials are not contained by key naming. Unauthorized session-store writes also create a deserialization trust risk; gadget exploitation was not established. Production ACLs were not inspected.\
**Existing mitigation:** private development network, PostgreSQL session revalidation, TTLs and string serialization for tenant cache values.\
**Required remediation:** explicit authentication/cache/provisioning Redis trust boundaries, command/key ACLs, transport protection and secret separation. Review session serialization separately rather than silently replacing it.\
**Proposed stage:** Stage 01 design; enforce applicable controls before deployment.\
**Required evidence:** actual ACL denial tests, including global/destructive commands, session-key writes and cross-tenant access.

Redis ACLs require both command restrictions and key rules; key patterns alone do not constrain whole-database commands. [Redis ACL documentation](https://redis.io/docs/latest/operate/oss_and_stack/management/security/acl/)

**P07-07 — Medium — Verified onboarding/routing gap; deployment conditions unverified**

**Source:** [subdomain reservation schema (line 148)]\(/workspace/Backend/src/main/resources/db/migration/platform/V11__customer_registration_lifecycle_and_company_foundation.sql:148), [static host policy (line 13)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/HostPolicy.java:13), [forwarded-header policy (line 101)]\(/workspace/Backend/src/main/resources/application.properties:101).

**Implementation:** uniqueness and reservation states exist, but no implemented provisioning/publication workflow ties reserved labels, tenant readiness, DNS and the exact origin allowlist together. Trusted proxy and direct-backend restrictions remain deployment requirements.\
**Consequence:** future onboarding can publish unusable or incorrectly bound hosts; permissive forwarded-header changes could weaken the boundary.\
**Existing mitigation:** exact HTTPS allowlist, database hostname uniqueness, host-only cookies and ignored forwarded headers.\
**Required remediation:** approve reserved labels, hostname ownership/reassignment rules, publication ordering, TLS/proxy handling and backend ingress restrictions.\
**Proposed stage:** Stage 01 design; Stage 05 integration.\
**Required evidence:** reserved-label races, duplicate hosts, wrong/sibling origins, spoofed forwarding headers, direct-backend requests and reassignment/revocation tests.

**P07-08 — Medium — Potential resource-exhaustion risk**

**Source:** [cache value admission (line 27)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java:27), [shared pool size (line 32)]\(/workspace/Backend/src/main/resources/application.properties:32).

**Implementation:** key sizes and TTLs are bounded; cache value bytes are not. No provisioning-specific concurrency, schema-count, DDL-cost or work-queue budget exists yet.\
**Consequence:** future provisioning/cache callers could exhaust shared database or Redis capacity. No public exploit was demonstrated.\
**Existing mitigation:** request quotas, bounded billing batches, retry limits and pool capacity.\
**Required remediation:** explicit worker concurrency, execution time, queue, per-company and storage/cache budgets.\
**Proposed stage:** Stage 04; operational acceptance in Stage 06.\
**Required evidence:** bounded saturation tests showing other tenants and central renewal remain available; later Phase 11 load testing.

**P07-09 — Medium — Verified architecture-guard coverage limitation**

**Source:** [package-based layer rules (line 49)]\(/workspace/Backend/src/test/java/com/saaserp/erp/architecture/ArchitectureTest.java:49), [raw-client rules (line 27)]\(/workspace/Backend/src/test/java/com/saaserp/erp/architecture/TenantBoundaryArchitectureTest.java:27), [flat administrator service (line 21)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/administration/PlatformAdminService.java:21).

**Implementation:** several guards select `application`, `domain` or `api` packages. Existing flat feature packages can sit outside those selectors.\
**Consequence:** passing ArchUnit tests do not establish complete architectural mediation of every class.\
**Existing mitigation:** cycle/module rules and existing layered billing/identity contracts.\
**Required remediation:** give Phase 07 explicit layers and ports; add focused rules proving its classes are included. Avoid unrelated wholesale refactoring.\
**Proposed stage:** Stage 01 package design; subsequent implementation guards.\
**Required evidence:** architecture tests covering provisioning controllers, application services, persistence, migration authority and cross-module contracts.

**P07-10 — Low — Verified documentation/evidence reconciliation need**

**Source:** [older Stage 04 status (line 3)]\(/workspace/docs/security/phase04-stage03-mfa-account-protection.md:3), [later verification record (line 890)]\(/workspace/docs/security/phase06-devsecops-git-checkpoint.md:890).

**Implementation:** historical handoffs retain earlier incomplete/unverified statements, while later records supersede some of them.\
**Consequence:** implementers can mistake historical limitations or old architecture sketches for current authority.\
**Existing mitigation:** final acceptance documents and owner decisions identify superseding evidence.\
**Required remediation:** establish a concise Phase 07 authority/evidence index after approval; retain historical records.\
**Proposed stage:** Stage 01 design handoff.\
**Required evidence:** every accepted requirement links to current source, verification and remaining gate; proposals are explicitly labelled.

**5. Existing database privilege matrix**

This is the **shipped development/test policy**, not a live production ACL attestation.

| Identity                                          | Database authority                                                                                                           | Central schemas                                                                                   | Tenant schemas / provisioning                                                                 |
| ------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| Bootstrap administrator: `hich_dev` or `postgres` | Script requires superuser                                                                                                    | Creates/configures roles, schemas and ACLs                                                        | Can install fixtures; must not become application credentials                                 |
| `hich_migrator_dev`                               | Restricted login; own-environment `CONNECT`; no database `CREATE/TEMP`, `CREATEDB`, `CREATEROLE`, replication or `BYPASSRLS` | Owns development `platform`/\`billing\` and migration histories                                   | No general tenant-creation capability                                                         |
| `hich_migrator_test`                              | Equivalent restricted test login                                                                                             | Owns test central schemas/histories                                                               | Owns administrator-created fixture tenant schemas                                             |
| `hich_runtime`                                    | Restricted `NOLOGIN` group                                                                                                   | Explicit identity privileges and narrowly granted function execution; no central schema ownership | No general provisioning authority                                                             |
| `hich_runtime_dev`                                | Own-environment login; inherits runtime group; cannot `SET ROLE` to that group or privileged roles                           | Explicit runtime privileges; selected billing functions granted directly                          | No tenant-schema creation                                                                     |
| `hich_runtime_test`                               | Equivalent test login                                                                                                        | Equivalent scoped runtime functions                                                               | `USAGE` and probe-table `SELECT` on fixture tenants 501/502; fixture 503 remains inaccessible |
| `hich_provisioner`                                | `NOLOGIN`, no permitted membership path and no application-database connection grant in the bootstrap policy                 | No implemented consumer grants                                                                    | Placeholder, not an operational provisioner                                                   |
| `PUBLIC`                                          | Application-database access revoked                                                                                          | Public-schema access and relevant default object privileges revoked                               | No default tenant access should be assumed                                                    |

Evidence: [role definitions and membership policy (line 23)]\(/workspace/infrastructure/postgres/00_create_roles.sql:23), [database/schema/default ACLs (line 120)]\(/workspace/infrastructure/postgres/configure_application_database.sql:120), [fixture ownership and access (line 33)]\(/workspace/infrastructure/postgres/04_create_test_tenant_fixtures.sql:33).

Default privileges are creator-specific. Future tenant owner/migrator identities require their own reviewed defaults for tables, sequences, functions and types; central migrator defaults do not automatically cover them.

**6. Actual tenant isolation guarantees and limitations**

Current guarantees cover supported application execution:

- authenticated company/membership validation;
- context-to-connection identity matching;
- canonical schema selection;
- rejection of missing/inaccessible schemas;
- no public-schema fallback;
- verified connection cleanup;
- context-derived cache keys.

They do **not** establish:

- containment of a shared database login with privileges on several schemas;
- containment of shared Redis credentials;
- protection from arbitrary code execution inside the shared application process;
- production network, ACL or secret isolation;
- tenant readiness merely because a schema exists.

Even a catalog-only metadata connection retains its database role’s underlying privileges.

Do not accept a universal `SET ROLE` login or a caller-controlled tenant GUC as proof of credential containment. PostgreSQL role membership controls what roles a session may assume; RLS also requires careful treatment of owners and `BYPASSRLS`. [SET ROLE](https://www.postgresql.org/docs/17/sql-set-role.html), [Row security](https://www.postgresql.org/docs/17/ddl-rowsecurity.html)

**7. Billing integration contracts**

The following must remain unchanged:

| Contract              | Current behavior                                                                                                                                        |
| --------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Payment authority     | Callback verification records evidence; independent PayHere retrieval establishes eligible payment. Frontend returns never grant paid access.           |
| Eligible source       | Subscription allocation requires matching PAYHERE/SANDBOX retrieval-backed payment, amount, currency and unique ownership. Simulator money is excluded. |
| Atomic allocation     | Verified payment transition, subscription allocation, eligibility outbox and audit commit together.                                                     |
| Initial paid time     | Pending readiness has no validity dates. Trusted readiness starts exactly **720 elapsed hours** using PostgreSQL time.                                  |
| Renewal               | Compatible early renewals follow the latest committed end; late renewal uses database-time activation on confirmed readiness.                           |
| Expiry                | Half-open intervals, no grace, writer-authoritative decisions and no positive entitlement cache. Data and central renewal access remain preserved.      |
| Provisioning contract | Version 1 event, company/product/subscription identity, no credentials/PII; maximum 25 candidates, 45-second lease and token fencing.                   |
| Retry policy          | Existing bounded retry/dead-letter contract remains authoritative.                                                                                      |
| Reversal/refund       | Preserve financial evidence and already-allocated periods; do not silently revoke or extend entitlement. Real refund execution remains blocked.         |

Sources: [allocation and durable event generation (line 6)]\(/workspace/Backend/src/main/resources/db/migration/billing/V17__durable_verified_payment_eligibility.sql:6), [approved subscription policy (line 9)]\(/workspace/docs/billing/phase06-stage05-subscriptions-entitlements.md:9), [refund execution block (line 6)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereRefundProvider.java:6).

A generic “company has some paid access” check is insufficient for product-specific ERP work. Use the existing product/feature/limit contracts with trusted server-side usage. [SubscriptionService.java (line 24)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/billing/application/SubscriptionService.java:24)

**8. Existing reusable provisioning components**

Reuse these rather than building parallel mechanisms:

| Component                        | Reuse and boundary                                                                              |
| -------------------------------- | ----------------------------------------------------------------------------------------------- |
| Billing provisioning outbox      | Existing event identity, version, claim, eligibility and readiness contracts                    |
| PostgreSQL locks and constraints | Existing advisory/row-lock, uniqueness and immutable-evidence patterns                          |
| Payment reconciliation worker    | Bounded claims, token/revision fencing, recovery and network work outside database transactions |
| Tenant identity/context          | Canonical mapping and explicit worker context lifecycle                                         |
| Connection provider/reset        | Admission, cleanup and pool failure behavior; adapt only after the credential model is approved |
| Subscription ports               | Current product features, limits and paid interval authority                                    |
| Security audit/correlation       | Existing event vocabulary, correlation propagation and transactional audit patterns             |
| Authorization/approval           | Existing current-authority, step-up and independent-approval foundations                        |
| Notification outbox              | Reuse persistence contracts; delivery adapter is currently unavailable                          |

The notification service does not deliver messages: `processNext()` explicitly returns false. Do not use it as proof of provisioning notification delivery. [NotificationDeliveryService.java (line 28)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/notifications/NotificationDeliveryService.java:28)

**9. Missing functionality**

The source does not implement:

- A tenant registry and tenant/product provisioning lifecycle.
- A dedicated provisioning login/capability with approved grants.
- A real consumer of billing eligibility events.
- Tenant migration streams/catalogue and tenant Flyway execution.
- Provisioning checkpoints, side-effect fencing, quarantine or operator recovery.
- An activated separate tenant persistence unit.
- Atomic readiness publication tied to resource evidence.
- Completed company-shell/subdomain onboarding and host publication.
- Provisioning quotas, operational alerts and delivery SLAs.
- Production privilege, proxy, Redis ACL and recovery evidence.

These are Phase 07 design/implementation requirements, not justification to weaken existing defaults.

**10. Unresolved architecture decisions**

Owner approval is needed for:

1. **Threat model:** database-login compromise, application compromise and infrastructure compromise must have separate guarantees.
2. **Database authority:** tenant principals/pools versus narrowly mediated capabilities; the shared runtime must not retain broader effective privileges than the claim allows.
3. **Ownership:** schema owner, migration executor, provisioning consumer and web runtime identities.
4. **Company/resource model:** one company schema, with separate product readiness and migration state.
5. **Activation:** authoritative resource evidence, generation identity, current eligibility and lock ordering.
6. **Lease handling:** how resumable work respects the existing 45-second contract; any contract extension requires explicit approval.
7. **Recovery:** safe adoption/reconciliation of existing schemas, partial migrations and dead letters.
8. **Routing:** reserved labels, hostname publication, reassignment and proxy/TLS trust.
9. **Operational policy:** concurrency, capacity, retry intervention, audit retention and recovery objectives.

No new JWT architecture is required. Browser JWT tenant claims are **not applicable** to the accepted session design; future external tokens require a separate ADR.

**11. Proposed Phase 07 stage map**

This is a proposal for approval, not an existing accepted implementation schedule.

| Stage | Scope                                                                 | Exit condition                                                           |
| ----- | --------------------------------------------------------------------- | ------------------------------------------------------------------------ |
| 00    | Read-only security architecture audit                                 | This report reviewed                                                     |
| 01    | Security design, authority model and contract decisions               | Approved ADRs, privilege matrix, state machines and acceptance plan      |
| 02    | Additive registry, identity/grant and uniqueness foundation           | Runtime/provisioner privilege negatives pass                             |
| 03    | Idempotent schema creation and scoped tenant migrations               | Ownership, migration integrity and partial-failure handling verified     |
| 04    | Durable consumer, fencing, bounded retries and recovery               | Crash, stale-worker and duplicate-delivery tests pass                    |
| 05    | Readiness finalization, persistence admission and routing integration | Paid clock starts once after verified readiness; incomplete tenants deny |
| 06    | Integration/security acceptance and operator handoff                  | Mandatory evidence complete; unresolved production gates explicit        |

Keep platform provisioning independent of ERP implementation classes. Assemble explicit migration/resource contracts through infrastructure/configuration without introducing circular module dependencies.

**12. Proposed security acceptance criteria**

| ID        | Required evidence                                                                                                                    |
| --------- | ------------------------------------------------------------------------------------------------------------------------------------ |
| P07-AC-01 | Client tenant/schema identifiers cannot establish authority; company UUID mapping remains canonical.                                 |
| P07-AC-02 | Compromised runtime credentials fail direct qualified cross-tenant SQL and unauthorized role-switching tests for the approved model. |
| P07-AC-03 | Runtime cannot create/drop schemas, alter grants, modify histories or claim/ack provisioning.                                        |
| P07-AC-04 | Consumer cannot forge payment, subscription terms, arbitrary tenants or administrative roles.                                        |
| P07-AC-05 | One company schema and idempotent company/product provisioning under concurrent and duplicate events.                                |
| P07-AC-06 | Missing, failed, partial and quarantined resources remain inaccessible.                                                              |
| P07-AC-07 | Every migration uses an explicit approved location/version set; no unrestricted recursive tenant scan.                               |
| P07-AC-08 | Checksums/history remain valid; crash and nontransactional migration recovery are explicitly tested.                                 |
| P07-AC-09 | Lease expiry prevents stale side effects/finalization; retries and operator recovery remain bounded.                                 |
| P07-AC-10 | Current eligibility and verified resource generation are checked at finalization, including revocation races.                        |
| P07-AC-11 | Exactly one initial 720-hour interval; no pending-time consumption or replay extension.                                              |
| P07-AC-12 | Expiry/refund/reversal preserve approved data and subscription semantics.                                                            |
| P07-AC-13 | Host, origin, proxy, direct-backend and subdomain-reassignment negatives pass.                                                       |
| P07-AC-14 | Connection reuse and Redis access cannot cross the approved tenant/security boundary.                                                |
| P07-AC-15 | Audits contain actor/service identity, tenant, event, generation and correlation without secrets.                                    |
| P07-AC-16 | Bounded load/failure tests preserve other tenants and central billing access.                                                        |
| P07-AC-17 | Existing architecture, security, migration-integrity and CI guards remain enforced.                                                  |

Flyway normally commits migrations individually; nontransactional statements require separate recovery treatment. A whole provisioning workflow must not be described as automatically atomic. [Flyway transaction handling](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/migration-transaction-handling)

**13. Stage 01 security design requirements**

Stage 01 should produce designs and approval decisions before implementation:

- An explicit trust-boundary and credential-flow diagram.
- A complete privilege matrix covering existing and future objects.
- Tenant and product-resource state machines, with legal transitions and fail-closed admission.
- Company/schema/product/generation uniqueness and ownership invariants.
- A billing contract sequence covering claim, eligibility, work, reconciliation and acknowledgement.
- A deterministic lock order and transaction-boundary specification.
- Recovery decisions for every crash point and ambiguous outcome.
- A migration catalogue and owner-specific default-privilege policy.
- Reserved-host, TLS/proxy and backend-ingress requirements.
- Verification cases mapped to P07-AC-01–17 and the findings above.

Any new `SECURITY DEFINER` provisioning capability must exclude untrusted lookup paths, use validated identifiers, revoke default public execution and expose narrow operations rather than arbitrary SQL. [PostgreSQL secure function guidance](https://www.postgresql.org/docs/17/sql-createfunction.html#SQL-CREATEFUNCTION-SECURITY)

**14. Remaining production release restrictions**

The following remain applicable unless separately closed with authoritative evidence:

- Independent human security/code review and genuine hardware/browser acceptance.
- External PayHere merchant, domain, callback, retrieval and live-readiness verification.
- Commercial limits, financial role assignments and independent operator approvals.
- Populated legacy migration/backfill verification.
- Actual tenant consumer identity, provisioning, readiness and end-to-end acceptance.
- Production database/Redis credentials, grants, ACLs, network boundaries and TLS.
- Notification delivery and operational SLA.
- Backup/PITR/restore tests, security-state reconciliation, audit preservation and approved RPO/RTO.
- Repository protection and hosted scanner/CI evidence.

Your report that **SonarCloud passes and all seven approved dispositions are applied** is preserved as owner-reported evidence; this audit did not reopen or change those dispositions.

Future roadmap work remains reserved:

- **Terraform and Ansible:** infrastructure/configuration automation.
- **Nginx and Cloudflare:** reviewed ingress, TLS and proxy boundaries.
- **Prometheus, Grafana, Loki, Alertmanager and optional Nagios:** observability and operations.
- **k6, OWASP ZAP and Burp Suite:** authorized performance and security verification.
- **Container signing, provenance/SBOM and backup/recovery tooling:** release integrity and recovery.

None of these tools was installed or introduced.

DevSecOps inspection confirmed pinned Actions, read-only workflow permissions, restricted database initialization, JaCoCo/LCOV evidence, blocking Sonar analysis, protected scanner/tool provisioning, Trivy inventory checks, Gitleaks history controls and weekly Dependabot coverage. The **47 CPD-only exclusions** remain unchanged.

**15. Final read-only repository status**

| Item                                        | Result                                                                                                                |
| ------------------------------------------- | --------------------------------------------------------------------------------------------------------------------- |
| Branch                                      | `feat/tenant-provisioning`                                                                                            |
| HEAD                                        | `414ec640936e187b62f94078392911fb755500ce`                                                                            |
| Initial/final working tree                  | Clean                                                                                                                 |
| Files created or modified                   | None                                                                                                                  |
| Git index/history/remotes changed           | None                                                                                                                  |
| Tests/scanners/migrations executed          | None                                                                                                                  |
| Full Maven verification                     | Not rerun                                                                                                             |
| Prior Java evidence                         | Existing **594/594 across 56 suites** retained; no Backend differences from the corresponding implementation baseline |
| Live production DB/Redis/network inspection | Not performed; deployed privileges remain unverified                                                                  |
| Stage 01                                    | Not started                                                                                                           |

The audit is complete and stops here for owner approval.

1:13 PM

Work locallyLocal



Approve for me

GPT-6.1 Sol MediumGPT-6.1 SolMedium    IDE context
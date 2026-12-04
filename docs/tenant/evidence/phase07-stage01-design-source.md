\# Phase 07 — Stage 01: Security Design and Foundational Remediation Plan Stage …

Worked for 26m 32s

**Recommend tenant-specific PostgreSQL identities, bounded tenant pools, and separate privileged executions of the existing application artifact. Existing security weaknesses must pass a Stage 02 remediation gate before provisioning is enabled.**

This is a proposed design for approval. All ten Stage 00 findings retain their accepted severities and remain **OPEN**. No implementation, file modification, dependency installation, CI change or test execution occurred.

**1. Security threat model**

Preserve ADR-0001–0004: one modular monolith, one PostgreSQL database, schema-per-company, Hibernate, Flyway, Redis and native Spring Security sessions.

| Threat actor or failure                   | Required protection                                                                     | Boundary of the guarantee                                                            |
| ----------------------------------------- | --------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------ |
| Unauthenticated or malicious customer     | No tenant selection through headers, schema strings, subdomains or browser claims alone | Authentication, current membership and server authorization remain mandatory         |
| Stolen tenant A database credential       | PostgreSQL denies tenant B data, central tables, role switching and DDL                 | Tenant A’s permitted data remains exposed                                            |
| Stolen central API database credential    | No direct tenant-table access or provisioning authority                                 | Existing central identity/data permissions remain sensitive                          |
| Stolen tenant cache credential            | Redis denies other tenants’ keys and authentication/session keys                        | Shared Redis capacity is not a hard per-tenant availability boundary                 |
| Duplicate, delayed or stale worker        | No competing executor, stale activation or duplicate paid period                        | Already-committed work must be reconciled; it cannot be wished away                  |
| Compromised web JVM                       | No migration, role-management or provisioning secrets available                         | The JVM can still expose multiple tenant runtime credentials it legitimately obtains |
| Compromised privileged executor or DBA    | Restricted scope, audit and recovery reduce impact                                      | These remain trusted administrative boundaries                                       |
| Database/Redis outage or ambiguous commit | Fail closed; inspect authoritative receipts before retrying                             | Availability may be reduced                                                          |
| Restored stale security state             | Closed ingress, credential/session fencing and reconciliation before reopening          | Backup restoration alone does not restore trustworthy authorization                  |

Database credential isolation and shared-JVM compromise are separate claims. Tenant-specific logins address the former. They do not make one JVM a security sandbox between companies.

**2. Recommended architecture and alternatives**

Use three execution modes of the **same application artifact**:

| Mode                      | Responsibilities                                                                               | Credentials available                                                                             |
| ------------------------- | ---------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| Web application           | Authentication, billing portal, authorized ERP requests                                        | Central API identity, tenant runtime credential decryption key, purpose-specific Redis identities |
| Central migration command | Validate/apply approved central migrations, then exit                                          | Selected central migrator credentials only                                                        |
| Provisioning command      | Consume existing billing events, perform bounded tenant work, reconcile and finalize readiness | Consumer identity, narrow credential-issuer identity and job-scoped migration credentials         |

The latter two modes expose no HTTP listener. They are controlled commands, not microservices or new infrastructure services.

Web startup must no longer require migration passwords. It should verify an approved central-schema compatibility attestation through a narrow function, while retaining central Hibernate validation. Do not grant the API access to Flyway histories merely to perform that check.

Current co-residency is explicit in [application.properties (line 17)]\(/workspace/Backend/src/main/resources/application.properties:17) and [FlywayConfig (line 17)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java:17).

| Alternative                                         | Assessment                                                                               |
| --------------------------------------------------- | ---------------------------------------------------------------------------------------- |
| Shared login with changing `search_path`            | Reject: qualified SQL retains every granted schema privilege                             |
| Shared login permitted to assume every tenant role  | Reject: universal role-switching retains the same compromise boundary                    |
| RLS based solely on caller-set tenant context       | Reject as the primary boundary: a raw SQL caller can manipulate ordinary session context |
| Tenant-specific restricted logins and bounded pools | **Recommended:** direct database enforcement without another service                     |
| Database-per-tenant                                 | Outside the accepted architecture                                                        |
| New proxy, broker or microservice                   | Unnecessary for this stage                                                               |

`NOINHERIT` alone is insufficient where `SET` membership remains available. Runtime identities must have neither inherited nor assumable tenant-role memberships. [PostgreSQL SET ROLE](https://www.postgresql.org/docs/17/sql-set-role.html)

**3. Credential and database privilege matrix**

Role names must include environment/database identity, full company UUID and credential generation where applicable. They must remain within PostgreSQL’s identifier limit. Never accept a role name or schema name supplied by a browser.

The existing `tenant_<32 hexadecimal UUID characters>` schema convention remains unchanged.

| Identity                             | Allowed authority                                                                                                                                               | Explicitly forbidden                                                                                                                                                       |
| ------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Central API login                    | Existing reviewed central functions and identity privileges; narrow routing/credential-envelope reads                                                           | Tenant-table grants, tenant ownership, migration secrets, provisioning claim/ack, role creation or switching                                                               |
| Tenant runtime login A, generation N | `CONNECT` to its designated database; `USAGE` on A; explicitly approved A table DML and sequence usage; narrow company-bound transaction authorization function | B access, central table reads, financial commands, DDL, ownership, `TRUNCATE`, role membership, `CREATEROLE`, `CREATEDB`, replication, `BYPASSRLS`, database `CREATE/TEMP` |
| Tenant owner A                       | `NOLOGIN`; owns A’s schema, objects and migration history                                                                                                       | Ordinary application login                                                                                                                                                 |
| Job migration login A                | Short-lived login; can assume **only owner A** for the assigned job; narrowly granted finalization capability                                                   | Other tenant owners, role creation, database creation, unrelated billing/admin functions                                                                                   |
| Provisioning consumer                | Existing pending/claim/eligibility functions; bounded failure acknowledgement and receipt reads                                                                 | Arbitrary SQL provisioning, tenant data reads, credential issuance, payment or subscription fabrication                                                                    |
| Credential issuer login              | Execute fixed, job-bound credential/schema capability functions                                                                                                 | Raw `CREATEROLE`, arbitrary schema creation, universal role membership                                                                                                     |
| Provisioning capability owner        | Protected `NOLOGIN` administrative role; minimum underlying privileges needed by reviewed capability functions                                                  | Direct application login or membership granted to web/worker logins                                                                                                        |
| Central migrator                     | Own approved central schemas/histories in its designated environment                                                                                            | Deployment in the web process; tenant runtime use                                                                                                                          |
| Security-capability migrator         | Controlled migration of the private provisioning capability schema                                                                                              | Web/consumer use                                                                                                                                                           |
| Metadata identity, if required       | JDBC/catalog metadata sufficient for Hibernate bootstrap                                                                                                        | Tenant business-table access or tenant fallback                                                                                                                            |
| Human operator                       | Existing platform authentication, explicit tenant permissions, operation-bound step-up and approved recovery requests                                           | Direct tenant credentials through HTTP; generic SQL/DDL endpoints                                                                                                          |
| DBA break-glass                      | Explicit operator procedure                                                                                                                                     | Routine application operation                                                                                                                                              |

Additional rules:

- Tenant runtime logins have no membership in the existing broad `hich_runtime` group.
- Runtime grants cover only approved objects. No blanket grants on future tables or functions.
- Apply global and schema-specific default-privilege revocations for **each object creator**.
- Runtime cannot read or alter tenant Flyway histories.
- Validate effective privileges across all databases, including `PUBLIC` privileges. A role name being tenant-specific does not prevent cross-database `CONNECT`.
- Privileged capability functions derive targets from protected job records, use validated identifiers and expose no arbitrary SQL.
- No service login retains universal `SET ROLE` authority. Ownership-assignment privileges remain inside the protected administrative boundary, with no persistent broad memberships.

PostgreSQL roles are cluster-wide, and role creation/password handling require explicit care. [CREATE ROLE](https://www.postgresql.org/docs/17/sql-createrole.html)

**Credential lifecycle**

1. Generate a fresh 256-bit random password in the privileged issuer.
2. Produce a SCRAM-SHA-256 verifier using the cached PostgreSQL driver’s supported `PasswordUtil` API; do not implement SCRAM.
3. Send only the verifier to the narrow database capability over authenticated TLS.
4. Store the usable password only as an authenticated encrypted envelope.
5. Use separate encryption purposes/keyrings for runtime and migration credentials. Web receives only the runtime keyring.
6. Bind envelopes to company, database, purpose, login and generation.
7. Keep credentials out of events, HTTP responses, logs, exceptions and command-line arguments.
8. Permit at most one active and one draining runtime generation.
9. On revocation: commit `NOLOGIN`, revoke access, close pools, terminate old sessions and confirm quiescence before acknowledging completion.

Password expiry does not terminate established sessions. Rotation therefore requires explicit connection retirement, not just `VALID UNTIL`. Verifiers are also sensitive and must be redacted.

**4. Existing weakness remediation plan and requirements register**

All findings remain open. These classifications preserve the distinction between existing weaknesses and intentionally deferred functionality.

| Finding | Severity; origin; classification                                                                | Root cause and evidence                                                                                                                                                                                                                                                                                                                                | Required remediation; responsible stage                                                                               |
| ------- | ----------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------- |
| P07-01  | **High**; Phase 03; existing architectural limitation                                           | Shared runtime receives grants on multiple schemas. [Fixture grants (line 74)]\(/workspace/infrastructure/postgres/04_create_test_tenant_fixtures.sql:74)                                                                                                                                                                                              | Tenant logins, direct grants, bounded pools; remove shared tenant grants. DBA/backend, **02**                         |
| P07-02  | **High**; database/application foundation; existing weakness with conditional compromise impact | Web configuration receives migrator credentials. [Configuration (line 23)]\(/workspace/Backend/src/main/resources/application.properties:23)                                                                                                                                                                                                           | Separate execution modes, secret sets and migration lifetime. Backend/operations, **02**                              |
| P07-03  | **High**; Phase 07; intentionally deferred functionality with an exposure gate                  | Physical schema admission is not a registry/readiness check. [Provider (line 36)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/TenantConnectionProvider.java:36)                                                                                                                                         | Registry, product readiness, quarantine and admission gates. Backend/DBA, **02–05**                                   |
| P07-04  | **High**; Phase 06 Stage 05; existing finalization mismatch                                     | Product eligibility checks are absent from the existing finalizer. [Eligibility (line 17)]\(/workspace/Backend/src/main/resources/db/migration/billing/V19__current_provisioning_eligibility.sql:17), [finalizer (line 200)]\(/workspace/Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql:200) | Repair current checks first; add resource evidence and atomic finalization. Billing/DBA, **02 and 05**                |
| P07-05  | **High**; Phase 07; intentionally deferred reliability/security functionality                   | Billing lease tokens do not fence an open tenant SQL session. [Claim contract (line 169)]\(/workspace/Backend/src/main/resources/db/migration/billing/V16__subscriptions_periods_and_provisioning_contract.sql:169)                                                                                                                                    | Job generations, scoped credentials, quiescence and recovery. Backend/DBA, **03–04**                                  |
| P07-06  | **High**; Phases 03/04; existing shared-credential boundary and conditional session-store risk  | Shared Redis configuration and Java serialization fallback. [Session wiring (line 22)]\(/workspace/Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java:22)                                                                                                                                                                             | Separate ACL identities/connections; explicit safe codec and authenticated session payloads. Security/backend, **02** |
| P07-07  | **Medium**; Phases 05/07; onboarding/publication gap, deployment assumptions unverified         | Static host policy is not a complete publication lifecycle. [HostPolicy (line 13)]\(/workspace/Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/HostPolicy.java:13)                                                                                                                                                              | Reserved names, exact mappings, preflight and atomic ERP publication. Backend/operations, **03–05**                   |
| P07-08  | **Medium**; Phase 03 cache; existing missing limits                                             | Value bytes and resource accounting are unbounded. [Cache write (line 27)]\(/workspace/Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java:27)                                                                                                                                                               | Byte/entry limits, admission budgets and bounded cleanup. Backend, **02**, calibration **06**                         |
| P07-09  | **Medium**; Phase 02; existing enforcement gap                                                  | Package selectors miss flat-package controllers/services. [Architecture rule (line 49)]\(/workspace/Backend/src/test/java/com/saaserp/erp/architecture/ArchitectureTest.java:49)                                                                                                                                                                       | Annotation-aware coverage and focused extraction of existing raw JDBC use into ports/adapters. Backend, **02**        |
| P07-10  | **Low**; cross-phase; existing evidence inconsistency                                           | Historical status text and later closure evidence coexist. [Later evidence (line 890)]\(/workspace/docs/security/phase06-devsecops-git-checkpoint.md:890)                                                                                                                                                                                              | One current register with provenance and explicit supersession. Architecture/security, **02**, maintained throughout  |

| Finding | Mandatory adversarial evidence / acceptance mapping                                                      | Residual risk after remediation                        | Production release status    |
| ------- | -------------------------------------------------------------------------------------------------------- | ------------------------------------------------------ | ---------------------------- |
| P07-01  | Raw A credentials attempt B reads/writes, altered search paths and role switching. **AC-02/03/14**       | A data exposure; shared-JVM compromise                 | **Blocked pending evidence** |
| P07-02  | Web boots without privileged secrets; cannot obtain or assume migration authority. **AC-03/04/17**       | Privileged CLI/DBA compromise                          | **Blocked pending evidence** |
| P07-03  | Missing, partial and quarantined resources deny admission. **AC-01/05/06/10**                            | Incorrect approved migration manifests                 | **Blocked pending evidence** |
| P07-04  | Product/account/member/company/payment races at finalization. **AC-10/11/12**                            | Availability/remedy decisions remain commercial policy | **Blocked pending evidence** |
| P07-05  | Paused old worker resumes after replacement; stale DDL/finalization denied. **AC-05/08/09**              | Ambiguous committed steps require reconciliation       | **Blocked pending evidence** |
| P07-06  | Cache credential attacks auth keys; poisoned and transplanted session payloads rejected. **AC-13/14/15** | Valid-cookie replay; shared Redis availability         | **Blocked pending evidence** |
| P07-07  | Duplicate/reserved hosts, spoofed forwarding and reassignment races. **AC-01/06/13**                     | External DNS/TLS/proxy failures                        | **Blocked pending evidence** |
| P07-08  | Oversized UTF-8 values, concurrent quota overruns and saturation. **AC-14/16**                           | Raw malicious clients can consume shared resources     | **Blocked pending evidence** |
| P07-09  | Architecture checks include every applicable controller/service, including flat packages. **AC-17**      | Static checks do not prove business authorization      | **Blocked pending evidence** |
| P07-10  | Every criterion has current source/test/gate evidence; no unsupported closure. **AC-15/17**              | Evidence can become stale after changes                | **Open until reconciled**    |

Existing weaknesses are not being reclassified as future requirements. Stage 02 must remediate them before provisioning is enabled.

**5. Tenant provisioning state machines**

Keep these lifecycles separate.

| Aggregate             | Proposed states and rules                                                                                                              |
| --------------------- | -------------------------------------------------------------------------------------------------------------------------------------- |
| Tenant foundation     | `RESERVED → INITIALIZING → BASE_READY`; failures enter `RETRY_WAIT` or `QUARANTINED`; maintenance is explicit                          |
| Product resource      | `NOT_PROVISIONED → PROVISIONING → MIGRATED → READY`; retry/quarantine are product-specific unless shared-schema integrity is uncertain |
| Execution attempt     | `CLAIMED → EXECUTING → VERIFYING → FINALIZING → COMPLETED`; expiration enters `FENCING → RECONCILING` before another executor          |
| Credential generation | `STAGED → ACTIVE → DRAINING → REVOKED`                                                                                                 |
| Host publication      | `RESERVED → VERIFIED_PORTAL → ERP_PUBLISHED`; reassignment/retirement enters `HELD`                                                    |
| Billing event         | Reuse existing `PENDING/PROCESSING/RETRY/ACKNOWLEDGED/DEAD_LETTER` states                                                              |

Important invariants:

- One tenant schema per company; product readiness does not create additional company schemas.
- Event receipts are unique by event ID/schema version.
- Resource work is idempotent by company/product/approved manifest, not only by event ID.
- An existing schema is never adopted solely because its name matches.
- Unknown ownership, history or contents cause quarantine.
- Subscription expiry does not delete schemas or change resource readiness.
- Failure enabling product B need not disable product A if shared integrity is proven intact.
- Uncertain shared integrity quarantines ERP access while central billing remains available.

**6. Transaction boundaries and deterministic lock ordering**

The current code has different allocation/finalization lock sequences. The design must not assume a new lock-order document automatically changes those paths.

**Short transactions**

| Transaction         | Work                                                                                   |
| ------------------- | -------------------------------------------------------------------------------------- |
| Claim               | Existing billing claim only; commit before tenant work                                 |
| Plan                | Validate current event, reserve registry/job identity and commit                       |
| Credential issuance | Create only the assigned identities; store encrypted generations and audit             |
| Migration step      | One bounded transactional Flyway migration, with guarded progress                      |
| Finalization        | Privilege activation, resource readiness, period activation, acknowledgement and audit |
| Recovery approval   | Record an authorized recovery intent; no DDL inside the HTTP request                   |

For new finalization and tenant mutation fences, use this deterministic order:

1. Non-locking discovery of candidate IDs.
2. Account rows, sorted by UUID.
3. Company rows, sorted by UUID.
4. Membership rows, sorted by company/account.
5. Product/policy rows in a fixed order.
6. Billing orders, sorted by UUID.
7. Subscription rows, then periods in sequence order.
8. Billing outbox event.
9. Tenant/product registry rows.
10. Job generation/progress records.
11. Tenant objects in the approved manifest order.

Re-read identities and versions after acquiring locks. Discovery reads confer no authority.

Use non-blocking advisory acquisition where interacting with existing subscription advisory locks, and `NOWAIT`/bounded lock acquisition for the new fence. A conflict rolls back the entire attempt before retry. Do not hold partially acquired locks indefinitely while a legacy writer holds a different order.

Existing payment, allocation, suspension and reversal paths must participate in race verification. Change their locking through additive migrations only where needed; do not introduce a second financial workflow.

**Atomic readiness finalization**

Provide one hardened billing entrypoint that:

- authenticates the assigned job executor;
- validates event, current lease token and generation;
- locks/rechecks purchaser, membership, company, supported product and verified payment;
- verifies completed migration/resource evidence;
- invokes a fixed tenant-owned privilege-activation hook;
- activates the credential generation through a narrow administrative capability;
- publishes product readiness and the exact ERP route;
- allocates the first period, records audit and acknowledges the existing event.

All database effects occur in **one PostgreSQL transaction**. The tenant hook grants only the manifest’s approved objects to the registry-selected runtime identity. It exposes no generic SQL and is not executable by ordinary runtime logins.

Preserve:

- exactly 720 elapsed hours;
- PostgreSQL time;
- successful replay returning the original result without extending dates;
- existing renewal behavior;
- approved `REVIEW` handling;
- no automatic refund/chargeback entitlement mutation.

DNS, certificates and proxy preflight occur before finalization; external operations are not represented as part of the database transaction.

**7. Fencing, retries and crash recovery**

Keep the existing 45-second billing lease, bounded retry schedule and five-claim dead-letter behavior.

Each attempt receives a fresh execution generation and job-scoped migration login.

Before every step, the executor must validate current assignment, generation, lease, target manifest and remaining time. It must not start a step that cannot fit within its remaining lease budget.

Proposed initial bounds:

- Transactional migration step: **15 seconds maximum**.
- New step requires at least **20 seconds of remaining lease**.
- Nontransactional migrations: reject from automatic provisioning until a separately reviewed recovery procedure exists.

On expiration or suspected worker loss:

1. Mark the old credential generation non-login.
2. Cancel/terminate its recorded database sessions.
3. Confirm those sessions are gone; identify sessions by database, login, PID and backend start time.
4. Reconcile committed history and resource manifest.
5. Advance execution generation and issue a new credential.
6. Resume from verified progress.

**No new executor starts DDL while the previous one remains unquiesced.**

An in-flight transaction can race a lease deadline. The guarantee is exclusive execution, rejection of stale new steps/finalization, and reconciliation of any completed step—not retroactive cancellation of committed SQL.

If quiescence or commit outcome cannot be established, quarantine. Never blindly retry, drop the schema, run `clean`, invoke `repair`, rewrite history or acknowledge readiness.

Flyway normally commits migrations individually; nontransactional work requires separate recovery treatment. [Flyway transaction handling](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/migration-transaction-handling)

**8. Redis and session security design**

Retain one Redis service, with separate identities and connection factories.

| Identity                    | Key scope                     | Command scope                                                        |
| --------------------------- | ----------------------------- | -------------------------------------------------------------------- |
| Authentication/session      | Dedicated session namespace   | Only commands required by the reviewed atomic session implementation |
| Security rate limiter       | Existing limiter namespace    | Bounded atomic counter operations; no session/cache access           |
| Tenant cache A              | `hich:tenant:<A>:*`           | Required cache/quota operations only                                 |
| Redis provisioning operator | Credential/ACL administration | Available only to controlled privileged execution                    |
| Monitoring                  | Required operational metadata | No application data writes                                           |

Do not use a shared password or change `AUTH` identity on a connection reused across tenants.

Deny cache identities access to authentication keys, other tenants, ACL management, unrestricted scripting and whole-database operations. Key patterns alone do not restrict commands such as `FLUSHALL`. [Redis ACL documentation](https://redis.io/docs/latest/operate/oss_and_stack/management/security/acl/)

**Session-store remediation**

Remove the Java serialization fallback. Introduce:

- An explicit, versioned attribute codec with a closed set of supported types.
- Native `SecurityContext` reconstruction from fixed representations—not arbitrary polymorphic class names.
- Authenticated payload protection with a dedicated keyring.
- Binding to session identity, namespace, attribute and format version.
- Authentication before parsing/deserializing payloads.
- Strict attribute and total-session size limits.

Because the current repository rotates sessions with atomic `RENAME`, protected attributes must be rebound to the new session identity as part of the same atomic rotation protocol. Preserve delta-write concurrency and stale-cookie protections.

Do not provide an unsafe legacy Java-deserialization reader for compatibility. Use a controlled namespace/security-epoch cutover and require fresh authentication. Preserve factors, accounts and customer data.

Authenticated serialization prevents forgery/transplantation; it does not eliminate valid-cookie theft or replay of otherwise current authority. PostgreSQL revocation/version checks remain mandatory. [Spring Data Redis serialization documentation](https://docs.spring.io/spring-data/redis/reference/redis/template.html)

**Existing cache limits**

Proposed initial limits:

- Value: **64 KiB of encoded UTF-8**, preserving valid empty values.
- Per company: **1,024 entries / 8 MiB of managed payload**.
- Preserve current key limits and **1 ms–24 h** TTL policy.
- Atomic overwrite accounting and bounded expiry cleanup.
- Explicit capacity errors; never report an unconfirmed write as successful.
- Optional cache fallback may query an authorized source of truth; authentication/entitlement decisions cannot use stale cached allows.

Use a deployment-level Redis memory limit and alerting. A shared Redis instance cannot provide hard per-user memory isolation through ACLs alone; raw credential abuse remains an availability risk.

**9. Connection management and resource limits**

Approximately 100 concurrent users do not require 100 database connections. Pools should be sized for actual concurrent database work, with bounded queues. [HikariCP pool-sizing guidance](https://github.com/brettwooldridge/HikariCP/wiki/About-Pool-Sizing)

Proposed starting budget, subject to measured acceptance:

| Purpose                                                         | Physical connection cap |
| --------------------------------------------------------------- | ----------------------- |
| Central web operations                                          | 8                       |
| Tenant runtime                                                  | 24                      |
| Provisioning work, including its central and tenant connections | 4                       |
| Credential/control operations                                   | 2                       |
| **Application total**                                           | **38**                  |
| Separate maintenance/headroom                                   | At least 12             |

The configured PostgreSQL budget must support the total plus its own reserved/system needs. Fail startup on an incompatible budget rather than silently oversubscribing it.

Tenant management:

- At most **12 live/draining pool generations**, each maximum **2** connections.
- `minimumIdle=0`; construct lazily.
- At most **2 application connections per company across generations**.
- Draining pools count against global capacity.
- Evict only idle, unleased pools; close physical connections before reusing capacity.
- No pool-per-user, unbounded tenant map or fallback shared tenant pool.
- Queue at most **64** waiting tenant operations, with an initial **2-second** admission deadline.
- Capacity exhaustion returns a safe retryable busy response; never another tenant’s connection.
- Pin every pool to company, database, login and credential generation.

Add database role connection limits as a backstop. PostgreSQL documents those limits as approximate, so they do not replace application admission control. [CREATE ROLE connection limits](https://www.postgresql.org/docs/17/sql-createrole.html)

Preserve cleanup semantics, but change cross-tenant reuse expectations:

- A physical connection authenticated as A must never become B’s connection.
- Test physical reuse and reset **within** A.
- Test reused request threads across A/B with separate authenticated connections.
- Reject mismatched context, pool identity and existing Hibernate session identity.

Retain a separate central persistence unit. A future tenant unit must bootstrap with catalog-only metadata authority and validate each admitted tenant against the approved model/migration manifest; never use an arbitrary tenant as a fallback. No global Hibernate routing customizer or automatic schema updates.

For ordinary tenant mutations, a company-bound database authorization function must recheck central authority on the **same tenant transaction connection** before business work. It grants no direct central-table access and validates `session_user` against the company identity.

The proposed budgets must pass real tests with 100 concurrent users distributed across one, ten and many companies. They are not a benchmark claim.

**10. Security acceptance traceability**

All Stage 00 criteria remain mandatory.

| Criterion | Required adversarial/acceptance evidence                                                                            | Findings   | Stage       |
| --------- | ------------------------------------------------------------------------------------------------------------------- | ---------- | ----------- |
| AC-01     | Client tenant/schema/host values cannot establish authority; canonical UUID mapping preserved                       | 01, 03, 07 | 02–05       |
| AC-02     | Actual A login cannot read/write qualified B tables, change authority through `search_path`, or assume B roles      | 01         | 02          |
| AC-03     | API and tenant runtime cannot DDL, manage roles, alter histories, or claim/ack provisioning                         | 01, 02     | 02          |
| AC-04     | Consumer cannot fabricate payment, subscription terms, target companies or administrator authority                  | 02, 04, 05 | 02–05       |
| AC-05     | Duplicate/out-of-order events and concurrent products produce one company schema and idempotent resources           | 03, 05     | 03–04       |
| AC-06     | Missing, partial, stale-generation and quarantined resources deny admission                                         | 03, 07     | 03–05       |
| AC-07     | Only approved migration locations/versions execute; arbitrary paths and recursive roots reject                      | 03, 05     | 03–04       |
| AC-08     | Real migration failures preserve history/checksums; partial outcomes reconcile safely                               | 05         | 04          |
| AC-09     | Paused stale worker cannot start new steps or finalize after replacement; unquiesced work blocks takeover           | 05         | 04          |
| AC-10     | Product withdrawal, purchaser/member/company suspension and payment reversal race finalization safely               | 03, 04     | 02, 05      |
| AC-11     | Initial activation is once, exactly 720 hours; pending time and replay cannot consume/extend it                     | 04         | 05          |
| AC-12     | Renewal, expiry, refund and chargeback preserve approved periods and data rules                                     | 04         | 05–06       |
| AC-13     | Reserved/duplicate hosts, sibling origins, spoofed forwarding, direct backend and reassignment attacks reject       | 06, 07     | 05          |
| AC-14     | Real PostgreSQL/Redis credentials cannot cross their boundary; connection/session leakage tests pass                | 01, 06, 08 | 02–06       |
| AC-15     | Audits identify actor/job, company, generation, manifest and correlation without credentials or PII payloads        | 06, 10     | 02–06       |
| AC-16     | Bounded saturation preserves other companies and central renewal; measured 100-user workload meets the approved SLO | 08         | 04, 06      |
| AC-17     | Existing CI, architecture, migration-integrity and security assertions remain enforced                              | 02, 09, 10 | Every stage |

Additional mandatory cases:

- Credential rotation with active and idle connections; old login remains unusable after revocation is acknowledged.
- Future-object default ACL tests using real migration/owner identities.
- Cross-database connection denial.
- Cache multibyte-size boundaries, overwrite races and expiry-accounting recovery.
- Poisoned Java payloads, unsupported JSON types, bad authentication tags, cross-session transplantation and concurrent rotation.
- Role-management inputs attempting system-role names, another company or an existing unowned schema.
- Audit failure rolling back finalization and acknowledgement together.
- Ambiguous commit recovered through the immutable receipt, without replaying financial work.

Mocks may test validation and state rules. They cannot establish PostgreSQL or Redis credential isolation.

**11. Exact proposed implementation files and additive migrations**

These are proposed paths, not created files. Reconfirm migration numbers before implementation if the branch advances.

Use `J = Backend/src/main/java/com/saaserp/erp`.

| Area                          | Proposed files                                                                                                                                                                                                                                                                                                                           |
| ----------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Execution boundaries          | Modify `J/config/FlywayConfig.java`, `J/config/CentralSchemaBootstrap.java`, `Backend/src/main/resources/application.properties`; add `J/config/ApplicationExecutionModeConfig.java`, `J/config/TenantDataSourceConfig.java`, `J/config/RedisSecurityConfig.java`                                                                        |
| Shared tenant authority/pools | Add `J/shared/tenant/application/TenantRuntimeIdentitySource.java`, `J/shared/tenant/infrastructure/persistence/BoundedTenantPoolRegistry.java`, `TenantRuntimeIdentityGuard.java`; modify existing `TenantConnectionProvider.java` and preserve `PostgresSessionState.java` semantics                                                   |
| Registry/domain               | Add `J/platform/tenant/domain/TenantRegistryEntry.java`, `ProvisioningState.java`, `ProductReadiness.java`                                                                                                                                                                                                                               |
| Application contracts         | Add `J/platform/tenant/application/TenantProvisioningService.java`, `ProvisioningRepository.java`, `TenantSchemaProvisioner.java`, `TenantMigrationRunner.java`, `TenantCredentialIssuer.java`, `TenantFinalizationUnitOfWork.java`                                                                                                      |
| Infrastructure                | Add corresponding `JdbcProvisioningRepository.java`, `PostgresTenantSchemaProvisioner.java`, `FlywayTenantMigrationRunner.java`, `PostgresTenantCredentialIssuer.java`, `EncryptedTenantRuntimeIdentitySource.java`, `JdbcTenantFinalizationUnitOfWork.java`, `ProvisioningCommandRunner.java` under `J/platform/tenant/infrastructure/` |
| Billing contract              | Add `J/platform/billing/application/ProvisioningReadinessRepository.java` and `J/platform/billing/infrastructure/JdbcProvisioningReadinessRepository.java`; continue using existing subscription/outbox tables and semantics                                                                                                             |
| Recovery API                  | Add `J/platform/tenant/api/PlatformTenantRecoveryController.java` and `TenantRecoveryDtos.java`; no generic SQL, credential or direct readiness endpoint                                                                                                                                                                                 |
| Redis/cache                   | Modify existing `RedisTenantCache.java` and its configuration; add `J/shared/cache/application/TenantCacheLimits.java`, `J/shared/cache/infrastructure/redis/BoundedTenantRedisConnections.java`                                                                                                                                         |
| Session security              | Modify `HttpSessionConfig.java` and `AtomicRedisSessionRepository.java`; add `J/platform/identity/infrastructure/SessionAttributeCodec.java` and `AuthenticatedSessionEnvelope.java`                                                                                                                                                     |
| Routing contract              | Add a minimal framework-independent routing-authority port under `shared`; implement it in tenant infrastructure and inject it into existing `HostPolicy` through configuration, avoiding identity↔tenant module cycles                                                                                                                  |

For P07-09, the inspected raw-JDBC targets are concrete:

- `PlatformCustomerAdminController`
- `PlatformAdminService`
- `PlatformAdminLoginService`
- `PlatformAdminCeremonies`
- `NotificationDeliveryService`
- `SupportService`
- `OperationalManagementService`

Extract their SQL into infrastructure adapters with application ports. In particular, remove JDBC directly from `PlatformCustomerAdminController`. Retain routes, payloads, cryptographic behavior and transactional semantics. Do not create permanent architecture exemptions for these classes.

Proposed ports/adapters include `CustomerRegistrationReviewRepository`, `AdministratorSecurityRepository`, `NotificationRepository`, `SupportRepository` and `OperationalManagementRepository`, with matching JDBC implementations in each module’s infrastructure package. Native administrator ceremonies receive an application contract and infrastructure implementation.

**Proposed additive SQL**

| Path                                                                                                            | Purpose                                                                                     |
| --------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| `Backend/src/main/resources/db/migration/platform/V38__tenant_registry_and_credential_generations.sql`          | Registry, generations, encrypted envelopes, compatibility attestation and audit foundations |
| `.../platform/V39__tenant_scoped_authority_and_runtime_guards.sql`                                              | Company-bound transaction authority and restricted registry/runtime contracts               |
| `.../platform/V40__provisioning_progress_fencing_and_recovery_intents.sql`                                      | Durable execution generations, progress, evidence and recovery intents                      |
| `.../platform/V41__tenant_host_publication_and_recovery_permissions.sql`                                        | Host lifecycle and explicit operator permissions                                            |
| `.../billing/V25__provisioning_readiness_authority_fence.sql`                                                   | Repair existing eligibility/finalization checks without changing paid-time policy           |
| `.../billing/V26__atomic_tenant_readiness_and_billing_acknowledgement.sql`                                      | Atomic resource privilege activation, readiness and existing billing acknowledgement        |
| `Backend/src/main/resources/db/migration/provisioning-security/V1__restricted_tenant_identity_capabilities.sql` | Separately controlled privileged capability stream and independent history                  |
| `Backend/src/main/resources/db/tenant-migration/foundation/V1__tenant_resource_manifest.sql`                    | Tenant manifest, ownership and fixed privilege-activation hook                              |

The private provisioning-security schema contains administrative capabilities, not customer business data. Its privileged migration credentials remain separate from central and tenant runtime credentials.

Bootstrap changes belong in the existing role/database scripts and a proposed `infrastructure/postgres/05_configure_tenant_security.sql`. Fresh test setup should reuse scripts already invoked by CI, preserving restricted identities and independent strict assertions; no workflow changes are proposed here.

Proposed verification files include:

- `TenantDatabaseAuthorityIntegrationTest`
- `TenantCredentialRotationIntegrationTest`
- `TenantProvisioningConcurrencyIntegrationTest`
- `TenantProvisioningRecoveryIntegrationTest`
- `TenantReadinessRaceIntegrationTest`
- `RedisCredentialIsolationIntegrationTest`
- `SessionPayloadSecurityIntegrationTest`
- `TenantPoolBudgetIntegrationTest`

Extend the existing migration, routing, cross-tenant, session-race and architecture suites rather than replacing them.

The future canonical design/register document is `docs/tenant/phase07-stage01-security-design.md`; it is not created during this design-only task.

**12. Revised Stage 02–06 execution plan**

| Stage                                     | Implementation scope                                                                                                                                                                                      | Mandatory exit                                                                             |
| ----------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------ |
| **02 — Foundational remediation**         | Tenant-specific authority and bounded pools; remove shared tenant grants; separate privileged secrets; repair readiness checks; Redis/session/cache hardening; architecture gaps; evidence reconciliation | Existing-weakness adversarial tests pass. Provisioning remains disabled                    |
| **03 — Registry and safe initialization** | Registry/lifecycles, dedicated identities, schema creation capabilities, manifest allowlist and controlled host reservations                                                                              | Runtime privilege denial, ownership, uniqueness and unknown-schema quarantine proven       |
| **04 — Orchestration and recovery**       | Existing outbox consumer, job credentials, scoped Flyway execution, fencing, progress, bounded retries and recovery                                                                                       | Real crash/lease/concurrency tests; no overlapping executor or blind recovery              |
| **05 — Atomic activation and routing**    | Hardened finalization, privilege activation, product readiness, exact host publication and transaction admission                                                                                          | Exactly-once 720-hour activation, revocation races and retained billing/data access proven |
| **06 — Consolidated acceptance**          | End-to-end, adversarial, capacity, operational and documentation review                                                                                                                                   | Functional and security gates pass; production restrictions separately recorded            |

Stage 02 should be split into reviewable work packages, but it is not complete while an accepted existing weakness is merely relabelled as future work.

**13. Verification strategy and separate acceptance gates**

During implementation, run focused unit and real integration tests for each modified boundary. Use the existing PostgreSQL and Redis services and cached dependencies.

At every implementation stage closure, run the required full Maven verification once after stabilization, plus affected architecture/security/Node guards. Give particular attention to integrated security checkpoints after Stages 02, 04 and 06. Do not rerun full verification after every minor edit.

| Gate       | Meaning                                                                                        | Cannot substitute for                         |
| ---------- | ---------------------------------------------------------------------------------------------- | --------------------------------------------- |
| Functional | Correct states, provisioning, recovery and billing behavior                                    | Adversarial security verification             |
| Security   | Required negative/race/privilege tests, architecture checks and reviewed controls              | Production infrastructure/operator acceptance |
| Production | Actual grants, secrets, TLS, ACLs, monitoring, recovery, independent review and owner approval | Passing tests or a green scanner              |

Existing CI, Sonar scope, 47 CPD exclusions, thresholds, JaCoCo/LCOV, Trivy, Gitleaks and historical migration controls remain unchanged.

Tests must use actual restricted logins—not a superuser issuing `SET ROLE` as a substitute for credential isolation. Preserve fresh-database initialization and generated authenticator fixtures.

Existing **594/594 Java evidence is baseline evidence only**. It does not prove the proposed remediation. No tests were run in this stage.

**14. Residual risks, owner decisions and final status**

Residual risks requiring explicit acknowledgement:

- A compromised web JVM can expose credentials for multiple companies.
- A stolen tenant login can access its own granted company data and bypass application-level user permissions within that scope.
- Shared PostgreSQL/Redis resources remain susceptible to availability attacks; ordinary client timeouts are not a complete hostile-SQL resource governor.
- PostgreSQL catalog metadata visibility is not equivalent to business-table access.
- Valid session cookies can replay within current authority/lifetime checks.
- Authenticated session payloads do not establish freshness without PostgreSQL checks.
- Privileged executor, security-capability owner and DBA compromise remain administrative threats.
- External DNS/TLS/provider failures and ambiguous committed work require reconciliation.

Owner decisions requested:

1. Approve tenant-specific logins and bounded pools as the primary database boundary.
2. Approve separate non-HTTP privileged executions of the same artifact.
3. Approve the private provisioning-security capability schema and privilege model.
4. Approve the proposed initial connection/cache budgets, subject to the measured 100-user workload and an explicit SLO.
5. Approve bounded transactional automatic migrations and no silent extension of the 45-second billing lease.
6. Approve the session namespace/security-epoch cutover requiring fresh authentication.
7. Approve recovery permission assignments and independent approval policy. No implicit super-admin grant or automatic destructive recovery.
8. Approve credential-key custody, rotation and recovery ownership before production use.

Future Terraform, Ansible, Nginx, Cloudflare, Prometheus, Grafana, Loki, Alertmanager, optional Nagios, k6, OWASP ZAP, Burp Suite, signing/provenance and backup/recovery requirements remain preserved. None is installed or introduced here.

Final repository status:

- Branch: `feat/tenant-provisioning`
- HEAD: `414ec640936e187b62f94078392911fb755500ce`
- Working tree: clean
- Files modified or created: none
- Git/CI/history changes: none
- Full Maven verification: not run
- Stage 02: not started

**The design is ready for owner review; no finding is marked resolved by this proposal.**

2:00 PM

Work locallyLocal



Approve for me

GPT-6.1 Sol MediumGPT-6.1 SolMedium    IDE context
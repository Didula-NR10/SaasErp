# Phase 07 — accepted security design and Stage 02A register

Date: 2026-12-04 UTC. Canonical Stage 02A design/handoff.

**Status: conditionally approved architecture; Stage 02A documentation complete for owner review.**
The owner approved the baseline subject to the amendments below. This is design
approval, not implementation or finding closure. All ten P07 findings remain
**OPEN**. Stage 02B is not authorized by this document. Each work package requires
separate owner review. No production clearance follows from local acceptance.

## Sources and evidence hierarchy

1. The owner's current “PHASE 07 — STAGE 02A: SECURITY DESIGN BASELINE” request,
   continuing the prior conditional approval, governs this baseline, its eleven mandatory amendments and the revised work packages.
   It was supplied as a conversation attachment; this document records its
   durable requirements without depending on an attachment filesystem path.
2. [AGENTS.md](../../AGENTS.md) governs engineering and owner-only Git operations.
3. The existing authoritative scheduling reference is the
   [numbered roadmap crosswalk](../security/security-requirements-traceability-matrix.md#roadmap-and-workstream-crosswalk).
   [Canonical security requirements](../security/security-requirements.md) and
   their independent acceptance assertions remain mandatory. This baseline
   supplements them; it does not replace their criteria or historical evidence.
4. [Billing final acceptance](../billing/phase06-stage08-final-acceptance.md),
   [subscription handoff](../billing/phase06-stage05-subscriptions-entitlements.md),
   [pool isolation](../architecture/connection-pool-isolation.md),
   [Redis isolation](../architecture/redis-tenant-isolation.md), and the
   [DevSecOps checkpoint](../security/phase06-devsecops-git-checkpoint.md) provide
   historical context, not proof of the new Phase 07 controls.
5. Future executed adversarial evidence must identify revision, environment,
   identities, assertions and results. Source code, planned tests, local results,
   hosted results and deployed controls must be reported separately.

The supplied [Stage 00 audit](evidence/phase07-stage00-audit-source.md) is
authoritative for original finding IDs, severities and P07-AC-01–17. The supplied
[Stage 01 proposal](evidence/phase07-stage01-design-source.md) supplies architecture,
privilege, lifecycle and evidence detail subject to the owner's amendments.
Both source reports are preserved unchanged. The audit contains repeated report
sections with some title variations; finding IDs and severities agree. The first
finding titles are retained below; the original criterion table appears in its
section 12. Stage 01's shortened AC labels map to the same numbered P07-AC IDs.
The owner's current conditional approval takes precedence over proposal text,
including its historical requests for approval and repository-status statements.
Accepted [ADR-0001](../adr/0001-modular-monolith.md),
[ADR-0002](../adr/0002-schema-per-tenant.md),
[ADR-0003](../adr/0003-clean-architecture.md) and
[ADR-0004](../adr/0004-authentication-and-session-architecture.md) remain governing.
Historical 594/594 Java evidence is regression context only; it proves none of
these proposed controls. No new audit or security redesign was performed here.

## Accepted architecture

Retain the Java 21/Spring Boot modular monolith, React/Vite, PostgreSQL, Redis,
Flyway, Clean Architecture dependency directions and explicit module contracts.
Use one PostgreSQL database with schema-per-company isolation, separate platform
and billing schemas, validated identifiers and no public-schema tenant fallback.
Each tenant receives a restricted database identity and bounded tenant pools.
The tenant login confines database authority; application authorization remains
an independent requirement on every protected transaction.

Privileged work runs in separate non-HTTP processes using the existing application
artifact, with actual process identities and separate secret delivery. A private
provisioning-security capability schema confines privileged contracts. Profiles
select behavior but cannot enforce the security boundary. Reuse the billing
outbox; do not introduce a competing event authority or new microservice.

Retain the existing 45-second billing lease, bounded transactional migrations,
verified-payment/readiness prerequisites and exactly **720 elapsed hours** of
subscription validity. Preserve customer data at expiry. Redis ACLs and credentials
must separate tenant cache, authentication/session storage and execution roles.
Sessions require safe serialization and a controlled fresh-authentication cutover.
Preserve the existing DevSecOps pipeline and security policies.

All initial connection, cache, execution and migration-duration budgets are
**provisional** until measured acceptance. No numeric budget beyond the approved
lease and subscription term is invented here.

## Security requirements register and adversarial evidence

Identifiers A01–A11 track the owner's amendments, not the original
17 acceptance criteria. All requirements are design requirements, with execution
evidence pending. Accountable roles require assignment to named people by owner.
Implementation stages below are proposed within Phase 07 Stage 02; Stage 02J
independently verifies every applicable requirement.

| ID | Required control and design constraint | Responsible package / role | Required adversarial evidence |
| --- | --- | --- | --- |
| A01 | Credential issuance must account for CREATEROLE, implicit ADMIN OPTION, effective/transitive role membership, SET ROLE and ownership authority. A NOLOGIN capability owner remains privileged. Deny unintended schema, role and ownership authority. | 02C; database/security owner | Restricted login attempts cross-tenant access, role creation/alteration, membership grants, SET ROLE, ownership transfer and capability invocation; inspect effective privileges and owner paths using the actual deployment PostgreSQL version. |
| A02 | Non-HTTP privileged processes use distinct execution identities and narrowly delivered secrets; HTTP runtime cannot obtain privileged credentials, start privileged work by profile switching, or invoke unrestricted capability entry points. | 02B; runtime/security owner | Demonstrate HTTP process cannot read worker secret mounts/environment/files, assume its identity or reach privileged entry points; inspect actual process and secret-delivery configuration. Same artifact alone proves no separation. |
| A03 | Credential envelopes use an established authenticated-encryption implementation. Require unique nonces per key under the implementation's rules, versioned keys, authenticated binding to tenant, credential generation and purpose, rotation, revocation, redaction and recovery. No custom cryptography. | 02D; security/operations owner | Reject changed ciphertext/tag/context, cross-tenant and cross-generation envelope swaps, unknown/revoked key versions and unavailable keys. Exercise rotation and restore without plaintext logs. Implementation/library and key custody remain review items before issuance. |
| A04 | Fencing must prevent competing privileged database execution, not merely reject stale acknowledgements. Establish actual database-session quiescence before replacement execution, bounded lock handling and reconciliation of ambiguous commits. | 02B/02C/02D; worker/database owner | Pause/partition a worker through lease expiry; prove its database session stops executing before successor DDL. Exercise blocked locks, connection loss after commit and restart reconciliation. Java lease checks or cancellation requests alone are insufficient proof. |
| A05 | Enforce a whole-operation deadline covering acquisition, lock waits, transaction and completion/reconciliation. Per-statement timeouts alone do not bound a migration. Duration limits remain provisional and must fit the existing 45-second lease safely. Do not silently extend it. | 02C/02D, verified with 02E; database/billing owner | Measure contention, many short statements, long transaction, network stalls and rollback. Demonstrate enforced limits and safe session quiescence. Operations that cannot fit fail closed for explicit review; preserve applied Flyway checksums. |
| A06 | Tenant login is database authority only. At the tenant transaction boundary verify current authenticated user identity, company membership, operation permission, required MFA/step-up and entitlement against trusted current authority. No caller-supplied user/tenant parameter is proof. Carry a server-established bounded context and fence revocation/expiry races through commit. | 02C with 02B/02E/02I; authorization owner | Forged context, another company, removed membership, revoked grant, stale assurance, expired/suspended subscription and writer outage deny. Race authority revocation against transaction commit; define and prove the central-authority/tenant transaction fence before activation. |
| A07 | Connection admission must cover all HTTP/worker processes, draining credential generations, central/migration/control connections and future replicas. Establish a deployment-wide limit and reserve; local pool limits alone do not suffice. | 02D; database/operations owner | Measure total server connections under simultaneous cold tenants, process scale-out, rotation/draining, retries and worker overlap. Prove aggregate admission/backpressure and reserved recovery capacity; record topology, headroom and peak measurements. |
| A08 | Safe serialization and fresh-authentication cutover preserve atomic session rotation, concurrent delta writes, CSRF, MFA assurance, revocation and existing authentication semantics. No unsafe legacy-deserialization fallback. | 02G; identity owner | Race rotation/save/logout and concurrent attribute updates; reject old IDs, old CSRF, malformed/unknown payloads, downgraded assurance and revoked grants. Exercise mixed-version/cutover restart without reading unsafe legacy objects or resurrecting sessions. |
| A09 | Redis isolation includes credential, command, key and channel restrictions, separated from authentication/session storage. Key prefixes alone are insufficient. | 02F; cache/security owner | Use actual restricted credentials for negative cross-namespace read/write, forbidden/admin commands, scripts and pub/sub channel operations. Demonstrate tenant-cache credentials cannot read or alter session/limiter/authentication state. |
| A10 | DNS, TLS and production ingress verification remain deployment gates. Do not configure live Cloudflare or Nginx in Stage 02A. | 02J evidence tracking; Phase 12 operations owner | Future deployed DNS/certificate/hostname/origin/proxy/ingress checks with owner evidence. Local tests cannot establish production edge isolation. |
| A11 | Exact recovery permission assignments, independent approval policy and production credential-key custody require explicit owner decisions. No inferred permission grants or self-approved recovery. | 02B/02C/02D/02J; owner/security approver | Approved permission matrix, independent actor rejection tests, scoped audited recovery, key access/restore/revocation rehearsal and named custodians. Keep affected capabilities closed until decisions and evidence exist. |

Additional baseline register entries: **B01** verified payment, idempotent outbox
processing, trusted readiness, exact 720-hour term and financial reconciliation
(02E, billing owner; replay/concurrency/crash/boundary tests);
**B02** cache resource limits (02H, cache owner; cardinality, eviction, quota,
memory and noisy-tenant saturation measurements with fail-closed security state);
**B03** architecture enforcement (02I, architecture owner; ArchUnit guards for
application ports, separate JPA/domain models, explicit cross-module contracts,
privileged process boundaries and no API-to-infrastructure bypass).
These are new baseline tracking IDs, not reconstructed P07 finding mappings.

## Original findings, severities and remediation register

Source: Stage 00 section 4. All ten remain **OPEN**; register publication does
not close P07-10. Stages beyond 02 are future implementation stages, not
postponement of an existing weakness required to pass the Stage 02 gate.
Required adversarial evidence is specified by the linked criterion and amendment
registers and the unchanged source reports. Accountable roles follow those registers.

| Finding | Original severity | Original title | Status | Responsible packages / stages | Register IDs | P07-AC suffixes |
| --- | --- | --- | --- | --- | --- | --- |
| P07-01 | High | Verified shared-runtime isolation limitation | OPEN | 02C/02D; 02J; Stage 02 | A01/A06/A07 | 02/03/14 |
| P07-02 | High | Verified migration-credential co-residency; compromise risk | OPEN | 02B/02C; 02J; Stage 02 | A01/A02 | 03/04/17 |
| P07-03 | High | Verified tenant lifecycle and admission gap | OPEN | 02C/02I; Stages 03/05/06 | A06/B03 | 01/05/06/10 |
| P07-04 | High | Verified readiness-check mismatch; activation race risk unverified | OPEN | 02E; 02J; Stage 05 | A06/B01 | 10/11/12 |
| P07-05 | High | Verified missing downstream fencing and recovery | OPEN | 02B/02C/02D; Stages 03/04/06 | A04/A05 | 05/07/08/09 |
| P07-06 | High | Local Redis ACL/TLS and authenticated-session acceptance PASS; production rollout/02J verification pending | LOCAL PASS; production OPEN | 02F/02G; 02J; Stage 02 | A08/A09 | 13/14/15 |
| P07-07 | Medium | Verified hostname publication gap; proxy posture unverified | OPEN | 02I; Stages 03/05/06; Phase 12 | A06/A10 | 01/06/13 |
| P07-08 | Medium | Potential resource-exhaustion risk | OPEN | 02D/02H; 02J; Stage 06 | A07/B02 | 14/16 |
| P07-09 | Medium | Verified architecture-test coverage blind spots | OPEN | 02I; 02J; every stage | B03 | 17 |
| P07-10 | Low | Verified evidence/documentation reconciliation gap | OPEN | 02A/02J; every stage | A11/B03 | 15/17 |

## Original 17 security acceptance criteria

Verbatim Stage 00 section 12 criterion text and IDs; all mandatory, all execution
evidence pending. The 02A documentation check is not a security test pass.

| ID | Required evidence |
| --- | --- |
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

### Criterion implementation and adversarial evidence crosswalk

The Stage 01 mapping below supplements the verbatim original criteria above.
Stage 02 packages are assigned through each finding in the remediation register;
02J independently reviews all 17. Later stages retain their integrated evidence
obligations. No shortened evidence description replaces an original criterion.

| Criterion | Additional adversarial evidence | Finding suffixes | Phase 07 stages |
| --- | --- | --- | --- |
| P07-AC-01     | Client tenant/schema/host values cannot establish authority; canonical UUID mapping preserved                       | 01, 03, 07 | 02–05       |
| P07-AC-02     | Actual A login cannot read/write qualified B tables, change authority through `search_path`, or assume B roles      | 01         | 02          |
| P07-AC-03     | API and tenant runtime cannot DDL, manage roles, alter histories, or claim/ack provisioning                         | 01, 02     | 02          |
| P07-AC-04     | Consumer cannot fabricate payment, subscription terms, target companies or administrator authority                  | 02, 04, 05 | 02–05       |
| P07-AC-05     | Duplicate/out-of-order events and concurrent products produce one company schema and idempotent resources           | 03, 05     | 03–04       |
| P07-AC-06     | Missing, partial, stale-generation and quarantined resources deny admission                                         | 03, 07     | 03–05       |
| P07-AC-07     | Only approved migration locations/versions execute; arbitrary paths and recursive roots reject                      | 03, 05     | 03–04       |
| P07-AC-08     | Real migration failures preserve history/checksums; partial outcomes reconcile safely                               | 05         | 04          |
| P07-AC-09     | Paused stale worker cannot start new steps or finalize after replacement; unquiesced work blocks takeover           | 05         | 04          |
| P07-AC-10     | Product withdrawal, purchaser/member/company suspension and payment reversal race finalization safely               | 03, 04     | 02, 05      |
| P07-AC-11     | Initial activation is once, exactly 720 hours; pending time and replay cannot consume/extend it                     | 04         | 05          |
| P07-AC-12     | Renewal, expiry, refund and chargeback preserve approved periods and data rules                                     | 04         | 05–06       |
| P07-AC-13     | Reserved/duplicate hosts, sibling origins, spoofed forwarding, direct backend and reassignment attacks reject       | 06, 07     | 05          |
| P07-AC-14     | Real PostgreSQL/Redis credentials cannot cross their boundary; connection/session leakage tests pass                | 01, 06, 08 | 02–06       |
| P07-AC-15     | Audits identify actor/job, company, generation, manifest and correlation without credentials or PII payloads        | 06, 10     | 02–06       |
| P07-AC-16     | Bounded saturation preserves other companies and central renewal; measured 100-user workload meets the approved SLO | 08         | 04, 06      |
| P07-AC-17     | Existing CI, architecture, migration-integrity and security assertions remain enforced                              | 02, 09, 10 | Every stage |

For P07-AC-08, automatic nontransactional migrations remain prohibited. Test
rejection and safe quarantine/reconciliation now; actual nontransactional recovery
requires a separately reviewed procedure before that path can be enabled. This
preserves the original criterion without authorizing unsupported execution.

## Threat model, credential flow and database privilege matrix

These are accepted design contracts carried from Stage 01 sections 1–3, subject
to A01–A11. They describe intended authority, not current deployed privileges.

| Threat boundary | Required containment | Residual exposure |
| --- | --- | --- |
| Stolen tenant A login | Deny B/central data, DDL and role switching | A's granted data and bypass of application user permissions within A |
| Stolen central API login | No tenant tables or provisioning authority | Reviewed central functions remain sensitive |
| Stolen tenant cache login | Deny other tenants, sessions and security keys/channels | Shared Redis availability |
| Compromised web JVM | No migrator/issuer secrets | Multiple runtime credentials legitimately available to that JVM |
| Stale worker or ambiguous commit | Exclusive database execution and receipt reconciliation | Already committed work cannot be undone by lease expiry |
| Privileged worker, capability owner or DBA compromise | Narrow capability targets, audit, independent recovery | Administrative trust boundary remains |
| Outage or stale restore | Fail closed; fence writers, reconcile and fresh authentication | Reduced availability; restore alone cannot restore trustworthy authority |

Credential flow: controlled central migration process receives only selected
central migrator secrets and exits without HTTP. Web receives the central API
identity, runtime-envelope keyring and purpose-specific Redis identities only.
Provisioning receives consumer/issuer authority and job-scoped migration secrets,
never through HTTP. Actual process identity and secret mount/access enforcement
must be proven (A02). Web verifies a narrow compatibility attestation and retains
Hibernate validation without receiving Flyway history access or migration secrets.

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


Runtime identities must have neither inherited nor assumable cross-tenant roles,
and no broad `hich_runtime` membership. Revoke global/schema default privileges
for each object creator (tables, sequences, functions and types); explicitly grant
only manifest objects. Check other databases and PUBLIC CONNECT, not just schema
USAGE. Runtime never owns objects or reads/writes Flyway histories. Role names
include environment/database, full company identity and generation within identifier
limits, never browser-controlled input. Tenant schema remains `tenant_<32 hex UUID>`.

Capability functions derive targets from protected jobs, validate identifiers,
fix trusted search paths, revoke PUBLIC execution and expose no arbitrary SQL.
The capability owner's NOLOGIN attribute does not remove CREATEROLE, implicit
ADMIN OPTION, membership or ownership risk; A01 requires effective-authority proof.

Credential lifecycle: generate 256-bit random passwords in the privileged issuer;
use the supported PostgreSQL driver PasswordUtil SCRAM implementation, not custom
SCRAM. Transfer verifiers only over authenticated TLS; verifiers are sensitive.
Encrypt passwords with established AEAD under separate runtime/migration keyrings,
binding company, database, purpose, login and generation plus key version. Enforce
nonce uniqueness, redact all secrets and authenticate before releasing plaintext.
At most one active and one draining runtime generation; both count toward budgets.
Revocation requires NOLOGIN, grant revocation, pool closure and termination/confirmed
quiescence of established sessions. Expiry alone does not close existing sessions.
Unknown/revoked keys fail closed; key backup/restore and generation reconciliation
must precede recovery. No secrets in events, HTTP, logs, exceptions or CLI arguments.

## Provisioning state machines and transaction boundaries

Carried from Stage 01 sections 5–7; state names are proposed implementation
contracts. They do not claim existing registry or worker implementation.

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


A06 strengthens the proposed company-bound authorization function: validating
session_user establishes company database authority only. Trusted authenticated
user, current membership, permission, assurance and entitlement must be bound to
the same tenant transaction through a reviewed server-authenticated context.
Caller-controlled IDs alone are insufficient. Lock/recheck current authority
through commit and prove races with suspension, withdrawal and payment reversal.
No new ERP access is enabled until this mechanism is implemented and verified.

For takeover: disable old generation, cancel/terminate sessions identified by
database/login/PID/backend-start, confirm quiescence, reconcile committed migration
history/resource manifests and immutable finalization receipts, then advance the
generation. Never start replacement DDL while the old executor is unquiesced.
Unknown ownership/history/content or ambiguous outcome means quarantine. Never
blindly replay financial work, drop customer schemas, clean/repair Flyway or edit
applied migrations. Preserve bounded retries and the existing five-claim dead-letter
contract. Recovery approval records intent; HTTP never performs privileged DDL.

## Revised Stage 02 sequence

Each package stops for separate review; sequence is not blanket implementation
authorization. Cross-package dependencies must be reviewed before use.

| Package | Scope / implementation stage | Review exit evidence |
| --- | --- | --- |
| 02A | Approved design baseline and security requirements register | Original 10 findings/severities and 17 criteria transcribed and mapped; owner review pending. |
| 02B | Privileged execution separation | A02/A04/A11 boundaries and fail-closed execution proof. |
| 02C | PostgreSQL tenant authority and privilege enforcement | A01/A04/A05/A06/A11 privilege and transaction-fence evidence. |
| 02D | Connection management and credential lifecycle | A03/A04/A05/A07/A11 lifecycle, aggregate budget and recovery evidence. |
| 02E | Existing billing finalization correction | B01 and A05/A06; preserve outbox, lease and paid-time invariants. |
| 02F | Redis ACL and credential separation | A09 actual ACL negative evidence. |
| 02G | Session serialization and rotation security | A08 concurrency, cutover and auth regression evidence. |
| 02H | Cache resource limits | B02 measured saturation and isolation evidence. |
| 02I | Architecture enforcement corrections | B03 and A06 architecture/security guards. |
| 02J | Integrated security acceptance | All original criteria, register requirements and adversarial scenarios; independent review, residual-risk disposition and production-gate separation. |

## Redis and session implementation contracts

Retain one Redis service with distinct ACL users and connection factories for
session/authentication, rate limiting, each tenant cache, privileged ACL operations
and monitoring. Cache A uses only `hich:tenant:<A>:*`; limiter and session namespaces
are separate. Monitoring cannot write application data. Restrict commands, keys
and channels explicitly; deny global/destructive operations, ACL management and
unrestricted scripting to application identities. Never switch AUTH on a reused
cross-tenant connection. Use protected transport and independent secret delivery.
Real credential tests must attempt forbidden commands, cross-tenant/session key
access and cross-channel publish/subscribe, not merely inspect ACL configuration.

Use an explicit versioned session attribute codec with a closed type set and fixed
SecurityContext representations, never arbitrary polymorphic classes. Authenticate
payloads before parsing with a dedicated keyring; bind session ID, namespace,
attribute and format version. Enforce attribute/whole-session size limits. Rebind
protected attributes to the new ID in the same atomic rotation protocol as the
current RENAME behavior while preserving concurrent delta writes, CSRF, assurance
and revocation. Namespace/security-epoch cutover requires fresh authentication,
with no Java-deserialization compatibility reader and no loss of factors or data.
Test poisoned Java payloads, unsupported types, bad tags, cross-session swaps,
concurrent rotation/save/logout, old cookies and restored stale session state.
Authenticated payloads do not prove freshness: current PostgreSQL authority checks
remain mandatory and valid-cookie replay remains a residual risk.

Additional integrated adversarial cases from Stage 01 section 10 remain required:
active/idle credential rotation and confirmed revocation; future-object defaults
under actual owner/migrator identities; cross-database denial; multibyte cache
size boundaries, overwrite races and expiration accounting recovery; role-name
inputs targeting system roles, another company or unowned existing schemas;
audit failure rolling back finalization/acknowledgement; and ambiguous commit
recovery via immutable receipt without replaying financial effects. Mocks cannot
prove database/Redis credential containment; use actual restricted logins rather
than a superuser issuing SET ROLE as a substitute.

## Provisional resource and execution budgets

Stage 01 starting values are retained as proposals requiring measurement, not
approved capacity/SLO guarantees. Application connections: central web 8, tenant
runtime 24, provisioning including central/tenant work 4, credential/control 2;
total 38, plus at least 12 maintenance/headroom and PostgreSQL system reserves.
A07 applies this budget across all processes, replicas and draining generations;
do not multiply 38 by process count without explicit budget review. Startup/admission
must reject incompatible capacity; local limits and approximate role connection
limits alone do not establish a deployment-wide bound.

Proposed tenant pools: 12 live/draining generations, maximum 2 each, minimum idle
0, at most 2 connections/company across generations; lazy construction, idle-only
eviction and confirmed physical closure before capacity reuse. Queue at most 64
operations with an initial 2-second admission deadline. No shared fallback or
pool per user. Pin database/company/login/generation; physical A connections never
become B connections. Preserve session reset/reuse verification within A and test
thread reuse across companies with separate connections. Keep central and tenant
persistence units separate with catalog-only bootstrap and manifest validation.

Proposed transactional step limit: 15 seconds; new steps require at least 20 seconds
remaining of the existing 45-second lease. A05 adds whole-operation lock/acquisition/
transaction/completion enforcement; those initial numbers are not proof it fits.
Reject automatic nontransactional migrations pending separately reviewed recovery.

Proposed cache limits: 64 KiB encoded UTF-8/value including valid empty values;
1,024 entries/8 MiB managed payload per company; retain key limits and 1 ms–24 h
TTL. Require atomic overwrite accounting and bounded expiration cleanup, real
capacity errors, deployment Redis memory limits and alerting. Optional data-cache
fallback must reauthorize against truth; never stale authentication/entitlement allows.
Measure 100 concurrent users over one, ten and many companies against an explicit
owner-approved SLO, with cold pools, rotation, overload and recovery.

## Revised Phase 07 Stage 02–06 roadmap

The Stage 01 plan below is retained with Stage 02 subdivided above by the owner's
approved sequence. Every later stage needs separate authorization. Existing
weaknesses remain Stage 02 exit gates; later integration does not waive them.

| Stage                                     | Implementation scope                                                                                                                                                                                      | Mandatory exit                                                                             |
| ----------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------ |
| **02 — Foundational remediation**         | Tenant-specific authority and bounded pools; remove shared tenant grants; separate privileged secrets; repair readiness checks; Redis/session/cache hardening; architecture gaps; evidence reconciliation | Existing-weakness adversarial tests pass. Provisioning remains disabled                    |
| **03 — Registry and safe initialization** | Registry/lifecycles, dedicated identities, schema creation capabilities, manifest allowlist and controlled host reservations                                                                              | Runtime privilege denial, ownership, uniqueness and unknown-schema quarantine proven       |
| **04 — Orchestration and recovery**       | Existing outbox consumer, job credentials, scoped Flyway execution, fencing, progress, bounded retries and recovery                                                                                       | Real crash/lease/concurrency tests; no overlapping executor or blind recovery              |
| **05 — Atomic activation and routing**    | Hardened finalization, privilege activation, product readiness, exact host publication and transaction admission                                                                                          | Exactly-once 720-hour activation, revocation races and retained billing/data access proven |
| **06 — Consolidated acceptance**          | End-to-end, adversarial, capacity, operational and documentation review                                                                                                                                   | Functional and security gates pass; production restrictions separately recorded            |


## Residual risks and owner decisions

Shared PostgreSQL and Redis remain shared availability/resource trust boundaries.
Compromised tenant logins expose that tenant's database authority, while compromised
privileged workers/capability owners may have broader impact. Encryption cannot
protect credentials from an authorized compromised decryptor. Revocation, session
rotation, authority/commit races and ambiguous database outcomes remain unproven.
Current credentials and historical controls are not upgraded by this design.
A stolen valid session retains its documented replay risk. Unmeasured budgets may
exhaust capacity. These are explicit open risks, not accepted implementation gaps.

Owner decisions still required: exact recovery permissions and actor assignments;
independent approval policy and separation of duties; production encryption-key
custody, delivery, rotation/revocation and disaster recovery; measured aggregate
connection/cache/execution/deadline budgets; named accountable implementers and
reviewers; approval of the concrete enforcement and recovery mechanisms before implementation. Engineering must propose concrete mechanisms and evidence for review,
rather than treating unresolved owner policy as implicit authorization.

## Acceptance gates and future infrastructure / DevSecOps roadmap

**Functional:** verified-payment eligibility, idempotent readiness/finalization,
exact 720 elapsed hours, renewal preservation, expiry data retention and bounded
migration/recovery behavior. Future feature implementation requires appropriate
unit, PostgreSQL/Redis/API integration and regression tests.

**Security:** all original 17 criteria preserved and independently mapped; ten
findings remain OPEN until separately reviewed remediation evidence; A01–A11 and
B01–B03 adversarial evidence, tenant isolation, transaction fencing, aggregate
capacity, session races and actual Redis ACL denials. Preserve architecture,
fresh-database initialization, restricted identities, generated test resources,
mandatory scans, immutable migration checksums and exact independent allowlist
assertions. Design approval or a green local suite alone cannot close findings.

**Production:** Phase 11 independent security/penetration/performance acceptance;
Phase 12 DNS/TLS/ingress, secret delivery and key custody, permission/approval
assignments, backup/restore, recovery, monitoring and operational runbooks.
Production gates do not block unrelated authorized local work, but cannot be
silently waived before exposure. No live Cloudflare/Nginx changes are authorized.

Preserve future Terraform and Ansible infrastructure automation; Nginx/Cloudflare
edge controls; Prometheus, Grafana, Loki and Alertmanager observability; optional
Nagios Core; k6 capacity testing; OWASP ZAP and Burp Suite security testing;
container signing, SBOM and provenance; backup/recovery tooling. These remain
future Phase 11/12 acceptance work, with no installation or configuration now.

Maintain Phase 01 CI and Phase 02 architecture guards throughout delivery. Reuse
existing SonarCloud, Trivy, Gitleaks, Dependabot and pinned Actions policies; verify
hosted runs and quality gates independently of historical/local results. Do not
weaken exclusions, thresholds or scanner assertions. Phase 11 supplies measured
security/load evidence; Phase 12 supplies release artifact/image and infrastructure
verification, alerting, credential rotation and disaster-recovery rehearsal. This
is a roadmap of future evidence, not permission to install tools, change CI,
publish, deploy, introduce Kubernetes or start additional work packages.

## Stage 02A handoff

Only this design and a narrow crosswalk reference are edited in this task. The two
owner-supplied evidence files remain unchanged and must accompany owner review. No application,
SQL, migration, Docker, Redis, authentication, billing or CI changes are authorized.
Historical evidence remains intact. Documentation-only verification consists of
relative-link resolution, scope/status inspection and whitespace checks; Maven
is intentionally not run under the explicit task restriction. No new runtime,
hosted or production evidence is claimed.

**Stage 02A source blocker resolved:** both supplied reports are linked, original
severities and criteria are preserved, and remediation/evidence mappings are
recorded. Documentation is ready for owner review, not self-approved. All ten
findings remain OPEN; implementation and adversarial evidence are pending.
Stage 02B must not begin without separate owner authorization.

## Stage 02B pre-implementation checkpoint — historical blocker (superseded)

Stage 02B is authorized, but no remediation code has been implemented. P07-02
remains **OPEN / High**. Inspection identified an incompatibility with the existing
CI initialization; the owner's explicit stop condition applies before workflow edits.

- `.github/workflows/backend-ci.yml` exports both runtime and migration passwords
  through GITHUB_ENV to subsequent steps. Its standalone CentralSchemaBootstrap
  commands baseline V1 only; no separate command applies remaining central
  migrations before `mvn verify` starts application contexts.
- `FlywayConfig` currently instantiates and initializes platform/billing migrators
  in the ordinary Spring application. Removing them as required leaves a freshly
  baselined CI database incomplete; the new compatibility check must reject it.
- `DatabaseMigrationIntegrationTest` explicitly requires both Flyway beans and
  their initializers inside the application context. It needs separation into
  privileged migration verification and unprivileged application verification,
  retaining the existing integrity/privilege assertions.
- `compose.yml` delivers development/test migration credentials to the workspace
  container and mounts the entire repository, including the ignored `.env` path.
  An environment-only launcher scrub would not establish a secret-file boundary.
  No secret values were inspected or printed in this checkpoint.

Required owner direction: authorize the narrowly scoped CI initialization and
credential-delivery adjustment needed to run central migration separately before
web tests, and isolate web process secrets from privileged test/setup processes.
Preserve fresh-database bootstrap, restricted identities, fixture/certificate
setup and independent CI guards; no test, history protection or gate may be waived.
Do not silently reinterpret the baseline-only command to run migrations or hide
privileged migration work inside ordinary web initialization.

Verification here is static source inspection only. No process/container boundary,
compatibility mechanism, privilege negative, authentication/billing regression or
migration execution result has been established. No Maven suite was run because
implementation stopped before code changes. No new independently verified security
finding is asserted; the observed secret co-residency is part of existing P07-02.
Production secret-delivery verification remains required after local remediation.

Modified file for this checkpoint: this canonical register only. Stage 02B is
incomplete; execution modes and credentials retain their existing behavior. No
workflow, application, SQL, migration, container or security-policy changes were
made. Stage 02C has not begun. Stop for owner review.

## Stage 02B implementation and verification — 2026-12-04

The owner's blocker-resolution authorization permits only necessary backend CI,
test initialization, Docker and secret-delivery changes. It supersedes the stop
condition recorded above. **P07-02 remains OPEN / High**, with local remediation
implemented and verification tracked below; no finding is closed by this entry.
Stage 02C and tenant provisioning remain disabled/unstarted.

### Execution and credential contracts

| Boundary | Before Stage 02B | Implemented Stage 02B behavior |
| --- | --- | --- |
| Ordinary web | Runtime and central migrator credentials; Flyway beans initialize at startup | Explicit HICH_EXECUTION_MODE=web; no production Flyway beans; Boot Flyway auto-configuration excluded; migration/provisioning environment rejected; runtime datasource plus boolean compatibility contract; Hibernate validate retained |
| Central migration | Ordinary web startup performs migrations | HICH_EXECUTION_MODE=central-migrate; standalone code with no Spring context/listener/workers; only selected restricted migrator credentials delivered by launcher/container; exact platform then billing locations; nonzero sanitized failure |
| Future provisioning | Placeholder role; no consumer | Explicit provision mode fails closed; no worker, issuer, tenant migration or capability implemented |
| Trusted tests/developer workspace | Both environments' setup credentials available | Explicit privileged test boundary, not claimed as a production sandbox; original Flyway test graph moved to test-only configuration |
| Restricted web container | No separate configured boundary | Separate uid 10001, read-only artifact-only mount, dropped capabilities/no-new-privileges, no workspace/.env/secret-file/Docker socket mount; only runtime/Redis credentials delivered |
| Migration command container | No separate configured boundary | On-demand same artifact, uid 10002, restricted filesystem/capabilities and selected migration environment, no runtime/Redis passwords or HTTP listener |

The two Compose profiles are command execution boundaries, not new microservices.
Use the existing built `Backend/target/erp-0.0.1-SNAPSHOT.jar`; no image was built
or downloaded here. The developer workspace remains trusted and retains setup
credentials. Its ignored `.env` permissions were restricted to 0600 locally;
its contents were not printed or modified. The restricted container never mounts it.
Production must supply its own reviewed secret-delivery and host-access controls.
The migration command retains CentralSchemaBootstrap's existing explicit database/
identity target map; no new production identity allowlist or administrator fallback
is introduced. Deployment-specific identities/grants require separate verification.

### Compatibility and integrity

Additive platform V38 and billing V25 establish owner-only compatibility evidence
and a narrow SECURITY DEFINER boolean function with fixed pg_catalog lookup path,
revoked PUBLIC execution and explicit runtime grants. No history SELECT or owner
authority is granted to web. The expected manifest hashes filenames/bytes of the
packaged approved migration resources; the stored history fingerprint detects
history changes after validation. This is migrator-owned compatibility evidence,
not a replacement for Flyway checksum validation or artifact signature verification.

The standalone command obtains a session advisory execution fence, validates the
restricted identity, withdraws previous attestations for both streams, applies and
validates each exact stream, rejects unresolved migration states, then publishes
both attestations in one transaction. Failure cannot publish new success; missing,
incompatible or altered evidence rejects web startup before Hibernate initialization.
The explicit V1 baseline command and every applied historical migration stay intact.
Normal web component scanning cannot instantiate migration datasources.

### CI and changed test semantics

Migration passwords no longer propagate through GITHUB_ENV. A 0600 temporary file
is available only to trusted setup/test steps and removed after the restricted
probe and in an always-run cleanup step. This file is not an isolation boundary
against the trusted runner account. The probe executes the packaged web as uid
65534, proves secret-file denial and reads that actual uid's process environment.
The launcher explicitly removes all non-allowlisted variables, since local sudo
policy was observed to preserve more variables than requested. Failure to inspect
the actual environment fails the probe; a denied /proc read is never a pass.

CI explicitly applies/attests both databases after unchanged V1 bootstrap and
before existing clean/generated certificate/full verification steps. The original
DatabaseMigrationIntegrationTest assertions are retained, with an explicit import
of the test-only privileged configuration. Its initializer/Hibernate ordering
assertions now verify that privileged test graph; ordinary web instead depends
on the compatibility gate and has no Flyway beans. New integration cases use
actual runtime/migrator logins for evidence integrity and role denial. No test is
removed, skipped or weakened. Independent Node assertions cover the new delivery
contract while preserving the original bootstrap, fixture and required full tests.

### Local verification ledger

- Standalone test-database migration: PASS, platform V38/billing V25 validated.
- Development V1-only schema initialization: PASS; 37 platform and 24 billing
  migrations applied using the restricted migrator, preserving V1 baseline.
  This is fresh central-schema evidence, not a new PostgreSQL server installation.
- Separate-uid packaged web process: PASS; compatible startup without Flyway;
  actual `.env`/sentinel secret reads denied; disabled/invalid/conflicting modes
  and migration without credentials fail; actual child environment contains no
  migration/provisioning/PGPASSWORD values; migration passwords absent from logs.
- Node guard suites: 81/81 PASS after workflow/launcher changes.
- Focused Java verification: original migration integrity 37/37, bootstrap 20/20
  and final execution-boundary 4/4 PASS (61 distinct cases across focused runs).
- Comprehensive `mvn -o -B -ntp verify`: BUILD SUCCESS; 598 tests, zero failures,
  errors or skips; 14 architecture tests retained; JaCoCo XML generated.
  Local duration 19:25. Existing 20-minute verify step and 25-minute job budgets
  remain unchanged; hosted timing/headroom still requires verification.
- Rebuilt JAR: standalone migration with selected migrator-only environment PASS;
  repeated execution validated both streams with zero new migrations and no HTTP.
  Final web probe PASS, including kernel UID 65534, missing/invalid/disabled/
  conflicting mode rejection, secret-file denial and actual child environment.
- Password-value scan of focused/full/artifact verification logs: PASS; no configured
  password values found. No secrets were emitted by that scan.
- Applied historical migrations, both original source reports and protected
  scanner/Maven provisioning files: no tracked changes, verified by read-only Git diff.
- `git diff --check`, local document links and original 17 criteria / ten OPEN
  findings consistency checks: PASS. All implementation changes remain unstaged.

An initial overlapping compile/package attempt caused test-compilation failure;
serial verification supersedes it. No application source was changed to mask that
failure. An initial probe incorrectly treated a denied /proc read as success;
that harness error was corrected and the fail-closed probe rerun successfully.

### Remaining acceptance and deployment gates

Hosted backend CI and clean service bootstrap have not run. Docker is unavailable
in this workspace: Compose mount/identity restrictions have static guard evidence,
not executed container evidence. Actual image/runtime secret delivery, lack of host
or daemon escalation access and production compatibility/restore procedures still
require owner/deployment verification. Keep P07-02 OPEN until sufficient reviewed
adversarial evidence exists. No new independent security finding is claimed.
All other findings and original criteria retain their OPEN/pending dispositions.

Runtime credentials still retain their existing reviewed central permissions and
shared tenant grants; changing tenant authority belongs to 02C. Redis ACL/session,
billing logic, frontend, scanner configuration, historical exceptions, Sonar scope,
exclusions, thresholds and protected Maven/tool provisioning are not changed.

### Operator execution and review inventory

Run commands from Backend in the trusted developer/setup boundary:

```bash
# Preserve the existing explicit V1 bootstrap procedure for fresh schemas first.
bash ../scripts/run-central-migrations.sh hich_erp
bash ../scripts/run-central-migrations.sh hich_erp_test
mvn -o -B -ntp verify
bash ../scripts/verify-execution-boundary.sh
```

The migration launcher whitelists the selected environment's DB connection and
migrator variables; it never forwards runtime/Redis credentials in the child
environment or command line. The trusted setup account still controls its runner
and files, which is why ordinary web runs under a different identity. The probe
requires existing sudo/runuser access and a built artifact; it installs nothing.
For artifact-only containers, use the separately selected `central-migration` or
`restricted-runtime` Compose profiles after building/verifying the JAR. Do not run
the web app inside the privileged workspace and call that an isolated deployment.
No production ingress/TLS configuration is supplied here.

Changed files for owner review:

- `.github/workflows/backend-ci.yml`: credential-file scope, standalone migration
  setup, privileged test harness, separate-uid runtime probe and guaranteed cleanup.
- `.github/scripts/devsecops-foundation.test.mjs`: retain bootstrap/full-test guards
  and independently assert the new secret-delivery/container contract.
- `Backend/src/main/java/com/saaserp/erp/ErpApplication.java`: explicit mode selection,
  fail-closed unsupported modes, no Boot Flyway auto-configuration, safe command failure.
- Remove `Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java`; preserve its
  bean graph/policies as test-only `Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java`.
- Add `Backend/src/main/java/com/saaserp/erp/config/CentralMigrations.java` and
  `SchemaCompatibilityConfig.java`: non-HTTP command and pre-Hibernate startup gate.
- `Backend/src/main/resources/application.properties`: remove migration credentials;
  retain Hibernate validation and disabled automatic Flyway execution.
- Add platform `V38__central_runtime_compatibility.sql` and billing
  `V25__central_runtime_compatibility.sql`; no historical migration edits.
- `Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java`:
  one explicit privileged-configuration import; all original assertions retained.
- Add `Backend/src/test/java/com/saaserp/erp/config/ExecutionBoundaryIntegrationTest.java`.
- Add `scripts/launch-restricted-web.sh`, `scripts/run-central-migrations.sh` and
  `scripts/verify-execution-boundary.sh`.
- `compose.yml`: on-demand artifact-only runtime/command boundaries; line endings
  normalized to LF so new lines pass the repository whitespace check.
- This canonical design/register: blocker history, current remediation, evidence,
  changed-file inventory, residual risks and hosted/production gates.

Ignored local `.env` permission change (0600) is not a tracked content change and
must never be staged. No credentials or generated build artifacts belong in Git.

### Stage 02B conditional-acceptance verification follow-up — 2026-12-04

Owner conditionally accepted the implementation and local regression evidence;
final acceptance still requires the outstanding container/deployment evidence.
This follow-up changes only this Stage 02B register entry. No rebuild, Maven run,
new dependency installation, application change or CI timeout change was performed.

**Exact execution blocker:** command lookup found no docker, podman, nerdctl or ctr.
Neither DOCKER_HOST nor DOCKER_CONTEXT is configured. No socket exists at
/var/run/docker.sock, /run/docker.sock, /run/podman/podman.sock,
/run/user/1000/docker.sock or /run/user/1000/podman/podman.sock.
Consequently the actual web/migration containers cannot be launched or inspected
from this workspace. No executed container-isolation or container-startup pass is
claimed. A trusted environment with an existing Docker daemon/client and the
verified artifact is required to complete these outstanding checks; no daemon
socket may be delivered to the web container.

| Outstanding verification | Evidence reused / inspected | Disposition |
| --- | --- | --- |
| Actual web/migration container execution | No available client, endpoint or socket | BLOCKED; not executed |
| Web container migration environment, secret files, privileged mounts and Docker socket denial | Compose explicitly selects runtime/Redis variables, uid 10001, artifact-only read-only mount, no env_file/workspace/socket mount; static guards previously passed | Container negative tests remain UNVERIFIED; static configuration is not proof of running-container state |
| Migration completion with no HTTP | Retained same-JAR migration log shows both streams validated and no HTTP startup; command constructs no Spring context | Local process evidence retained; actual container verification BLOCKED |
| Compatible web startup after migration | Retained /tmp/phase07-artifact-web.log records PASS for separate uid, startup, file denial, mode rejection and clean actual environment | Local process evidence retained; actual container verification BLOCKED |
| Actual restricted database identities | Retained 4/4 ExecutionBoundaryIntegrationTest and 37/37 DatabaseMigrationIntegrationTest results; probes use hich_runtime_test and hich_migrator_test logins directly; development initialization used hich_migrator_dev | Previous real PostgreSQL evidence retained; no superuser SET ROLE substitute; new container verification not performed |

**Deleted file:** Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java.
Its production @Configuration registered privileged Flyway data sources and migration
initializers during ordinary component scanning. Removing it from production is
necessary to prevent web startup from constructing/executing that privileged graph.
Its full bean graph is preserved in
Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java.
A read-only comparison against HEAD confirmed exact content preservation after
normalizing only the class name and the test-only annotation. The existing
DatabaseMigrationIntegrationTest explicitly imports it; all assertions remain.
The standalone production migration command replaces the old startup behavior.

**CI timeout inspection:** backend-ci.yml retains a 20-minute Maven verification
step and a 25-minute job timeout. Retained BUILD SUCCESS records 19:25 (1,165 seconds),
leaving 35 seconds, about 2.9%, against the 1,200-second step limit. If that duration
were reproduced, the job would have 5:35 for all other work, including setup,
migrations, probes and analysis. Its dependency preparation and Sonar analysis
have separate 3-minute and 8-minute caps; those caps are not measured runtimes.
No hosted run/timing evidence is available in this follow-up. Local timing does
not establish hosted timing: headroom is narrow and must be assessed against the
actual hosted critical path. No speculative timeout adjustment was made.

**Exact working-tree inventory:** independently compared Git status with the
expected 17 paths: seven modified, one deleted, nine untracked, none staged.
No .env, secret directory, private-key, certificate-store or generated build file
is included. The ignored local .env remains mode 0600; no contents were read or
changed in this follow-up.

- `.github/scripts/devsecops-foundation.test.mjs`
- `.github/workflows/backend-ci.yml`
- `Backend/src/main/java/com/saaserp/erp/ErpApplication.java`
- `Backend/src/main/java/com/saaserp/erp/config/CentralMigrations.java`
- `Backend/src/main/java/com/saaserp/erp/config/FlywayConfig.java`
- `Backend/src/main/java/com/saaserp/erp/config/SchemaCompatibilityConfig.java`
- `Backend/src/main/resources/application.properties`
- `Backend/src/main/resources/db/migration/billing/V25__central_runtime_compatibility.sql`
- `Backend/src/main/resources/db/migration/platform/V38__central_runtime_compatibility.sql`
- `Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java`
- `Backend/src/test/java/com/saaserp/erp/config/ExecutionBoundaryIntegrationTest.java`
- `Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java`
- `compose.yml`
- `docs/tenant/phase07-stage01-security-design.md`
- `scripts/launch-restricted-web.sh`
- `scripts/run-central-migrations.sh`
- `scripts/verify-execution-boundary.sh`

Existing 598/598 Java and 81/81 Node results are retained, not rerun or relabelled
as container evidence. P07-02 remains OPEN / High; Stage 02C has not begun.
Final local acceptance is still conditional on the missing actual container
verification or an explicit owner disposition. No Git mutations were performed.


## Stage 02B hosted migration recovery — 2026-12-04

Branch feat/tenant-provisioning, HEAD 5ab42d05af2616e8de75b7bb559ac398fac5b67f,
contains verified green main 3f12f1e. Main recovery remains complete; its source,
tests, workflows, scanners, provisioning and quality settings were not reopened.
P07-02 remains OPEN / High pending final owner acceptance and hosted evidence.
No Stage 02C work is included.

### Confirmed failure and narrow correction

The exact original failing hosted run is
https://github.com/Didula-NR10/SaasErp/actions/runs/47322780235 (0da2bb9).
Unchanged bootstrap scripts 00–04 run as administrator, set independent restricted
credentials, create migrator-owned central schemas and tenant fixtures, then the
explicit bootstrap records V1 BASELINE rows using each restricted migrator.
The next step sources its private migration file and invokes the unchanged
run-central-migrations.sh for hich_erp and hich_erp_test without HTTP.
Hosted logs show platform V2–V38 applied and 39 migrations validated, followed by
the sanitized process exit 1 before billing migration and compatibility publication.

A temporary compiled diagnostic probe on the existing isolated PostgreSQL 17
instance reproduced IllegalStateException at the old CentralMigrations.java:64
("Unverified migrations"). Flyway info contained a legitimate V1
BASELINE_IGNORED SQL entry, plus its explicit applied BASELINE marker. The old
blanket !isApplied() check rejected this expected resolved file even after Flyway
validation succeeded. Billing remained V24 with V25 pending. There was no SQL
exception at this rejection point. Privileged production diagnostics remain
suppressed; only exception classes, safe source frames, schema/version/state and
endpoint identity were reported. No credential value was printed.

CentralMigrations now recognizes only BASELINE_IGNORED at version 1 when the same
history contains the exact existing bootstrap contract: version-1 BASELINE,
baseline migration type, expected restricted migrator as installer, approved
CentralSchemaBootstrap.DESCRIPTION and null checksum. Successful legacy SQL-V1
histories remain accepted. Flyway migrate/validate, zero-pending checks and
rejection of every other unapplied state remain. Future/missing/checksum-invalid
histories still fail the preceding unchanged Flyway validation. No history repair,
validation bypass, broad ignored-state permission or administrator fallback was
introduced. Both-stream invalidation, the advisory execution fence and atomic
publication remain unchanged.

Four new CentralMigrationsTest cases verify approved baseline plus ignored V1,
legacy SQL V1, absent/incorrect marker metadata and all other unapplied states or
ignored versions. An initial fixture used Mockito's default numeric checksum;
it was corrected to Flyway's real null baseline checksum, without weakening the
production contract or assertions. The original 20 bootstrap and four actual
restricted-identity integration tests remain unchanged and pass.

### Reproduction, execution separation and integrated results

- Reused only saas2-sonar-verification-db at 172.18.0.6. The unique cluster marker,
  both database routes, all four actual restricted logins, group flags and forbidden
  cross-database access passed the complete existing isolation preflight.
- The existing isolated databases already had explicit V1 baselines and V37/V24
  history from main verification. Only additive Stage 02B V38/V25 migrations were
  applied. No database/container/volume was reset, recreated or removed; existing
  development/Phase 07 databases were not connected to or modified.
- The unchanged hosted migration launcher now exits 0 for both isolated databases:
  platform V38 and billing V25 validate and both compatibility attestations publish.
  Successful execution did not start Spring HTTP. Credentials/ownership/grants
  matched the restricted bootstrap contracts; no grants or credentials were altered.
- Focused verification: 28/28 PASS (4 new state tests, 20 existing bootstrap tests,
  4 existing execution-boundary integration tests), no failures/errors/skips.
- Exactly one clean integrated mvn -o -B -ntp verify after the existing certificate
  setup: BUILD SUCCESS, exit 0, 16:38. Independently summed XML: 72 suites,
  648 tests, zero failures, errors or skips. Main coverage-recovery tests retained.
- Unchanged verify-execution-boundary.sh: PASS using the actual UID 65534. Packaged
  web started with compatibility/Hibernate checks, no Flyway, no migration/
  provisioning/PGPASSWORD environment, privileged-file denial and clean logs.
  Invalid, disabled and conflicting modes rejected. A separate actual nobody probe
  also could not read the private isolated credential file. This is process-level
  evidence, not a new Docker-container execution claim.
- The newly built JAR was also executed separately for both databases with only
  the selected migrator environment: exit 0, validated/no pending migrations,
  attestation renewal succeeded and no HTTP startup. No runtime passwords were
  delivered to those migration children. The temporary database remains intact.
- Genuine JaCoCo XML: 841,600 bytes; 4,090 covered/340 missed lines (92.33%),
  2,054 covered/692 missed branches (74.80%). CentralMigrations: 55/55 lines,
  42/50 branches. These are local Java metrics, not hosted new-code coverage.
- Existing CI Node coverage command: 99/99 PASS, zero failures/skips. Its foundation
  entrypoint includes all archive/security guards. Genuine LCOV (52,161 bytes)
  copied byte-for-byte to the unchanged configured report path after clean.
- Pinned Gitleaks 8.30.1 full-history scan: 107 commits, zero findings, exit 0.
  All 34 fingerprints, 30 reviewed full-hash records and 48 proof objects preserved
  and verified by strict guards; proof-corruption rejection remains active.
- Private verification logs were compared against the four configured temporary
  database passwords: none contained those values. No secrets recorded here.

### Preservation and remaining external verification

Only CentralMigrations.java, new CentralMigrationsTest.java and this canonical
register changed. All existing applied migration files, bootstrap SQL, privileges,
execution launchers, workflows, Maven provisioning, Trivy, Gitleaks, SonarCloud
configuration/80% threshold, the 14 corrections and main coverage tests remain
unchanged. Phase 07 stash references and original audit documents are preserved.
No Git mutations or deployment occurred. Final git diff --check passed.

The isolated cluster was safely upgraded, not freshly provisioned. The exact
00–04 service-bootstrap sequence was inspected against the original hosted logs
and existing setup but was not rerun from an empty PostgreSQL service. Docker
runtime/admin secret delivery is unavailable inside this workspace; no socket,
extra privilege, destructive schema reset or weakened identity map was introduced
to force that test. The observed V1-baseline state reproduces the actual migration
failure, and the unchanged migration step succeeds locally after correction.
A wholly fresh service-bootstrap rerun and final success on GitHub Actions remain
external acceptance gates, not claimed local passes. Local timing does not prove
hosted timeout headroom; existing budgets remain unchanged.

Private sanitized diagnostics and logs are under /tmp/stage02b-recovery. Earlier
598/598 Java, 81/81 Node and owner-supplied external evidence remain historical
records; they are not relabelled as executions of this correction. P07-02 stays
OPEN / High. Stage 02C remains unstarted.


## Stage 02B hosted restricted-process verifier recovery — 2026-12-05

Branch feat/tenant-provisioning, HEAD b3a5f1. Hosted Backend CI run 47476158152
passed initialization, explicit V1 baselines, migration/attestation, certificates
and 648 tests, then exited 1 in the restricted-web verification step. Its always-run
secret cleanup passed. The successful CentralMigrations correction, migration
integrity and main recovery remain untouched; P07-02 stays OPEN / High.

### Confirmed script defect and reproduced failing command

The verifier computes its Java executable/PID pattern using the job's JAVA_HOME,
but omitted JAVA_HOME from sudo's explicit preserve list. The local sudo policy
retains JAVA_HOME even without that request, masking the defect. The captured
hosted job selects JDK 21 at /opt/hostedtoolcache/Java_Temurin-Hotspot_jdk/21.0.13-2/x64.
Its exact ubuntu-26.04 image is ubuntu26/20261129.15; published toolset configuration
selects default Java 25, and install-java-tools.sh writes the default JAVA_HOME
under /usr/lib/jvm into /etc/environment. Sudo/PAM can restore that value when the
job value is not explicitly preserved. The launcher then uses a different valid
Java executable from the one the verifier's pgrep pattern expects.

Primary sources: the original hosted run above; runner image
https://github.com/actions/runner-images/blob/ubuntu26/20261129.15/images/ubuntu/toolsets/toolset-2604.json
and images/ubuntu/scripts/build/install-java-tools.sh at the same tag; sudo's
https://github.com/sudo-project/sudo/blob/main/docs/sudoers.man.in describes PAM
values replacing variables not preserved from the invoking environment.

Before editing the repository script, a temporary copy with line-only ERR tracing
was executed using real sudo/runuser/nobody, a real JVM and a clearly identified
small Java process fixture. A test sudo adapter models only the published default
JDK replacement and otherwise delegates to real /usr/bin/sudo. The process starts,
but the original child_pid=$(sudo -n pgrep ... | head -1) assignment exits 1 because
its pattern names the selected JDK rather than the launched fallback path. This
was reproduced at temporary-copy line 65 (original line 64). The original cleanup
wait explains a delayed silent exit. The exact live hosted child path was not
logged; attribution of that same hosted command uses the published image and
matching reproduction, not a claimed live hosted trace. A separate missing-JDK
reproduction also fails before the expected application rejection marker.

### Minimal correction and diagnostic contract

Only scripts/verify-execution-boundary.sh changes executable behavior:

- Explicitly preserve JAVA_HOME alongside the existing closed variable list, so
  setup-java's selected JDK reaches the unchanged launcher and matches PID lookup.
  No broad preserve-env or new credential variable is introduced.
- Add fixed check IDs, line and exit status via ERR tracing, disable shell xtrace,
  and avoid printing private web logs. No command expansion, environment value or
  credential is printed. Explicit failures retain fixed safe messages.
- Fail closed if the real nobody identity cannot execute, traverse the selected
  JDK path or read the already-public staged artifact. Existing parent permissions
  are not relaxed. Stage directory/JAR permissions and 0600 private files remain.
- Retain all negative modes, readiness, exact UID, no-Flyway, actual /proc environment,
  privileged-file and credential-log assertions. Conflicting-mode rejection now
  also verifies the expected rejection marker and absence of HTTP. Cleanup still
  targets only the harness's own temporary process and stage directory.

No workflow or launch-restricted-web.sh change. Passing steps and their always-run
secret cleanup are unchanged. No application, grants, bootstrap/migrations, Maven
provisioning, scanner, coverage policy or authentication/billing change.

### Focused verification and limitations

- New .github/scripts/execution-boundary.test.mjs: 3/3 PASS, zero failures/skips.
  Tests use the actual verifier/unchanged launcher, real sudo and UID 65534, JDK
  compilation of an explicit process fixture, and actual /proc checks. They do not
  use an ERP substitute as evidence of database/authentication correctness.
- Hosted-style JDK fallback: full verifier mechanics PASS after the fix; the fixture
  sleeps 60 seconds but returns promptly after verifier shutdown, proving child
  termination. The original script failed the same reproduction at PID lookup.
- A synthetic inaccessible JDK parent (0700) fails at selected-jdk-access; no real
  JDK/file permissions were changed. A synthetic migration canary in the fixture's
  private web log fails at credential-log-denial and never appears in diagnostics.
- Existing CI guard entrypoints: 99/99 PASS; shell/Node syntax and diff checks PASS.
  All 34 fingerprints, 30 reviewed records and 48 historical proof objects remain
  unchanged and their existing integrity checks pass. Both stashes and protected
  audit sources remain intact.
- No Maven suite, backend rebuild, database reset, branch change or Git mutation.
  The hosted 648-test pass is retained as hosted evidence, not relabelled locally.
- Full ERP runtime rerun is blocked locally: the existing isolated hostname
  saas2-sonar-verification-db returns ENOTFOUND. Preflight correctly rejects before
  database execution. No bypass, original-database fallback, socket mount, new
  container or credential permission relaxation was used. Restoring that external
  service or rerunning GitHub Actions is needed for actual ERP startup acceptance.

Exactly three files: verifier script, new focused test and this canonical register.
Private captured hosted logs and reproduction details are under
/tmp/restricted-step-recovery. The focused confirmed defect is corrected; actual
hosted step success and restored-database ERP startup remain unverified. No Stage
02C work or remote issue/quality-gate changes occurred.


## Stage 02C — preflight; implementation and database verification pending

Owner authorized Stage 02C PostgreSQL authority separation. Read-only preflight
confirmed branch feat/tenant-provisioning at
20dfe3e7157ba0c17b1e1a04822d06b0e0f681a5 with an initially clean working tree.
GitHub check-runs for that exact SHA independently report completed/success for
Build and Test Backend, Lint and Build Frontend, Gitleaks Secret Scan and Trivy
Vulnerability Scan. This confirms the Stage 02B hosted baseline; it is not
Stage 02C acceptance or a new production/SonarCloud claim.

### Acceptance mapping and current authority

- A01; P07-AC-02/03/14: require actual tenant-specific logins, qualified cross-tenant
  read/write denial, role/ownership/default-ACL and capability abuse verification.
  Current bootstrap still defines central migrator/runtime identities, the shared
  hich_runtime group and the closed hich_provisioner placeholder. Test fixtures
  501/502 grant the same hich_runtime_test login SELECT on both routing probes.
  The unregistered TenantConnectionProvider also requires hich_runtime membership.
  These remain documented limitations, not evidence of credential-level isolation.
- A04/A05: require database execution quiescence and bounded whole-operation
  deadlines; central migration advisory locking does not prove tenant-job fencing.
- A06: require current server-established transaction authority and revocation
  fencing. Tenant-specific SQL credentials alone cannot establish application
  authorization. Customer provisioning and tenant persistence activation stay closed.
- A11: recovery assignments, independent approval and credential-key custody remain
  owner decisions. No recovery grants or capability activation were inferred.
- P07-AC-17: preserve existing migration checksums, Stage 02B process/JDK boundary,
  authentication/billing, main recovery and CI/scanner/coverage policy controls.

Canonical section “Credential and database privilege matrix” defines identity
categories and naming constraints (environment/database, full company UUID and
credential generation), but supplies no concrete tenant-role spelling or callable
issuer/finalization signatures. The preserved design source proposes a separate
provisioning-security migration stream and protected registry/generation/job
foundations; those interfaces are not implemented on this branch. Owner clarification
was requested before selecting concrete names/interfaces under the request's
instruction to use exact canonical contracts. No alternate architecture or arbitrary
SQL capability was introduced. This is a specification dependency, not a claim that
the accepted authority model needs redesign.

### Isolated database blocker and preservation

The existing isolated hostname saas2-sonar-verification-db returns ENOTFOUND from
this workspace. Its private temporary credential file remains nonempty, owned by
UID 1000 and mode 0600. No credentials were printed. The old Sonar verification
wrapper also pins an obsolete branch/HEAD and contains a prior-run marker guard;
it must not be invoked as a Stage 02C integration command or have its isolation
checks bypassed. Endpoint/cluster identity, actual catalog ACLs and real restricted
connections have not been verified in this preflight.

Owner action requested: restore the existing temporary container's workspace-network
reachability while preserving its independent volume. Do not substitute the existing
Phase 07 PostgreSQL endpoint. No database connections, DDL, migration commands,
container/volume changes or Maven verification were executed. Fresh bootstrap,
upgrade, real-identity positives/negatives and full integrated coverage acceptance
remain pending; prior artifacts are not relabelled as Stage 02C results.

All three stash references remain preserved without application or deletion:
56e385d0c360953d80128f9e90d400fdc662a3a5,
1685b8b2a1fb2347a60da981f993a785cfe2558d,
c5f1093ae0227569b674898dc4c7afd0549ffa7a.
Existing security guard entrypoints pass 99/99, failures 0, skips 0. Fingerprint
count is 34 and reviewed evidence count is 30. All 48 historical objects pass the
independently pinned archive checksum and individual Git object integrity checks.
Original audit/design sources remain unchanged. No application, bootstrap, migration,
workflow, scanner, provisioning, coverage policy or execution-verifier file changed.
All findings, including P07-01, remain OPEN. Stages 02D and later are not started.

Pinned Gitleaks 8.30.1 full-history scan using the existing CI flags completed
with exit code 0: 109 commits scanned, no leaks found. This is baseline scanner
evidence; it does not replace the pending PostgreSQL authority verification.


## Stage 02C — concrete authority contract decision (before implementation)

Owner explicitly authorized concrete names and signatures within the accepted
architecture. This supersedes the earlier contract-clarification dependency.
The endpoint now resolves to 172.18.0.5, but the preserved isolation pin remains
172.18.0.6. No writes are permitted until the owner confirms the restored endpoint
and the complete isolation probe passes. Administrator delivery/access must remain
exclusive to the existing temporary instance; no development endpoint fallback.

### Deterministic identities and authority boundaries

For the existing fixed databases hich_erp and hich_erp_test, environment codes are
d and t respectively. Lowercase company UUID hex is exactly 32 characters:
- owner: hich_<environment>_o_<uuidhex> (41 ASCII bytes), NOLOGIN;
- runtime generation: hich_<environment>_r_<uuidhex>_g<generation>;
- migration generation: hich_<environment>_m_<uuidhex>_g<generation>.
Generation is a positive signed bigint in canonical decimal form; generated names
are at most 62 ASCII bytes and use only lowercase letters, digits and underscore.
There is no caller-supplied role/schema/SQL identifier. Schema remains tenant_<uuidhex>.

Per environment, hich_security_owner_dev/test is NOLOGIN NOINHERIT CREATEROLE,
NOCREATEDB NOSUPERUSER NOREPLICATION NOBYPASSRLS. Its database CREATE and CONNECT
with grant option serve only the fixed capability. It owns no central schemas.
hich_security_migrator_dev/test is NOLOGIN and owns provisioning_security and its
protected request table. It is an administrator-controlled deployment identity,
not a web/consumer identity. hich_issuer_dev/test is NOLOGIN NOCREATEROLE and has
only database CONNECT, private-schema USAGE and the one preparation EXECUTE grant.
No application login is a member of any of these roles. Existing central roles,
bootstrap scripts 00–04, applied migrations and process boundaries remain unchanged.

### Private capability and lifecycle

New administrator-only script 05_configure_tenant_security.sql installs the private
schema and reviewed fixed capability in a transaction after existing initialization.
It refuses an existing schema/role collision rather than adopting unknown objects.
This is PostgreSQL authority bootstrap, analogous to existing role scripts; it does
not insert/edit Flyway history or run through the central migrator. Subsequent
changes require an independently reviewed forward-only private migration stream.

provisioning_security.prepare_tenant_authority(p_job uuid) RETURNS void is SECURITY
DEFINER, SET search_path = pg_catalog, pg_temp. Only the issuer has EXECUTE; PUBLIC
and central runtime have neither private schema access nor execution grants.
Targets derive exclusively from the private authority_requests row keyed by job UUID,
insertable only by the controlled security migrator/DBA. It contains company UUID,
positive generation, expiration, and PREPARED/CLOSED state. This is dormant DDL
approval metadata, not a second billing event queue or proof of paid entitlement.
The issuer cannot create, modify or select these requests or select tenant targets.
Preparation never claims billing work, acknowledges readiness or activates credentials.
Future protected job/lease/entitlement binding must be reviewed before activation.

Preparation is an atomic first-tenant operation: lock its protected request, reject
expired/used requests and pre-existing role/schema names, create owner/runtime/
migration roles with no password and NOLOGIN, create owner-owned schema, revoke
PUBLIC/default function/type privileges globally and in that schema for the owner,
and grant migration SET only to its own owner (INHERIT FALSE, ADMIN FALSE). Runtime
has no memberships, ownership or DDL; only CONNECT and own schema USAGE, with no
business DML until the approved manifest activation contract exists. No broad
hich_runtime membership or central table/schema grants are added. Other-database
PUBLIC authority must reject preparation rather than silently widening scope.

PostgreSQL 17 grants a non-superuser creator ADMIN OPTION automatically. The
capability owner retains explicitly audited ADMIN TRUE/INHERIT FALSE memberships
on only the roles it creates. Its automatic grant remains ADMIN TRUE, SET FALSE,
INHERIT FALSE and is attributed to bootstrap superuser OID 10; the creator cannot
rewrite that grant. A separate creator-attributed ADMIN FALSE, INHERIT TRUE, SET
TRUE grant is transiently required for owner-only schema/GRANT/default ACL work:
PostgreSQL 17 checks inherited ownership for those operations. The function removes
its own transient grant explicitly with GRANTED BY current_user before final
validation; it never attempts to remove the bootstrap-superuser ADMIN grant.
No tenant SET/INHERIT grant to the capability owner remains on completion. The
capability fixes createrole_self_grant to empty, rejects other grantors/options,
and grants migration SET to its own owner with ADMIN/INHERIT FALSE. Request table
access is SELECT plus UPDATE(state), not permission to alter tenant/job targets. This privileged NOLOGIN
owner remains an administrative compromise boundary; no issuer/web membership
or unrestricted SECURITY DEFINER endpoint makes it directly assumable. Explicit
post-creation membership and privilege assertions must reject ambient escalation.

Role activation, password/SCRAM delivery, rotation, revocation/session quiescence,
manifest grants and connection pools are Stage 02D dependencies, not enabled here.
There is deliberately no generic GRANT, ALTER ROLE, DROP, SQL executor or recovery
capability. Existing fixture grants are preserved as legacy routing tests, not
misrepresented as tenant-credential isolation. P07-01 and related findings stay OPEN;
A04/A05/A06/A11 end-to-end evidence and production activation remain outstanding.

PostgreSQL 17 semantics reviewed against official CREATE ROLE, GRANT and CREATE
FUNCTION documentation: https://www.postgresql.org/docs/17/sql-createrole.html,
https://www.postgresql.org/docs/17/sql-grant.html,
https://www.postgresql.org/docs/17/sql-createfunction.html.


### Stage 02C implementation checkpoint — database execution still pending

Five repository paths currently comprise the scoped change: this canonical register,
infrastructure/postgres/05_configure_tenant_security.sql,
infrastructure/postgres/tenant_security_capabilities.sql,
infrastructure/postgres/tests/verify_tenant_authority.sh, and
.github/scripts/tenant-authority.test.mjs. Existing bootstrap 00–04, all applied
migrations, application code, workflows and main recovery guards remain unchanged.
The capability helper signature is provisioning_security.tenant_role_name(uuid,
text,bigint) RETURNS name, SECURITY INVOKER; only its owning capability identity can
invoke it. Preparation is the sole SECURITY DEFINER operation and the only issuer
execution grant. Private request ownership/role memberships, routine grants,
object collisions and effective database/schema privileges are checked explicitly.

| Authority | Before | Implemented contract (not yet database-verified) |
| --- | --- | --- |
| Central API | Shared hich_runtime membership; legacy fixture A/B SELECT | Existing behavior preserved; no new tenant or private capability grants |
| Tenant runtime | No dedicated identities | Deterministic generation role; NOLOGIN, no password/membership/ownership; CONNECT and own schema USAGE only |
| Tenant migration | No job-specific identities | Separate dormant generation role; SET only its own owner; no ADMIN or inheritance |
| Tenant owner | Fixtures owned by central migrator | New tenant schema owned by dedicated NOLOGIN role; default table/sequence/function/type privileges closed |
| Issuer | Closed provisioning placeholder only | Separate dormant issuer with fixed job-only capability; no target-table read/write, raw CREATEROLE or SQL input |
| Private administration | No private capability schema | Separate NOLOGIN schema migrator and NOLOGIN capability owner; no web/consumer memberships |

The SQL uses a transient INHERIT/SET owner grant for schema/GRANT/default-ACL work,
then removes only its own grant. PostgreSQL 17's creator ADMIN membership attributed
to bootstrap superuser OID 10 remains explicitly audited, with INHERIT/SET FALSE.
Official PostgreSQL 17 aclchk.c confirms ALTER DEFAULT PRIVILEGES uses inherited
ownership (has_privs_of_role); SET permission alone is insufficient. Runtime grants
are an explicit empty manifest at this stage; the regression harness grants only
its own newly created test business table/sequence, through actual migration logins.

#### Infrastructure recovery evidence and owner execution boundary

Owner confirmed the restored temporary address 172.18.0.5 and approved changing
only the private temporary endpoint pin. Agent applied that exact pin replacement;
all original preflight assertions remain unchanged. The original probe then failed
at its first connection (Preflight.java line 22), SQLState 08001. A separate agent
TCP probe confirmed ECONNREFUSED. No database write was attempted.

Owner-supplied Windows inspection reports: container running, PostgreSQL stopped,
existing PGDATA owned by postgres, missing /run/recovery/admin-password, and the
original startup shell waiting for that tmpfs file. The original setup script uses
an independent labelled volume plus a tmpfs password file and wait loop; a restart
can lose tmpfs contents while retaining the initialized database volume.

Prepared owner-only /tmp/stage02c-verification/Restore-IsolatedPostgres.ps1 checks
container/volume/run labels and approved pins, requires existing PG_VERSION 17 and
pg_control, then restores an atomic private startup-gate token. That token does
NOT recover/reset the stored SQL administrator password. The official image's
existing-cluster branch skips initialization, so stored database credentials and
grants are preserved. Administrator access is checked through the container's
existing Unix-socket policy as OS postgres; no pg_hba change, trust enablement,
password reset, container recreation or volume replacement is performed. Recovery
must finish with the complete original workspace isolation preflight before DDL.

Prepared owner-only Bootstrap-Stage02C.ps1 copies hash-checked code only, keeps
administrator access inside the container, requires platform V38/billing V25 and
absent private schema, applies the one-time authority bootstrap to the two existing
isolated databases, and runs the real-connection psql harness. It does not rerun
00–04 on populated databases. These PowerShell scripts have not been executed by
the agent; no owner execution result is claimed at this checkpoint.

The container harness covers real issuer/migration/runtime logins, replay/unknown/
expired/unbounded request denial, qualified A-to-B reads/writes and reverse reads,
search_path bypass, SET ROLE/GRANT/role/schema/table/TEMP creation denial,
ownership/TRUNCATE/history/private capability denial, default table/sequence/
function/type ACLs, exact ownership and legitimate table CRUD/sequence access.
It snapshots central histories and disables only its own fixture logins in EXIT
cleanup, without dropping schemas, tables or other data. Those PostgreSQL tests
are prepared, not passed. Administrator credentials never enter the workspace.

#### Agent-executed verification and remaining gates

- Existing guard entrypoints: 99/99 PASS. Four new authority guards: 4/4 PASS,
  including final focused verification after the ownership correction. Combined
  guard invocation also passed 103/103 with zero failures/skips; later changes
  were confined to new authority files and rechecked with the four focused guards.
- Shell syntax PASS. Pinned Gitleaks 8.30.1 scan of new PostgreSQL working files:
  exit 0, no leaks. The existing same-HEAD full-history evidence remains exit 0,
  109 commits, no leaks; no redundant identical history scan was needed.
- All 34 fingerprints, 30 evidence records and 48 independently verified historical
  objects remain unchanged. Protected source paths compare identical to HEAD;
  all three stashes remain preserved. git diff --check PASS.
- Existing JaCoCo XML (841600 bytes) and frontend LCOV (52161 bytes) remain present;
  neither is presented as new Stage 02C integrated coverage evidence.
- Fresh full-cluster initialization, upgrade-path execution, actual identity tests,
  the one complete Maven verification and new coverage acceptance remain pending
  restored isolation and owner container bootstrap execution. No Maven run occurred.

This is not final Stage 02C acceptance, hosted verification or production approval.
Customer provisioning remains disabled. A04/A05/A06/A11 end-to-end enforcement,
credential delivery/revocation/session quiescence and connection management depend
on later approved packages. All original findings remain OPEN, including P07-01.


### Stage 02C isolation restored — agent-executed preflight PASS

Owner supplied PASS results for startup-gate restoration, PostgreSQL readiness,
and original cluster identity / existing administrator socket access. These are
owner-executed Docker results. No further recovery or database recreation was used.

Agent independently compiled the unchanged original Preflight.java with the verified
Java 21.0.13.1 executable into private mode-0700 directory
/tmp/stage02c-verification/isolation-classes. Verified Preflight.class is nonempty,
javap exposes its main method, and the explicit runtime classpath includes both
that directory and the cached PostgreSQL 42.7.14 driver containing Driver.class.
The complete original probe then exited 0: all four runtime/migrator logins passed
against the original sonar cluster marker at approved endpoint 172.18.0.5; both
restricted NOLOGIN group checks passed and all twelve forbidden cross-database
connections were denied. This supersedes the previous unavailable-endpoint and
Java-launch blockers. Every original assertion remains unchanged.

A trailing carriage return in the main-class argument reproduced the reported
ClassNotFoundException without database execution. Temporary PowerShell workspace
stdin helpers now normalize CRLF, and future bootstrap invokes the exact locally
verified run-isolation-preflight.sh rather than duplicating Java invocation logic.
No repository CI/JDK provisioning or security configuration changed for this fix.

Agent read-only catalog inspection confirmed both isolated databases at platform
V38 / billing V25, all migration success flags true, platform/billing owned by the
appropriate hich_migrator_dev/test, no provisioning_security schema and no private
security roles installed. Existing development PostgreSQL was never targeted.

Remaining execution dependency: owner-only administrator bootstrap inside the
isolated container, as previously selected to avoid admin credential delivery into
the workspace. Linux has no Docker client/socket and all four delivered identities
remain NOCREATEROLE. Owner was supplied the corrected container-local bootstrap
and real-identity regression sequence. This is an administrator execution boundary,
not a further design approval. No agent-side privilege bypass was attempted.
The one complete integrated Maven runner is prepared but has not started; it is
gated on successful authority database verification. No new acceptance claim or
finding closure is made by this checkpoint.


## Stage 02C — final local verification and owner acceptance handoff

Status: dormant PostgreSQL authority foundations implemented and locally verified;
final owner acceptance and subsequent hosted verification remain separate gates.
This final checkpoint supersedes earlier pending local test/tooling statuses above.
All ten original findings retain their severities and remain OPEN. In particular,
P07-01 remains OPEN / High: legacy shared routing fixtures and the unregistered
shared-runtime provider are preserved, not represented as a completed per-tenant
application connection boundary. Stage 02D has not begun; customer provisioning
and credential activation remain disabled.

### Executed evidence and provenance

Owner explicitly reported successful isolated private-authority bootstrap and all
real-identity security regressions. This is owner-executed Docker/psql evidence,
not an agent claim of Docker execution. The private schema/roles were absent before
installation in both isolated databases; the new one-time bootstrap therefore
received fresh authority initialization coverage while upgrading the existing
Stage 02B platform V38 / billing V25 databases non-destructively. The owner harness
also checked unchanged central history fingerprints before/after its operations.

The full fresh-cluster 00–04 initialization sequence was not rerun on populated
isolated databases. Its exact unchanged scripts retain the verified green hosted
20dfe3e baseline; new authority installation/upgrade evidence is the owner-run 05
bootstrap. No new full hosted initialization/quality-gate result is claimed.

Agent independently verified before and after integrated tests, using real restricted
connections and read-only catalogs: installed SECURITY DEFINER source exactly
matches the reviewed file; private schema/function ownership, trusted search_path,
createrole_self_grant, dormant private/fixture roles, no incoming private-role
memberships and no residual capability-owner SET/INHERIT grants are correct.
Actual central runtime calls to the private capability fail with SQLState 42501
in both environments. The complete original isolation probe passes all four logins,
both restricted group-role checks, original marker/address checks and all twelve
forbidden connections. Final histories remain successful at V38 / V25, with their
original designated central migrator owners.

One complete agent-executed Maven checkpoint: mvn -o -B -ntp verify, after the
existing clean/generated-authenticator-resource sequence, BUILD SUCCESS in 11:14.
Surefire XML: 72 suites, 648 tests, failures 0, errors 0, skipped 0. This includes
14 architecture tests, 133 shared-tenant tests, 185 platform-identity tests,
109 billing tests and 4 execution-boundary integration tests. These are selected
suite categories, not an additional test total. No repeated complete Maven run.

JaCoCo XML verified complete: LINE 4088 covered / 4430 total (92.28%); BRANCH
2053 / 2746 (74.76%). Fresh guard-generated frontend LCOV has five mapped source
records: 461 / 489 lines (94.27%), 136 / 140 branches (97.14%). Required email,
HR storage, role storage and account-protection mappings are present. The actual
fresh LCOV was copied byte-for-byte to the existing CI report path; no report
values were edited. LCOV SHA256:
c2a7a07245d3a78780c235a3a085c9b8dc6f86e928b785d89c8acfb58183ac9d.
These local full-report metrics do not establish hosted SonarCloud new-code coverage.

Security/frontend guards: 103 tests, PASS 103, failures/errors/skips 0 (existing
99 plus four new authority guards). Pinned Gitleaks 8.30.1 full-history CI command:
exit 0, 109 commits scanned, no findings. Binary SHA256 matches the independently
pinned 88f91962aa2f93ac6ab281d553b9e125f5197bbbce38f9f2437f7299c32e5509.
All 34 approved fingerprints and 30 reviewed records remain byte-for-byte unchanged;
all 48 historical proof objects pass the pinned archive and individual object
checks. No exceptions, rule changes, broad allowlists or suppressions were added.

### Acceptance requirement disposition

| Requirement | Stage 02C evidence / remaining boundary |
| --- | --- |
| A01; AC-02/03 | PASS for new foundations: real A/B qualified read/write and search_path denial; SET ROLE, role/GRANT/schema/table/TEMP/ownership/TRUNCATE/history/private function denial; own migration/runtime operations, exact ownership and table/sequence/function/type defaults verified. Creator ADMIN provenance and transient-grant removal audited. |
| AC-01 | Deterministic database/environment plus full immutable UUID and positive generation; bounded 62-byte role identifiers, fixed schema names and protected-job-only target derivation. No browser role/schema or arbitrary SQL parameter. |
| A04 | Row NOWAIT and immediate transaction advisory-lock admission, atomic DDL and closed request replay are present. Replacement-worker/session quiescence and ambiguous-commit reconciliation remain activation gates for later approved work. |
| A05 | Nonzero whole-statement server timeout must fit the protected request deadline and existing 45-second ceiling; expired/unbounded requests reject. Full worker/network/lock-duration adversarial measurements remain pending; lease was not extended. |
| A06; AC-04 | Existing authentication/billing regressions PASS. No customer grants, readiness acknowledgement or client-side authorization was introduced. Current-authority/entitlement/commit fencing must be proven before future activation; dormant DDL approval metadata is not payment authority. |
| AC-14 | Actual new credential/schema boundaries and original cross-database denials PASS; connection-pool/credential lifecycle and Redis guarantees remain later-package work. |
| A11 | No human recovery assignment, independent approval policy or key-custody permission was inferred. Those capabilities stay closed. |
| AC-17 | 648 Java / 103 guard tests PASS; coverage artifacts verified; protected code, applied migrations, scanner/CI/quality policies and historical proof integrity preserved. |

### Scope, preservation and remaining gates

Exactly five changed repository paths:
- .github/scripts/tenant-authority.test.mjs
- docs/tenant/phase07-stage01-security-design.md
- infrastructure/postgres/05_configure_tenant_security.sql
- infrastructure/postgres/tenant_security_capabilities.sql
- infrastructure/postgres/tests/verify_tenant_authority.sh

All existing application/authentication/billing/main-recovery source and tests,
applied migrations and Flyway checksums, bootstrap 00–04/shared configuration,
workflows, Trivy, Maven provisioning, SonarCloud thresholds/scope/exclusions,
coverage policy and Stage 02B verifier/selected-JDK correction are unchanged.
Original register content is retained as an exact prefix; both preserved source
reports remain unchanged. All three stashes remain untouched. No Git mutation.

git diff --check PASS. All database execution was confined to the independently
attested temporary instance; neither the existing development PostgreSQL endpoint
nor its volumes were targeted. No container/volume recreation, Flyway clean/repair,
history modification, credential disclosure or development-data reset occurred.
The authority installer fails on existing security objects; future private-schema
upgrades need a separately reviewed forward-only mechanism, not rerunning 05.

No blocking local regression remains for these dormant foundations. Final owner
acceptance, hosted fresh-initialization/quality checks and eventual production
bootstrap/secret delivery remain external gates. Stage 02D credential activation,
rotation/revocation/session quiescence and bounded per-tenant pools, later billing/
transaction fences and independent Stage 02J adversarial acceptance remain required.
No production/customer tenant activation or finding closure is authorized here.

Detailed private local artifacts are under /tmp/stage02c-verification; generated
Maven/coverage reports remain build artifacts and are excluded from Git commands.

## Stage 02D — concrete implementation contract (before implementation)

Owner authorized credentials and bounded connection management only. Branch
feat/tenant-provisioning, initial HEAD 2afc829, initially clean; three stashes retained.
Original complete isolated PostgreSQL preflight passes. Stage 02C source/authority
contracts and existing applied SQL are immutable inputs to this package.

Credential envelopes use JCE AES-256-GCM (96-bit nonce, 128-bit tag), with versioned
purpose-scoped key-service interfaces. AAD binds format version, database, full
company UUID, derived login, RUNTIME/MIGRATION purpose, generation, expiry and key
version. Key providers must keep runtime/migration and database key domains separate;
web receives only a runtime-purpose provider. Durable nonce allocation must precede
encryption and never reset with key reuse. Restores require key-version fencing and
operator recovery; no in-memory random-only uniqueness or fallback key is accepted.
Generate 32 random bytes; use supported pgjdbc PasswordUtil SCRAM encoding, not
custom password hashing. Plaintext/keys/verifiers/nonce/ciphertext containers have
redacted diagnostics and defensive copies; short-lived plaintext is wiped on close.
Missing/revoked/expired/context-mismatched data fails with fixed sanitized errors.
Production key custody/restore decisions remain A11 gates; no production key is
created, delivered or embedded by this implementation.

New tenant pool management remains unregistered until later admission gates.
Verified server-side authority must precede selection, not just TenantContext presence.
The existing legacy provider/fixtures remain regression controls; a separate runtime-
purpose provider implements the new generation-aware Hibernate contract, with no
shared credential fallback. Existing central authentication/billing routes stay intact.
Limits are exactly the provisional design ceilings: 24 physical tenant connections,
12 live/draining generations, 2 physical/company across generations, max 2/pool,
minimum idle 0, bounded queue 64 and total admission deadline 2 seconds. Global
admission must use a deployment coordinator, including active/draining/creating
sessions. Reservations are not silently reclaimed on TTL/connection loss before
confirmed physical closure; orphan capacity fails closed for controlled recovery.
Central/provisioning/control budgets remain 8/4/2, plus maintenance/headroom 12
and PostgreSQL reserved capacity. Incompatible capacity/topology must reject before
customer activation. Existing central Hikari maximum 10 conflicts with the proposed
8; the required central limit correction will be isolated and tested.

Rotation permits only one active and one draining generation/company. New borrowing
of stale/revoked generations rejects; eviction is idle-only, active work drains,
and no capacity is recycled before physical close confirmation. Revocation includes
database NOLOGIN/grant revocation/session quiescence through a privileged capability;
web never receives that authority or migration credentials. Current-authority commit
fencing, billing readiness and customer activation remain later-stage gates and must
not be inferred from a pool lease or database password. No Stage 02E work is authorized.

### Stage 02D implementation checkpoint — verification in progress

The new code is deliberately dormant: no Spring bean or tenant persistence-unit
registration, customer readiness acknowledgement, HTTP provisioning endpoint or
Stage 02E worker is enabled. `TenantOperationFence` is mandatory and has no
permissive production implementation. Its future trusted adapter must capture the
current authenticated principal before dispatch and hold the reviewed membership,
permission, MFA/assurance, entitlement and transaction-commit fence across the
lease. Thread-local tenant identity alone cannot authorize a borrow. The existing
central application, authentication, billing and legacy regression provider remain
unchanged apart from the required central Hikari ceiling of eight.

The encrypted envelope contains binding metadata, key version, 12-byte nonce and
authenticated ciphertext only. Runtime envelope reads use a narrow central
capability; migration envelopes remain in the private authority schema. Runtime
key authority cannot allocate migration nonces or open migration envelopes.
`JdbcCredentialKeys` requires an already registered durable counter, autocommit,
an idle PostgreSQL transaction and enabled fsync/synchronous commit. Missing or
exhausted counters fail closed. Operators must never restore/reuse a counter with
the same key: fence the old version and install distinct key material first.
Production key custody, backup, restore and independent recovery approvals remain
A11 gates. Test keys are separate random files under a private temporary directory,
not a production key-delivery implementation.

The additive lifecycle installer is `06_configure_credential_lifecycle.sql`;
Stage 02C installer/functions are not edited or rerun on the existing cluster.
New private functions have these exact signatures:

- `provisioning_security.manage_tenant_credential(uuid,text,text,text,bytea,bytea)`
  with closed actions STAGE, ACTIVATE, DISABLE and QUIESCE.
- `provisioning_security.credential_job_binding(uuid)` and
  `provisioning_security.credential_job_state(uuid)` return protected metadata.
- `provisioning_security.load_migration_credential(uuid)` is issuer-only.

Targets derive from protected job UUIDs, not caller-selected role/schema names.
The capability owner receives schema USAGE and narrow access to the new runtime
envelope table, never broad central table grants. Only the issuer can execute the
private capabilities. Activation defaults to denied. Runtime data grants are an
explicit protected ordinary-table/sequence manifest, excluding migration history.
Stage 02C owner/role naming, SET-only migration authority, creator ADMIN provenance,
secure search paths and removal of temporary self-grants remain enforced.

The Java privileged control accepts only bounded authenticated transports. Its
default requires PostgreSQL TLS `verify-full`; isolated tests explicitly inject a
pinned cluster/address transport. It validates exact job/envelope metadata before
sending a SCRAM verifier. STAGE/ACTIVATE require at least 20 seconds remaining of
the protected maximum 45-second job deadline. Each operation is bounded to 15
seconds, including disable plus quiesce. DISABLE commits NOLOGIN/PASSWORD NULL and
REVOKING first. QUIESCE rejects the same top-level transaction, terminates actual
role sessions, verifies none remain, revokes connection/data/schema/gateway and
migration-owner grants, then records REVOKED. An ambiguous failure requires state
reconciliation; callers must not infer a successful revocation from a timeout.

New tenant Hikari pools retain only the encrypted envelope, decrypt immediately
before physical authentication, validate actual database/role/effective privilege
state, bind the server-derived backend PID, and reset PostgreSQL session state on
acquisition and release. Every borrow authenticates the current envelope and
revalidates both current authority and generation state. Cached lease validation
compares the complete stored envelope, not only its generation metadata. Retired
pools admit no new work. Existing draining work releases normally while its trusted
fence remains current; revocation additionally terminates the actual sessions.
Key revocation, expired/tampered/substituted envelopes and unavailable metadata
fail closed. Plaintext unavoidable inside pgjdbc/JVM immutable objects is a memory
threat boundary, not a promise of complete JVM memory erasure.

Deployment admission is durable in platform V39, with a narrow `tenant_admission`
schema exposing only `bind_runtime_connection(uuid)` to an activated runtime role.
There is no tenant access to platform, billing or the private schema. Backend PID
and session user are obtained server-side. Deployment instance claims enforce
aggregate central/worker/control ceilings 8/4/2 and PostgreSQL capacity for 38 plus
12 maintenance/headroom connections in addition to reserved server connections.
Physical reservations include creating/active/draining sessions: 24 deployment-
wide, two/company across generations; generation budget is 12 live/draining pairs,
with at most two generations/company. Admission queue is 64 and caller deadline
is two seconds. Pool creation is single-flight; eviction is idle-only. Separate
processes must use the same coordinator database, never local counters alone.
Control pool checkout is at most two seconds, maximum two/minimum idle zero.

No claim expires on a TTL. Capacity is reused only after confirmed server-side
quiescence. A crashed process, failed unbound connection or ambiguous closure may
retain capacity and reduce availability; no unreviewed automatic recovery API is
exposed. Controlled orphan-claim recovery and replica/topology budgeting remain
explicit production gates. Tenant Hibernate metadata acquisition fails closed
until a separately reviewed catalog-only adapter exists. Neither gate changes
central persistence or permits a shared unrestricted tenant fallback.

### Stage 02D acceptance traceability

| Criterion | Implemented boundary / retained acceptance dependency |
| --- | --- |
| P07-AC-01 | Full immutable company UUID and server-verified context precede pool selection; no client-selected role/schema authority. |
| P07-AC-02 | Tenant-restricted authentication and effective privilege validation; actual qualified SQL and routing regressions PASS. |
| P07-AC-03 | Runtime has no role control, owner membership, schema CREATE, history grants or private capability execution. Existing 02C negatives retained. |
| P07-AC-04 | Existing payment/authentication boundaries retained; no payment/customer activation authority is implemented here. |
| P07-AC-05 | Pool creation is single-flight; company/product provisioning idempotency remains a later-stage requirement. |
| P07-AC-06 | Missing, inactive, expired, substituted and incompatible credential/generation state fails closed; no shared fallback. |
| P07-AC-07 | Existing explicit migration locations retained; only additive central V39 introduced. Tenant migration execution remains dormant. |
| P07-AC-08 | Existing applied migration bytes retained; nonce restore fencing and ambiguous-state reconciliation documented. Full crash/recovery acceptance remains open. |
| P07-AC-09 | Protected lifecycle job/statement deadlines and committed disable/quiesce split; complete provisioning lease/recovery remains later work. |
| P07-AC-10 | Mandatory current-authority fence SPI, generation/envelope checks and rotation/revocation protocol; full eligibility/commit adapter remains gated. |
| P07-AC-11 | No initial subscription interval or readiness acknowledgement changed; later activation acceptance remains required. |
| P07-AC-12 | Billing semantics/data-retention implementation unchanged; credential revocation does not delete company data. |
| P07-AC-13 | Host/origin/proxy implementation unchanged; endpoint and tenant identity checks do not replace those later adversarial tests. |
| P07-AC-14 | Separate tenant-role pools, session reset and deployment-wide physical admission; all twelve PostgreSQL regressions PASS; Redis implementation unchanged and existing regressions retained. |
| P07-AC-15 | Fixed sanitized errors and redacted secret containers; no secret API/logging path added. Existing security evidence retained. |
| P07-AC-16 | Explicit global generation/physical/queue/budget limits and deadlines; separate-JVM, exhaustion and bounded 100-user regressions PASS. Capacity/SLO certification remains open. |
| P07-AC-17 | Focused tests, guards, pinned scan and immutable historical evidence checks recorded below; integrated verification pending. |

P07-01 through P07-10 remain OPEN at their original severities. Stage 02D does not
close A04/A05/A06/A11 end-to-end acceptance, 02J independent adversarial verification,
hosted checks or production activation. No finding closure or production readiness
is inferred from these dormant contracts.

### Stage 02D verification status

Agent-executed: original complete isolation preflight PASS; actual central forward
migration and attestation PASS on both preserved isolated databases, platform V39 /
billing V25. V39 is now applied and immutable; any required SQL migration correction
must be forward-only. The original endpoint, cluster marker, central credentials
and cross-database permission denials were rechecked before writes. Existing
application/development PostgreSQL endpoints and persistent volumes were not used.

Focused Java regressions: 25 passed, zero failures/errors/skips before the final
bounded-repository constructor check; focused PostgreSQL tests and the one complete
integrated Maven verification have not run yet. Security/frontend guards, including
fresh genuine LCOV generation: 111 passed, zero failures/skips. Pinned Gitleaks
8.30.1: full-history exit 0, 110 commits, zero findings; changed-source scan exit 0,
zero findings. All 34 fingerprints, 30 reviewed records and 48 historical proof
objects remain unchanged and verified. Existing Stage 02B verifier, Stage 02C source
pins, all applied old migrations, scanner/Sonar/Trivy/Maven provisioning policies
and all three stashes are retained. `git diff --check` passes.

Owner-only administrator setup created the new isolated admission schemas. A
concurrent Maven recompile temporarily replaced `target/classes` during probe
compilation; the agent corrected the temporary tooling by using a stable private
compiled snapshot, then applied and attested V39/V25 successfully. The owner resume
sequence installs only the remaining private lifecycle/test fixture objects; it
refuses repeated schema creation/key generation and validates the original cluster,
volume, endpoint, versions and absence of the new lifecycle tables first.
Administrator credentials remain inside PostgreSQL. Restricted fixture delivery is
still pending; no database regression or full-stage acceptance is claimed.

Necessary CI changes are limited to fresh Stage 02C/02D private authority/test-fixture
installation after central migration, process-scoped private test-fixture input for
the existing Maven command, cleanup of those new temporary secrets, and adding the
existing/new authority guard entrypoints to genuine coverage collection. Shared
fresh bootstrap creates the narrow admission schema needed before V39. Maven
provisioning, Maven command/step/job timeouts, scanner/quality policies, coverage
thresholds, application authentication/billing and applied migrations are unchanged.

### Stage 02D historical external execution blocker — superseded

The owner reports that Resume-Stage02D.ps1 returned to the PowerShell prompt
without PASS/FAIL output. Read-only agent catalog checks confirm both isolated
databases have V39/V25, but neither has credential_jobs; the test-control role,
all 12 new fixture schemas and the private control.properties file are absent.
No owner preflight process is running, and Preflight.class has not been refreshed
since the earlier successful migration preflight. This is an incomplete external
administrator installation, not a failed tenant regression or database readiness
check. The precise Windows execution cause remains unverified: the host script
copy, PowerShell process state/error records and Docker Desktop execution are not
accessible from this workspace. No speculative bootstrap retry or SQL correction
is justified. The downloaded non-secret script must be inspected before resuming.

Latest affected authority tests PASS 7/7 after enforcing the bounded repository
datasource; unique credential/pool unit coverage remains 25 passing tests. All
12 PostgreSQL regression methods compile, including separate-JVM global quota
checks, racing rotations, 100-user one/ten/twelve-company workloads and central
availability. They have NOT executed. Full Maven verification has NOT started.
Fresh frontend LCOV is 461/489 lines and 136/140 branches, retained byte-for-byte
at the existing report path. Existing JaCoCo full-suite evidence is historical;
no current Stage 02D full coverage percentage is claimed. Actual restricted OS
identity key-file probing is also unverified because passwordless sudo is not
available; private file/directory modes are 0600/0700.

AC-15 actor/event/correlation audit acceptance remains a later requirement;
redacted diagnostics and protected job metadata alone do not establish it.
No Git mutation, development database access or finding closure occurred.

### Stage 02D exact working scope (35 paths, verification pending)

- .github/scripts/tenant-credential-pools.test.mjs
- .github/workflows/backend-ci.yml
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/CredentialBinding.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/CredentialKeys.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/CredentialSecret.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/EncryptedCredential.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/RuntimeCredentialRepository.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/TenantConnectionAdmission.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/TenantOperationFence.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/application/credential/TenantRuntimeAuthority.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/FencedRuntimeCredentialAuthority.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcCredentialKeys.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcRuntimeCredentialRepository.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/JdbcTenantCredentialControl.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialCipher.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialIssuer.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/persistence/HikariTenantRuntimePoolFactory.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProvider.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/JdbcTenantConnectionAdmission.java
- Backend/src/main/java/com/saaserp/erp/shared/tenant/infrastructure/pool/TenantRuntimePool.java
- Backend/src/main/resources/application.properties
- Backend/src/main/resources/db/migration/platform/V39__credential_nonce_and_tenant_connection_admission.sql
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/FencedRuntimeCredentialAuthorityTest.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantAdmissionProcessProbe.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialCipherTest.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialDatabaseFixture.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/TenantCredentialPostgresTest.java
- Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/pool/BoundedTenantConnectionProviderTest.java
- docs/tenant/phase07-stage01-security-design.md
- infrastructure/postgres/06_configure_credential_lifecycle.sql
- infrastructure/postgres/configure_application_database.sql
- infrastructure/postgres/tenant_credential_capabilities.sql
- infrastructure/postgres/tests/create_tenant_fixture_keys.mjs
- infrastructure/postgres/tests/setup_tenant_credential_fixture_helpers.sql
- infrastructure/postgres/tests/setup_tenant_credential_fixtures.sh

### Stage 02D resumed verification checkpoint

The owner subsequently confirmed completion of both private lifecycle installations,
all 12 foundations, private fixture delivery and final isolation checks. The agent
rechecked the delivered 0600 vscode-owned control file, original isolation preflight
and actual catalog/function bodies. Both databases now match all four prepared
private lifecycle functions byte-for-byte, with correct SECURITY DEFINER owners,
secure search paths and PostgreSQL 17 creator ADMIN provenance. Central runtime
private-schema and new-tenant schema denials still hold. The earlier external
execution blocker is superseded; no further bootstrap, key generation, migration,
volume recreation or recovery was executed in this continuation.

Initial actual PostgreSQL regressions: 12 executed, ten passed, two failed because
an exhausted admission deadline can return a SQLException without SQLState and
Set.of(...).contains(null) threw NullPointerException. This confirmed Java error
handling defect was corrected using null-safe exact SQLState comparisons. A new
unit regression and only the two failed PostgreSQL scenarios were rerun: 3/3 PASS.
The original twelve database scenarios therefore all have passing focused evidence.
100-user saturation tests demonstrated queue rejection rather than unbounded growth:
ten companies used 20 physical sessions/ten generations; twelve companies used 24
physical sessions/twelve generations; each completed 64 and boundedly rejected 36.
Central connection access remained available. These are local boundary measurements,
not an approved production capacity/SLO guarantee.

Exactly one complete Maven verification was then started after another complete
isolation preflight. It reported an existing architecture-rule violation: the new
JDBC-specific TenantConnectionAdmission SPI had been placed under application.
The guard was preserved; the SPI was moved to infrastructure.pool, with its explicit
child-JVM import updated. This is a package correction, without SQL/runtime lifecycle
behavior changes. The full run is allowed to finish; its original reports will be
preserved. A focused verify checkpoint will run all architecture and Stage 02D suites
against the corrected package and regenerate genuine JaCoCo coverage. No second
complete suite is planned under the owner's one-full-run instruction. Final evidence
must distinguish that original full attempt from the corrected focused result.

### Stage 02D final local checkpoint — supersedes preceding pending/blocker statuses

Implementation is ready for owner review as dormant credential/pool infrastructure.
It does not enable provisioning, tenant persistence-unit registration, a readiness
acknowledgement or Stage 02E work. P07-01 through P07-10 remain OPEN at their original
severities. The full original register, 17 criteria and both source reports remain
preserved; no historical evidence is replaced by a later optimistic summary.

Three confirmed corrections were completed during integrated verification:

- Nullable JDBC SQLState on exhausted admission is handled with null-safe exact
  comparisons, returning the existing sanitized SQLException. Its regression PASS.
- The JDBC-specific admission SPI resides in infrastructure.pool; application/domain
  have no JDBC dependencies. All 14 existing architecture assertions PASS unchanged.
- Cold test JVM initialization could exceed the harness's one-second first checkout.
  Sanitized reproduction identified the exact child phase as
  isolated-connection-and-identity, SQLTransientConnectionException, before any
  budget registration/security assertion. TEST SETUP now retries transient startup
  within five seconds and still requires exact cluster/database/address/session
  identity. Identity mismatches reject immediately. Production two-second admission,
  queue/physical/generation limits and every restricted-identity assertion remain
  unchanged. Failed fixture setup closes its datasources; failed child logs are
  retained privately with safe check identifiers. No CI timeout was changed.

Verification provenance is intentionally explicit:

| Evidence | Actual result |
| --- | --- |
| One complete offline Maven verify attempt | 686 tests: 684 passed, 2 failures, 0 errors, 0 skips; 11:14. Original logs, all reports and coverage data retained privately. Failures were architecture placement and cold child setup. |
| Corrected architecture plus all Stage 02D Maven verify | 52/52 PASS, 0 failures/errors/skips; 3:42. |
| Final cold-start regression plus PostgreSQL Maven verify | 20/20 PASS, 0 failures/errors/skips; 2:50. Includes one additional startup/identity-negative unit test. |
| Latest per-suite Surefire reports | 687 tests, 0 failures/errors/skips. These combine unchanged full-run suites with corrected focused suites; they are NOT a claim that one all-green 687-test complete run occurred. |
| Actual restricted PostgreSQL scenarios | 12/12 PASS, including routing/qualified-SQL denial, purpose/tenant substitution, durable nonces, rotation, committed disable/quiescence, revoked-login denial, global queue/physical bounds and central availability. |
| Separate JVM repetition after cold-setup correction | 10/10 PASS; actual shared coordinator/role connections, same assertions and twelve-second outer bound. |
| Security/frontend guards | Existing complete 111/111 PASS evidence reused; affected Stage 02D guards 8/8 rechecked after corrections. No guard was weakened. |
| Pinned Gitleaks 8.30.1 full history | Exit 0, 110 commits, no findings; reused for unchanged HEAD 2afc829 and unchanged scanner/ignore/configuration. Final changed-source scan is recorded below. |

The architecture, authentication, WebAuthn, billing, tenant-isolation and execution-
boundary suites are present in the current complete report set. Stage 02D has 39
Java cases (cipher 8, fenced authority/setup 8, pool/admission 11, PostgreSQL 12).
No second complete Maven suite was run. Consequently a fresh all-green single
complete execution of the final tree remains unverified; hosted CI must establish
its own full-suite and quality-gate acceptance. Local composed evidence is not a
hosted or production success claim.

Genuine JaCoCo XML, generated by the verified Maven report goal from retained full
execution data plus corrected focused execution data: LINE 4472/4861 (92.00%),
BRANCH 2330/3218 (72.41%), INSTRUCTION 32741/36016 (90.91%). No coverage counters,
thresholds, exclusions or source/test scope were edited. Genuine frontend LCOV is
461/489 lines (94.27%), 136/140 branches (97.14%), with all five original frontend
records. These are local report totals; hosted SonarCloud new-code coverage remains
unverified. The original full-attempt reports remain separate from final reports.

Final 100-user runs across ten companies completed 64/rejected 36 at the bounded
queue, with 20 physical sessions/ten generations. Across twelve companies the same
64/36 outcome used 24 physical sessions/twelve generations. Dedicated saturation
verified 24 held physical sessions/twelve generations and two per company, while
the one-company overload rejected predictably. Separate coordinator objects and
separate JVMs shared the global physical/company and 64-entry queue limits. These
results establish boundaries, not a production SLO or throughput guarantee.

Both isolated databases retain successful platform V39/billing V25 and enabled
fsync/synchronous_commit. V39 SHA256 remains
75e47b2eed9c6b28365ce421ab29f077df74d39fe073f7ad2afe72916fd0bb55.
Actual catalog attestation matches all four installed private lifecycle function
bodies, owners and secure search paths. Creator ADMIN provenance is intact with no
residual inherited/SET self-grants. All generated fixture runtime/migration roles
are NOLOGIN after tests. Final instance/generation/physical/queue/live-tenant-session
counts are all zero. Fixture keys, private setup files and the independent volume
are retained for owner acceptance, not regenerated or removed.

No development PostgreSQL endpoint or existing persistent volume was targeted.
No bootstrap/migration/key-generation/recovery setup was repeated in this
continuation. Normal migration-integrity tests ran on the isolated test database,
including their deliberate rolled-back failure probes. Existing applied migration
source/checksums, Stage 02B verifier/JDK separation, Stage 02C source pins, original
14 Sonar corrections, main coverage tests, authentication/billing behavior, all 34
fingerprints, 30 evidence records, 48 proof objects, Trivy/Sonar/Maven provisioning
policies and all three stashes remain unchanged. Workflow changes are only the
previously documented demonstrated Stage 02D setup/input/cleanup/coverage additions.

Remaining gates: owner acceptance of this explicitly composed local evidence;
hosted full-suite/quality/security checks; A06 trusted transaction/commit-fence and
catalog-only metadata integration; A11 production key custody/restore/secret
delivery and controlled orphan-claim recovery; reviewed deployment topology and
capacity/SLO acceptance; later independent adversarial verification. All remain
closed before customer activation. No Stage 02E implementation or Git mutation.

Exact scope remains the 35 paths listed above, with TenantConnectionAdmission in
infrastructure.pool. Exact owner-only staging/commit/push commands are prepared in
/tmp/stage02d-verification/owner-git-commands.sh; private test material and generated
artifacts are excluded. Review the full-run limitation before manual Git operations.

Final preservation/scanning confirmation: fresh pinned Gitleaks changed-source scan
of exactly 35 final repository paths exited 0 with no findings. All 34 fingerprints,
30 reviewed records and 48 archived proof objects verify and remain byte-for-byte
unchanged. Every previously tracked applied migration source and protected security
component checked against HEAD is unchanged. All three stash object IDs match the
accepted checkpoint; the index is empty. Exact owner command paths match the current
35-file working scope. `git diff --check` PASS. No hosted or production acceptance
is asserted; the original complete-run failures and subsequent focused passes remain
separate evidence. Detailed private artifacts are under /tmp/stage02d-verification.

## Stage 02E — billing eligibility and readiness activation fence

**Status:** final clean local Maven verification and populated legacy upgrade PASS. Gitleaks provenance investigation PASS; the retained strict all-ref scan still FAILS on checkpoint-only fingerprints, so formal owner acceptance remains BLOCKED if zero findings across those retained refs is required. No scanner/ref/exception change was made. Final closure ledger below supersedes the complete-run and legacy-upgrade blockers. P07-04 remains OPEN.

The accepted Stage 02E scope is additive billing finalization correction, not tenant registry,
worker, routing or ERP activation implementation. Payment confirmation, subscription
allocation, provisioning eligibility and activation remain separate database contracts.

### Implemented requirements

| Requirement | Stage 02E implementation |
| --- | --- |
| Purchased product and vertical eligibility | Billing checks the subscription product, its availability/provisioning flag, the company profile selected product and the purchased plan family/product match. |
| Persisted readiness evidence | Additive `billing.provisioning_readiness_evidence` binds event, subscription, company, product and generation, with READY resource/migration digests and immutable evidence transitions. |
| Activation not from payment or boolean alone | Successful acknowledgement requires an exact persisted READY evidence row; `p_ready=true` without evidence is rejected. |
| Current authority | Finalization rechecks company, product, selected vertical, order, payment transaction, purchaser, membership, plan family and plan version under transactional row locks. |
| Stale/superseded requests | Finalization rejects stale tokens, expired leases, superseded or competing pending periods and mismatched/cancelled/reversed payment evidence. |
| Replay and outbox preservation | Existing 45-second claim/lease, retry/dead-letter and ack-token replay semantics remain intact. |
| 720-hour interval | Activation continues to set `valid_until-valid_from` to exactly `720 hours`; the immutable paid-period constraint is unchanged. |
| Dormant ERP activation | No tenant registry, customer worker, routing change or ERP activation is enabled. |

### Exact changed paths

- [V26__billing_readiness_evidence_and_activation_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql)
- [DatabaseMigrationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java)
- [ScopedPaidCompanyFixture.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java)
- [AuthenticationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java)
- [phase07-stage01-security-design.md](/workspace/docs/tenant/phase07-stage01-security-design.md)

### Verification evidence

- Additive PostgreSQL migration V26 applied directly to the existing test billing schema and reached version 26; its first run found and the correction removed one mixed table/function revoke syntax error.
- `SubscriptionServiceTest`: 2 tests, 0 failures, 0 errors.
- The requested Spring/real-PostgreSQL focused migration run did not execute Stage 02E integration assertions. It stopped at pre-existing V39 platform migration setup because `tenant_admission` is absent from the existing test database. PostgreSQL reported 37 Spring context errors from that one context-initialization failure, not 37 distinct Stage 02E test failures.
- No full Maven suite, JaCoCo report or hosted CI result is claimed.
- Gitleaks was not available at the shell path during this Stage 02E work; no Gitleaks or hosted security result is claimed.
- Existing migration sources, security components and all three stashes were not modified. Applied migration V16–V25 and V16–V25 checksums were preserved; V26 is additive.

### Concurrency and transaction limitations

The database contract uses advisory/subscription/outbox and consulted-row locks, but complete real-PostgreSQL
concurrency evidence remains to be run: competing activation, concurrent eligibility changes,
rollback recovery, stale acknowledgement, replay and cross-tenant denial. The existing
transaction/audit hooks and lease behavior remain preserved but are not relabelled as pass evidence.
No customer provisioning or routing activation occurred.

### Remaining downstream dependencies

- Stage 02F: Redis ACL and credential separation.
- Stage 02G: session serialization and rotation.
- Stage 02H: cache resource limits.
- Stage 02I: architecture enforcement.
- Stage 02J: integrated adversarial acceptance and P07-04/P07-AC-10–12 owner review.
- Stages 03–06: tenant registry, worker, migration fencing and persistence/routing admission.

### Stage 02E continuation evidence — 2026-12-05

The implementation was continued with additive billing migrations V27–V30. V26–V30
were validated against the existing PostgreSQL test database. V26–V30 are additive
corrections; V39 and every previously applied migration remain unmodified.

V27 binds a resource-generation UUID to the outbox lease. V28 distinguishes FAILED
readiness evidence from READY evidence and rejects READY-to-retry conversion. V29
and V30 remove PL/pgSQL row-variable ambiguity found by real PostgreSQL execution
and establish one unambiguous eligibility/finalization implementation.

| Test / guard | Evidence |
| --- | --- |
| Direct PostgreSQL Stage02eReadinessPostgresTest | 4 tests, 0 failures, 0 errors: missing evidence, stale generation, lease expiry, vertical mismatch, replay, competing activation, false readiness and exact 720-hour interval. |
| Focused billing unit set | 6 tests, 0 failures, 0 errors across SubscriptionServiceTest and JdbcBillingDeadlockRecoveryTest. |
| Frontend lint | PASS; `npm run lint` exit 0. |
| Frontend build | PASS; `npm run build` exit 0. |
| JaCoCo local report | PASS report generation: 32,741/36,016 instructions, 4,472/4,861 lines and 2,330/3,218 branches covered; this is partial execution evidence, not complete Maven acceptance. |
| Architecture guards in complete Maven attempt | ArchitectureTest 4/4, ModuleArchitectureTest 7/7 and TenantBoundaryArchitectureTest 3/3 passed. |
| Complete Maven `verify` | Executed once. 670 tests: 431 passed, 238 context errors and 1 compatibility assertion failure. The failures originate at the same local platform bootstrap/V39 gate, not a Stage 02E assertion. |

The real-PostgreSQL suite did not execute a passing application-context suite
because the local test database lacks the CI-approved `tenant_admission` schema
and V39 authority setup. `02_configure_hich_erp_test.sql` is the repository's
accepted authority initializer. No reset, volume recreation or migration weakening
was used. The direct PostgreSQL suite is separate evidence and passed.

The complete Maven run showed central compatibility rejection and V39
`tenant_admission`/privilege setup unavailable in the current database. The
owner must run the reviewed local bootstrap as the database administrator.
The command must use the owner's PGPASSWORD and must never export or print it.
Preflight rejects a non-superuser or a wrong database:

```bash
cd /workspace
test -n "${CI_POSTGRES_ADMIN_PASSWORD:-}"
export PGPASSWORD="$CI_POSTGRES_ADMIN_PASSWORD"
test "$(psql --host "$TEST_DB_HOST" --port "$TEST_DB_PORT" --username hich_dev \
  --dbname postgres --no-psqlrc --set ON_ERROR_STOP=1 --tuples-only --no-align \
  --command "SELECT rolsuper AND EXISTS (SELECT 1 FROM pg_database WHERE datname='hich_erp_test' AND pg_get_userbyid(datdba)=(SELECT oid FROM pg_roles WHERE rolname='hich_dev')) FROM pg_roles WHERE rolname=current_user")" = "t"
psql --host "$TEST_DB_HOST" --port "$TEST_DB_PORT" --username hich_dev \
  --dbname hich_erp_test --no-psqlrc --set ON_ERROR_STOP=1 \
  --file infrastructure/postgres/02_configure_hich_erp_test.sql
unset PGPASSWORD
```

This command does not reset databases or volumes and does not change web-runtime
credentials. After it succeeds, rerun the Maven suite once; no migration checksums
or security thresholds are to be weakened.

### Exact Stage 02E changed paths

- [V26__billing_readiness_evidence_and_activation_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql)
- [V27__billing_readiness_generation_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql)
- [V28__billing_readiness_failure_fence.sql](/workspace/Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql)
- [V29__billing_readiness_profile_alias_correction.sql](/workspace/Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql)
- [V30__billing_readiness_row_alias_correction.sql](/workspace/Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql)
- [Stage02eReadinessPostgresTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/Stage02eReadinessPostgresTest.java)
- [ScopedPaidCompanyFixture.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java)
- [AuthenticationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java)
- [DatabaseMigrationIntegrationTest.java](/workspace/Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java)
- [phase07-stage01-security-design.md](/workspace/docs/tenant/phase07-stage01-security-design.md)

### Security preservation and remaining gates

No alternative activation entry point was found. Existing outbox claim, 45-second
lease, retry, dead-letter and 720-hour paid-period contracts remain in place.
V26–V30 recheck product, selected vertical, company, purchaser, membership,
payment evidence, plan and persisted readiness generation inside the activation
transaction. P07-04 remains OPEN: the complete application-context suite and
owner/hosted acceptance are still blocked locally by the platform bootstrap gate.

Gitleaks and Trivy binaries were not available in the local shell. Full-history
Gitleaks and hosted CI are not claimed. All 34 fingerprints, 30 evidence records,
48 proof objects and all three stashes remain unchanged. Customer provisioning,
tenant routing and downstream worker/registry activation remain dormant.

### Stage 02E verification recovery — 2026-12-10 (BLOCKED)

Read-only diagnostics against the failed run's `postgres/hich_erp_test` endpoint
confirmed platform V38, billing V30, no `tenant_admission` schema and absent
platform/billing compatibility rows. The shared V39 context failure precedes
02E assertions. Independently, the compatibility assertion correctly rejects
absent attestations: `CentralMigrations` invalidates both rows before migrations
and publishes them only after both streams validate. No compatibility bypass,
manual attestation, administrator setup or database migration was performed.

Read-only Flyway billing validation PASS for all applied migrations, including
V26 (-141673069), V27 (-1985447130), V28 (-207322195), V29 (14404304) and
V30 (-116714415). All five source hashes remain unchanged. V26 establishes
evidence, V27 generation binding, V28 FAILED/READY handling, and V29/V30 are
necessary applied ambiguity corrections; none was consolidated or edited.

Source review identified three runtime gaps: event-unique FAILED evidence prevents
successful retry, replacement lease tokens can reuse old generation evidence,
and acknowledgement captures its clock before lock waits. Additive
`Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql`
is prepared to retain immutable evidence per claim, clear generation on replacement
claims, require exact claim/evidence binding, validate purchased plan eligibility
and recheck expiry after locks. It has NOT been applied or PostgreSQL-verified.
V27 also introduces an upgrade limitation: its new ACKNOWLEDGED/non-null-generation
constraint cannot validate previously acknowledged rows populated before V27.
V31 does not resolve an earlier V27 upgrade failure; populated legacy-upgrade
acceptance remains BLOCKING and requires a reviewed migration-integrity solution.

Six missing direct-PostgreSQL regression cases were added to
`Stage02eReadinessPostgresTest.java`: FAILED retry recovery, replacement-claim
evidence rejection, lease expiry during advisory-lock waits, committed vertical
change during finalization, audit-failure rollback, and runtime/foreign-event
denial. They are prepared, NOT executed. Offline Maven `test-compile` passed
before subsequent fixture/test corrections; final compilation remains pending.
`AuthenticationIntegrationTest.java` cleanup now scopes readiness deletion to
the fixture companies and restores its immutable trigger in the existing
privileged transaction. `DatabaseMigrationIntegrationTest.java` now requires V31.
Recovery changes are these three tests, V31 and this canonical handoff; earlier
02E paths remain unchanged by this continuation. Original Surefire reports and
coverage were preserved under `/tmp/stage02e-verification`.

Security/frontend guards: 160/160 PASS, zero failures/skips. Pinned Gitleaks
8.30.1 binary/installation checksum verified. CI-equivalent all-ref history scan:
114 commits, 11 findings, exit 1. All findings originate in agent-host checkpoint
commit f59f0a5f6267223a11413a4dae20b65df9636246 under `refs/agents`; all eleven
line hashes match existing approved reviewed records. Separate complete HEAD
ancestry scan: 16 scanned commits, zero findings, exit 0. This narrower diagnostic
does not supersede the failing all-ref result. No allowlist, scanner policy, CI,
Git ref or history was changed. Historical Maven 670/431/1/238/0 and JaCoCo
92.00% line/72.41% branch evidence remain historical, not recovered acceptance.

The accepted isolated endpoint fails DNS/TCP and the original preflight.
Owner restoration started the existing container but PostgreSQL readiness timed
out. This is consistent with the prior lost tmpfs startup-gate incident; recurrence
has NOT yet been proven by container inspection. The agent has no Docker client
or socket. Prepared owner-only
`/tmp/stage02e-verification/Restore-StartupGate.ps1` validates the original
container/volume/workspace/endpoint, diagnoses TCP/socket readiness and missing
`/run/recovery/admin-password`, then invokes the unchanged accepted
`/tmp/stage02c-verification/Restore-IsolatedPostgres.ps1` only for that exact
missing-file case. Recovery restores an ephemeral startup gate only; it never
resets stored SQL credentials, recreates resources, reruns bootstrap/migrations
or changes CI. Resume 02E verification only after the complete original isolation
preflight passes. Owner execution and final 02E acceptance remain BLOCKED.

### Stage 02E recovered verification — final local ledger, 2026-12-10

Owner reported recovery PASS. Agent independently verified all four original
restricted isolated logins, cluster/address identity and cross-database denial.
Both preserved databases started at platform V39/billing V25 with zero acknowledged
events. No bootstrap, key generation, container/volume replacement or recovery was
repeated. Restricted central migration execution applied only pending V26–V31,
then only pending V32 after its focused regression exposed the review-selection
defect. Both databases now validate at V39/V32 with runtime compatibility PASS
for both streams. The previous compatibility failure was absent attestation on
the wrong endpoint, not a weakened or changed assertion. Previously applied
migrations, including newly applied V31 before V32, retain their source hashes.
No new fresh-database initialization is claimed.

V31 binds evidence to the exact lease token and generation, preserves failed and
expired-attempt evidence across retries, and rechecks the clock after lock waits.
V32 excludes REVIEW periods when finding the latest authoritative period: an
unresolved later purchase cannot supersede an eligible pending paid purchase.
Both preserve the single-pending-period rejection, immutable payment evidence,
45-second lease, replay/retry/dead-letter rules and exact 720-hour interval.

HTTP fixtures now create the purchased-vertical company profile and valid hex
readiness digests. The wrong-vertical fixture temporarily configures a second
supported product inside a rolled-back transaction. Account-protection fixtures
now supply an eligible synthetic catalogue/profile and restore the exact prior
plan state/timestamps and provisioning flag. All original security assertions,
timeouts, privileges and production controls remain unchanged.

| Execution | Actual evidence |
| --- | --- |
| Initial focused set | 148 tests: 134 passed, 1 failure, 13 eligibility setup errors, 0 skips. Original evidence retained. |
| Corrected affected HTTP set | 17 tests: 15 passed, 2 errors; one alternate-product fixture issue and one reviewed-period selection defect. |
| V32 plus the final two HTTP regressions | 2/2 PASS, 0 failures/errors/skips. |
| One complete clean offline Maven verify | 701 tests: 661 passed, 0 failures, 40 AccountProtectionIntegrationTest setup errors, 0 skips; 18:10. Missing published plan caused payment_attempts_order_id_fkey rejection before security assertions. |
| Corrected AccountProtectionIntegrationTest Maven verify | 40/40 PASS, 0 failures/errors/skips; 6:37. Genuine appended JaCoCo data and report generation completed. |
| Latest complete per-suite Surefire report set | 701 tests, 0 failures/errors/skips; composed from the complete attempt and the corrected focused suite, NOT one green complete execution. |
| Compatibility / architecture | ExecutionBoundaryIntegrationTest 4/4; architecture 14/14 PASS in the complete run. |
| Readiness / HTTP / tenant security | Direct readiness 10/10, AuthenticationIntegrationTest 97/97, cross-tenant 10/10, routing 21/21, all 39 Stage 02D credential/admission cases PASS in the complete run. |
| Existing security/frontend guards | 160/160 PASS reused; reviewed guard inputs remain unchanged. Existing frontend lint/build PASS reused; frontend source unchanged. |
| Pinned Gitleaks 8.30.1, final all-ref history | 114 commits, 11 findings, exit 1. All are in agent-host checkpoint f59f0a5f6267223a11413a4dae20b65df9636246, outside HEAD ancestry; all eleven line hashes match existing reviewed records. No suppression/ref change. |
| HEAD ancestry diagnostic | Retained unchanged-HEAD scan: 16 scanned commits, zero findings, exit 0. Does not replace the failing all-ref result. |
| Added Java/SQL source scan | Pinned Gitleaks stdin scan of added lines in four tracked code files and all eight new code files: zero findings, exit 0. Documentation/history scopes are reported separately. |

Genuine merged JaCoCo: LINE 4474/4861 (92.04%), BRANCH 2327/3218 (72.31%),
INSTRUCTION 32738/36016 (90.90%). This combines the actual complete-attempt and
corrected focused execution data against unchanged production Java sources.
Genuine frontend LCOV remains 461/489 lines (94.27%), 136/140 branches (97.14%)
across all five original files. No thresholds, exclusions, counters or coverage
scope were altered. A strict complete-run acceptance parser still exits 1 because
the original complete run failed; the composed report set is not relabelled green
complete-run evidence. No second complete Maven run was executed.

Read-only final attestation PASS: original endpoints, four exact private lifecycle
function bodies, secure owners/search paths, creator ADMIN provenance and runtime
tenant/private denial remain intact in both databases. Durable settings remain
enabled; generated fixture role generations are NOLOGIN; instance/generation/
physical/queue/live-tenant-session counts are zero. Post-correction cleanup PASS:
synthetic paid orders, readiness and owned profiles removed; mobile_shop/plus
catalogue baseline restored. Original fixture keys and isolated volume retained.
All 34 fingerprints, 30 reviewed records and 48 verified historical proof objects,
all three exact stash IDs, CI/scanner controls and the empty index are preserved.

Exact final scope (13 repository paths):

```text
Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql
Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql
Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql
Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql
Backend/src/main/resources/db/migration/billing/V32__billing_review_period_readiness_selection.sql
Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/Stage02eReadinessPostgresTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
docs/tenant/phase07-stage01-security-design.md
```

BLOCKING acceptance limitations: no single green complete run of the final tree;
the strict all-ref Gitleaks failure; and V27 cannot upgrade a populated pre-V27
ACKNOWLEDGED event with null generation. The recovered zero-acknowledgement
databases do not prove that legacy upgrade path. Applied V27 was not edited and
later V31/V32 cannot repair a failure occurring before they execute. A reviewed
migration-integrity solution remains required for that legacy state.

PRODUCTION GATES remain hosted CI/SonarCloud/Trivy and independent adversarial
acceptance, A06 trusted transaction/commit integration, A11 key custody/recovery
and deployment capacity review. All P07 findings retain their existing OPEN
status/severity. No customer activation, Git mutation, production deployment or
Stage 02F work occurred. Evidence and owner-only checkpoint Git commands are
under `/tmp/stage02e-verification`; private/generated artifacts are excluded from
the staging scope. Branch feat/tenant-provisioning, HEAD
74e529b83a1212110873cf6edd86db33c2749a43; five modified tracked paths and eight
untracked paths, all unstaged. Owner review/CI does not waive the stated blockers.

### Stage 02E final closure — 2026-12-11

**PASS:** final implementation, populated upgrade verification and one complete final-tree Maven run. **FAIL:** retained strict all-ref Gitleaks invocation. **BLOCKED:** formal zero-finding all-ref acceptance under the owner restriction that refs and exceptions remain unchanged. The two functional/test blockers from the 2026-12-10 ledger are CLOSED; the checkpoint provenance investigation is complete. No scanner failure is relabelled PASS.

Implementation decision: register `LegacyReadinessUpgrade` in the existing central migration factory and privileged test factory. It supports only the exact billing V27 script and its new-column statement, requires a transaction and the existing restricted migration identity, and fills only the newly added generation column on already-ACKNOWLEDGED rows. The existing event ID is a historical marker, not resource-generation proof. No READY evidence, acknowledgement state/token, purchase, paid interval or subscription is fabricated or changed. Malformed legacy acknowledgements without a token fail closed for review. Applied V26–V32 SQL and checksums remain unchanged. The production factory pins the canonical table; the strictly bounded fixture constructor can target only independently historied test objects in hich_erp_test.

No existing database was reset, recreated or baselined. Upgrade tests use independent disposable histories marked at V25 and identifier-mapped copies of V26–V32; canonical migration files/histories remain intact. The fixtures reference actual owned verified purchases and compare their complete paid-period/payment/subscription snapshots, audit counts and original acknowledgement fields before/after. Original rejection reproduces SQLState 23514 without the hook. With the hook, V26–V32 complete, replay does not extend the exact 720-hour grant, no READY evidence is created, and a new readiness recording on the closed event denies. Injected V27 failure (22012) rolls back the added column and historical update; retry applies only pending fixture migrations without repair. Only a failed/unapplied fixture copy is changed for that retry.

| Closure evidence | Actual result |
| --- | --- |
| New hook unit/security cases | 6/6 PASS: exact event/schema/script/statement scope, transaction requirement, fixture identifier bounds, unrelated-event no-op, untrusted identity denial and malformed acknowledgement denial. |
| First affected focused run | 37 tests, 35 passed, 0 failures, 2 fixture-index naming errors, 0 skips. Both errors were at V31 after V27 completed; original evidence retained. |
| Corrected affected focused cases | 2/2 PASS; only private fixture constraint/index identifiers corrected. No production SQL changed. |
| One complete clean offline Maven verify of final tree | **710 tests, 710 passed, 0 failures, 0 errors, 0 skips; BUILD SUCCESS; 16:31.** No composed report claim. All 17 source/documentation hashes matched the launch checkpoint when the run finished. Only this documentation is updated afterward. |
| Full-run upgrade/readiness / compatibility / architecture | 13/13, 4/4 and 14/14 PASS respectively; bootstrap guards 20/20 and new hook unit cases 6/6 PASS. |
| Full-run existing security regressions | Account protection 40/40, authentication 97/97, administrator authentication 26/26, all 39 Stage 02D cases, cross-tenant 10/10 and routing 21/21 PASS. |
| JaCoCo from that single clean execution | LINE 4512/4901 (**92.06%**), BRANCH 2355/3246 (**72.55%**), INSTRUCTION 32918/36193 (90.95%). No retained backend execution data merged. |
| Existing Node/frontend evidence | 160/160 guards reused after input review; frontend lint/build and genuine LCOV reused for unchanged frontend sources: 461/489 lines, 136/140 branches, five files. |
| Added Java/SQL source scan | Pinned Gitleaks 8.30.1, added lines in six tracked code files plus all ten new code files: zero findings, exit 0. |
| Post-run authority/data checks | Both isolated databases V39/V32 and runtime compatibility PASS; four exact private lifecycle bodies, owners/search paths, creator grants and runtime denial preserved. Durable settings on, generated tenant roles NOLOGIN, all tenant admission/session counts zero. No upgrade-fixture tables/indexes/functions or owned financial/profile/readiness residue remains; catalogue baseline restored. |

Gitleaks provenance and push scope:

- Checkpoint `f59f0a5f6267223a11413a4dae20b65df9636246` is a root commit, dated 2026-12-05T16:32:16Z, with subject `Agent host session 7a5665ce-1389-4f02-a435-c2dfbcdbbe94 - baseline checkpoint`.
- Its only containing refs are `refs/agents/7a5665ce-1389-4f02-a435-c2dfbcdbbe94/checkpoints/turn/0`, `/turn/1` and `/turn/2`. No head, remote-tracking branch or tag contains that commit. The repository is not shallow and has no replacement refs.
- HEAD remains `74e529b83a1212110873cf6edd86db33c2749a43`. The checkpoint is not its ancestor and is not reachable in the object graph selected by the exact owner push `git push origin HEAD:refs/heads/feat/tenant-provisioning`. No mirror/custom push refspec is configured. This is local graph/configuration proof; no remote contact or push was performed.
- All eleven flagged lines match the exact file, rule and SHA-256 of already reviewed records. All 30 matching reviewed historical source lines were also verified through the unchanged 48-object proof archive. The same approved source blobs/lines are already reachable from HEAD; the checkpoint commit and its new fingerprint identities are not. Content absence is not claimed.
- The retained all-ref scan still reports 114 scanned commits, eleven findings, exit 1. The unchanged-HEAD history diagnostic reports sixteen scanned commits, zero findings, exit 0. These are separate scopes; neither the diagnostic nor this classification suppresses or replaces the failing all-ref result. With checkpoint refs and the 34 exceptions immutable under the owner instructions, no compliant action in this task can make that all-ref invocation zero-finding.

Exact correspondence (one representative reviewed fingerprint per finding; all matches and object/ref details are retained in `/tmp/stage02e-closure/gitleaks-provenance.json`):

| Checkpoint finding | Exact SHA-256 of source line | Approved reviewed fingerprint |
| --- | --- | --- |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:12` | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` | `e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereChecksumTest.java:generic-api-key:12` |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:15` | `1eb8737cf6a414a9bee456ab747faeca9dfcf84af5b546e3e0395b2ec47da152` | `4a105e1c2b69891c677efc6d4a5bf4774eae8f47:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereMerchantHttpFixture.java:generic-api-key:15` |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:14` | `dfe0c44f3ead1ea4c4dfa8f03f0a18aa6565ba0d7e94ef681c4f9fa9b9ea065d` | `4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereHostedPaymentProviderTest.java:generic-api-key:14` |
| `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:19` | `fa24dfdbc5ddc6c7efa51a5a7ef70984a486e919ea0ab3a089f38dba1f107282` | `e5aff2ba725a95b0e8585b4901101c53ae290805:Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/payhere/PayHereConfigurationTest.java:generic-api-key:19` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:454` | `accd8bb59c9aa984dec7437cc384ad4d92ebe4a14b6c4c397ca5d4946eff5791` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:425` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:468` | `f8142f9e82900dfcb201fa61a2e2f95242f0b010e1273a77975992bb958d64ab` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:439` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:595` | `4fd91a0736095eb7c52ac03987f7e4e4c9601a22f97a6d8662921dc6f0a53187` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:566` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:623` | `1491e581e2b4f32935784964f2988b8369018b76b630ec9aacd25b8bb8cc3a1e` | `101995415d0dae2816a4b55e952c73322276622b:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:594` |
| `Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:1571` | `bd6d34d350094a21289b14d843299fcb0e62495ffb544fdf0d91f904d831488c` | `4a32e66ddd0b4e1c4daa0d2a81018c94dfdad769:Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java:generic-api-key:1016` |
| `docs/security/phase04-authentication-foundation.md:107` | `aff80dd22062af401e88a425b576e2f994a72b6fba13bc9a4cc2e4b38db6cb2f` | `cd9074fe736b8a040d459016280f649e17215e47:docs/security/phase04-authentication-foundation.md:generic-api-key:107` |
| `docs/security/security-acceptance-criteria.md:191` | `af6eceef83638c6a036ecb487d1768cc8dcb4eae5f823db1e3ed67bc36d6efad` | `cd9074fe736b8a040d459016280f649e17215e47:docs/security/security-acceptance-criteria.md:generic-api-key:191` |

Preservation PASS: original 34 fingerprints, 30 reviewed records and 48 independently verified proof objects are byte-for-byte unchanged. All three original stash object IDs remain unchanged; index empty. Existing CI/scanner/Maven/Sonar policies and applied SQL remain unchanged. Existing migration-factory checks are byte-for-byte intact apart from the single hook-registration line in each factory. No new grants, security bypass, exception, ref deletion/rewrite, Git mutation, deployment or Stage 02F work.

Exact final repository scope (17 paths):

```text
Backend/src/main/java/com/saaserp/erp/config/CentralSchemaBootstrap.java
Backend/src/main/java/com/saaserp/erp/config/LegacyReadinessUpgrade.java
Backend/src/main/resources/db/migration/billing/V26__billing_readiness_evidence_and_activation_fence.sql
Backend/src/main/resources/db/migration/billing/V27__billing_readiness_generation_fence.sql
Backend/src/main/resources/db/migration/billing/V28__billing_readiness_failure_fence.sql
Backend/src/main/resources/db/migration/billing/V29__billing_readiness_profile_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V30__billing_readiness_row_alias_correction.sql
Backend/src/main/resources/db/migration/billing/V31__billing_readiness_claim_and_lock_fence.sql
Backend/src/main/resources/db/migration/billing/V32__billing_review_period_readiness_selection.sql
Backend/src/test/java/com/saaserp/erp/DatabaseMigrationIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/config/LegacyReadinessUpgradeTest.java
Backend/src/test/java/com/saaserp/erp/config/PrivilegedMigrationTestConfig.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java
Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/Stage02eReadinessPostgresTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AccountProtectionIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
docs/tenant/phase07-stage01-security-design.md
```

Closure artifacts: `/tmp/stage02e-closure/full-maven.log`, `full-results.json`, `final-tree.sha256`, `gitleaks-provenance.json`, `preservation.json`, `final-authority.log`, `final-database.log`, `final-cleanup.log`, `upgrade-cleanup.log` and `owner-git-commands.sh`. Prior failed/partial evidence remains separate and is superseded only where this ledger supplies actual passing evidence.

Remaining acceptance limitation: strict retained-ref Gitleaks result is still FAIL despite proven non-push-reachable, already-reviewed content. Owner/security disposition of that environment artifact and required hosted CI/security/quality-gate results remain external acceptance gates; no local approval is inferred. Existing A06/A11, deployment/capacity and independent adversarial production gates remain closed. All P07 findings keep their existing OPEN severity/status; customer activation is not enabled. No additional full verification is needed for these documentation-only updates.


## Stage 02F + 02G — Combined implementation and acceptance

2026-12-12 UTC. **PASS: local implementation and acceptance for both substages.**
Owner confirms 02E hosted CI green. Hosted 02F/02G CI and production activation
remain separate gates. No Stage 02H work or Git mutations were performed.

Implementation and decisions:

- Immutable TLS factories use separate authentication/session, limiter and
  per-tenant credentials. Each cache identity reaches only its exact UUID prefix.
  Missing files/credentials fail closed; connections never switch AUTH identity.
  ACL operations, monitoring and dormant execution credentials stay outside the
  runtime secret directory and cannot be requested through runtime configuration.
- Exact command/key/channel ACLs deny enumeration, destructive/admin operations,
  arbitrary EVAL, script loading/flushing and pub/sub to application identities.
  EVALSHA invokes only preloaded reviewed scripts and remains subject to caller
  ACL checks inside Lua. NOSCRIPT fails closed without a runtime fallback.
- The version-2 closed binary codec authenticates before attribute decoding with
  dedicated HMAC-SHA-256 key versions. It binds namespace, session ID, attribute
  and format; enforces 16 KiB attributes/128 KiB sessions; and has no Java reader
  or polymorphic serializer. SecurityContext uses exact principals/authorities
  and fixed WebAuthenticationDetails or the company hostname bound to its grant.
  The platform principal factory is wired through the existing identity contract
  to preserve module independence.
- Rotation rebinds every authenticated attribute in the atomic RENAME operation,
  with revision fencing/retry, concurrent deltas, pre-mutation size/revision
  validation and no resurrection by stale saves. CSRF, MFA and PostgreSQL current
  authority checks remain mandatory. A trusted external epoch retires old
  processes/namespaces and is never restored from a Redis snapshot.
- Restricted web receives only scoped read-only secrets and public CA trust.
  Its real OS boundary preserves the selected JDK/runtime environment across PAM
  through private data-only handoff, without source/eval or credentials in args.
  Redis administrator/control environment is rejected by HTTP startup.

Actual final verification:

| Evidence | Result |
| --- | --- |
| Clean offline Maven verify; final Maven inputs match pinned source | **743 tests; 0 failures; 0 errors; 0 skips; BUILD SUCCESS** |
| Surefire XML/log reconciliation | 84 suite reports; exact totals agree |
| Authentication / MFA / administrator integration | 98 / 40 / 26 PASS |
| Architecture | 14 PASS, including module cycles |
| Codec / atomic Redis sessions / ACL negatives | 9 / 9 / 6 PASS |
| Control/default Redis identities / protected configuration | 2 / 4 PASS |
| Exact owner cutover SQL rehearsal | 2 PASS: both grant classes revoked, actor/correlation audit, factors preserved, audit failure rolls back; all rehearsals roll back existing-data changes |
| Isolated PostgreSQL preflight | All four original restricted identities PASS; original cluster/databases retained; cross-database denials PASS |
| Applied migrations | No new/edited applied migrations; accepted readiness/V31/V32 source hashes PASS; full database/migration suite PASS (37 tests) |
| Real restricted web process | Separate uid; correct JDK; privileged files/environment denied; invalid/conflicting modes rejected; no Flyway; clean logs PASS |
| Security/frontend guards | 164 distinct tests PASS using valid evidence; final affected configuration suites 81/81 and process guards 4/4; remaining unchanged guards reused |
| JaCoCo lines | **4712/5108 = 92.25%** |
| JaCoCo branches | **2503/3437 = 72.83%** |

The first integrated attempt ran 743 tests with one stale limiter-mock failure
and zero errors/skips. The mock was updated from RedisScript to RedisCallback
without weakening its connection-failure or fail-closed assertions; its two-test
suite PASS, followed by the fresh complete green verification above. The failed
attempt remains under `/tmp/stage02fg/integration-attempt-1/`. Service restart
during the interruption required owner recovery of the preserved containers.
Post-recovery TLS/ACL and isolation preflights PASS; all existing Redis credential
and keyring files are byte-identical before/after volatile configuration restoration.
No bootstrap, credential regeneration or migration was repeated for recovery.
The post-run shell harness cleanup of its deliberately private nobody-owned
secret directory was corrected without relaxing permissions. Four real-UID
process regressions and the three Redis/session policy guards PASS (7/7); the
actual restricted process and cleanup then PASS. Maven Java/resource/SQL/config
inputs remain byte-identical to the green run, so its valid evidence is reused.

Security preservation and limitations:

- Stage 02D tenant credential lifecycle, pool admission, fencing, OS separation,
  restricted identities, CI policies and coverage thresholds remain intact.
  No applied Flyway content or checksum, scanner exception or analysis policy
  was weakened. Authentication/tenant/financial regressions pass in the full run.
- The 34 fingerprints, 30 reviewed records and 48 historical proof objects remain
  byte-identical to HEAD. Proof SHA256 remains
  b6a2de76685201f221fe7b60d10ca4d49a7070bb9d20817ad5c1a7ea82f033cf.
  All three accepted stash identities remain unchanged.
- Pinned Gitleaks 8.30.1 changed-source scan: **zero findings**; unchanged historical evidence is reused.
  The documented eleven agent-checkpoint all-ref findings remain disclosed;
  existing reviewed-hash/provenance evidence is reused. No refs/history/exceptions
  were deleted, rewritten or broadened. The explicit owner push targets only the
  feature branch. No fresh all-history scan is represented as green.
- Legacy password-protected development administration/listener remains for the
  preserved service. Production templates disable default and plaintext access;
  ephemeral CI default is health-only. Production TLS/certificate/secret custody,
  rendered persistent ACL delivery, hosted CI/Sonar/scanner results and independent
  02J review remain gates. Shared Redis availability and valid-cookie replay remain
  residual risks; cache quotas/cardinality/eviction are deferred to 02H.

Approved owner cutover, not activated here: drain/stop every old and corrected
HTTP process; retain factors/data and rollback inventory; generate a never-used
externally retained epoch/dedicated keyring; install protected TLS and exact ACLs
with default disabled and no test patterns; preload only reviewed build scripts;
execute the owner SQL with the restricted migrator, named actor and correlation;
publish the new manifest atomically after database commit; start corrected
binaries only. Failure keeps HTTP stopped. Restore/key revocation must retire
old processes/epoch, never reuse a previous epoch, enable a legacy reader or
un-revoke old grants. This is a documented deployment gate, not local activation.

Exact changed paths (31; all left unstaged/uncommitted):

```text
.github/scripts/execution-boundary.test.mjs
.github/scripts/prepare-redis-security-fixtures.sh
.github/scripts/redis-session-security.test.mjs
.github/workflows/backend-ci.yml
Backend/src/main/java/com/saaserp/erp/ErpApplication.java
Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java
Backend/src/main/java/com/saaserp/erp/config/RedisSecurityConfig.java
Backend/src/main/java/com/saaserp/erp/config/RedisTenantCacheConfig.java
Backend/src/main/java/com/saaserp/erp/config/ScopedRedisConnections.java
Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AtomicRedisSessionRepository.java
Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AuthenticationThrottle.java
Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodec.java
Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java
Backend/src/main/resources/application.properties
Backend/src/test/java/com/saaserp/erp/config/ScopedRedisSecurityConfigurationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationStorageFailureTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodecTest.java
Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/RedisSessionSecurityIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java
Backend/src/test/java/com/saaserp/erp/security/SessionCutoverDatabaseIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisAclIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisControlAclIntegrationTest.java
Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/TenantRedisCacheIntegrationTest.java
compose.yml
docs/tenant/phase07-stage01-security-design.md
infrastructure/redis/redis-security.conf.example
infrastructure/redis/session-security-cutover.sql
infrastructure/redis/users.acl.template
scripts/launch-restricted-web.sh
scripts/verify-execution-boundary.sh
```

Owner-only Git commands, after reviewing final evidence (Codex did not execute):

```bash
cd /workspace
git add -- \
  .github/scripts/execution-boundary.test.mjs \
  .github/scripts/prepare-redis-security-fixtures.sh \
  .github/scripts/redis-session-security.test.mjs \
  .github/workflows/backend-ci.yml \
  Backend/src/main/java/com/saaserp/erp/ErpApplication.java \
  Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java \
  Backend/src/main/java/com/saaserp/erp/config/RedisSecurityConfig.java \
  Backend/src/main/java/com/saaserp/erp/config/RedisTenantCacheConfig.java \
  Backend/src/main/java/com/saaserp/erp/config/ScopedRedisConnections.java \
  Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AtomicRedisSessionRepository.java \
  Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/AuthenticationThrottle.java \
  Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodec.java \
  Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java \
  Backend/src/main/resources/application.properties \
  Backend/src/test/java/com/saaserp/erp/config/ScopedRedisSecurityConfigurationTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/AuthenticationStorageFailureTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodecTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/identity/infrastructure/session/RedisSessionSecurityIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java \
  Backend/src/test/java/com/saaserp/erp/security/SessionCutoverDatabaseIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisAclIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisControlAclIntegrationTest.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/TenantRedisCacheIntegrationTest.java \
  compose.yml \
  docs/tenant/phase07-stage01-security-design.md \
  infrastructure/redis/redis-security.conf.example \
  infrastructure/redis/session-security-cutover.sql \
  infrastructure/redis/users.acl.template \
  scripts/launch-restricted-web.sh \
  scripts/verify-execution-boundary.sh
git diff --cached --check
git commit -m "feat(security): isolate Redis access and authenticate sessions"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

Branch: `feat/tenant-provisioning`. HEAD:
`c19a1dacdd00a21d9eb458cc4c3f32bb90d140a8`. Index remains unchanged/unstaged.

### 02F + 02G hosted CI recovery — 2026-12-12 UTC

**Correction verified locally; hosted rerun pending owner commit/push.**
Failed [Backend job 150467354353, run 48923254580](https://github.com/Didula-NR10/SaasErp/actions/runs/48923254580/job/150467354353),
commit `6416d40979aed49fbfec02f0372e492e1f9b5c9f`. Logs were retrieved through
existing authenticated read access before editing and retained privately under
`/tmp/stage02fg-ci-recovery/`. No remote action was triggered.

Exact hosted result: **718 tests, 94 failures, 78 errors, zero skips**. Emitted
failure/error entries and individual method names are retained in
`/tmp/stage02fg-ci-recovery/failed-tests.json` (172 entries, including the
administrator class-setup failure). Affected suite summaries were:

| Suite | Hosted failure scope |
| --- | --- |
| CrossTenantSecurityIntegrationTest | Nine Redis-dependent methods errored |
| AuthenticationIntegrationTest | 93 assertions failed; five errors |
| RedisSessionSecurityIntegrationTest | All nine methods errored |
| AccountProtectionIntegrationTest | All 40 methods errored; initial Redis failure prevented cleanup and later seeds collided on hostname uniqueness |
| PlatformAdministratorAuthenticationIntegrationTest | Class setup failed before the normal 26 tests could execute |
| RedisControlAclIntegrationTest | Connection failure and failed expected-auth-denial assertion |
| RedisAclIntegrationTest | Five connection-using methods errored; metadata-only factory assertion passed |
| TenantRedisCacheIntegrationTest | Eight connection-using methods errored; missing-context assertion passed |

Root cause is proven by the job's Docker creation command publishing only
`6379:6379`, successful in-container ACL/TLS fixture installation, then repeated
`Connection refused` at `localhost/127.0.0.1:6380`. Hosted Maven runs on the runner
with `REDIS_HOST=localhost`; the restricted factories and integration tests use
TLS port 6380. Local acceptance used Docker-network DNS `redis:6380`, which bypasses
host port publication. The duplicate-hostname errors are cleanup fallout, not a
migration or uniqueness defect. No TLS certificate, credential or ACL denial is
reported as the initiating failure.

Necessary correction only:

- Publish `6380:6380` alongside the existing setup port in the hosted Redis service.
- Add an independent exact port-contract guard. It failed against the original
  workflow and passes after the one-line mapping correction.
- Application code, security assertions, TLS/ACL policies, migrations, coverage
  thresholds and scanner/CI policies remain unchanged.

Actual verification:

- Affected CI/Redis/security guards: **82 tests PASS; zero failures/skips**.
- Real restricted TLS login through a temporary loopback-only transparent TCP
  route to the preserved Redis service: PASS. This models runner-host access;
  TLS is neither terminated nor weakened, and server credentials/configuration
  are unchanged. Both loopback listeners were removed after verification.
- CI-style `REDIS_HOST=localhost` focused Maven: **26 tests PASS; zero failures,
  errors or skips**: session security 9, ACL 6, control/default identities 2,
  tenant cache 9. No bootstrap, database recovery or migrations were run.
- Accepted full local **743/743** and JaCoCo **92.25% lines / 72.83% branches** are
  reused because no Java, resource, dependency or migration implementation changed.
  Another full local Maven run is not justified by this workflow-only correction.
- Pinned changed-source Gitleaks: zero findings. The 34/30/48 evidence files
  remain byte-identical to HEAD, all three accepted stash identities are unchanged,
  and the index remains unstaged. Existing full-history limitations are not waived.
- Hosted confirmation remains pending a new run from the corrected commit; no
  hosted success is inferred from local forwarding. The original failed commit
  retains its old workflow configuration.

Changed files for this recovery only:

- `.github/workflows/backend-ci.yml`
- `.github/scripts/redis-session-security.test.mjs`
- `docs/tenant/phase07-stage01-security-design.md`

Owner-only commands (not executed by Codex):

```bash
cd /workspace
git add -- .github/workflows/backend-ci.yml .github/scripts/redis-session-security.test.mjs docs/tenant/phase07-stage01-security-design.md
git diff --cached --check
git commit -m "fix(ci): publish Redis TLS port for backend tests"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

Production activation, independent 02J gates and the documented Gitleaks
history limitations remain unchanged. Stage 02H has not started.


### 02H–02J execution — 2026-12-12 UTC

**02H local PASS; 02I local PASS; 02J automated local acceptance RECOVERED PASS.
Independent security review/sign-off remains OPEN. Stage 03 NOT STARTED.**
Implementation remains unstaged/uncommitted on `feat/tenant-provisioning`.
Provisioning and production activation remain closed. Prior hosted CI is owner-reported
green; all results below are local, with no new hosted CI or SonarCloud result claimed.

02H implements 65,536 encoded UTF-8 bytes/value, including empty values, 1,024 entries
and 8,388,608 managed payload bytes/company, retaining existing key and TTL limits.
One operator-preloaded EVALSHA performs overwrite accounting, deletion and expiration
cleanup bounded to 1,024 entries. All namespaces share the company's reserved quota
ledger. Reservations precede value writes; write failures may conservatively retain
quota. Errors propagate and missing scripts never trigger runtime EVAL/SCRIPT LOAD.
This bounds managed-cache writes; compromised same-tenant credentials still share
Redis's availability boundary. The deployed verification memory policy and fresh
hosted fixture match the 256 MiB/noeviction template. Production alert delivery at
80% memory utilization, rejected writes and quota denials requires operations evidence.

02I adds annotation-based controller, repository-port, separate JPA model, inner-layer
SQL/JPA access, cross-module contract and privileged-entrypoint guards. Negative
fixtures live outside Spring's application scan. The approved ErpApplication mode
dispatcher remains the sole non-config migration entrypoint exception, protected by
the existing process controls. A flat-package controller JDBC bypass was corrected
through an application service/port and infrastructure adapter, preserving the
same database function, session authority, SQL arguments and API assertions.

#### Owner-approved isolated Redis update

The earlier automatic approval rejection was resolved by the owner's explicit
approval in this conversation. The update executed successfully; no PowerShell
fallback or approval bypass was needed. Before mutation, TLS-authenticated default,
monitor and ACL-operator identities confirmed the same preserved Redis 7.4.12 service:
`run_id=2153200cd28694f5b2dd02db5bc4652354872a67`. Immediate pre-update memory was
2,044,824 bytes, with no existing keys in populated databases (empty-dataset SHA-256
`e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`).

Only the reviewed quota script, its eleven necessary additional commands for four
existing tenant test identities, and 268,435,456-byte/noeviction settings changed.
Script SHA-1: `af22c23726b40a499280dfe86139db1a245f0e89`.
Before/after checks confirmed unchanged service run ID, identity set, credential
files, TLS CA, non-command ACL fields, key/channel restrictions, data and expirations.
An independent read-only exact assertion confirmed each test identity's 20-command
allowlist, sole own-tenant key pattern, zero channels and pinned script presence.
No credentials, certificates, resources or customer data were recreated, removed
or rotated; no service restart, CONFIG REWRITE or production activation occurred.

| Actual local verification | Result |
| --- | --- |
| Preflight/build | Actual restricted PostgreSQL 17.12 login and Redis TLS verification PASS. Linux-native /tmp/stage02hij/repo; offline Java 21/Maven, existing services/caches/fixtures; authenticator resources regenerated after clean. |
| Focused implementation evidence reused | 46 tests PASS: architecture 24, cache adapter 19, management API 3. |
| Affected Redis regression after update | **41/41 PASS**, zero failures/errors/skips: cache 14, ACL 6, control policy 2, cross-tenant integration 10, authenticated sessions 9. |
| Final clean integrated attempt | **760 tests, 759 passed, 0 failures, 1 error, 0 skips**, across 85 suites. The sole error was unchanged TenantCredentialPostgresTest.twoIndependentCoordinatorsShareCompanyPhysicalAndQueueLimits receiving a fail-closed deployment-admission rejection. Every Redis regression passed. |
| Affected recovery through Maven verify | **12/12 PASS**, zero failures/errors/skips; same unmodified PostgreSQL credential/admission suite, deadlines, assertions and database privileges. Maven verify completed packaging and coverage. The precise lower-level cause of the earlier rejection was not captured by the existing redacting adapter; no specific root cause is asserted. |
| Combined final test evidence | **760 distinct tests PASS**, zero current failures/errors/skips. All other 84 XML suite reports are byte-identical to the clean attempt; only the affected 12-test suite was rerun. The clean attempt's one error remains recorded separately; no single all-green clean-run result is claimed. |
| Packaged process security | **PASS** with actual separate OS uid: compatible web starts, privileged files denied, invalid/conflicting modes rejected, no Flyway in web, clean environment/logs. |
| Final coverage from genuine execution data | Lines **4,730/5,126 = 92.27%**; branches **2,520/3,453 = 72.98%**. Includes the clean attempt and affected recovery; no thresholds, exclusions or security controls changed. |
| CI/security/scanner evidence reused | **166/166 CI/security guards PASS**, zero failures/skips; pinned Gitleaks 8.30.1 changed-code scan: zero findings. Unchanged implementation/configuration hashes verified in workspace and Linux snapshot. Historical/all-ref Gitleaks limitations remain unchanged. |
| Resource/isolation measurements | Actual 64 KiB UTF-8 boundary, 1,024 shared entries, 8 MiB managed payload saturation, deletion/expiration recovery, 100 competing byte-quota writes (one admitted into one remaining slot), concurrent overwrite accounting, and tenant B availability while A is saturated PASS. Observed service high-water **12,996,768 bytes**, final used memory **2,090,720 bytes**, cap **268,435,456 bytes**, **zero evictions**. This is not an owner-approved production capacity/SLO measurement. |
| Preservation | 34/30 evidence sources unchanged; 48 historical proof objects independently verified; three original stash IDs unchanged; index empty. Applied migrations, PostgreSQL infrastructure, frontend, CI workflow policies and coverage thresholds unchanged. |

The initial pre-approval run's 1 failure/22 errors were caused by the old Redis ACL/
script/memory fixture and are preserved under resume/prior-blocked-*. The earlier
invalid architecture entity fixture was moved outside Spring scanning before the
final clean attempt; migration and application-context regressions pass. No tests
were removed, assertions weakened, admission deadlines extended, migration checksums
changed or application identities broadened to obtain passing evidence. The final
clean attempt's separate admission error and successful affected recovery remain
visible under resume/clean-attempt-* and resume/admission-recheck.log.

02J criterion disposition (automated evidence; **independent sign-off not claimed**):

| Criterion | Current disposition |
| --- | --- |
| P07-AC-01 | Current trusted context/UUID mapping regressions pass; new routing remains closed. |
| P07-AC-02 | Actual restricted PostgreSQL qualified-SQL/role negatives pass. |
| P07-AC-03 | Runtime privilege and central history denials pass; actual OS process boundary passes. |
| P07-AC-04 | Existing consumer/payment authority controls retained; future privileged execution remains closed. |
| P07-AC-05 | Concurrent registry/provisioning acceptance remains assigned to Stages 03–04. |
| P07-AC-06 | Current fail-closed admission passes; future registry/quarantine scenarios remain Stages 03–05. |
| P07-AC-07 | Explicit migration/allowlist guards pass; no new migration executor enabled. |
| P07-AC-08 | Applied sources unchanged and migration tests pass; unsupported nontransactional execution remains prohibited; future recovery proof is not claimed. |
| P07-AC-09 | Existing fences/credential and separate-JVM admission evidence retained; future orchestration takeover proof remains Stage 04. |
| P07-AC-10 | Existing readiness/finalization eligibility regressions pass; future registry activation stays gated. |
| P07-AC-11 | Existing exact 720-hour/idempotency regressions pass. |
| P07-AC-12 | Existing expiry/renewal/REVIEW and data-preservation semantics retained. |
| P07-AC-13 | Local host/authentication regressions pass; deployed DNS/TLS/origin/proxy/direct-backend/reassignment evidence remains a deployment gate. |
| P07-AC-14 | Actual PostgreSQL/Redis credential boundaries, sessions, quota scripts and combined cross-tenant integration pass. |
| P07-AC-15 | Existing audit/redaction controls pass; no new privileged activation or audit-completeness claim. |
| P07-AC-16 | Local cache saturation, overwrite/expiry recovery, bounded rejection and other-tenant availability pass. Existing pool-load evidence retained; owner-approved one/ten/many-company capacity/SLO acceptance remains open for its assigned later capacity stage. |
| P07-AC-17 | Current guards/process checks and all distinct test evidence pass, with the clean-attempt admission error and affected Maven recovery separately recorded. |

A01–A08 and B01 retain earlier 02B–02G evidence and documented limitations; current
regressions do not close future end-to-end gaps. A09 now has actual updated-command
containment and exact policy evidence. A10 remains a deployment gate. A11 recovery
permission assignments, independent approvers and production key custody remain
owner decisions; affected recovery capabilities stay closed. B02/B03 pass locally.
Independent security review/sign-off remains OPEN; local automated acceptance does
not supply that approval. Shared-service availability, valid-cookie replay and
Gitleaks history limitations remain residual risks. Production ingress, key custody/
recovery, aggregate capacity/SLO and delivered alerting remain separate production
gates. Hosted CI/SonarCloud verification of these unstaged changes is not claimed.
**Stage 03 remains unstarted and requires independent review and separate authorization.**

Private evidence: /tmp/stage02hij/resume/{preflight.log,service-update.log,
final-acl-policy.log,focused.log,clean-attempt.log,clean-attempt-reports/,
admission-recheck.log,final-results.json,final-process-boundary.log,final-memory.log,
final-source-hashes.json}; reused guards/scanner/preservation evidence under
/tmp/stage02hij/. Current JaCoCo XML: repo/Backend/target/site/jacoco/jacoco.xml.
This continuation changed the canonical evidence and approved running Redis fixture;
implementation/configuration sources below are unchanged from the preceding execution.

Changed paths for 02H–02J:

- `.github/scripts/redis-session-security.test.mjs`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/PlatformCustomerAdminController.java`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/application/CustomerDecisionRepository.java`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/application/CustomerDecisionService.java`
- `Backend/src/main/java/com/saaserp/erp/platform/administration/infrastructure/JdbcCustomerDecisionRepository.java`
- `Backend/src/main/java/com/saaserp/erp/shared/cache/application/TenantCache.java`
- `Backend/src/main/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCache.java`
- `Backend/src/test/java/architecturefixtures/ArchitectureViolations.java`
- `Backend/src/test/java/com/saaserp/erp/architecture/PrivilegedAccessArchitectureTest.java`
- `Backend/src/test/java/com/saaserp/erp/platform/coverage/ManagementApiCoverageTest.java`
- `Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java`
- `Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisControlAclIntegrationTest.java`
- `Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/RedisTenantCacheTest.java`
- `Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis/TenantRedisCacheIntegrationTest.java`
- `infrastructure/redis/redis-security.conf.example`
- `infrastructure/redis/users.acl.template`
- `docs/tenant/phase07-stage01-security-design.md`

Owner-only commands, after review; not executed:

```bash
cd /workspace
git add -- .github/scripts/redis-session-security.test.mjs \
  Backend/src/main/java/com/saaserp/erp/platform/administration \
  Backend/src/main/java/com/saaserp/erp/shared/cache \
  Backend/src/test/java/architecturefixtures \
  Backend/src/test/java/com/saaserp/erp/architecture/PrivilegedAccessArchitectureTest.java \
  Backend/src/test/java/com/saaserp/erp/platform/coverage/ManagementApiCoverageTest.java \
  Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java \
  Backend/src/test/java/com/saaserp/erp/shared/cache/infrastructure/redis \
  infrastructure/redis docs/tenant/phase07-stage01-security-design.md
git diff --cached --check
git commit -m "feat(tenant): enforce cache quotas and architecture boundaries"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

### Phase 07 Stage 03 — registry and safe initialization — 2026-12-12 UTC

**Local implementation and acceptance PASS. Stage 04 NOT STARTED.**
Owner explicitly authorized Stage 03 and confirmed Stage 02 hosted CI green.
This section is the canonical Stage 03 handoff. Local results do not claim new
hosted CI/SonarCloud success, independent security sign-off or production clearance.

Implemented under `platform.tenancy` with an application repository port, framework-free
state enums and an explicitly assembled infrastructure adapter. There is no HTTP
endpoint, component-scanned issuer bean, worker, scheduler or provisioning activation.
The existing `provision` execution mode still rejects startup.

| Stage 03 acceptance | Implemented behavior and actual evidence |
| --- | --- |
| Registry and lifecycle | Additive central V40 separates foundation, product resources, approved manifests, versioned event receipts, host reservations and audit. Database constraints/triggers preserve binding immutability and valid lifecycle edges; product readiness and paid periods are not activated. |
| Verified authority | Targets derive only from the existing verified billing event/current claim. Existing eligibility, payment retrieval, account/membership and selected-product checks are reused under bounded locks. Forged/stale claims and suspended authority deny. No caller tenant/schema/role/path or SQL input is accepted. |
| Safe initialization and ownership | Issuer-only fixed capability reuses unchanged Stage 02 authority issuance. One deterministic UUID schema, NOLOGIN owner/runtime/migration roles, owner-owned bootstrap marker, revoked PUBLIC/default privileges and no runtime marker/business grants. Actual native PostgreSQL ownership/replay assertions pass. |
| Idempotency and concurrency | One company foundation/job/schema identity; per-company/product immutable manifest binding; receipt unique by event/schema version. Concurrent duplicate plans converge under nonblocking company admission. Two paid products reuse the foundation; quarantining product B preserves A's resource state. |
| Migration readiness | Only approved `mobile_shop`/`salon` version 1 maps to `classpath:db/tenant-migration/foundation`; exactly one SQL file and its independent SHA-256 are pinned. Unsupported versions/products/paths reject. Tenant Flyway/history/business migration execution remains Stage 04 work. |
| Quarantine and data preservation | An existing unrecognized schema is never adopted, including matching UUID/owner naming. Quarantine persists without altering its schema OID, owner or existing objects. Recognized initialization replays validate exact marker shape/binding, ownership, object set, defaults and role paths; uncertain shared integrity quarantines resources. No drop/repair/adoption endpoint exists. |
| Controlled hosts | Exact normalized registered company host is reserved uniquely; reserved names reject. Bindings cannot be reassigned and HELD cannot silently return to RESERVED. Portal verification/ERP publication remain dormant until their later stage. |
| Audit and isolation | Service identity comes from PostgreSQL session_user; event/company/generation/manifest/correlation are recorded without credentials or claim tokens. Audit failure rolls back reservation and leaves paid time pending. Actual central, tenant and issuer logins reject table bypass, raw DDL, role assumption and unauthorized capability execution. |

The owner performed one necessary host installation using the prepared hash-pinned
PowerShell wrapper. It checked the preserved isolated container/volume/workspace/
cluster identity and applied additive installer 07 in the two isolated environment
databases without restarting or replacing resources, data, credentials or TLS.
A missing nested-definer EXECUTE permission was corrected using additive script 08
by the existing restricted central function-owner migrator. Installed 07/capability
source and applied V40 were preserved; fresh CI executes 05, 06, 07, 08 in that order.
An independent exact assertion also pins the hosted guard command including the
new Stage 03 guard. Existing setup, generated certificates, restricted identities,
scanner policies, analysis settings, timeouts and coverage thresholds remain intact.

The issuer adapter uses the accepted bounded pool/15-second whole-operation pattern,
requires at least 20 seconds of the existing 45-second billing lease and fails closed
on authority/transport errors. Production default transport requires effective
PostgreSQL-driver `verify-full` settings plus actual server SSL, rejects custom TLS
factories/hostname verifiers and honors JDBC URL override precedence. Six focused
policy tests cover downgrade/override, actual-SSL indication, transaction/pool bounds,
invalid claims and redaction. These are unit transport-policy checks; native PostgreSQL
tests reuse the separately attested isolated cluster/IP transport from Stage 02 and
do not assert deployed PostgreSQL TLS acceptance.

| Verification | Actual result |
| --- | --- |
| Service/CI preflight | Restricted PostgreSQL 17.12 identity PASS; protected Redis 7.4.12 TLS/identity, 256 MiB/noeviction and zero evictions retained. Existing services/dependency caches reused; no Docker rebuild/restart or database recreation. |
| Focused native Stage 03 | **11/11 PASS**, including ownership, replay, multi-product isolation, bounded concurrent reservation, quarantine, stale authority, host controls, immutable state, audit rollback and real-login denials. Test DDL/roles roll back; exact committed registry fixtures are cleaned. |
| Focused transport policy | **6/6 PASS** after effective JDBC URL/TLS precedence hardening. |
| Manifest and architecture | Manifest **3/3**, architecture **24/24 PASS**; all rerun in final integration. |
| Final clean offline Maven verify | **88 suites, 780 tests PASS; zero failures, errors or skips**. Linux-native `/tmp/phase07-stage03/repo`, generated authenticator resources recreated after clean. Packaging and JaCoCo completed. |
| Final Java coverage | Lines **4781/5180 = 92.30%**; branches **2556/3503 = 72.97%**. No thresholds/exclusions changed. |
| Actual packaged process boundary | **PASS**, separate OS uid: compatible web starts, privileged files denied, invalid/conflicting modes reject, no Flyway in web, clean environment/logs. |
| CI/security guards | **170/170 PASS**; final CI-hook checks **117/117 PASS** and final transport guard **4/4 PASS**. Independent exact installation/manifest/command-list assertions accompany configuration changes. |
| Source scanning | Pinned Gitleaks 8.30.1 changed-source scan and final CI/transport deltas: **zero findings**. This does not supersede documented history/all-ref limitations. |
| Installed capabilities and fixture footprint | Both isolated databases' installed initializer body matches reviewed source (SHA-256 `d9d645654b33eb10a7e88497741316b1cf6a6372974bcacc5def7f7dca4d7147`), private NOLOGIN owner and issuer-only execution. Two approved manifests; zero retained Stage 03 registry/schema/role fixtures. |
| Preservation | Every previously tracked migration and Stage 02 authority/credential source unchanged. 34/30 evidence sources byte-identical, all 48 proof objects independently verified; three stash identities unchanged; index empty. Frontend unchanged; no Git mutations or remote actions. |

Manifest SQL SHA-256:
`7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd`.
Earlier focused failures were test catalog probes correctly denied private schema
usage and the nested-definer grant fixed by 08; no privileges were relaxed for those
probes. Metadata tests use public catalog OIDs. A late transport-policy correction
required the final clean verification above; the earlier passing revision's reports
are preserved separately rather than counted as current acceptance.

**Local blockers: none.** Existing independent security review, production credential/
key custody and recovery permission assignments, deployed DNS/TLS/proxy/ingress,
capacity/SLO/alert delivery and Stage 03 hosted CI/quality-gate confirmation remain
open. No production activation, ERP admission/publication, subscription allocation,
outbox acknowledgement, migration executor, crash recovery or orchestration was added.
The initializer currently accepts only the pre-migration bootstrap marker; future
migration/history/object acceptance must use explicitly approved manifests and
fenced execution. Stage 04 still owes its lease/session-quiescence, deadline,
ambiguous-commit and migration-progress evidence. Applicable A01–A11/P07 gates remain
in force; this stage does not waive later acceptance obligations.
**Stage 03 is ready for owner review; Stage 04 needs separate authorization.**

Private evidence: `/tmp/phase07-stage03/{migration.log,bridge.log,installed-verification.log,
registry-final.log,transport-focused.log,all-guards.log,ci-hook-guards.log,
transport-guards.log,integrated.log,process-boundary.log,final-results.json,
final-source-hashes.json,preservation.json,gitleaks*.json}` and
`repo/Backend/target/site/jacoco/jacoco.xml`.

Changed paths:

- `.github/scripts/tenant-credential-pools.test.mjs`
- `.github/scripts/tenant-initialization.test.mjs`
- `.github/workflows/backend-ci.yml`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/application/TenantInitializationRepository.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/domain/TenantFoundationState.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/domain/TenantProductState.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantInitializationRepository.java`
- `Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantMigrationManifest.java`
- `Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql`
- `Backend/src/main/resources/db/tenant-migration/foundation/V1__tenant_resource_manifest.sql`
- `Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java`
- `Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantInitializationRepositoryTest.java`
- `Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantMigrationManifestTest.java`
- `Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Stage03TenantRegistryPostgresTest.java`
- `infrastructure/postgres/07_configure_tenant_initialization.sql`
- `infrastructure/postgres/08_configure_tenant_initialization_bridge.sql`
- `infrastructure/postgres/tenant_initialization_capabilities.sql`
- `docs/tenant/phase07-stage01-security-design.md`

Owner-only commands after review; not executed:

```bash
cd /workspace
git add -- .github/scripts/tenant-credential-pools.test.mjs \
  .github/scripts/tenant-initialization.test.mjs .github/workflows/backend-ci.yml \
  Backend/src/main/java/com/saaserp/erp/platform/tenancy \
  Backend/src/main/resources/db/migration/platform/V40__tenant_registry_and_initialization_contracts.sql \
  Backend/src/main/resources/db/tenant-migration/foundation/V1__tenant_resource_manifest.sql \
  Backend/src/test/java/com/saaserp/erp/platform/billing/infrastructure/ScopedPaidCompanyFixture.java \
  Backend/src/test/java/com/saaserp/erp/platform/tenancy/infrastructure \
  Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Stage03TenantRegistryPostgresTest.java \
  infrastructure/postgres/07_configure_tenant_initialization.sql \
  infrastructure/postgres/08_configure_tenant_initialization_bridge.sql \
  infrastructure/postgres/tenant_initialization_capabilities.sql \
  docs/tenant/phase07-stage01-security-design.md
git diff --cached --check
git commit -m "feat(tenant): add registry and safe resource initialization"
git push origin HEAD:refs/heads/feat/tenant-provisioning
```

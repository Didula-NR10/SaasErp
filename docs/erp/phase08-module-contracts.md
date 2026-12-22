# Phase 08 module and execution contracts

Approval update: the owner accepted Stage 01 direction and authorized Stage 02 only. [D01-D15 resolutions](phase08-owner-decisions.md) override earlier recommendations, including exclusion of suspended accounts from active/invited slot usage. Unresolved tax/legal/financial grants remain disabled; this does not authorize later stages.

Status: proposed design; [handoff and approval boundary](phase08-stage01-design.md). Preserve one Spring Boot monolith, PostgreSQL schema-per-tenant, Redis TLS/ACLs, Flyway and existing platform authority. No new service, broker or speculative plugin system.

## Ownership and acyclic dependencies

All names are proposed packages under `com.saaserp.erp.erpcore`; create only when the stage needs them. Each owns domain models, application repository/operation ports, API DTOs and infrastructure adapters. Persistence entities are not API/domain models.

| Owner | Owns | Allowed business dependencies / public contracts |
| --- | --- | --- |
| suppliers | Supplier master/contact/terms | Platform application authorization and shared technical ports only. |
| customers | Customer master/contact/credit policy | Platform application authorization and shared technical ports only; no mutable balance. |
| catalogue | Products, classifications, units, prices, tax-policy references, supplier association | suppliers existence/status contract; no supplier repository imports. |
| inventory | Balance/value, movements, counts, optional reservations | catalogue item/unit policy contract. `postMovement`, `consumeStock`, `quoteCarryingCost`, `applyCount` participate in caller transaction; no independent commit. |
| payments | Operational obligations, payment records, allocations, credit/refund capacity | customers/suppliers ownership contracts. `registerObligation`, `applyCredit`, `recordPayment`, `allocate`, `reverse` take validated document references. No dependency on sales/purchasing classes. No platform billing table writes. |
| purchasing | PO, GRN, supplier invoice/return workflows | catalogue, suppliers, inventory and payments public application contracts. Orchestrates one transaction for its own stock/payable effects. |
| sales | Sale, invoice/credit document and workflow | catalogue, customers, inventory and payments public contracts; transaction coordinator for sale posting/reversal. Never imports purchasing. |
| staff | Employee profile | Platform membership/identity application contracts; account lifecycle and role changes delegated, never recreated. |
| files | File metadata/quarantine/quota/storage lifecycle | Shared tenant ports, platform entitlements and an application-owned entity-access port. No direct imports of business persistence. |
| reports | Read models and bounded report orchestration | Explicit read contracts of preceding modules; no direct foreign persistence access. |

Diagram in words: suppliers/customers -> catalogue/payments -> inventory -> sales/purchasing -> reports (arrows describe foundational-before-consumer order, not Java imports). Files remain independent of concrete entity modules: config wires their public access checks behind the files-owned entity-access port. Business modules may request file association through files contracts; no cyclic files-to-business import.

Platform must not depend on ERP implementations; ERP core must not depend on verticals. Future verticals call core contracts and own their own tables/migrations. No vertical conditionals or unrestricted JSON attributes in core. Shared remains limited to existing technical primitives and a narrowly defined tenant unit-of-work boundary; no generic business base repository/service or universal mutable entity.

## Tenant unit of work (Stage 02 proposal)

The existing [TenantResourceQueries](../../Backend/src/main/java/com/saaserp/erp/platform/tenancy/application/TenantResourceQueries.java) exposes readiness only. Its [JDBC implementation](../../Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/JdbcTenantResourceQueries.java) owns the real authority/admission/transaction flow. Do not expose its `Connection`/schema callback to controllers or inner layers.

Introduce a small framework-independent tenant execution port in `shared.tenant.application`, implemented in infrastructure and wired by config. It accepts trusted server actor context, product/permission, bounded operation metadata and application work; it exposes no client-selected schema/connection or arbitrary SQL. Infrastructure repository adapters enlist in its current scoped connection through an infrastructure-only accessor. Application/domain depend only on their repository ports; SQL, DataSource, Hibernate Session and concrete tenant-provider types stay in infrastructure. Config composes existing platform identity/authorization adapters without platform importing ERP.

Required execution sequence:

1. Resolve the current company-bound session/host from existing security context. Require active identity/membership, exact action permission, paid product/feature and compatible core readiness. A raw UUID or cached allow does not confer authority.
2. Capture authority before asynchronous admission using the existing operation fence. Reuse the bounded generation/physical pool and canonical schema identifier. Acquire one tenant connection under installed deadline/caps.
3. Begin the actual database transaction, bind its operation token, acquire applicable central policy/approval/quota locks through reviewed fixed capabilities, and lock tenant aggregates in documented order. A check on an unrelated control connection is not sufficient to authorize a later commit.
4. Perform module operations using that same connection: snapshots, stock, obligation/payment/allocation, document numbering, idempotency completion, audit and outbox. Subcontracts cannot open independent transactions, use REQUIRES_NEW, or commit early.
5. Commit through the existing database authority recheck/locks; membership, permission, session assurance, entitlement and approval changes must fence the mutation. Any failed invariant rolls back all business effects. Sanitize errors, restore/reset state and return or evict the connection using existing ownership rules.

Use existing central authority/tenant commit protections; add narrowly reviewed capabilities only where new feature/quota/approval semantics require them. Never grant tenant roles broad platform/billing SELECT/DML. Handle role revocation/expiry both before work and at the actual commit boundary. Read transactions also require current permission and readiness; bounded reports may use consistent snapshots but cannot hold physical connections during PDF rendering, object transfers or client streaming.

## Cross-boundary atomicity

Staff-slot enforcement belongs in the platform membership transaction: invitation issue/revoke/expiry, acceptance, reactivation and owner transfer share a company quota lock and entitlement check. A tenant employee-profile update is not required to grant identity authority. Use a minimal membership-reference profile projection or idempotent reconciliation after central membership commit; missing/stale profile never grants access. Do not claim two independently committed connections are atomic.

Financial/stock workflows are wholly inside the same PostgreSQL tenant transaction. Payment recording causes no external gateway call. File storage, scanner, email and document rendering are external effects: use durable bounded outbox/tasks, idempotent object keys, quota reservations and compensation. A failed upload cannot produce an AVAILABLE file, and a failed notification cannot undo an invoice. Jobs re-establish exact tenant/actor or approved service authority; never inherit a request ThreadLocal or reuse a user token after expiry.

## Entitlement and approval consumption

Reuse [SubscriptionService](../../Backend/src/main/java/com/saaserp/erp/platform/billing/application/SubscriptionService.java), but extend enforcement through the mutation's transaction boundary for quantitative caps. `requestedTotal` is derived from locked server usage, not a request field. Paid access, feature eligibility, employee/storage limits and operation permission are independent checks. Company-wide quota must not be multiplied by enabling two products; explicit D11 rule applies.

Reuse operation-bound `OperationIntent`, step-up and dual approval. Bind company, action, document/version, quantities, currency/amount, party, reason and canonical payload digest. Consume approval in the same transaction as its intended effect through a narrowly authorized capability. Recheck actor/approver current grants, distinct identities and expiry; no blanket `approved=true`. No approval may silently bypass no-negative-stock or credit/allocation invariants.

## Audit and cache

Business audit is an allowlisted append-only event in the business transaction; lifecycle/security denials use existing security audit correlation with no fabricated success after rollback. Before/after fields exclude secrets, tokens, unrestricted notes and unnecessary personal/financial detail. Runtime roles cannot modify/delete posted audit through general DML. Audit integrity against a database administrator requires independent production preservation; a local hash chain alone cannot prove it.

Use [TenantCache](../../Backend/src/main/java/com/saaserp/erp/shared/cache/application/TenantCache.java) only for disposable bounded representations, with company/product/entity/version in logical names. Existing 64 KiB/value, 1024 entries and 8 MiB/tenant payload caps remain unchanged. Never cache a positive authorization, authoritative inventory/receivable balance or decrypted credentials. Invalidate after commit; cache failure cannot justify unsafe stock or entitlement decisions.

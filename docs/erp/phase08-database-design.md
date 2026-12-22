# Phase 08 database and migration design

Approval update: the owner accepted Stage 01 direction and authorized Stage 02 only. [D01-D15 resolutions](phase08-owner-decisions.md) override earlier recommendations, including exclusion of suspended accounts from active/invited slot usage. Unresolved tax/legal/financial grants remain disabled; this does not authorize later stages.

Status: proposed, not executable SQL. Read [decisions D02-D04/D11/D14](phase08-owner-decisions.md) before selecting types, cap rules or migration versions. Preserve current histories and all applied bytes.

## Tenant entity model

All following business tables live in the authorized company's schema. A company is not a client-selectable row discriminator. Every child reference is a local foreign key; externally supplied IDs are resolved only through the current authorized schema. Actor references use immutable platform UUIDs and a reviewed membership contract, not broad tenant SELECT privileges on platform identity tables.

| Owner / proposed tables | Keys, relationships and invariant |
| --- | --- |
| catalogue: `categories`, `subcategories`, `brands`, `units`, `tax_rules`, `products`, `product_scan_codes`, `product_suppliers`, `product_price_versions` | Product -> unit/category/subcategory/brand/tax; subcategory belongs to selected category. Tenant-unique normalized product code/SKU and scan value. Product-supplier association -> local supplier. Effective prices/taxes immutable once referenced. |
| customers/suppliers: `customers`, `customer_contacts`, `customer_addresses`, `suppliers`, `supplier_contacts`, `supplier_addresses` | Unique human code; contact phone/email not unique identity. Referenced rows archived, RESTRICT deletes. Credit limit stored as policy, debt computed by payments. |
| inventory: `stock_locations`, `stock_balances`, `stock_movements`, `stock_counts`, `stock_count_lines`; conditional `stock_reservations` | One default location initially; unique balance(product,location). Physical products only. Stock >=0, reservations >=0 and <= stock. Movement references exact source/line and original reversal movement; append-only. Unique(source kind,source line,event kind,operation ID) plus idempotency prevents duplicate effects. |
| purchasing: `purchase_orders`, `purchase_order_lines`, `goods_receipts`, `goods_receipt_lines`, `supplier_invoices`, `supplier_invoice_lines`, `purchase_returns`, `purchase_return_lines` | FK chains preserve PO/receipt/invoice matching; unique supplier invoice reference per supplier. Locked line cumulative totals enforce ordered/received/matched/returned bounds. Rejected quantities produce no inventory. |
| sales: `sales_invoices`, `sales_invoice_lines`, `sales_credits`, `sales_credit_lines` | Customer nullable only for allowed walk-in. Unique invoice number/series; snapshots of product description/unit/price/tax/cost. Credits reference original lines and cannot exceed posted uncredited quantity/value. |
| payments: `business_obligations`, `business_payments`, `payment_allocations`, `payment_events`, `obligation_events` | Obligation identifies party, direction, source kind/document and currency; source identity unique. Sales/purchasing register obligation in same transaction. Approved finite source kinds only; deferred posting validation ties source header/totals to obligation, with no orphan polymorphic reference accepted. Amounts/allocations constrained nonnegative, reversal references unique and cumulative bounds locked. |
| staff: `employee_profiles` | Unique employee code and platform membership reference per tenant. No password, role, MFA or writable paid-state copy. No profile-only account activation. |
| files: `files`, `file_entity_bindings`, `storage_reservations`, `file_jobs` | Immutable random object identity with exact tenant binding; server size/hash/scan metadata; unique job identities; quota reservation ledger tracks pending/live/derivative/deletion bytes. Approved entity kinds only and association validated against live local entity before AVAILABLE. |
| support: `business_audit`, `operation_idempotency`, `document_sequences`, `business_outbox`, `import_jobs`, `import_rows`, `export_jobs`, `core_readiness` | Tenant-scoped operation uniqueness, monotonic document series, transactional audit/outbox and bounded leased jobs. Core readiness contains manifest/schema version/digest; ordinary runtime cannot write readiness. No general ledger tables. |

Cross-module FK dependencies follow the [acyclic module contracts](phase08-module-contracts.md). SQL migration ordering accounts for them; FK existence does not authorize API access. Service items can have purchasing/sales lines but never inventory rows. Reversal events retain original references; cascading deletion of posted financial/stock/audit records is forbidden.

## Proposed representations and constraints

| Field family | Proposed representation / bounds |
| --- | --- |
| Identity and concurrency | PostgreSQL UUID; bigint nonnegative expected version; UUID actor/operation/correlation. Parent ID + line ordinal unique; child modifications require matching parent draft/version. |
| Human identifiers | Codes/SKUs <=64 characters, uppercase ASCII business codes with explicit normalization; scan payload <=256 printable characters, case preserved; names <=200, description <=4000, notes <=2000, external reference <=128. D09/D10 review. |
| Quantity | numeric(18,3), positive command quantities; unit scale0 or3 initially (D02). Reject excess precision rather than silently round quantities. Signed movement deltas separately validated. |
| Money and cost | Currency char(3), proposed LKR only. Unit prices/costs numeric(20,6); signed internal cost adjustments numeric(20,6); posted document/tender amounts numeric(18,2), intermediate BigDecimal precision sufficient to avoid overflow. Upper bounds checked before persistence. Explicit rounding D03; no `double`/`float`. |
| Time | timestamptz for events; date for business invoice/due dates derived under approved timezone rules. Preserve occurred_at versus recorded_at; backdating requires permission and does not rewrite earlier stock events. |
| State | CHECK-constrained enums/state values; posted immutability enforced by privileges/guarded mutation paths, not ORM annotations alone. |
| Snapshots | Explicit typed line/party/tax/price/cost fields. Small bounded redacted JSON only for audit change lists/document presentation metadata, never arbitrary SQL/permission rules. |

Indexes: normalized unique codes, scan values; (party,document date,id); (product,location,recorded_at,id); (document,state); (job state,next_attempt,id); (audit entity,recorded_at,id). Do not create broad indexes without a real query. Use keyset pagination for large histories; ensure each report/export filters by bounded date and supported indexed dimensions.

## Concurrency and transaction constraints

Use one actual fenced tenant connection. Publish a shared lock order for every cross-module workflow: central authority/feature/approval capability locks, tenant operation key, sorted party/credit accounts, document series/header, sorted product/location balances, obligations/payments/allocations. Operations that do not need a class omit it; none acquire an earlier class after a later class. Approval issuance and storage jobs are separate workflows with their own consistently ordered resource locks.

Lock the stock balance row before quantity/cost changes; insert missing balance through conflict-safe creation then lock. Credit exposure, cumulative returned/matched quantities, payment allocation capacity and stock counts are recomputed from locked authoritative records. Advisory locks alone cannot replace constraints. Return stable conflict on stale versions; bounded deadlock/serialization retry only after definite rollback, with same idempotency key/payload and deadline. Unknown commit returns operation reference for reconciliation, never a speculative duplicate post.

Idempotency key scope is tenant+operation kind+key, bound to canonical request digest, actor and document/version; unique insert participates in posting. Duplicate same payload returns authorized original result; changed payload409. Client timeout does not release the business identity. Retain financial effect uniqueness permanently through document/source constraints even after API response cache retention ends (D15).

Posting writes document snapshots, inventory movements/value, obligation/payment effects, audit, idempotency result and outbox atomically. Cross-table aggregate limits require transaction functions/locks and deferred constraint checks, not impossible CHECK subqueries. Stage 02 must prove new tables participate in existing operation-token/commit authority; do not grant unguarded direct DML merely because the tenant credential is isolated.

## Least privilege

Retain central runtime, tenant runtime, worker, issuer, owner and short-lived migration credential boundaries. Web processes receive no migration/issuer/storage administration secrets. Tenant roles gain only approved schema USAGE and table/function capabilities for their generation; no database CREATE/TEMP, cross-tenant rights, PUBLIC grants, history ownership or platform/billing raw writes.

Use narrow capability functions where necessary to protect posted rows, audit, readiness, numbering and central quota/approval consumption. SECURITY DEFINER functions require fixed pg_catalog-safe search_path, validated tenant/login/token binding, typed inputs, PUBLIC EXECUTE revocation, exact-role grants and no arbitrary SQL parameter. An approved posting path must recheck operation authority and invariants for raw SQL attempts as well as application requests. Test direct unauthorized DML and cross-generation/cross-schema invocation explicitly.

Existing activation V2 grants SELECT only on tenant_resource_manifest. New core runtime grants need a new reviewed activation/upgrade capability, applied both to fresh tenant runtime generations and renewed generations; never edit V2 or silently widen its caller. Audit/readiness/idempotency tables cannot be broadly UPDATE/DELETE granted. Central membership caps are enforced by platform-owned transactional capabilities, not tenant profile SQL.

## Closed manifest and fresh/upgrade execution

Current [TenantProvisioningManifest](../../Backend/src/main/java/com/saaserp/erp/platform/tenancy/infrastructure/TenantProvisioningManifest.java) pins foundation V1/V2 and the executor targets2. Preserve both resource bytes and foundation history. New ERP core migrations use an explicit core location/list with one nonconflicting tenant version sequence across foundation/core/future selected verticals, following [migration rules](../architecture/database-migrations.md). First available core candidate is V3, subject to repository-wide version allocation review at implementation. No recursive location or caller-selected path/product; current approved product IDs remain mobile_shop/salon until separately approved vertical onboarding.

1. Validate restricted database identities and current central/bootstrap history through the existing execution modes; never migrate from web startup or grant CREATE to bypass bootstrap.
2. Verify signed/reviewed source digest, explicit resource list/order, installed prerequisite histories, assigned schema/owner/job identity and supported product manifest.
3. Fresh path: initialize existing foundation V1/V2 normally, then apply the approved pending core sequence in dependency order. Upgrade path: validate foundation and any supported partial core history, then apply exactly pending migrations. Never baseline unknown populated schemas or repair unexplained checksums.
4. Keep incompatible tenants closed for the affected feature. Reuse bounded leased jobs and current writer fencing; quiesce affected transactions before DDL. Group transactional scripts where supported; chunk manifest work within existing deadlines, not by raising them. If a required DDL cannot meet bounds, stop for a reviewed operational plan.
5. Validate Flyway checksums/pending list, exact core objects/grants/invariants and new activation hook; atomically attest core readiness through privileged capability. Do not overwrite the accepted foundation manifest digest/version merely to claim core readiness. Represent core version/digest separately and bind its acceptance in central operation issuance/commit checks.
6. Retry after failure from proven history; revoke stale readiness/generation authority and reconcile. A compatible old core read path may remain only if explicitly versioned and proven safe. No READY from partial data or grant installation.

Every introduced migration needs fresh and populated upgrade tests early, including foreign owner, unexpected predecessor, failed grant, interrupted job, missing resource and existing corruption. Central platform/billing and tenant histories remain separate; archive retired checksums/attestation evidence, never rewrite acceptance receipts.

## Central version collision - explicit decision D14

Platform base is V48 and an unapplied V49 expansion migration is reserved outside normal installed resources. Applying a new normal-stream V50 while leaving V49 inactive would strand a later V49 under outOfOrder(false); neither auto-installing V49 nor weakening ordering is acceptable.

Recommendation for owner review: a small, explicit independently versioned Phase 08 central-capability stream/history in the existing platform schema, with prerequisite baseV48, its own attested source list and exact initialization order, while the base platform stream remains V48 and pending V49 unchanged. It must be reviewed for interaction with future V49 predecessor checks; no overlapping replacement of expansion-sensitive functions without a compatible additive expansion design. This adds no database/server/role authority. If rejected, owner must approve another sequencing solution before central Phase 08 migrations are implemented. Do not simply assign V50, renumber pending V49, or enable out-of-order migration.

D14 approval includes updating privileged central migration mode, attestation/compatibility contracts, fresh bootstrap scripts, independent predecessor pins, CI and tests consistently for the chosen stream. It is a design blocker, not permission to alter any of them now.

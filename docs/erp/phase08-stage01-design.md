# Phase 08 Stage 01 - canonical design handoff

Status: Stage 01 scope/architecture/plan OWNER APPROVED, 2026-12-15 UTC. Stage 02 execution is authorized within the current user instruction; Stage 03 is not. See [current decision resolutions](phase08-owner-decisions.md) and the [Stage 02 handoff](phase08-stage02-execution.md).

The owner approved the functional scope in the supplied "Phase 08 - Stage 01: Approved ERP Functional Scope and Technical Design" request. The Stage 00 audit is the preceding read-only conversation response, not a previously committed document. This handoff records its relevant findings without inventing a historical acceptance receipt. Architecture direction and the staged plan are now owner approved. Unresolved policy details remain proposals; none is installed behavior or an implied tax/legal approval.

## Authority and document map

Read with [AGENTS.md](../../AGENTS.md), [roadmap crosswalk](../security/security-requirements-traceability-matrix.md#roadmap-and-workstream-crosswalk), accepted [ADR-0001](../adr/0001-modular-monolith.md), [ADR-0002](../adr/0002-schema-per-tenant.md), [ADR-0003](../adr/0003-clean-architecture.md), [ADR-0004](../adr/0004-authentication-and-session-architecture.md), [security requirements](../security/security-requirements.md) and [security acceptance](../security/security-acceptance-criteria.md). These retain authority; this design does not copy or waive them.

| Deliverable | Canonical document |
| --- | --- |
| Functional specification, field dictionary and prototype comparison | [Functional scope](phase08-functional-specification.md) |
| Module ownership, ports and transaction authority | [Architecture](phase08-module-contracts.md) |
| Entities, constraints, grants, fresh/upgrade paths | [Database design](phase08-database-design.md) |
| REST, permissions, plan features and bounded resources | [API contracts](phase08-api-authorization.md) |
| State machines, calculations, allocation and recovery | [Workflows](phase08-workflows.md) |
| Consolidated business/security recommendations needing approval | [Decision register](phase08-owner-decisions.md) |
| Stage map and measurable acceptance | This handoff, below |

## Approved scope and retained exclusions

Deliver shared catalogue/inventory; customers; suppliers; purchasing/GRNs/supplier invoices; sales/invoices; customer receipts and supplier payment recording; staff through platform membership; reports; private files; tenant audit; bounded CSV import/export and barcode/QR/document contracts. All financial and stock effects must be auditable and atomic inside their business transaction. Object storage uses a separately documented reservation/compensation protocol, never a claimed distributed database transaction.

Exclude a full general ledger, payroll, biometric attendance, advanced warehouses, vertical implementation and frontend integration. Do not implement IMEI, repair, salon appointment or vehicle-specific fields in shared core. Shared contracts must support future Salon, Bookshop, Mobile Shop and Vehicle consumers without adding those consumers now. ERP tender records are wholly separate from subscription billing and are not payment-gateway settlement proof.

The owner now approves LKR, no negative stock, weighted average, one location, controlled credit/partial payment, audited reversals and UTC/Colombo. Ten active/invited accounts includes the owner; suspended accounts cannot operate and reactivation must atomically reacquire quota. Exact partial/unresolved policy resolutions are in D01-D15. No unresolved commercial, tax or refund policy may be silently inferred from prototype behavior.

## Reused foundation and Stage 00 findings

Source inspection found empty `erpcore`/`verticals` implementations and placeholder `db/migration/tenant/core` directories. Reuse the existing platform identity/membership, authorization/step-up/approval, billing entitlement, tenant credentials/admission/commit fence, scoped Redis cache and audit contracts. The current tenant execution contract exposes readiness, not a general ERP unit of work. The migrator targets only foundation V2; its closed manifest, activation grants and readiness digest cannot automatically accept core tables. These are explicit Stage 02 deliverables, not reasons to bypass existing guards.

Browser stock/POS/supplier/HR/accounting storage is prototype evidence only. Existing billing money supports positive two-decimal LKR subscription charges and is not a reusable model for all ERP quantities, zero balances, returns or costs. Existing architectural guards permit empty ERP packages; add meaningful contract checks as modules appear.

## Implementation stage map (proposed; follows Stage 00)

Stages may have bounded subpackages; no stage may expose a feature before its applicable security and migration criteria pass. Shared files are delivered in Stage 07; product image association remains unavailable until then, without removing it from final scope.

| Stage | Work and dependencies | Required measurable exit evidence |
| --- | --- | --- |
| 01 - functional/technical design | These seven documents; all approved scope mapped; decisions D01-D15 | Owner records accepted/changed/deferred decisions and approves a bounded Stage 02 package. Unresolved policies remain visible; affected behavior remains closed. |
| 02 - execution and migrations | Define application-facing tenant unit of work, additive versioned core manifest, secure runtime grants/commit fences; prepare approved plan/permission records | Fresh bootstrap plus upgraded foundation fixtures converge on identical core schema/grants; original checksums preserved. Foreign schema, stale readiness, revoked membership, expired plan, malformed principal, migration failure and cross-database access all fail closed. Crash/retry cannot assert READY early. No V49 activation. |
| 03 - master data and staff | Catalogue/tax/unit references, customer/supplier records, employee profiles; approved atomic platform slot policy | Uniqueness and tenant-owned references enforced; service items cannot produce stock; archive preserves references; import validation cannot bypass use cases. Simultaneous invitations/activation/reactivation never exceed min(10, purchased cap), including a two-process test. Last-owner protections remain. |
| 04 - inventory | Opening stock, receipts, movement history, counts/adjustments, cost and low-stock events; catalogue dependency | Synchronized competing issues preserve on-hand >= 0 and reserved <= on-hand; same idempotency key produces one movement; changed payload rejects. Quantity and inventory value reconcile exactly using approved cost rules. Count conflicts require rebase/recount; rejected goods add zero saleable stock. |
| 05 - purchasing | PO approval, receiving/GRNs, matching supplier invoices, returns and payments; inventory/payments contracts | Partial/full/rejected receipts and duplicate delivery reconcile to PO quantities. One posting atomically records stock/cost/payable/audit/idempotency; injected mid-operation failure leaves none. Concurrent supplier invoice/return/payment cannot overmatch, overreturn or overallocate. |
| 06 - sales/invoicing | Physical/service lines, snapshots, authorized pricing/credit, invoice and payment allocation, return/reversal documents | Client price/total/role/paid claims cannot authorize effects. Concurrent finalization cannot oversell, breach credit limits or reuse invoice numbers. Approved rounding vectors match exactly; original cost/price snapshots survive master changes. Replay, changed approval, same-person approval and revoked approver create zero unauthorized financial effects. |
| 07 - reports/files/bulk/documents | All approved reports; private image/attachment lifecycle, CSV, bounded export and label/invoice/receipt contracts | Reports equal source movements/obligations/allocations for fixed fixtures. Foreign files and quarantined/oversized/polyglot/traversal inputs fail; absent scanner denies availability. Concurrent uploads cannot exceed quota; crash cleanup restores reservations. Export formula injection and unauthorized cost/PII fields blocked; output deterministic for same committed revision. |
| 08 - integrated acceptance | Final source, applicable native/security/architecture guards, scanners, fresh/upgrade/artifact checks | Required Maven verify passes once after stabilization; no additional test exclusions. New-code coverage >=85%, duplication <=2.5%, reliability A and security A targeted and measured remotely; never change existing thresholds to obtain PASS. All fixtures reconcile/close, migration bytes preserved, source/report binding recorded. Hosted-only checks explicitly distinguished. |

Stage 05 may introduce the payments contract needed for supplier records; Stage 06 completes customer workflows. A contract cannot be treated as a delivered endpoint until its tests and grants exist. Within each stage run focused changed-behavior/negative tests, relevant guards and early fresh/upgrade checks; reuse unaffected Phase 07 evidence. Stage 08 runs one final integrated verification; repeat only checks invalidated by subsequent changes. No test runs are performed by this documentation task.

Security traceability: SEC-AUTHZ-002/004/006/007 (object, feature and approval authority); SEC-BUSINESS-001/004 (money and inventory); SEC-API-005/006 (idempotency/uploads); tenant controls and AC-01/02/13/18/19 remain mandatory. Exact canonical positive/negative criteria are not replaced by stage summaries.

## Preserved acceptance and gates

The [Phase 07 handoff](../tenant/phase07-stage01-security-design.md) and [912-test local receipt](../tenant/evidence/phase07-sonar25/verification.json) are historical evidence, not new Phase 08 execution. Preserve original 840-test launch and subsequent 912-test correction acceptance and 20/40-user results. Installed V48: 2 physical/company, 24 global tenant physical, runtime control1 + worker1, 12 in-flight/company, 25 generations, queue64, acquisition deadline2s; PostgreSQL100/reserved3. No policy changes are authorized here.

V49 (8/company, 56 global tenant physical, runtime2 + worker1) remains pending and inactive. Memory approval, native TenantIdleReclamationPostgresTest and 100-user expansion acceptance remain mandatory outstanding expansion gates. BR-LAUNCH-STAFF-10 stays outstanding until Stage 03 enforcement is verified. Existing provider/legal/merchant, independent security review, ingress/TLS/ACL, backup/restore, signing and operational production gates remain outstanding. Read-only Stage 00 and this design authorize no production exposure.

The most recent read-only Sonar review in the conversation reported coverage85.5%, duplication1.2%, 19 FIXED/10 OPEN, reliability E/security D, no hotspots; ten individual owner dispositions were pending. This task does not refresh remote state or claim those gates closed. Current [Sonar disposition evidence](../security/phase07-sonarcloud-quality-gate.md) remains unchanged. Phase 08 target metrics do not amend the existing gate configuration.

Retain the existing 20-user global launch scope and ten-account/company business bound. New financial workflows may invalidate applicability of the old workload evidence; document that assessment before release and seek a bounded, relevant verification plan then. Do not restart discovery or treat 100-user acceptance as PASS.

## Task verification, changes and next action

Documentation-only source/contract inspection and local link/format review; no Maven, capacity, database, infrastructure or scanner execution. Cloudflare vendor documentation was read for storage feasibility; no services/accounts purchased or provisioned. Only the seven Markdown files listed above are new. No applied migrations, frontend, historical evidence, scanner settings, dependencies or Git state were modified.

Historical Stage 01 stop condition was satisfied by the subsequent owner approval. Current implementation/evidence boundaries are recorded only in the Stage 02 handoff; original Stage 01 documentation-only verification remains a historical fact, not a claim that Stage 02 ran no tests.

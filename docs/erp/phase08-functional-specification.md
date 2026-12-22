# Phase 08 functional specification and field dictionary

Status: capability scope approved; representation/policy details follow the [current owner resolutions](phase08-owner-decisions.md), with unresolved policies disabled. See [canonical handoff](phase08-stage01-design.md) for exclusions and stage acceptance. No schema or endpoint is implemented by this document.

## Representation conventions

All business IDs are UUIDs issued by the server; human codes are separate identifiers, unique within the tenant after explicit normalization. Existing platform account/membership IDs remain authoritative. API quantities/money are decimal strings, never binary floating point. Proposed SQL/precision, length and request bounds are in [database](phase08-database-design.md) and [API](phase08-api-authorization.md) designs; D02/D03/D10 must be approved before implementation. REQUIRED means required in the applicable command, not on every draft.

Common master fields: `id`, `code`, `status` (ACTIVE/ARCHIVED), `version`, `created_at`, `updated_at`, `created_by`, `updated_by`; server-owned, except supplied human code on creation. Audit timestamps are UTC instants; presentation defaults to Asia/Colombo (recommended D01). Draft documents may be edited with expected version; posted snapshots cannot be overwritten. Financial totals, balances, usage, actors, status transitions, approval state and cost snapshots are computed/assigned by the server.

## Catalogue and inventory (F-CAT, F-STOCK)

| Record | Fields | Rules/behavior |
| --- | --- | --- |
| Product/service | UUID, code, SKU, name, description, `type` PHYSICAL/SERVICE, category/subcategory IDs, optional brand, base unit, status, audit fields | Code/SKU unique tenant-wide; category/subcategory relation validated. Name required, description plain text; no vertical field bag. Archive referenced records. |
| Scan identifiers | ID, product ID, kind BARCODE/QR, value, symbology, primary flag | Exact normalized lookup; tenant-unique value; no embedded authority, price or executable URL. Recommend one primary barcode and optional aliases, generated QR carries opaque product code. Label contract includes payload, display text and template version; no printer SDK. D09. |
| Prices | Purchase, selling, minimum and wholesale price, currency, tax category ID, effective/version metadata | Nonnegative proposed; catalogue purchase price is a default, not stock valuation. Floor/discount permissions use current policy; finalized lines retain historical price/cost/tax snapshots. No tax rates inferred. |
| Classification | Category(code,name), subcategory(category ID,code,name), brand(code,name), unit(code,name,quantity scale), tax category(code,name,effective rule reference) | Tenant-owned references, archive not cascading delete; no unit conversions initially. Tax definitions require D03. |
| Product supplier | Product ID, supplier ID, supplier item code, last quote/currency/effective time, preferred flag | Multiple suppliers supported; transaction cost history is immutable and distinct from editable quotes. |
| Image association | Product ID, file ID, order, primary flag, alternate text | Only available private scanned files; no external image URL fetching. Files delivered in Stage 07. |
| Stock balance | Product/location ID, on-hand, reserved, total carrying value, derived weighted-average cost, version, last movement | One tenant default location proposed. Services have no balance/movements. On-hand and available cannot be negative; no balance-edit endpoint. Reorder quantity is product/location policy. |
| Stock movement | ID, product/location, kind, signed quantity/value, source document/line, original movement link, cost snapshot, reason, actor, occurred/recorded time | OPENING, RECEIPT, SALE, DAMAGE, SALES_RETURN, PURCHASE_RETURN, ADJUSTMENT; COUNT creates adjustment. Immutable after posting; exactly-once source identity. |
| Count/adjustment | ID/number, location, cutoff/version, product lines, expected/counted quantity, delta, reason, approval, status | Count freezes an observed version; concurrent movements require explicit rebase/recount. No last-write-wins balance replacement. |
| Reservation (conditional) | ID, product/location, quantity, source, expiry, state/version | Only if an approved workflow needs stock holds. Do not introduce background reservations for ordinary draft sales. Creation/consume/release transactional; expiry never substitutes for a stock check. D05. |

Provide opening stock, receipts/rejected goods, sale deductions, damage, returns, authorized adjustments, counts, reconciliation, movement history, weighted-average valuation and low-stock notifications. Opening stock requires cost evidence and one idempotent opening batch, not a mutable opening balance. Alerts use the existing bounded notification/outbox contracts; delivery failure cannot undo committed stock.

## Customers and suppliers (F-PARTY)

| Record | Fields | Rules/behavior |
| --- | --- | --- |
| Customer | UUID/code, INDIVIDUAL/BUSINESS, display/legal name, phone(s), email, addresses(type,lines,city,postal code,country), optional registration/tax identifiers, credit limit, payment-term rule, notes, status/audit | A name is required for a named customer; phone/email not identity keys. Tax/registration optional subject to approved invoice law. Validate lengths/format; notes plain text, restrict PII access. |
| Supplier | UUID/code, legal/display name, contact person(s), phone/email, addresses, registration/tax details, payment terms, notes, status/audit | Tenant-local uniqueness on code, not shared telephone. Product association and purchase price history exposed through contracts. |
| Party statement | Party ID, period/as-of, opening balance, debit/credit document references, allocations/reversals, closing balance | Derived from posted obligations and payments, never a writable `balance` field. Customer purchase/payment history and supplier purchase/return/payable history are paginated. |
| Walk-in sale | No customer ID; optional minimal receipt contact snapshot | Recommend immediate full settlement; named customer required for credit or later allocations. No synthetic globally shared customer; D06. |

Credit limit and payment terms are policies, not current debt. Current exposure is computed under locks at posting. Archived parties retain historical documents and settlement access but cannot receive new purchases/credit. Duplicate suggestions must not reveal another tenant's contacts.

## Purchasing (F-BUY)

| Record | Fields | Rules/behavior |
| --- | --- | --- |
| Purchase order | UUID/number, supplier ID, dates/expected delivery, currency, state/version, terms, supplier reference, delivery charge, notes, approval digest | Lines contain product/service, quantity, unit, quoted unit cost, line discount and tax rule. Totals server-calculated. No stock/payable from a draft PO. |
| PO line | UUID, product ID, description/unit snapshot, ordered/received/rejected/returned quantities, cost/discount/tax snapshots | Received totals derive from GRNs; no client update of cumulative quantities. Physical and service receipt rules differentiated. |
| GRN/receipt | UUID/number, PO ID (recommend required initially), supplier/delivery reference, receipt time, receiving actor, accepted/rejected lines, reason, status | Each line links PO line; accepted quantities and rejected quantities explicitly recorded. Only accepted physical units affect saleable stock. Partial/full receipt computed from approved PO. |
| Supplier invoice | UUID/number, supplier invoice reference/date, due date, supplier ID, matched GRN/PO lines, costs/discounts/taxes/delivery allocation, totals, state | Uniqueness scoped supplier/reference; cannot duplicate payable or match quantities twice. Price differences need D04/D07. Service invoice references service receipt evidence. |
| Purchase return | UUID/number, supplier/receipt/invoice line links, quantity, reason/disposition, original and current cost snapshots, supplier credit reference, approval/state | Prevent overreturn and stock below zero; physical shipment and payable credit distinct documented events. No inferred supplier credit from rejected delivery. |
| Supplier payment | Payment record plus allocations to supplier obligations | Uses business payments below, not platform payment gateway or subscription tables. |

## Sales and business payments (F-SELL, F-PAY)

| Record | Fields | Rules/behavior |
| --- | --- | --- |
| Sale/invoice | UUID/number, customer ID or walk-in, dates/due date, LKR, state/version, lines, totals, terms, contact snapshot, employee actor, pricing policy version | Multiple physical/service lines; barcode/QR resolves product. Number allocated only on posting; draft UUID never a legal number. Finalized invoice cannot be deleted. |
| Invoice line | UUID, product/service ID, description/unit, quantity, list/applied/wholesale/minimum price snapshots as relevant, discount policy/result, tax category/rate/base/amount, net/gross, inventory cost snapshot | Only authorized price overrides; server re-evaluates catalogue/policy at posting. Cost is server-derived carrying cost, not user input or catalogue purchase default. Cost fields require cost permission. |
| Sale return/credit/reversal | UUID/number, original invoice/line, quantity, reason, restock/damage disposition, approved credit and original cost, state, actor | Cumulative return <= sold net unreturned quantity; partial credit and full reversal retain original documents. Refund cash is a separate linked payment-out event. D04/D08. |
| Business payment | UUID/number, direction IN/OUT, customer/supplier ID (or linked walk-in invoice), date/time, amount/currency, CASH/CARD/BANK_TRANSFER, external reference, masked nonsecret note, state/version, reason | Recording a card/bank payment is an authorized assertion, not external settlement verification. Never store PAN, CVV, bank credentials or provider secrets. |
| Allocation | UUID, payment ID, obligation ID, amount, created/reversed event links, actor/time | Same tenant, party, currency and compatible direction; no more than available payment or outstanding document. Partial and multiple allocations allowed. |
| Receipt/document contract | Document ID/kind, number, issuer/party snapshot, line/tax/totals, allocations, UTC instant/timezone, revision/template version, checksum | Invoice, credit note, payment receipt, GRN and barcode/QR label representations; private generated PDF/print contracts, no frontend or printer integration. |

No full accounting ledger is introduced. Operational stock-value events and receivable/payable/allocation records exist solely to preserve these workflows and reconciliation. Gross profit is net recognized sales less posted inventory cost, with returns/approved cost adjustments; service cost attribution requires D12 and cannot silently be reported as known margin.

## Staff, reporting, files and audit (F-STAFF, F-REPORT, F-FILE, F-AUDIT)

| Capability | Fields/output | Required boundary |
| --- | --- | --- |
| Employee profile | UUID/code, platform membership/account reference, display name, optional authorized work contacts, profile status, timestamps | No password/MFA/session/role duplication; platform owns lifecycle/roles. Codes unique; active access requires current membership. Ten-account and purchased-cap enforcement on every platform slot-changing path. |
| Reports | Sales by date/item/staff; stock/on-hand/movements/reorder; valuation; purchases/receipts; customer/supplier balances/statements; payments by tender; gross profit; returns; staff activity; audit | Bounded filters, stable pagination, approved timezone boundaries, as-of and calculation version. Protect costs, credit data and staff/PII separately; no payroll or attendance calculation. |
| File | UUID, private object key, original sanitized name, declared/detected MIME, raw/stored bytes, original/stored SHA-256, scan result/version/time, compression metadata, entity binding, creator/time, retention/deletion state | Backend generates keys; quarantine before scan; no public bucket, arbitrary path/URL, or trusting client MIME/hash. Authorized downloads only. |
| Audit event | UUID, tenant, actor/account/membership, action, entity type/ID, UTC time, allowed before/after changes, reason, outcome, correlation, operation/document ID | Append-only ordinary runtime API, redacted allowlist, separate denied-action evidence where business transaction rolls back. No secrets or full uploaded content. |
| CSV job | UUID, template/version, direction, checksum/file ID, entity type, limits, row results, actor, state/progress | Validate schema/headers/references/permissions; staged errors, row idempotency and explicit partial completion. Export formula-safe data. No direct bulk SQL bypass. |

## Existing frontend comparison (read-only; no UI change)

| Source evidence | Present prototype | Gap / disposition |
| --- | --- | --- |
| [stockStorage.js](../../Frontend/src/stockStorage.js) | Receipts, supplier/PO/branch strings, buying/selling price, IMEI device rows, sold/returned tracking | Browser persistence, name-based matching and per-device costing do not provide UUID/FK stock, weighted average, transaction locks, counts, reservations, tax or audit authority. IMEI/branch expansion remains vertical/advanced scope, not copied into core. |
| [posStorage.js](../../Frontend/src/posStorage.js), [PosPanel.jsx](../../Frontend/src/components/PosPanel.jsx) | Customers/contact snapshots, sales, sequential browser invoice labels and refund UI flows | Client numbers/totals/status and phone dedup are untrusted. Need backend numbering, walk-in rules, credit control, payment allocations, partial settlement, immutable line cost/tax snapshots and atomic stock effects. |
| [supplierStorage.js](../../Frontend/src/supplierStorage.js), [Views.jsx](../../Frontend/src/components/Views.jsx) | Supplier contacts/address/tax/payment terms; browser balance initialized zero; purchasing/receiving screens | No authoritative payable statements, invoice matching, price history, approval or partial/rejected receiving state machine. Shared phone is not a unique supplier identity. |
| [hrStorage.js](../../Frontend/src/hrStorage.js), [roleStorage.js](../../Frontend/src/roleStorage.js) | Employee names/codes, locally editable roles and phone/laptop/accessory commission categories | No platform membership/permission linkage or atomic quota. Preserve UI; commissions/payroll and vertical categories are outside this phase. |
| [accountingStorage.js](../../Frontend/src/accountingStorage.js), Views.jsx | Browser debit/credit entries and report tables | Full ledger remains excluded. Do not import these entries as accounting truth or claim ERP payment records are a general ledger. |
| [data.js](../../Frontend/src/data.js), shared components | Navigation, demo reports, search/dialog/formatting and vertical repair/warranty views | Useful future Phase 10 presentation assets; no verified report exports, secure object storage, barcode/QR service contract, entitlements or backend CRUD inferred from screen presence. |

All prototype files remain unchanged. Any future data import must be an explicitly authorized, validated source conversion with reconciliation, not automatic trust of localStorage.

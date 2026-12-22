# Phase 08 API, entitlement and file contracts

Approval update: the owner accepted Stage 01 direction and authorized Stage 02 only. [D01-D15 resolutions](phase08-owner-decisions.md) override earlier recommendations, including exclusion of suspended accounts from active/invited slot usage. Unresolved tax/legal/financial grants remain disabled; this does not authorize later stages.

Status: proposed endpoints/permission mappings, not existing grants. [Decisions D08-D11/D13](phase08-owner-decisions.md) govern limits and role assignments. Follow existing authentication, CSRF, Origin/Host and deny-by-default filters; do not introduce JWT or API-key browser authentication.

## Common request/response contract

Prefix `/api/v1/erp`. Company comes only from the existing authenticated company-bound session, not an accepted `tenantId`/schema/header or query parameter. Product is server-validated against the company's provisioned paid product; an explicit product selector can narrow authority but never select another tenant or grant new product access. Every object/reference is resolved in that authorized company. Unknown/foreign objects return consistent404 without existence leakage; missing authentication401, forbidden action403, invalid format400, stale state/duplicate-different-payload/invariant conflict409, validation422, quota/rate429, unavailable dependencies503. Preserve established error envelope/redaction and correlation; no stack trace, SQL, credentials or sensitive snapshots.

POST creates201+Location; successful commands200 with ID/version/operation reference; bounded asynchronous jobs202+status URL. GET returns DTOs, never entities. Mutating edits/transitions carry expectedVersion (`If-Match` where used); posting/payment/return/approval/CSV commit/upload finalize require Idempotency-Key. The server binds canonical body, operation and actor; UI totals/snapshots are advisory inputs or rejected fields. Unknown writable fields rejected; response costs/PII selected by permission, not merely hidden in UI.

## Endpoint groups and action permissions

Routes below use plural collections, UUID `{id}`, action subresources and typed request/response DTOs. `GET /{collection}` and `GET /{collection}/{id}` are supported where appropriate. No generic table, SQL, schema, file-path, paid-state or arbitrary state-update endpoint.

| Collection / command | Permission (exact proposed COMPANY scope) | Feature / extra checks |
| --- | --- | --- |
| `/products`, `/categories`, `/subcategories`, `/brands`, `/units`, `/tax-rules`; POST/PATCH/archive | `erp.catalogue.read`, `erp.catalogue.write` | `erp.catalogue`; tax edits additionally `erp.catalogue.tax`, step-up and D03 effective rules; no edits of referenced historical rules. |
| `/products/lookup?code=...`, `/products/{id}/labels` | `erp.catalogue.read`, labels additionally `erp.catalogue.labels` | `erp.catalogue`; bounded payload/template, no arbitrary URLs/printer scripts. |
| `/customers`, `/customers/{id}/statement`, history | `erp.customers.read`, `erp.customers.write`; credit policy `erp.customers.credit` | `erp.customers`; credit changes step-up/audit; statement needs reports/financial field rights. |
| `/suppliers`, product association/history/statement | `erp.suppliers.read`, `erp.suppliers.write` | `erp.purchasing`; payables/cost fields need `erp.reports.cost`. |
| `/inventory/balances`, `/inventory/movements`, `/inventory/valuation` | `erp.inventory.read`; valuation `erp.reports.cost` | `erp.inventory`; no balance PUT. |
| `/inventory/openings`, `/inventory/adjustments`, `/inventory/counts`; submit/approve/post | `erp.inventory.write`, approve `erp.inventory.approve` | `erp.inventory`; typed reason, exact quantity/value digest, stock constraints; damage/adjustments use D08 controls. |
| `/purchase-orders`; submit/approve/cancel/close | `erp.purchasing.read`, `erp.purchasing.write`, `erp.purchasing.approve` | `erp.purchasing`; approval bound to supplier, lines and totals. |
| `/goods-receipts`; post; `/supplier-invoices`; post; `/purchase-returns`; approve/post | `erp.purchasing.receive`, `erp.purchasing.invoice`, `erp.purchasing.return` plus read | `erp.purchasing`; referenced PO/GRN ownership, remaining quantities, tolerance/valuation. |
| `/sales-invoices`; draft/edit/post; documents/history | `erp.sales.read`, `erp.sales.create`; credit sale additionally `erp.sales.credit` | `erp.sales`, credit additionally `erp.credit`; floor/tax/credit/stock rules and version checks. |
| `/sales-invoices/{id}/discount-approval`, `/sales-credits`; approve/post | `erp.sales.discount`, `erp.sales.refund`; approval `erp.sales.approve` | `erp.sales`; operation-bound step-up/independent control per D08, no direct arbitrary finalized PATCH or DELETE. |
| `/customer-receipts`, `/supplier-payments`; post/allocate/reverse | `erp.payments.read`, `erp.payments.record`, `erp.payments.reverse` | `erp.payments`; party/direction/currency, allocation/refund capacity, independent reversal approval. No external charge execution. |
| `/employees`; profile edit/read | `erp.staff.read`, `erp.staff.manage` | `erp.staff`; EMPLOYEES cap via platform membership, no role/password fields in profile API. Invitations/account lifecycle use existing platform endpoints, not duplicated ERP endpoints. |
| `/reports/{kind}`, `/exports`, `/imports`; validate/commit/status | `erp.reports.read`, export `erp.reports.export`; import `erp.imports.write` plus every affected write permission | Domain feature for each row/report; separate `erp.reports.cost`/`erp.reports.pii`/`erp.audit.read` for sensitive fields. |
| `/files`; upload/finalize/associate/download/delete | `erp.files.read`, `erp.files.write`, `erp.files.delete` plus associated entity permission | `erp.files`, STORAGE_BYTES cap, quarantine/retention/current entity access. |
| `/audit-events` | `erp.audit.read` | `erp.audit`; bounded filters, redacted output and access audit. No audit edit/delete API. |

Existing `erp.inventory.read/write`, `erp.customers.read/write`, `erp.sales.read/create/discount/refund`, `erp.staff.read/manage`, `erp.reports.read` originate in platform V5. All new codes require reviewed additive registration/role mapping, not assumed grants. Proposed codes fit current `erp.[a-z]+.[a-z]+` operation-fence shape; the nested URL inventory path does not become a deeper permission string.

## Proposed default role mapping (D08 approval required)

| Role | Recommendation; not installed behavior |
| --- | --- |
| OWNER | Tenant operational permissions including staff/credit/financial reporting; sensitive actions still need step-up and distinct approver where required. No platform administrator/provider authority. |
| ADMIN | Master data, stock/purchasing/sales operations and staff management as explicitly approved; cost/PII/financial reversal/approver grants require separate review. |
| MANAGER | Operational read/write and designated approvals, never self-approval; no membership/security administration by inference. |
| CASHIER | Catalogue lookup, customer minimum fields, sales create/read and customer receipt recording; no cost/profit, supplier payments, credit-policy edits or unapproved refund/discount. |
| EMPLOYEE | Default minimum authorized reads; no posting or file/export breadth from the role name alone. |

No role has unconditional write authority merely by name. Reuse the live PostgreSQL permission map and revoked/changed grants; independent approval cannot be bypassed for a one-person company. If no eligible independent approver exists, the guarded action stays unavailable pending an owner-approved policy, never silent self-approval.

## Plan-feature matrix and quota checks

Feature identifiers above are proposed immutable catalogue feature codes, not granted paid capabilities. Reuse published plan versions and current paid intervals; do not change purchased historical terms or silently enable all ERP features for existing paid companies. D11 approves a compatibility mapping for existing plans, quantities and company-wide cap aggregation. Unknown/missing feature denies until explicit mapping or approved new plan version exists. Adding a new ERP product to closed product manifests is separate work; shared code supports future verticals without enabling bookshop/vehicle now.

The same product/feature/permission must hold at actual commit, including any derived inventory/payment suboperation. An outer sales permission allows only that sale's bounded internal stock/payment effect, not public stock adjustment or arbitrary supplier payment. Internal operation capabilities bind source document and exact effects; they must not require granting cashier a broad inventory-write permission or permit arbitrary caller-chosen callbacks. Stage 02 specifies/test-proves this composition.

EMPLOYEES and STORAGE_BYTES remain canonical plan limit kinds. Effective staff ceiling=min(10, approved purchased employee cap), computed centrally under lock for every slot-changing path. Never sum limits across products unless D11 explicitly approves it. Storage quota includes temporary reservations, original/derived objects and pending deletion until deletion confirmed. Feature quantity caps must be backed by server usage counters/event facts in the same transaction, not trust `requestedTotal` from API.

## Proposed finite limits (D10; existing lower limits always win)

Page size default25/max100, stable sort allowlist and keyset cursor; search <=200 characters; default report range31 days/max366 days with bounded supported filters. Draft/post <=100 lines, each string per dictionary, JSON <=256 KiB subject to existing stricter request limit. Barcode lookup exact max256 characters. CSV <=500 rows/1 MiB, batch<=100 rows, one active import and one export per tenant, export <=10,000 rows/10 MiB. No ZIP import or unbounded query. Finite configurable worker/global queues require measured resource review within existing policy before exposure, not assumed extra pool connections.

Propose one globally leased active bulk/render/scan task and at most eight queued tasks across processes, reusing runtime admission for short database steps. Use a nonprivileged executor, not the privileged provisioner identity. Task attempt deadline60s, byte-transfer deadline30s and bounded retry count3; exceeding a bound produces explicit retryable/failed status, never a partly published artifact. Decoded image buffer budget96 MiB and one image transform at a time are ceilings within the existing process budget, not a memory allocation increase. If the current total budget cannot safely accommodate them, refuse that task until a reviewed lower-cost implementation exists. Existing transaction/admission deadlines, quotas and SLOs remain unchanged. D10 approval and resource accounting are prerequisites; these numbers are proposed new-feature bounds, not installed settings or measured capacity.

CSV validates UTF-8, exact template/version/header, safe delimiters/quoting, decimal strings, domain and FK constraints before any row posting. Commit delegates each row to the same use case with immutable row digest/idempotency; batches have explicit progress/partial status, never falsely report whole-file atomicity. Financial CSV imports initially stage drafts and require normal posting approval; opening-stock import uses the dedicated opening workflow, not raw balance replacement. Export prevents spreadsheet formula execution for untrusted text cells, preserves exact monetary formatting, and records permission/as-of/template/filter digest.

## Private files and Cloudflare evaluation

Recommend Cloudflare R2 through a small S3-compatible object-storage port in this monolith; no Worker, public CDN or additional service is required just to store files. Vendor evidence reviewed 2026-12-15: [buckets are private by default](https://developers.cloudflare.com/r2/buckets/public-buckets/); [tokens can be scoped to selected buckets](https://developers.cloudflare.com/r2/api/tokens/); [presigned URLs grant bearer access until expiry](https://developers.cloudflare.com/r2/api/s3/presigned-urls/). This is technical feasibility only; account activation, jurisdiction, commercial terms and token/SDK/scanner choices remain D13 production prerequisites. No purchase/account creation or dependency installation is authorized now.

Use private buckets; disable r2.dev/public custom-domain exposure. Web storage credentials have object permissions only, no bucket/admin capability, and remain server-side. A tenant key prefix is naming, not storage-enforced isolation when credentials can access the bucket; the monolith is trusted, bucket tokens are not asserted to constrain each tenant prefix. Do not give storage credentials to tenant DB jobs or browsers. Isolate environments with distinct buckets/tokens and review any necessary cleanup delete rights.

Initial recommendation: authenticated backend-mediated upload/download, not freely shareable GET URLs, so membership and file/entity authorization can be rechecked on every request. Do not hold a DB connection while streaming; acquire/release bounded metadata reservations first and fail closed if authority becomes invalid during bounded transfer. Any future direct PUT must target quarantine with exact random object identity, short TTL, byte-length/content verification after upload and no availability before scan. Signed URL MIME/expiry alone does not enforce safe bytes or one-time usage. No remote URL ingestion, SSRF fetching or client-controlled object key.

Recheck current download authorization immediately before opening the object stream and stop transfer when revocation is observed. Bytes already delivered cannot be recalled; no atomic database fence or instantaneous revocation across an external stream is claimed. D13 review must approve this bounded residual risk and the recheck strategy. Upload finalization always performs a fresh authority check after transfer before making metadata available.

Proposed allowed images JPEG/PNG/WebP <=5 MiB; attachment PDF <=10 MiB; reject SVG/HTML/executables/archives at launch. CSV is a separate validated import route. Enforce decoded pixel limit20MP, bounded decoder/worker memory/time and metadata stripping; compress/re-encode safe images only, retain separate raw/stored hashes and bytes. PDF is scanned, never claimed safe merely from extension; download as attachment with nosniff, no inline active content. Scanner outage or stale signatures leaves QUARANTINED/SCAN_PENDING and unavailable. No built-in Cloudflare malware scanning is assumed. Absent approved scanner/storage credentials blocks live file exposure, not unrelated local business development.

Storage flow: reserve declared upper bound under authoritative cap -> upload random quarantined object -> independently verify bytes/hash/type -> bounded scan/transform -> reserve any derivatives -> atomic AVAILABLE metadata/entity association -> release excess reservation. Failed/expired upload and DELETE_PENDING remain charged until exact object cleanup confirmed. Durable jobs reconcile missing/orphaned objects; never mark AVAILABLE based on client finalize assertion. Serving/association requires current tenant + entity permissions and AVAILABLE state. Original filename only sanitized display, never path. D13 fixes retention, legal holds and original-versus-derived retention.

Financial document generation occurs after posting, from immutable snapshots. Rendering/upload failure leaves document-generation pending while the original posting remains committed; authorized regeneration is idempotent for document revision/template. No long-lived SQL connection during renderer/storage work; renderers cannot fetch arbitrary URLs or execute supplied HTML/templates.

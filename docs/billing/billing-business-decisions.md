# Billing business decisions and release gates

Status: open decision register for business, security, finance/legal and
operations owners. Recommendations below are proposals unless explicitly approved in a stage policy section.
No live billing should be enabled while a mandatory blocker remains.

## Stage 02 development baseline

The owner approved the following proposed development defaults for implementation:

- Initial currency is LKR.
- Subscription and entitlement periods are exactly 30 x 24 hours.
- PayHere is the intended hosted provider; no actual PayHere communication exists.
- An internal test-only provider contract is reserved for later simulator stages.
- Manual renewals are initial scope.
- Early renewal preserves unused paid time; late renewal starts a new paid period.
- The first period starts only when ERP provisioning succeeds and access becomes available.
- Payment, provider verification, provisioning and activation timestamps remain separate.
- Existing renewals normally do not require new provisioning.
- No free grace period applies.
- Expired ERP normal operations are blocked while central portal/renewal access remains available.
- Customer data is preserved after expiration.
- Plan upgrades mid-period are deferred; downgrades may apply at renewal.
- No automatic recurring charging is implemented.
- Partial refunds remain disabled.
- Company owners control purchases by default; other roles require explicit billing grants.
- Prices come only from approved immutable published catalogue versions.

These are development defaults, not approval for invented prices, taxes,
discounts, legal invoices, production limits or PayHere commercial checkout.

| ID | Decision and owner | Current evidence / options | Recommended interim treatment | Gate |
| --- | --- | --- | --- | --- |
| BD-01 | Which products/plans are initially purchaseable? Business/product owner. | Phase 05 V14 has Plus/Premium drafts with no configured terms; products do not support provisioning; publishing fails closed without platform step-up. | None purchaseable; checkout disabled. Publish only reviewed immutable versions after complete price/features and provisioning eligibility. | Mandatory before Stage 02 order purchase and launch. |
| BD-02 | Plan prices and supported currencies? Finance/product owner. | LKR is approved for local development under Stage 02; commercial price points and purchaseable production catalogue remain unapproved. | Use only exact server catalogue prices and approved LKR; no production catalogue or amount cap is approved by local fixtures. Do not invent prices, exchange rates or zero-price fallback. | Mandatory before enabling orders. |
| BD-03 | Maximum order/payment/refund amount and PayHere account limit? Finance + provider account owner. | `numeric(12,2)` technical maximum is 9,999,999,999.99; PayHere merchant maximum is unverified. | Approve a finite cap no greater than schema/provider limits and enforce at order, provider request and refund. | Mandatory before checkout. |
| BD-04 | PayHere checksum vs original-byte signature requirement? Security owner. | Official Checkout API documents MD5 over selected fields plus MD5 of secret; not HMAC/raw body, omits payment ID and freshness. Canonical `SEC-BUSINESS-002` requires original-byte signature. | Select a provider meeting the canonical control, or document and approve a narrowly scoped PayHere exception with residual-risk assessment. Do not silently mark equivalent. | Hard blocker before any PayHere callback can grant payment. |
| BD-05 | PayHere checkout Referer vs global no-referrer? Security + frontend owner. | Official Checkout docs warn of missing Referer; current global response policy is `no-referrer`. | Preserve global privacy; verify a checkout-only origin-only solution and exact browser behavior, or choose another provider. | Hard blocker before hosted checkout. |
| BD-06 | Is PayHere merchant/sandbox access available and approved for this company? Provider account owner. | Owner reports live merchant approval/sandbox registration unavailable; no provider call made. Docs describe separate sandbox. | Obtain written eligibility/domain/IP/callback/API access and test account; no tests/claims until evidence. | Hard blocker before Stage 04 acceptance. |
| BD-07 | Customer billing roles and owner/delegate authority? Business/security owner. | Current application has account, company and membership authority; billing capability is not implemented. | Map explicit `company.billing.read` and `company.billing.purchase`; deny all other members by default. | Mandatory before customer APIs. |
| BD-08 | Platform billing staffing and separation of duties? Platform/security owner. | Stage 06 owner-approved: separate platform billing permissions; no automatic grants to existing users. Commercial caps remain unresolved. | Separate reads/investigation/request/approve/execute. At least two authorized people; requester cannot approve or execute. Approver may execute with explicit execution permission and fresh operation-bound reauthentication. | Mandatory before platform billing operations. |
| BD-09 | Refund approvals and value thresholds? Finance/security owner. | `SEC-AUTHZ-007` requires critical-operation step-up/independent approval as applicable. PayHere refund idempotency is undocumented; partial-refund docs conflict. | Stage 06 approved: independent approval for every full refund; immutable details/version binding and current authorization at execution. Real execution remains blocked until finite caps, eligible methods, windows, fees and provider capability are approved. Unknown outcomes retain reservations; no blind resubmission. | Mandatory before refunds. |
| BD-10 | Activation clock and provisioning delays. Business/finance owner. | Stage 02/05 owner-approved: first activation only after trusted readiness; ready-company late renewal at atomic PostgreSQL activation; separate timestamps. | Pending readiness consumes no time; post-activation outages do not reset or extend periods. | Approved for local development; production commercial remedies still require approval. |
| BD-11 | Renewals, grace and cancellation. Business/product owner. | Stage 02/05 approved: manual renewal, exactly 720 hours, early renewal after latest committed paid-through end including queued periods, no free grace. | Preserve paid time and immutable terms; unsupported plan changes fail closed. No recurring mandate or automatic cancellation of paid periods. | Development rules approved; additional cancellation behavior remains outside Stage 05. |
| BD-12 | Refund/chargeback/dispute impact on access. Finance/security owner. | Stage 05 explicitly approves no automatic entitlement mutation; preserve evidence and require audited resolution. | Stage 06 approved: preserve committed periods after refunds, chargebacks and disputes; enumerated evidence-backed cases cannot authorize arbitrary payment confirmation or subscription extension. Entitlement disposition still requires separate approval. | No automated access mutation; any manual resolution requires separately approved authority/policy. |
| BD-13 | Partial refunds and non-card payment methods? Finance + PayHere. | Refund API allows optional partial amount, general Refund Process says no partial refunds; non-card may be manual. | Disable partial and unsupported methods; confirm in writing and sandbox. No manual refund endpoint. | Mandatory before any partial/non-card support. |
| BD-14 | Tax, VAT, discounts, promotions and price display? Finance/legal/product owner. | No rates, inclusion rules, legal treatment or discount policy supplied. | Initial base price only; no tax/discount calculation or marketing claim until approved. | Mandatory before tax/discounted order sales. |
| BD-15 | Invoice/receipt legal content, numbering, correction and retention? Finance/legal owner. | Local legal requirements and sequence/retention periods not established in repository. | Do not invent official invoice numbering or delete financial history; retain immutable order/capture facts. | Mandatory before issuing a legal tax invoice. |
| BD-16 | PII encryption, retention, legal hold and deletion schedule? Privacy/legal/security owner. | Hosted checkout needs billing contact fields; no billing privacy retention policy exists. | Minimize and encrypt contact snapshot; never log raw provider payload; no cleanup until approved. | Mandatory before production PII persistence. |
| BD-17 | Exact notification delivery behavior and operator SLA? Operations/product owner. | `platform.notification_deliveries` is durable, but current delivery adapter is unavailable and `processNext()` does not deliver. | Commit notice request with state; expose delivery status internally; do not promise email delivery. | Mandatory before promising outbound email. |
| BD-18 | Provisioning eligibility/readiness contract. Platform/Phase 07 owner. | Stage 05 defines versioned durable eligibility, privileged claim/ack, lease fencing, bounded retry and readiness-only first activation. | Ordinary runtime cannot acknowledge readiness; actual provisioning is excluded and requires a dedicated reviewed consumer identity. | Local contract defined; Phase 07 implementation, grants, SLA and end-to-end release evidence remain required. |
| BD-19 | Migration history and billing runtime grants in each environment? DBA/operations. | Local platform V1–V37 and billing V1–V24 histories/checksums and restricted identities are verified through Stage 07. Production target histories and populated upgrades remain unverified. | Query/verify each target history/checksum and exact Flyway locations; keep administrator/migration/runtime identities distinct; do not assume V2. | Mandatory before migration work. |
| BD-20 | PayHere callback retry, response/ack and provider status semantics? Provider account owner. | Reviewed page does not specify callback retry/ack or a signed event ID/timestamp. | Verify official current account contract and sandbox before choosing ack semantics; durable inbox handles replays. | Mandatory before callback deployment. |
| BD-21 | Customer/company billing data views and dashboard privacy? Business/security owner. | Existing frontend is a prototype using browser local storage; not an authority-backed billing portal. | New server DTOs require explicit permissions, redaction, pagination and no-store; do not reuse local role storage. | Mandatory before UI release. |
| BD-22 | Operational kill switch, alert thresholds, response and backup/restore SLA? Operations/security owner. | Stage 07 documents local recovery/containment procedures; approved production traffic, alert thresholds, restore evidence and SLAs remain unavailable. | Server-side checkout/refund disablement that preserves history; define measurable alert and recovery thresholds after load/provider evidence. | Mandatory before live release. |

## Stage 03 owner acceptance — S03-ACCEPT-01

- **Approver:** project owner, by explicit instruction in this conversation.
- **Decision date / effective date:** 2026-12-02 UTC.
- **Scope:** Stage 03 local development acceptance only.
- **Decision:** formally accept the documented reconstructed 38-scenario
  checklist in the [Stage 03 handoff](phase06-stage03-payment-simulator.md#3-approved-canonical-stage-03-acceptance-baseline-38-scenarios)
  as the approved canonical acceptance baseline, replacing the unavailable
  original checklist. Stage 03 is **PASS — accepted with documented checklist
  replacement**. Stage 04 is **READY** for its next local development prompt;
  implementation must not begin automatically.
- **Historical limitation:** the original checklist could not be recovered
  after documented searches of current documentation, tracked planning files,
  handoffs and available Git history. This decision does not claim verification
  of missing original wording. It resolves the former documentation blocker.
- **Acceptance evidence:** 454/454 fresh Maven tests across 42 suites; 47/47
  fresh Node guards; 38/38 replacement scenarios; sequential and concurrent
  PostgreSQL duplicate-transaction tests; billing V11 checksum 399157395 and
  deployed contract verification; tenant/security tests and Git diff validation;
  no production payment defect identified. Exact evidence is retained in the handoff.
- **Exception and residual scope:** explicit documentation exception only;
  no waiver of functional, financial, architectural or security requirements.
  No existing business/security risk acceptance or provider approval is inferred.
- **Release restrictions:** PayHere external verification, SEC-BUSINESS-002,
  populated migration verification, Phase 12 deployment isolation, outstanding
  business/security approvals, remote CI and SonarCloud remain mandatory gates.
  Local closure does not authorize production deployment or payment acceptance.
- **Git authorization:** create a local completion commit containing relevant
  verified changes only; exclude secrets, credentials, generated/temporary
  artifacts and unrelated work. Do not push. Await the Stage 04 prompt.
- **Version/review:** applies to the 38 rows and execution evidence in this
  Stage 03 handoff. Changes to accepted behavior require fresh applicable
  verification; this exception cannot be reused to waive later stage criteria.

## Stage 05 development policy approval — S05-ACCEPT-01

Owner instruction dated 2026-12-03 UTC approves PostgreSQL UTC authority,
half-open intervals and exactly 720 elapsed hours per period. First activation
requires trusted provisioning readiness. Early renewals follow the latest committed
paid-through end including queued periods; late renewals start at atomic activation
on confirmed ERP readiness. Initial provisioning outages consume no paid time;
temporary outages after activation do not reset or extend validity.

No grace; preserve data and central billing access after ERP expiry. Preserve
immutable purchased terms, defer mid-period upgrades, reject undefined/incompatible
downgrades before payment and retain already-paid incompatible orders for audited
resolution. No automatic refund/chargeback entitlement mutation or positive
entitlement caching. Legacy entitled=true is never independent paid authority and
must not be converted into fabricated paid periods. Do not invent commercial limits;
unsupported entitlement decisions fail closed.

These approvals resolve the earlier proposed-clock/no-grace/renewal defaults for
local development. Older BD-10/BD-11 recommendations above are historical; this
explicit decision and the Stage 02 approved defaults govern. BD-12 automatic access
mutation is expressly disabled; manual resolution policy remains for Stage 06.
BD-18's eligibility/readiness contract is defined in the
[Stage 05 handoff](phase06-stage05-subscriptions-entitlements.md#bd-18-provisioning-contract-phase-07-implementation-remains-excluded).
Actual Phase 07 provisioning, dedicated consumer credentials/grants, operational
SLAs and production approval remain outstanding. Local S05-ACCEPT-01 closure/commit
is accepted after final Maven 556/556, Node 47/47, 24/24 canonical acceptance and
Git validation passed. The local completion commit is authorized. This authorizes no Stage 06,
production deployment or recurring/refund implementation.

## Decision recording

For each decision, record approver, date, scope, exact policy, effective
version, risk acceptance and any expiry/review condition in the platform
decision/audit system. A verbal decision or frontend setting does not grant
authority. Policy updates apply prospectively to new orders unless a separate
approved, audited existing-record transition is specified.

See [phase implementation plan](phase06-implementation-plan.md) for staging
dependencies and [acceptance criteria](billing-acceptance-criteria.md) for
the release no-go conditions.

## Stage 06 owner-approved development policy

The Stage 06 implementation prompt approves BD-08 separation of platform financial
permissions and two-person controls; BD-09 independent approval for every full
refund; and BD-12 evidence-only case resolution without automatic entitlement
changes. Requesters cannot approve or execute their requests. An approver may
execute only with current execution permission and fresh operation-bound WebAuthn
step-up. No existing user receives new financial permissions automatically.

BD-03/09/13 commercial caps, eligible methods, windows, fees and account-specific
provider capability remain unapproved: real refunds and LIVE stay blocked.
Partial and automatic refunds stay disabled. Unknown outcomes retain their full
reservation and must not be blindly retried. Unpaid order cancellation remains
separate from subscription cancellation (BD-11). BD-15/16 statutory numbering and
retention rules remain deferred; financial evidence is preserved. These approvals
permit local implementation and controlled-provider verification, not operational
financial enablement. S06-ACCEPT-01 is now effective for local development: 580/580 Maven,
47/47 Node and 24/24 canonical acceptance passed. See the
[Stage 06 handoff](phase06-stage06-billing-administration.md). Real execution,
commercial/legal approvals and production release remain unapproved; no gate
is waived and no financial role assignments are made.

## Stage 07 independent review boundary — S07-REVIEW-01

On 2026-12-03 UTC the project owner explicitly approved local Stage 07 closure
without independent human code/security review, conditional on every mandatory
local source review, automated security/integration check and verification passing.
Independent human code and security review **remains a mandatory production release
gate**. Automated verification is not that independent review; no external or
human review is claimed. This clarifies local acceptance only, without changing
canonical security requirements or waiving any production control. The owner
reconfirms conditional S07-ACCEPT-01 and the relevant local commit authorization.
LIVE payments and real refunds remain blocked. See the
[Stage 07 handoff](phase06-stage07-security-integration-verification.md).

## Stage 07 local acceptance — S07-ACCEPT-01

All mandatory local criteria passed on 2026-12-03 UTC: fresh Maven 584/584 across
53 suites, Node 47/47, canonical checklist 24/24 and Git validation. The owner's
conditional acceptance and relevant local commit authorization are effective.
S07-REVIEW-01 remains binding: independent human code/security review is mandatory
before production and is not represented by automated verification. Existing
commercial/legal/security, provider, populated migration, Phase 12, remote CI and
SonarCloud gates remain open. LIVE and real refunds stay blocked. Stage 08 is
ready for a separate local review prompt, not production deployment or automatic
implementation. Canonical evidence is in the
[Stage 07 handoff](phase06-stage07-security-integration-verification.md).

## Stage 08 and overall Phase 06 local closure — S08-ACCEPT-01

The project owner's Stage 08 prompt explicitly authorizes local acceptance,
overall Phase 06 local development closure, its relevant local commit and Phase 07
scope-review readiness after mandatory local criteria pass. Those criteria passed
on 2026-12-03 UTC: 20/20 canonical Stage 08 checks; all 34 existing release checklist
items reconciled; reused unchanged Stage 07 Maven 584/584 across 53 suites; fresh
Node guards 47/47; documentation/Git validation. Documentation-only changes do not
invalidate the accepted Maven evidence; no new Maven, remote CI, SonarCloud or
external provider execution is claimed. See the
[Stage 08 handoff](phase06-stage08-final-acceptance.md).

S08-ACCEPT-01 is effective for local development only. Historical Stage 02
commercial-incomplete status, the approved Stage 03 replacement checklist and the
one-time V15 formatting exception remain recorded; no further waiver or migration
edit is authorized. All 33 unchecked release criteria and production gates remain
open: independent human review under S07-REVIEW-01; SEC-BUSINESS-002; external
PayHere; commercial prices/caps/refund methods/windows/fees/provider capability;
reviewed financial role assignments; populated migrations; Phase 12 isolation,
restore and independent audit; remaining business/legal/security/operations
approvals; remote CI and SonarCloud. LIVE and real refunds remain blocked.

Phase 07 is ready for scope review only, reusing BD-18's durable eligibility/
readiness contract. Actual tenant provisioning, dedicated consumer identity and
grants, tenant migration orchestration and end-to-end acceptance are not implemented
or approved by this closure. No deployment, push or Phase 07 implementation occurs.

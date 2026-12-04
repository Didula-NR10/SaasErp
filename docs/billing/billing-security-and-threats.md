# Billing security and threat model

Status: Phase 06 supplemental threat model; Stage 07 local verification passed under S07-ACCEPT-01. The canonical controls in
`docs/security/security-requirements.md` and the existing Phase 05
`docs/security/threat-model.md` remain in force. This document does not
weaken, replace or mark a canonical control satisfied.

## Assets and security objectives

- **A1 Money integrity:** order terms, verified captures, refunds, invoices,
  subscription periods and audit evidence.
- **A2 Entitlement integrity:** current product/company access, validity,
  provisioning eligibility and subscription time.
- **A3 Identity and authority:** active customer account, company membership,
  platform sessions, billing permission, step-up and independent approvals.
- **A4 Provider secrets:** Checkout Merchant Secret, Merchant API credentials,
  OAuth tokens, encryption/secret-store keys.
- **A5 Confidentiality:** customer billing name/address/email/phone, company
  financial information, masked provider/payment references.
- **A6 Availability and recoverability:** callback inbox, outbox, provider
  lookup, reconciliation and tenant provisioning integration.
- **A7 Supply-chain and audit integrity:** migrations, dependencies, CI
  guards, scanner configuration, immutable event history and operator evidence.

Security goals: only an authoritative verified payment can produce one paid
grant; no cross-company access; no provider/browser input can choose price,
currency or entitlement; all sensitive mutations are authorized, step-up
protected as required, transactional, idempotent and auditable; errors fail
closed without losing recoverable financial facts.

## Boundaries

```text
Untrusted browser
  -- same-origin session + CSRF --> Spring customer API
  -- hosted form POST -----------> PayHere

PayHere
  -- untrusted form callback ----> exact public callback route
  <-- fixed HTTPS Merchant API --> PayHere retrieval/refund API

Spring application
  -- narrow repository contracts -> central PostgreSQL (platform/billing)
  -- durable event/outbox --------> Phase 07 provisioner / notification worker
  -- current membership context --> company tenant (only after Phase 07)

Privileged platform operator
  -- hardware-attested session + permission + step-up --> platform admin API

Migration administrator / migration role / runtime role remain separate.
Redis session state is not financial truth. Provider and customer networks are
untrusted. Test simulator is a test-only trust boundary, never production.
```

## STRIDE risk register

| ID / STRIDE | Threat and impact | Required prevention/detection | Residual risk and gate |
| --- | --- | --- | --- |
| BILL-T01 / Spoofing | Forged callback or captured/replayed notification causes unauthorized paid status. | Strict form parser/body cap; exact merchant/environment binding; provider checksum validation; constant-time compare; immutable unique attempt and provider references; durable inbox deduplication; retrieval corroboration; TLS; replay/out-of-order tests. | PayHere checksum is MD5 and omits payment ID/raw body/freshness. This fails the current `SEC-BUSINESS-002` formulation. Security-owner amendment or compatible provider is a hard release blocker. |
| BILL-T02 / Tampering | Browser changes amount, currency, plan, company, callback URL or checkout action. | Server prices published plan; immutable snapshot; provider hash binds documented merchant/order/amount/currency; allowlisted fixed action/return/notify URLs; validation and transaction constraints; no client paid endpoint. | PayHere checkout hash does not bind every display/contact field. Those fields never authorize payment and are not trusted as accounting facts. |
| BILL-T03 / Repudiation | Customer/operator denies purchase/refund or callback dispute. | Scoped immutable audit, operation digest, idempotency, provider evidence digest, current actor/grants, time and state versions; retain provider references; reconciliation evidence. | Legal retention, numbering and evidentiary rules remain owner/legal decisions. |
| BILL-T04 / Information disclosure | Merchant secret, OAuth token, customer PII, provider payload or payment credentials exposed through browser, logs, APIs, analytics or DB. | Hosted checkout only; secrets in secret manager/env injection; allowlisted DTOs; data minimization/encryption; no raw callback logging; redaction; cache control; access audit; no card/PAN/CVV/OTP storage; retention decision. | Provider retrieval may return masked card/customer information; discard unneeded fields. Secret-manager and retention design need ops/legal approval. |
| BILL-T05 / Denial of service | Large/duplicate form callbacks, provider retries, lookup storms, malicious search/export or DB locks starve application. | Exact route small-body bound at edge and parser; bounded queue/worker claims; per-route and global quotas; indexed paging; provider 20/10s quota; short transactions/timeouts/circuit-breaker; alerts and backpressure. | Provider retry/ack behavior and callback traffic are unverified. Rate thresholds and queue capacity require load test and account confirmation. |
| BILL-T06 / Elevation of privilege | Company user guesses another order; ordinary platform admin grants refund or configures merchant; role revocation races with approval. | Current object/tenant checks, distinct explicit permission, platform vs company sessions, operation-bound WebAuthn step-up, independent approve/execute, expected-version locking and immediate grant recheck. | Stage 06 approves independent approval for every full refund; nine exact permissions remain unassigned. Reviewed staffing/grants and commercial caps are still operational gates. |
| BILL-T07 / Tampering | Duplicate captures, concurrent callbacks or renewals create multiple periods or alter financial state. | Unique order/payment/period keys, PostgreSQL row locks and canonical lock order, immutable transaction facts, inbox dedup and idempotent outbox, duplicate-capture reconciliation case. | Provider can accept multiple payments for an order. Hich cannot assume provider order IDs are unique; Hich generates and enforces uniqueness. |
| BILL-T08 / Elevation of privilege | Stale `auth_companies.entitled` or broad tenant schema privilege grants expired/unpaid ERP access. | Replace/extend authoritative `createGrant` and `isCurrent` checks with current billing-period query at PostgreSQL writer; exact runtime function grants; expiry at request time; no synchronizer as authority; test stale-flag and revocation. | Stage 05 replaced boolean paid authority with current immutable periods. Local stale-flag/revocation tests exist; production deployment verification remains required. |
| BILL-T09 / Tampering / Repudiation | Refund timeout is blindly retried, double-refunding or recording refund as complete when provider only queued it. | Separate request/approval/external attempt/settlement; amount cap and concurrency locking; idempotency in Hich; `UNKNOWN` state; reconcile before retry; no automated retries without documented provider idempotency; independent audit. | PayHere refund idempotency is not documented; partial support docs conflict. Keep refunds disabled until provider/account behavior is confirmed. |
| BILL-T10 / Tampering | Forged/stale provider payment date starts subscription at an attacker-selected time or silently loses customer time. | Record receive/verify/provision timestamps separately; use server/DB clock; validate provider date source/timezone; explicit activation policy; fixed 30x24h UTC interval; unit/DB boundary tests. | Stage 05 uses PostgreSQL UTC and exactly 720 hours after trusted readiness, never provider dates. Actual provisioner deployment and commercial remedies remain gates. |
| BILL-T11 / Tampering / Denial | Phase 07 outage or duplicate outbox delivery leads to missing tenant, duplicate tenant or indefinite paid-state drift. | Transactional outbox, immutable event ID/version, idempotent provisioner, current eligibility recheck, bounded retry/dead-letter, operator case/alerts, no distributed-transaction assumption. | Provisioner is future Phase 07 scope; SLA/recovery and time-credit decision are unresolved. |
| BILL-T12 / Spoofing / Information disclosure | SSRF or cross-environment callback/API configuration sends secrets to attacker or accepts sandbox event in production. | Fixed official HTTPS origins; no caller URL; strict egress/redirect policy; TLS validation; separate credentials, IDs and data; startup fail closed; host allowlist and account/domain approval. | Live merchant/IP allowlist remains unverified. |
| BILL-T13 / Denial / Elevation | Callback CSRF/Host exception is broadened to all billing requests or public host bypasses validation. | Exact POST matcher for CSRF only; exact callback host/method/content type; separate `SessionAuthorityFilter` rule; default deny remains; tests for sibling paths, GET, other providers, invalid host/origin. | Stage 04 implements the exact callback exception and strict host/method/type tests. Real provider no-referrer/referrer and registered-domain behavior remain externally unverified. |
| BILL-T14 / Tampering / Repudiation | Runtime DB credentials alter/delete financial history, audit or migration history. | Separate admin/migration/runtime identities; additive migrations only; narrow functions/column grants; append-only triggers; no runtime DDL/owner/superuser; role integration tests; preserved Flyway checksums. | Exact grants and functions require Stage 02 schema review and real restricted-role verification. |
| BILL-T15 / Information disclosure | Unbounded financial exports or leaked callback/raw PII in logs/notification templates. | Bounded filters/page and export limits; explicit DTO allowlists; masked/redacted audit; structured allowlist logging; notification template review; secret/PII scanner fixtures. | Data retention, export use and customer notices require legal/owner review. |

## Canonical security traceability

| Control family | Phase 06 application |
| --- | --- |
| `SEC-AUTHZ-004`, `SEC-AUTHZ-006`, `SEC-AUTHZ-007` | Explicit company/platform permissions, object isolation, step-up for critical operation, independent refund approval and immediate authorization recheck. |
| `SEC-BUSINESS-001` | Never accept frontend payment confirmation; only authoritative backend provider verification. |
| `SEC-BUSINESS-002` | Current raw-byte/HMAC wording conflicts with PayHere MD5 checksum; block or obtain explicit security-owner decision. |
| `SEC-BUSINESS-003` | Idempotent payment notification and replay handling; exactly-once internal effect via inbox, unique keys, transaction and outbox. |
| `SEC-DATA-001` | Separate database administrator, migration and runtime identities; no broad schema grants. |
| `SEC-AUDIT-*` | Record policy/financial changes, approve/reject/refund/reconcile operations, denied sensitive actions and safe read/export events. |
| `SEC-API-*` | Strict DTOs, CSRF except exact callback, body caps, request quotas, pagination, Origin/Host, no secrets/PII leakage. |

## Monitoring and response

Alert on invalid checksum bursts, unknown merchant/environment, amount/currency
mismatch, duplicate provider payment IDs, multiple successes for one order,
old pending/unknown attempts, backlog age/size, outbox dead letters,
provisioning lag, refund unknown age, retrieval rate-limit responses, audit
write failure, provider-secret access/rotation, database privilege violation,
and entitlement denial after period end. Dashboards use counts/IDs, not PII.

Incident runbooks must preserve database/provider evidence, pause new checkout
or refunds by a reviewed server-side kill switch without erasing history,
rotate affected secrets, reconcile all known order IDs, invalidate relevant
sessions/approvals, notify security/legal as required and restore from
verified backups. A kill switch cannot fabricate payment status or silently
change existing subscription periods.

## Release-blocking risks

1. Security-owner resolution of PayHere MD5 vs `SEC-BUSINESS-002`.
2. Verified no-referrer/referrer compatibility without global policy weakening.
3. Reviewed financial role assignments and finite commercial refund caps/methods/windows/fees; real refunds stay blocked.
4. Production deployment verification of the accepted Stage 05 current-period
   entitlement implementation; legacy boolean authority is already removed locally.
5. Provider account, merchant domain, credentials, IP access, rate and
   callback retry/ack semantics verified in sandbox.
6. Price/purchaseable published catalog, finite amount cap and
   product-provisioning acceptance.
7. Remaining entitlement-disposition, commercial-remedy, tax/invoice/retention decisions; Stage 05 activation timing and Stage 06 preservation policies are approved.

Until blockers are resolved, design and simulator-only testing may proceed;
live checkout, refunds and paid ERP access may not.

## Stage 07 local verification review

The [canonical Stage 07 handoff](phase06-stage07-security-integration-verification.md)
tracks BILL-T01–T15 across existing component tests and four genuine cross-module
coverage additions, and contains recovery/containment procedures. Local source
review plus automated guards is not independent human/third-party approval.
S07-REVIEW-01 explicitly retains independent human review as a mandatory production
gate while allowing local acceptance after mandatory local verification.
Production restoration, independent audit preservation, merchant contract/security
approval and all external gates remain open. No canonical security requirement is
changed or marked globally satisfied by local development evidence.

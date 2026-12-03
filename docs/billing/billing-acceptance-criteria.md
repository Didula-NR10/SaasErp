# Billing acceptance criteria

## Current local reconciliation

**Stage 08 and overall Phase 06 local development: PASS — S08-ACCEPT-01.**
Canonical local acceptance 20/20; retained Maven 584/584 (53 suites), fresh Node
47/47 and documentation/Git checks passed. No new Maven execution or remote
verification is claimed. The complete reconciliation is in the
[canonical Stage 08 handoff](phase06-stage08-final-acceptance.md). It maps every
existing release checkbox (R01–R34) to retained local evidence and outstanding
production dependencies. The 33 unchecked release criteria and one checked
historical item below are deliberately unchanged. Local development acceptance
does not mark these combined release requirements satisfied. Independent human
review remains mandatory before production under S07-REVIEW-01.

**Stage 04 local development: PASS — S04D-ACCEPT-01, 2026-12-03 UTC.**
Implementation acceptance remains 72/72 (04A 30, 04B 18, 04C 24); Stage 04D’s
16/16 final verification checks also passed. Fresh Maven 541/541 across 49 suites,
Node 47/47 and Git validation passed. The
[canonical Stage 04D handoff](phase06-stage04d-final-verification.md) consolidates
the evidence and approval. This is local development acceptance only. Existing
production release checkboxes below remain unchanged.

Status: proposed release criteria; none are satisfied merely by this design.
Production launch requires all mandatory items and explicit owner sign-off.

## Stage 03 local acceptance

**PASS — accepted with documented checklist replacement**, project-owner
approval dated 2026-12-02 UTC, decision S03-ACCEPT-01. The
[38-row Stage 03 checklist](phase06-stage03-payment-simulator.md#3-approved-canonical-stage-03-acceptance-baseline-38-scenarios)
is the approved canonical replacement for the unavailable original checklist.
All 38 scenarios passed with fresh Maven 454/454 (42 suites) and Node 47/47.
This documents local development closure only; all production release criteria
and unchecked release gates below remain unchanged. At that handoff Stage 04
was READY; its subsequent local verification/closure status is tracked above.

## Catalog and purchase

- [ ] Public catalog returns only published immutable plan versions. Current
  unconfigured/non-provisionable Phase 05 products cannot be purchased.
- [ ] A customer must have a verified, administrator-approved active account,
  active company and current authorized membership/permission.
- [ ] Server loads exact plan version, product, price, LKR currency, 30-day
  period and feature/limit snapshot. Browser-supplied amount, currency, paid
  state, discount, tax, period or entitlement is rejected.
- [ ] Order snapshot is immutable, actor/company owned, uses exact decimal
  amount and operation-bound idempotency. Same key/same payload is one order;
  changed payload conflicts.
- [x] Stage 02 order management does not create paid state. Stage 03 adds
  simulator-only payment attempts and verified simulated transactions; these
  do not create subscriptions, active entitlements, or a mark-paid route.
- [ ] No PayHere checkout, callback, payment acceptance, subscription
  activation or tenant provisioning is enabled before its release gates pass.
- [ ] Checkout is disabled until plan price, finite business/provider amount
  cap and provisioning eligibility are approved.

## Payment and provider

- [ ] Hich sends the browser only to the fixed, environment-specific PayHere
  hosted checkout URL. No card number, CVV, bank password, OTP or card token
  enters Hich storage, API, logs or analytics.
- [ ] Merchant secrets stay server-side; live/sandbox credentials, IDs and
  payment data are isolated; application refuses unsafe production config.
- [ ] Callback body/content type/fields/host/merchant/environment are strictly
  bounded and validated; CSRF exception covers exactly one intended callback
  POST route; all sibling requests remain protected/default-denied.
- [ ] No browser return or redirect establishes payment. A successful paid
  transition requires server-side verified status, unique order/attempt,
  exact amount/currency/payment ID and required independent retrieval
  corroboration.
- [ ] Duplicate callbacks are idempotent. Concurrent identical events produce
  one payment application and one period; different successful payment IDs
  create a review/refund exception without a second period.
- [ ] Unknown provider outcomes remain pending/unknown, are reconcilable and
  cannot authorize a new charge or entitlement until resolved.
- [ ] Security owner has explicitly resolved PayHere MD5 vs
  `SEC-BUSINESS-002`; the design does not call it an HMAC or original-byte
  signature. If unresolved, PayHere payment callback launch is blocked.
- [ ] Checkout domain/Referer behavior is tested without relaxing global
  `Referrer-Policy: no-referrer`; if unresolved, checkout remains blocked.
- [ ] PayHere callback retry/ack, allowed domain/IP, amount limits,
  currencies, retrieval and refund API permissions are confirmed for the
  actual account. Documentation alone is not account evidence.

## Subscription and provisioning

- [ ] Each verified order creates no more than one subscription period; UTC
  half-open validity is inclusive at start and exclusive at end.
- [ ] Period length is exactly 30 x 24 hours; early renewal extends from
  current valid end and never truncates already paid time.
- [ ] Owner has approved which authoritative timestamp starts a late/new
  period and how delay/failure of Phase 07 provisioning affects paid time.
- [ ] Entitlement is checked at the authoritative PostgreSQL writer on every
  protected access decision, and expiry/revocation fails closed. Legacy
  `platform.auth_companies.entitled` cannot independently grant access.
- [ ] Phase 07 consumes a durable transactional event idempotently, rechecks
  current eligibility, and cannot create tenant access after revocation.
- [ ] Account/company/membership suspension, account expiration and payment
  are not conflated or silently overridden.
- [ ] Grace, refunds, chargebacks, plan changes and cancellation effects have
  an approved written policy before code enables those behaviors.

## Financial operations and privacy

- [ ] Orders, provider transactions, refunds, subscription periods, audit and
  outbox preserve append-only evidence and the existing database privilege
  separation. Runtime cannot change schema/Flyway history or delete financial
  facts.
- [ ] Refund execution requires explicit permission, operation-bound step-up,
  independent approval as configured, remaining-balance check and
  transaction-level serialization. Timeout becomes `UNKNOWN`; no blind
  retry. Partial refunds remain disabled until provider conflict is resolved.
- [ ] Read/search/export and dashboard APIs enforce object/company ownership,
  allowlisted filters, bounded pagination and read audit; no broad data leak.
- [ ] Raw notification bodies, Merchant Secret, OAuth tokens, card data and
  unnecessary PII never appear in application responses, logs, notifications
  or audit events. Retention and legal invoice policy are approved.
- [ ] Customer notification is tied to committed state; queueing is not
  described as delivery while the adapter remains unavailable.

## Quality and evidence

- [ ] Real PostgreSQL and Redis integration remains; tests use restricted DB
  identities and test-only provider simulation. No integration test is
  replaced by an unconditional mock.
- [ ] Seeded populated V11/V15 upgrade/backfill tests and all Phase 05
  security regression tests pass. No previously applied migration changes
  or unreviewed checksum exceptions.
- [ ] All existing 401 Java and 47 Node security-guard tests are preserved;
  report actual final totals and zero failures/errors/skips where applicable.
- [ ] Security CI, Trivy dependency inventory/scan, Gitleaks exact exceptions,
  SonarCloud thresholds and strict allowlist assertions are unchanged or
  independently reviewed and pass.
- [ ] Local Maven, GitHub Actions, PayHere sandbox and live account validation
  are reported separately. Unverified evidence is explicitly identified.
- [ ] Threats, operational runbooks, secret rotation, backup/restore,
  reconciliation and monitoring are approved; independent security review
  accepts residual risks.

## Release decision

The release is **NO-GO** while any provider protocol, catalogue,
entitlement-authority, period-start, refund/chargeback, privilege, invoice or
retention blocker in [business decisions](billing-business-decisions.md)
remains unapproved. No automated test result alone grants launch approval.

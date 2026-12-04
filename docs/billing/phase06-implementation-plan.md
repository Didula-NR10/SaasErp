# Phase 06 implementation plan

Status: **Stage 08 PASS — S08-ACCEPT-01; overall Phase 06 local development CLOSED (2026-12-03 UTC)**.
Stage 04 remains PASS under S04D-ACCEPT-01.

Stage 03: **PASS — accepted with documented checklist replacement**
by the project owner on 2026-12-02 UTC (S03-ACCEPT-01). The reconstructed
38-scenario checklist is the approved canonical Stage 03 baseline: 38/38 PASS,
454/454 fresh Maven tests across 42 suites and 47/47 fresh Node guards.
The original checklist remains unavailable after documented searches.

**Stage 04A: PASS — project-owner accepted local closure (S04A-ACCEPT-01,
2026-12-02 UTC), including additive V12 and concurrent receipt correction.**
Accepted evidence: Maven 490/490 across 45 suites, Node 47/47, canonical
acceptance 30/30 and Git validation. All production release gates remain open.
**Stage 04B: PASS — owner accepted S04B-ACCEPT-01 (2026-12-02 UTC).**
Fresh evidence: Maven 510/510 across 47 suites, Node 47/47, B01–B18 18/18.
Approval includes the checkout replay correction and the relevant local commit.
**Stage 04C: PASS — owner accepted S04C-ACCEPT-01 (2026-12-03 UTC).**
Maven 537/537 across 49 suites, Node 47/47, acceptance 24/24 and final Git
validation passed. The owner approved a one-time exception removing only V15’s
extra blank EOF line; SQL behavior and applied checksum -2118006103 are unchanged.
No future migration changes are authorized. See the
[Stage 04C handoff](phase06-stage04c-payhere-reconciliation.md). **Stage 04D and overall Stage 04: PASS — S04D-ACCEPT-01 (2026-12-03 UTC).**
Fresh Maven 541/541 across 49 suites, Node 47/47, 72/72 retained implementation
criteria and 16/16 final verification checks passed. See the
[Stage 04D handoff](phase06-stage04d-final-verification.md). All production gates remain open.
**Stage 05 — PASS, S05-ACCEPT-01 (2026-12-03 UTC).** Final Maven 556/556
across 50 suites, Node 47/47 and canonical acceptance 24/24 passed. See the
[Stage 05 handoff](phase06-stage05-subscriptions-entitlements.md).
**Stage 06 — PASS, S06-ACCEPT-01 (2026-12-03 UTC).** Final Maven 580/580
across 53 suites, Node 47/47 and canonical acceptance 24/24 passed. See the
[Stage 06 handoff](phase06-stage06-billing-administration.md). Platform billing
permissions are unassigned; real refunds and LIVE remain blocked. Commercial
caps/methods/windows/fees and provider capability remain release gates.
**Stage 07 — PASS, S07-ACCEPT-01 (2026-12-03 UTC).** Fresh Maven 584/584
across 53 suites, Node 47/47 and canonical local acceptance 24/24 passed.
See the [Stage 07 handoff](phase06-stage07-security-integration-verification.md).
S07-REVIEW-01 retains independent human code/security review as a mandatory
production release gate, without blocking local Stage 07 acceptance. Automated
verification is not independent human review.
**Stage 08 — PASS, S08-ACCEPT-01 (2026-12-03 UTC).** Canonical local
acceptance 20/20; all 34 existing release checklist items reconciled without
clearing production gates. Reused unchanged Stage 07 Maven 584/584 (53 suites),
fresh Stage 08 Node 47/47 and documentation/Git validation passed. See the
[Stage 08 handoff](phase06-stage08-final-acceptance.md). No application, test,
workflow, scanner configuration or migration changes; Maven was not rerun.
**Overall Phase 06 local development is CLOSED. Production release remains NO-GO.**
Next: **Phase 07 — tenant provisioning integration: READY for scope review only;
not started.** Dedicated consumer identity/grants and actual end-to-end provisioning
remain dependencies; no migration identity may become a deployed consumer identity.
Actual provisioning remains Phase 07.
Stage 03 remains simulator-only: no PayHere integration, subscription or
entitlement activation, or provisioning. Readiness is not provider/security
clearance or production approval. All production gates remain open, including
PayHere external verification, SEC-BUSINESS-002, populated migrations,
Phase 12 deployment isolation, outstanding business/security approvals,
remote CI and SonarCloud. See the [owner decision](billing-business-decisions.md#stage-03-owner-acceptance--s03-accept-01)
and [Stage 03 evidence](phase06-stage03-payment-simulator.md).

## Stage 04 development split

- **04A — PASS, owner accepted S04A-ACCEPT-01:** PayHere configuration, fixed endpoints, compatibility
  checksums, candidate statuses and focused tests. Canonical A01–A30 acceptance
  and execution evidence, including the required additive V12 bounded-claim
  correction, are in the [Stage 04A handoff](phase06-stage04a-payhere-foundation.md).
- **04B — PASS, owner accepted S04B-ACCEPT-01:** hosted checkout, exact callback boundary and durable
  unresolved notification processing. Canonical B01–B18 requirements and
  evidence are in the [Stage 04B handoff](phase06-stage04b-payhere-checkout-callback.md).
  Unsigned transaction identity remains unresolved for 04C; no paid transition.
- **04C — PASS, owner accepted S04C-ACCEPT-01:** Merchant Retrieval API credentials/transport and
  financial identity corroboration/reconciliation. A matching independent sandbox
  retrieval may confirm payment; checksum verification alone cannot. No entitlement
  activation or provisioning is implemented.
- **04D — PASS, owner accepted S04D-ACCEPT-01:** final cross-component
  verification and overall Stage 04 local closure. No production clearance.

The approved Stage 04 development prompt permits foundation work while all
external-provider and production release gates remain open.

## Repository baseline and non-negotiable gates

- One Java 21/Spring Boot modular monolith, PostgreSQL, Redis-backed native
  Spring sessions, React/Vite, and Flyway remain the architecture.
- The Stage 02 implementation adds platform V29-V32 and billing V2-V7.
  Stage 03 adds platform V33 and billing V8-V11; these are additive and must
  retain their applied checksums. Current accepted central histories extend through
  platform V37 and billing V24; all earlier migration bytes remain immutable.
- Billing layers now implement sandbox checkout/callback/independent retrieval,
  durable reconciliation, paid periods/current entitlements and platform financial
  administration. Real refunds and LIVE remain blocked; external provider verification
  and actual Phase 07 provisioning remain outstanding.
- Phase 05 defines stable product/plan versions and hardware-step-up publishing.
  Production catalogue/prices/caps and actual provisioning support still need
  approval; local synthetic published fixtures are not commercial catalogue approval.
- Stage 05 replaced legacy `auth_companies.entitled` paid authority with a
  PostgreSQL current-period contract. No flag synchronizer or positive entitlement
  cache is an authority; legacy companies receive no fabricated periods.
- PayHere's official documented notification checksum is MD5 over selected
  form fields, not an HMAC or a signature over the raw body. This conflicts
  with `SEC-BUSINESS-002`'s current original-byte signature requirement.
  The conflict requires a security-owner decision or a provider with a
  compatible stronger contract. No production payment acceptance may proceed
  while the requirement is unresolved.
- Official Checkout documentation says the registered integration domain
  must send a `Referer`, while the current API boundary sets `Referrer-Policy:
  no-referrer`. Preserve the existing policy unless a narrow, verified
  checkout-only solution is approved; test that no path/query data is exposed.
- The project owner reports that merchant approval and sandbox account access
  are currently unavailable. Do not create an account or claim provider tests.

## Delivery stages

Every implementation stage preserves the existing 426 Java tests, 47 Node.js
security-guard tests, database privilege separation, security CI checks,
SonarCloud thresholds and the four reviewed Gitleaks fingerprints. No stage
may edit an applied migration or automatically exclude a new migration from
duplication analysis.

| Stage | Scope and dependencies | Deliverables | Security requirements | Mandatory tests | Acceptance and explicit exclusions |
| --- | --- | --- | --- | --- | --- |
| 01 - Architecture and security design | This stage; repository and official-document inspection. | Thirteen design artifacts listed in this plan; updated threat model, security traceability and acceptance register; business-decision register. | Preserve all canonical SEC requirements; document PayHere checksum conflict and no-referrer conflict without silently weakening either. | Documentation link/consistency checks and `git diff --check`; no Maven build. | Design is reviewed, limitations are explicit, and no code/migration/configuration changes exist. Excludes accounts, sandbox signup, implementation, migration and Phase 07. |
| 02 - Billing database and order management | Implemented; commercial decisions and provider gates remain. | Platform V29-V32, billing V2-V7, order APIs, price snapshots and audited idempotency. | Current company permission/object checks; no client price or paid-state transition. | Stage 02 handoff records the executed real PostgreSQL/Redis and security regression evidence. | Orders work for an eligible published plan. No external payments or entitlements. |
| 03 - Gateway contract and internal simulator | PASS — accepted by project owner under S03-ACCEPT-01; approved canonical replacement checklist 38/38, Maven 454/454 and Node 47/47. | Provider-neutral payment port, explicitly enabled dev/test simulator, HMAC event authentication, durable inbox/claims, independent retrieval, immutable simulated transactions and company checkout/status APIs. | Simulator absent in production; no simulator HTTP route; strict session/permission/CSRF boundaries; no subscription or entitlement grant. | HMAC tampering/replay, role/object boundary, idempotency, exact retrieval match and mismatch, DB grants and payment-state integration. | Only simulated transactions are recorded. PayHere and live checkout are excluded. |
| 04 - PayHere hosted checkout and callback | 04A PASS: 490/490 Maven, 47/47 Node, A01–A30 30/30. 04B PASS: 510/510 Maven, 47/47 Node, B01–B18 18/18, owner accepted S04B-ACCEPT-01; 04C PASS: 537/537 Maven, 47/47 Node, C01–C24 24/24, S04C-ACCEPT-01 including the one-time checksum-preserving V15 EOF exception; 04D PASS: 541/541 Maven, 47/47 Node, 16/16 final checks; overall Stage 04 local PASS under S04D-ACCEPT-01. Stage 03 accepted; still requires security approval of the checksum mismatch, registered merchant domain, credentials, tested callback host/referrer/CSP behavior, and sandbox access. | PayHere checkout adapter, fixed environment mapping, bounded form callback parser/inbox, retrieval verification and reconciliation hooks. | Secret only server-side; exact documented MD5 compatibility checksum described honestly; strict merchant/order/amount/currency/environment match; exact CSRF exception only on callback route; no IP-only trust. | Contract fixtures from official docs; tamper/replay/duplicate/out-of-order tests; retrieval mismatch and provider outage; later real sandbox evidence recorded separately. | No browser return can confirm payment. No PayHere communication is claimed until actually tested. Excludes recurring/automatic charging and unverified refund behavior. |
| 05 - Subscription and entitlement | PASS — S05-ACCEPT-01: 556/556 Maven, 47/47 Node, 24/24 acceptance. Approved 720-hour readiness/renewal policies and current-period authority replace legacy boolean paid access; no automatic refund/access mutation. | Subscription/period aggregate, current-writer entitlement port, access checks, transactional integration outbox. | Entitlement follows a verified transaction and owner-approved activation rule; current access check is fail closed and time-bounded; no scheduler-only expiry. | Concurrency, exact UTC boundary, early/late renewal, clock, expiry, revoked/suspended and DB outage integration tests. | A period is granted once per paid order; validity is checked on every protected request. Excludes actual tenant schema provisioning. |
| 06 - Billing administration, reconciliation and refunds | PASS — S06-ACCEPT-01: 580/580 Maven, 47/47 Node, 24/24 acceptance. Separate unassigned permissions and independent approval; real execution blocked pending commercial/provider approval. | Permission-gated dashboard, investigation cases, reconcile operations, refund request/approval/execution flows. | Separate request/approve/execute; operation-bound step-up and applicable independent approval; no blind retries on unknown provider result; append-only evidence. | Two-person controls, role revocation, provider unknown outcomes, refund caps, cross-company denial and reconciliation discrepancy cases. | Financial mutation has one auditable outcome and cannot exceed paid balance. Excludes automatic recurring charging, unsupported partial refunds and legal/accounting certification. |
| 07 - Security and integration testing | PASS — S07-ACCEPT-01: 584/584 Maven, 47/47 Node, 24/24 local acceptance. Independent human review remains a mandatory production gate under S07-REVIEW-01. | Full regression evidence, threat-model review, independent code/security review and recovery runbooks. | No weakened tests/scanners/privileges; verify DB privilege and callback bypass scope; preserve CI gates. | Full Maven verification plus Node guard suite; real PostgreSQL and Redis; concurrency/outage/restore, HTTP and architecture tests. | All applicable P0 controls have evidence; existing 401/47 baselines remain. Excludes claims of physical payment-provider/live review without evidence. |
| 08 - Final acceptance and CI/CD | Local PASS — S08-ACCEPT-01: 20/20; reused Maven 584/584, fresh Node 47/47 and docs/Git validation. Production still requires owner/legal/operations, live merchant and hosted quality-gate evidence. | Owner acceptance, reviewed prices/policies, production secret and network readiness, CI/monitoring/recovery evidence. | Independent production release approval, environment separation, key rotation, backups, audit preservation and provider allowlisting. | GitHub Actions, staging/sandbox evidence, deployment/configuration checks, rollback/reconciliation exercise. | Security owner, business owner and operations approve; live integration is explicitly verified. Excludes automatic production enablement from a green unit-test result. |

## Recommended implementation order

1. Stage 03 local verification and owner acceptance are complete. Preserve
   the accepted Stage 04A/04B baselines, evidence and additive migration history;
   preserve accepted Stage 04D/overall Stage 04 and Stage 05 evidence; preserve
   Stage 06/07/08 acceptance and begin only a separately prompted Phase 07 scope review.
2. Resolve the decision and compatibility gates in
   [billing-business-decisions.md](billing-business-decisions.md).
3. Obtain explicit security acceptance of the PayHere protocol before any
   PayHere callback may grant payment authority. Stage 04A primitives alone
   do not authorize that transition.
   If not accepted, retain the provider-neutral interface and select a
   compatible provider; do not claim PayHere meets the original-byte
   signature requirement.
6. Deliver entitlement/Phase 07 integration and administration under their
   own approval gates.

Each stage is independently reviewable. Stage 04A and 04B are locally verified
and owner accepted; 04C is locally verified and owner accepted; 04D and overall Stage 04 are locally accepted under S04D-ACCEPT-01. Stage 05 is locally accepted under S05-ACCEPT-01; Stage 06 is locally accepted under S06-ACCEPT-01; Stage 07 is locally accepted under S07-ACCEPT-01; Stage 08 and overall Phase 06 local development are closed under S08-ACCEPT-01; Phase 07 is ready only for scope review. No production release is approved. Simulator acceptance is not PayHere
verification or production approval.

## Documentation set

- [Business requirements](billing-business-requirements.md)
- [Architecture](billing-architecture.md)
- [Domain model](billing-domain-model.md)
- [Database design](billing-database-design.md)
- [API contracts](billing-api-contracts.md)
- [Payment provider integration](payment-provider-integration.md)
- [Subscription lifecycle](subscription-lifecycle-rules.md)
- [Permission matrix](billing-permission-matrix.md)
- [Security and threats](billing-security-and-threats.md)
- [Test strategy](billing-test-strategy.md)
- [Acceptance criteria](billing-acceptance-criteria.md)
- [Business decisions](billing-business-decisions.md)

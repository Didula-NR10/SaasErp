# Billing test strategy

Status: Phase 06 Stage 07 local verification passed under S07-ACCEPT-01:
584/584 Maven tests across 53 suites, zero failures/errors/skips, Node 47/47.
The [Stage 07 handoff](phase06-stage07-security-integration-verification.md) is
the execution source; the [Stage 08 handoff](phase06-stage08-final-acceptance.md)
records S08-ACCEPT-01, local Phase 06 closure (20/20) and all open production gates. Documentation-only Stage 08 reuses
that unchanged evidence and runs local guards/documentation/Git checks; application,
test or verification-configuration changes require affected verification and the
mandatory full Maven pass after stabilization. No such changes are required here.

S03-ACCEPT-01's approved reconstructed 38-scenario baseline remains canonical;
the original checklist remains unavailable. Independent human review under
S07-REVIEW-01, SEC-BUSINESS-002, external PayHere, populated legacy upgrades,
commercial approvals, Phase 12, remote CI and SonarCloud remain release gates.

## Test principles

- Verify behavior at the authority boundary, including real PostgreSQL,
  restricted identities, Spring Security, Redis-backed session state and
  browser/API boundaries. Unit tests do not replace integration tests.
- Use an internal deterministic provider simulator only through test
  configuration and isolated test databases; do not add a production bypass
  or public mark-paid endpoint.
- Preserve actual PayHere parsing/hash behavior in independent fixtures based
  on official docs; fixtures cannot assert that MD5 meets the stronger
  `SEC-BUSINESS-002` requirement.
- Never call live payment endpoints in normal CI. Sandbox tests are a
  separately recorded acceptance tier, only when credentials/account access
  are supplied and approved.
- Tests that invoke database writes use test resources and known identities;
  no development database reset, volume deletion or destructive migration
  repair/clean.
- A test must assert exact outcome (state, row count, version, permissions,
  event delivery identity, HTTP status and audit evidence), not only service
  invocation.

## Required coverage matrix

| Layer | Required scenarios and evidence |
| --- | --- |
| Stage 03 implementation evidence | Real PostgreSQL/Redis owner checkout and status APIs; restricted-role functions; idempotent attempt reservation; CSRF, current permission and cross-company rejection; tampered HMAC rejection; durable duplicate-event handling; independent simulator retrieval mismatch; immutable simulated transaction; no entitlement/subscription grant. See the Stage 03 handoff for executed cases and remaining simulator limitations. |
| Domain unit | Amount from integer minor units with exact `BigDecimal`; reject non-LKR/extra precision/over-cap; immutable catalog snapshot; state transition table; 30x24h UTC boundary; early renewal extends without overlap/gap; late activation follows approved clock; period/order uniqueness; invalid transitions rejected. |
| Application unit | Authorization before order; no client price accepted; idempotency same-payload replay vs changed-payload conflict; catalog draft/retired/unprovisionable unavailable; outbox/audit/notification failure transaction behavior; unknown provider outcome remains `UNKNOWN`; refund approval and executor separation. |
| PostgreSQL migration | Fresh schema, actual prior-version upgrade, explicit location and checksum preservation; migration/run roles separated; runtime cannot create schema, alter/delete payment/audit, write Flyway history or access tenant schema. Query target migration history before choosing versions. |
| Legacy migration regression | Seed a valid Phase 04-era database with multiple accounts and memberships before V11/V15 run. Verify V11 maps verified `PENDING` to `PENDING_ADMIN_APPROVAL`, unverified `PENDING` to `PENDING_EMAIL`, `DISABLED` to `SUSPENDED`, preserves valid `ACTIVE`, sets `email_verified_at=created_at` only for verified legacy rows, and produces the account-security-version trigger effect for every row touched by the V11 full-table backfill. Verify V15 maps legacy `active=true` to `ACTIVE` and `active=false` to `SUSPENDED`, preserves account/company/role relations, and leaves security-version values unchanged under its controlled trigger behavior. Assert no unintended activation, lost membership, skipped row, constraint or foreign-key regression. See project acceptance criteria P5-ACC-21/22. |
| Persistence/concurrency | Two concurrent orders with same idempotency key produce one immutable order; changed payload conflicts; simultaneous callbacks/renewals produce one transaction and one period; multiple different payment IDs create a duplicate-payment case and not two grants; refund total races cannot exceed capture; canonical lock order does not deadlock. |
| Provider input | Missing/duplicate/oversized/malformed form field; unsupported content type/method/Host/merchant/environment; invalid/lowercase/altered checksum; callback tamper to amount/currency/order/payment ID; replay; out-of-order pending/failure/success; unmatched/late event; retrieval ID/status/amount/currency mismatch; provider timeout, throttling and oversized response. |
| Security/API integration | Real account/member/company ownership; cross-company/order/invoice/payment/refund denial; CSRF required everywhere except exact callback POST; sibling callback paths/GET/other provider still denied; exact Origin/Host; no CORS broadening; 401/403/404/409/413/429/503 contracts; pagination cap; no-cache; no secrets/PII/raw payload in response or logs. |
| Entitlement integration | Current `auth_companies.entitled` stale true cannot grant paid access after compatibility change; active current period permits access; start inclusive/end exclusive; revoked/suspended/expired/unpaid period denied; direct request-time database outage fails closed; deleted/changed membership denies; Redis/session replay observes current database status. |
| Audit/outbox/notification | Audit, transaction and outbox commit atomically; rollback leaves none; worker crash/reclaim and duplicate delivery; outbox payload minimized; notification queue is durable but tests do not claim delivery while adapter is unavailable; notification failure cannot reverse payment. |
| Refund/reconciliation | Distinct requester/approver/executor; stale approval/payload mismatch; wrong currency; amount exceeds remaining captured value; duplicate command; HTTP timeout becomes `UNKNOWN`; reconciliation prevents retry until outcome known; partial refund rejected until enabled by verified provider policy; provider `REFUND REQUESTED` is not `COMPLETED`. |
| Phase 07 contract | Duplicate/out-of-order outbox event deduplicated; provisioner rechecks current central eligibility; failure and retries create no unauthorized tenant access; eventual activation follows explicit owner-approved period clock; no distributed-transaction assumptions. |
| CI/security guards | Preserve the exact Gitleaks fingerprints/allowlist tests, packaged Trivy inventory/scan, protected executable/config validation, Sonar thresholds/exact duplication exclusions and backend bootstrap/test-resource generation. These checks must remain unchanged and pass; update configuration-dependent strict tests together. |
| Architecture | Domain/application dependency rules, no direct API-to-infrastructure, no tenant DB writes from billing, no secret literals, no production simulator wiring, no Hibernate auto-DDL, no cross-company tenant context mutation. |
| Operational | Secret rotation, provider outage, PostgreSQL/Redis outage, queue backlog, duplicate capture, refund unknown, clock skew and restore/reconciliation tabletop with redacted evidence. |

## Test-only simulator contract

The simulator supports scripted approved/failure/pending/duplicate/out-of-order
events, wrong amounts/currencies, provider timeouts, lost refund response and
retrieval mismatches. It must use the same normalized application contract
and persistence rules as the real adapter. It cannot sign arbitrary payloads
through a production key, execute an HTTP route, or mutate entitlements
outside the real command path. Configuration tests assert startup fails if
the simulator adapter is selected under a production profile.

## Legacy migration test method

Do not test V11/V15 backfills only against an empty database. Create a
versioned pre-migration fixture containing combinations of existing
`ACTIVE`, `PENDING`, `DISABLED`, email-verified/unverified accounts, active and
inactive memberships, multiple companies and associated security versions.
Apply the exact Flyway path to a disposable PostgreSQL instance; compare every
row before/after with explicit expected mappings and verify foreign keys,
uniqueness, sequence/defaults and application authentication behavior. Include
rows whose backfill trigger effects differ between V11 and V15. Do not edit
the historical migrations to make the fixture pass.

## Required regression command and reporting

After application or test code is introduced, run the focused tests first,
then existing offline full Maven verification as required by
`AGENTS.md`; run the Node security suite with the exact Security CI command
after relevant CI/scanner changes. Keep the 401 Java/47 Node guard baseline;
explain intentional additions and exact totals. Test class initialization
errors are errors, not skips or passing tests.

Record separately:

- local simulator and real PostgreSQL/Redis evidence;
- GitHub Actions outcomes;
- PayHere sandbox account, domain, credentials and run evidence;
- live integration/merchant approval evidence;
- tests not run and their blocker.

Do not report local configuration as proof of remote GitHub Actions or provider
behavior. Stage 01 historically ran no Maven, Node, database or provider tests. Later local
execution is recorded only in its canonical stage handoffs; no external provider
or remote result is inferred from local success.

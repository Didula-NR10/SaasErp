# Billing architecture

Stage 05 adds immutable order-bound paid periods and a PostgreSQL current-period
entitlement port. Legacy entitled=true cannot grant paid access. Initial validity
starts only after trusted Phase 07 readiness; there is no positive entitlement
cache or actual provisioning. See the [Stage 05 handoff](phase06-stage05-subscriptions-entitlements.md).

Stage 04C adds independent sandbox Merchant API retrieval and durable
reconciliation through application ports. Network requests occur outside database
transactions; atomic completion fences leases/generations and preserves immutable
financial evidence. See the [Stage 04C handoff](phase06-stage04c-payhere-reconciliation.md).

Stage 04B adds a separate hosted-payment application capability for owner-bound
sandbox forms and exact-route stateless callbacks. Receipts and attempt/audit
updates commit atomically, but all PayHere financial identity remains unresolved
for Stage 04C. See the [Stage 04B handoff](phase06-stage04b-payhere-checkout-callback.md).

Stage 04A adds isolated PayHere configuration and field-checksum/status primitives
inside billing infrastructure. They register no payment gateway, event
authenticator or HTTP route and cannot mutate financial or tenant state.
Enabled LIVE/production configurations remain blocked. Current scope and
canonical acceptance evidence are in the [Stage 04A handoff](phase06-stage04a-payhere-foundation.md).

Status: Phase 06 local development is closed under S08-ACCEPT-01 after Stage 07
verification and Stage 08 acceptance/CI-CD review. Stages 04–06 implement sandbox
checkout/callback/retrieval, subscription/entitlement and administrative/refund
workflows. Real provider integration is externally unverified; LIVE and real
refund execution remain blocked. Actual provisioning remains Phase 07.

## Current implementation boundary

The Stage 03 `PaymentGateway` application port is implemented by an in-memory
simulator only when explicitly enabled for a `development` or `test` runtime.
It is absent from production configuration and has no customer-facing control
or event route. Company-session checkout/status APIs use the existing billing
permissions and CSRF/Origin/Host boundaries. Authenticated events are HMAC
verified, stored in the central inbox, independently retrieved from the
simulator record, and applied as visibly simulated financial evidence. This
does not grant a subscription or entitlement. The simulator's provider-side
record is process-local; a restart can leave inbox items requiring
reconciliation.

The flowcharts combine implemented billing contracts with the future Phase 07
provisioner. Stages 04C/05/06 now provide independent sandbox confirmation,
PostgreSQL-authoritative paid periods, readiness eligibility/outbox and platform
administration. Real refunds remain unconditionally disabled; actual provisioning
is not implemented. See the [Stage 08 reconciliation](phase06-stage08-final-acceptance.md)
for current local evidence and outstanding production gates.

## Module boundaries and reuse

The billing feature exists under `com.saaserp.erp.platform.billing` with only the
needed `api`, `application`, `domain` and `infrastructure` packages. Domain
types remain framework-independent; application defines ports; controllers
consume application use cases; infrastructure owns JDBC, PayHere protocol and
provider adapters. Do not let catalog, identity, authorization or provisioning
modules access billing persistence directly.

Reuse:

- `platform.identity` account, email verification, password/MFA policy and
  company-bound Redis-backed Spring sessions.
- `platform.authorization` current company permission checks, platform
  session, WebAuthn step-up and independent-approval contracts, but only
  where an implemented platform-scoped control exists. Company-scoped
  approvals do not authorize a platform refund.
- `platform.catalog` published immutable `CatalogPlanVersion`, stable
  product code and feature limits; billing copies a purchase snapshot and
  does not create a second catalogue.
- `platform.audit.SecurityAudit` / append-only PostgreSQL audit history.
- `platform.notifications.NotificationDeliveryPort` and
  `platform.notification_deliveries` transactional delivery rows. The
  current adapter is unavailable and `processNext` does not deliver; no
  email delivery claim is made.
- Existing centralized account/company identifiers from
  `platform.accounts`, `platform.auth_companies`, and current membership
  relations.

The Java billing implementation and additive billing migrations are under
`com.saaserp.erp.platform.billing` and `Backend/src/main/resources/db/migration/billing`.
Billing V1 only creates the schema; later migrations add order management and
the simulator-only payment workflow. Frontend roles and accounting values are
not authority or a billing portal.

## Proposed future component and trust boundary diagram

```mermaid
flowchart LR
  Browser[Untrusted React browser] -->|same-origin session, CSRF| API[Spring API]
  API --> Identity[platform.identity]
  API --> Authz[platform.authorization]
  API --> Catalog[platform.catalog published versions]
  API --> Billing[platform.billing domain/application]
  Billing -->|ports| PG[(PostgreSQL platform + billing)]
  Billing -->|durable payment inbox / outbox| PG
  Billing --> Notify[platform.notification delivery contract]
  Billing -->|server-generated hosted form| Browser
  Browser -->|POST only to fixed PayHere checkout URL| PayHere[PayHere hosted checkout]
  PayHere -->|form notification; untrusted until checked| Callback[Exact public callback route]
  Callback --> Billing
  Billing -->|verified eligibility event| Provisioning[Phase 07 contract]
  Provisioning -->|recheck current entitlement| Billing
  Provisioning --> Tenant[(Tenant schema; Phase 07)]
  Simulator[Test-only simulator] -.->|test wiring only| Billing
```

The simulator is absent from production dependency injection and has no
production endpoint. The browser never confirms payment. A provider checksum
does not replace application authorization or object ownership.

## Proposed future PayHere payment sequence

```mermaid
sequenceDiagram
  participant C as Customer browser
  participant A as Spring API/application
  participant I as Identity/authorization
  participant K as Published catalog
  participant D as PostgreSQL billing schema
  participant P as PayHere
  participant W as Inbox worker
  participant V as Phase 07 provisioner
  C->>A: Create order + Idempotency-Key + CSRF
  A->>I: Verify account, current company membership and permission
  A->>K: Load published immutable version and authoritative price
  A->>D: Commit order snapshot, audit, notification request
  C->>A: Request payment attempt
  A->>D: Commit unique attempt/provider order reference
  A-->>C: Fixed action URL + server-generated form fields/hash
  C->>P: Hosted form POST; Hich never receives card credentials
  P->>A: application/x-www-form-urlencoded notification
  A->>D: Strict parse, inbox deduplication and durable commit
  A-->>P: Ack only according to verified provider retry contract
  W->>D: Claim inbox item; verify checksum/environment/order
  W->>P: Optional documented retrieval by unique order_id
  P-->>W: Merchant-side payment record
  W->>D: Lock and revalidate; append payment, entitlement/outbox once
  W->>V: Durable eligible provisioning event
  V->>D: Recheck current entitlement and idempotency
  C->>A: Return page asks Hich for current order status
  A-->>C: Current server-owned status; no return-URL confirmation
```

External HTTP calls do not occur inside a PostgreSQL transaction. The
notification first commits to a bounded durable inbox; a worker verifies and
reconciles it in a later short transaction. A crash after inbox commit is
recoverable by the worker. A crash after provider refund execution but before
recording the result yields `UNKNOWN`, not an automatic duplicate retry.

## Provider-neutral contracts

Stage 03 uses a minimal `PaymentGateway` contract for simulator checkout and
independent lookup. Future provider adapters should keep capabilities
separate so a provider never inherits unsupported methods:

- `CheckoutGateway`: create provider attempt/form fields from immutable
  server-side terms; fixed configured environment and merchant account.
- `NotificationVerifier`: strict provider-specific parsing and verification,
  returning normalized evidence plus evidence limitations; PayHere uses its
  documented MD5 compatibility checksum, not a generic "signed webhook".
- `PaymentLookupGateway`: optional authoritative provider lookup for a known
  attempt/payment reference. PayHere documents retrieval by merchant
  `order_id`; uniqueness must be enforced by Hich.
- `RefundGateway`: optional refund creation with explicit full/partial
  capability flags and unknown-outcome semantics. Do not advertise a feature
  unless supported and verified for this account/environment.
- `ReconciliationGateway`: bounded retrieval operations, not a generic
  arbitrary-URL client.

No monolithic interface assumes retrieval/refund/recurring support for every
provider. Provider URLs, environment IDs and credentials are server
configuration, not API inputs. Outbound calls use fixed HTTPS origins,
disabled redirects unless explicitly verified, bounded timeouts/body sizes,
TLS validation and rate limits. No caller-supplied URL exists; SSRF is denied.

## Important existing boundary conflicts

1. Stage 05 paid authorization queries a current period at the PostgreSQL
   writer; the legacy `platform.auth_companies.entitled` flag cannot grant
   access. Session identity remains independent so expired customers can renew.
   There is no flag synchronizer or cached positive access authority.
2. `AuthenticationConfig` defaults to deny and has no billing callback route.
   `SecurityRequestBoundaryFilter` caps JSON mutations but not form bodies;
   the callback needs its own strict small-body limit and parser.
   `SessionAuthorityFilter` validates Host on every request; a public callback
   host must be a reviewed exact exception without bypassing the boundary.
3. Spring Security CSRF is enabled globally. Only the exact PayHere `POST`
   notification endpoint may be exempted after review; never exclude the
   billing prefix or all provider routes.
4. The current response policy is `Referrer-Policy: no-referrer`, while
   PayHere's Checkout troubleshooting asks for a Referer on initiation.
   Preserve privacy and verify a checkout-only origin-only approach, or block
   PayHere checkout if the requirements cannot coexist.
5. Current catalogue data has no configured purchase terms and product
   provisioning is false. Catalog publishing presently fails closed without
   platform step-up. Do not enable billing until those controls are accepted.

## Modular integration and lifecycle

The billing application talks through catalog, authorization, audit,
notification, provider and entitlement ports. It does not read identity or
catalog tables using direct cross-module SQL. Same PostgreSQL database allows
central billing/audit/outbox writes in one transaction. Phase 07 tenant work
must not assume a distributed or cross-persistence transaction: consume
events idempotently, recheck current central eligibility, and record
recoverable outcomes.

Expired entitlement is denied by a request-time current-writer query using
`valid_from <= clock_timestamp() AND clock_timestamp() < valid_until`.
A scheduler may mark/report expiry and issue notifications but cannot be the
only enforcement. Customer billing history and account renewal remain
available when ERP entitlement expires.

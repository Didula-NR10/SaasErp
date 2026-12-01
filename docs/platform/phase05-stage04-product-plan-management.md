# Phase 05 Stage 04 — Product catalogue and versioned plans

Status: partial implementation. The additive platform V14 migration, public
catalogue read API, platform-gated catalogue reads, product metadata updates
and plan draft create/update operations are implemented. Publication and
retirement deliberately fail closed because platform-scoped step-up and
administrator session provisioning are not available. Stage 04 is not a
production-release approval.

## Implemented

- Four stable product identities (`mobile_shop`, `salon`, `bookshop`,
  `vehicle`) and Plus/Premium plan families are seeded. Eight initial version
  records are unconfigured drafts. Prices, currency, billing period, limits,
  feature allocations and support tiers are not invented or seeded.
- V14 stores prices as integer minor units with an ISO currency code, typed
  boolean/quantity features, explicit unlimited flags, support tiers,
  version/revision data, publication timestamps and catalogue audit details.
- Runtime has no direct catalogue table DML. Public reads and privileged
  catalogue operations use narrow database functions. Administrative
  functions recheck current platform permissions through
  `authorize_platform_session`; HTTP admin routes additionally require the
  unavailable `PLATFORM_SESSION` authority.
- Public APIs expose available product metadata and published plans only.
  Draft plan versions are excluded. Purchase availability is false unless
  provisioning is explicitly supported and a published plan exists.
- Product metadata updates and draft edits use expected versions/revisions.
  Draft creation is idempotency-keyed and serialized on the plan family.
  Published plan versions and feature allocations are protected by database
  triggers from mutation or deletion.
- A company profile cannot select a product that is not available and
  explicitly provisioning-supported. All seeded product families remain
  unsupported for provisioning. Catalogue records do not grant paid
  entitlements or create tenant schemas.
- Audit vocabulary and immutable detail records are extended for catalogue
  changes. Permission mappings are explicitly granted to platform roles.

## API outline

- `GET /api/v1/catalog/products[/{code}]`
- `GET /api/v1/catalog/products/{code}/plans`
- `GET /api/v1/catalog/products/{code}/plans/comparison`
- `GET /api/v1/platform/catalog/products`
- `GET /api/v1/platform/catalog/plans`
- `PATCH /api/v1/platform/catalog/products/{productId}`
- `POST /api/v1/platform/catalog/plans/{planId}/versions`
- `PATCH /api/v1/platform/catalog/plans/versions/{versionId}`
- `POST /api/v1/platform/catalog/plans/versions/{versionId}/publish`
- `POST /api/v1/platform/catalog/plans/versions/{versionId}/retire`

Administrative routes are default-deny and are not usable by a company
session. The publish and retire routes require `platform.catalog.publish`,
record the unavailable step-up outcome and return service unavailable; they
cannot change catalogue state.

## Verification

Focused verification passed:

- `mvn -o -B -ntp -Dtest=CatalogServiceTest,DatabaseMigrationIntegrationTest,AuthenticationIntegrationTest test`
  — 54 tests passed.
- `mvn -o -B -ntp -Dtest=DatabaseMigrationIntegrationTest test`
  — 26 tests passed, including runtime direct-DML denial, unconfigured seed
  assertions, unsupported-product assignment rejection and publication
  rejection for unsupported products.
- `mvn -o -B -ntp -DskipTests compile` — passed.
- `MAVEN_OPTS='-Xmx768m -XX:MaxMetaspaceSize=256m' mvn -o -B -ntp -Dtest='!TenantRoutingDatabaseIntegrationTest' clean verify`
  — 348 tests passed; clean package and verification succeeded.
- `mvn -o -B -ntp -Dtest=TenantRoutingDatabaseIntegrationTest test`
  — all 21 tests in that class passed when run separately.

The test database's V14 checksum was repaired only in the dedicated test
database after iterating on this uncommitted migration. No development or
deployment schema history was changed. An unfiltered `clean verify` run
executed 349 tests; 348 passed, while the tenant-routing integration test
failed during Spring configuration discovery (`Unable to find a
@SpringBootConfiguration`) only in the aggregate run. Its standalone run
passed, so this is recorded as a test-suite discovery issue rather than a
catalogue failure.

## Blockers and deferred work

- Stage 02 must implement trusted administrator session provisioning and
  fresh platform-scoped step-up before product availability, feature/support
  definitions, publication, retirement or other sensitive administration is
  exposed as usable operations. Existing company-scoped step-up is not reused.
- No ERP vertical implementation was found, so all four products remain
  non-provisionable. Phase 07 must establish supported provisioning before
  any product can advertise provisioning support.
- No business-approved prices, currencies, billing periods, support tiers,
  limits or feature allocations were provided; drafts intentionally remain
  unset.
- Payment, subscriptions, entitlement activation, tenant schema creation and
  ERP feature implementation remain Phase 06/07/08 responsibilities.
- Platform session/step-up, actual product/feature configuration and the
  unfiltered suite's aggregate test discovery issue remain release gates.

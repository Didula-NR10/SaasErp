# Phase 05 Stage 06 - Operational management

Status: partial implementation. Dashboard summaries, support tickets, append-only
replies, provider-independent notification outbox state, announcements, audit
history and operational health endpoints are implemented behind the existing
platform authorization boundary. Platform sessions and a real provider remain
release gates.

## Implemented

- V16 adds support tickets/replies, announcements and notification delivery
  state in the `platform` schema. Existing security audit data remains
  append-only and V16 only extends its allowlisted action and target values.
- V17 revokes direct Stage 06 runtime mutations and adds narrow controlled
  database functions for support, announcements and notification enqueue.
- V18 binds support mutations to session/account scope and limits support
  officers to assigned-ticket operations.
- V19 rechecks account, membership and company security snapshots for customer
  support sessions and rejects revoked, stale or privileged sessions.
- Dashboard aggregates count registered, active, unverified, pending
  approval, rejected and suspended accounts; registered and administrative
  company statuses; available products, published/draft plans; and open,
  assigned and unresolved support tickets. Billing and provisioning metrics
  are explicit unavailable values, not fabricated zeroes.
- Support tickets bind to a customer account and optional company reference.
  Lifecycle transitions are checked, updates are expected-version controlled,
  assignment is permission/role checked and replies distinguish customer
  visibility from internal notes.
- Notification deliveries reuse a provider-independent application port.
  A real provider is not configured. The default adapter preserves
  `UNAVAILABLE` state and bounded ten-attempt permanent failure behavior.
- Announcements support draft, published and withdrawn states, bounded plain
  text and audiences. Only `ALL_CUSTOMERS` public announcements are exposed.
- Audit history is server-filtered and paginated with a maximum 366-day range
  and a maximum page size of 100. Direct audit mutation remains prohibited.
- Operational health reports database and Redis state plus notification queue
  and permanent-failure counts. Infrastructure secrets are never returned.

## REST endpoints

- `GET /api/v1/platform/dashboard`
- `GET /api/v1/platform/audit-events`
- `GET /api/v1/platform/operations/health`
- `GET /api/v1/platform/support/tickets`
- `POST /api/v1/platform/support/tickets/{ticketId}/assign`
- `POST /api/v1/platform/support/tickets/{ticketId}/status`
- `POST /api/v1/platform/support/tickets/{ticketId}/replies`
- `GET /api/v1/platform/support/tickets/{ticketId}/replies`
- `POST /api/v1/support/tickets`
- `GET /api/v1/support/tickets`
- `POST /api/v1/support/tickets/{ticketId}/replies`
- `GET /api/v1/support/tickets/{ticketId}/replies`
- `POST /api/v1/platform/notifications/process`
- `GET /api/v1/platform/notifications/status`
- `POST /api/v1/platform/announcements`
- `POST /api/v1/platform/announcements/{id}/publish`
- `POST /api/v1/platform/announcements/{id}/withdraw`
- `GET /api/v1/announcements`

## Permission mappings

- `platform.dashboard.read`
- `platform.support.read`
- `platform.support.manage`
- `platform.support.notes`
- `platform.audit.read`
- `platform.notification.read`
- `platform.notification.manage`
- `platform.announcements.read`
- `platform.announcements.manage`
- `platform.announcements.publish`
- `platform.operations.health.read`

The migration maps these only to the explicit platform roles and creates
support, billing, technical and auditor role identities. Company roles remain
separate and cannot gain platform authority.

## Verification

- Stage 06 unit tests: 3 passed.
- Database migration suite: 28 passed, including V16.
- V16 was applied to the dedicated `hich_erp_test` database.
- No development or deployment migration history was changed.
- No real email provider or real email delivery was configured.

## Known limitations

- Platform administrator session provisioning and platform-scoped step-up
  remain unavailable; platform routes stay fail closed.
- Billing and provisioning metrics remain unavailable by explicit contract.
- Notification delivery is provider-independent and currently unavailable,
  with no real provider selected.
- Support assignment should remain bound to an approved support-role workflow;
  suspended staff are excluded by current role/grant checks.
- Attachments, external helpdesk integration, production monitoring and
  shell/database control are not implemented.

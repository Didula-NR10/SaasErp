# Platform permission matrix

Status: proposed functional roles. The database currently defines
`PLATFORM_SUPER_ADMIN` and `PLATFORM_ADMIN`; Phase 05 must reconcile and
explicitly grant the additional proposed roles. Company roles (`OWNER`,
`ADMIN`, `MANAGER`, `CASHIER`, `EMPLOYEE`) are a separate scope and never imply
platform authority. Permissions are exact allowlisted codes; no wildcard
grants.

## Permission catalogue

| Permission | Scope | Meaning |
| --- | --- | --- |
| `platform.accounts.read` | Platform | Search/read allowed customer account directory/detail. |
| `platform.accounts.approve` | Platform | Approve one verified pending customer account. |
| `platform.accounts.reject` | Platform | Reject one verified pending customer account. |
| `platform.accounts.approve.bulk` | Platform | Request/execute controlled bounded bulk approval under dual control. |
| `platform.accounts.manage` | Platform | Suspend/reactivate/close through lifecycle controls; not a substitute for approve/reject. |
| `platform.registration_policy.read` | Platform | Read current global registration policy and version. |
| `platform.registration_policy.manage` | Platform | Change policy prospectively with step-up and audit. |
| `platform.companies.read` | Platform | Read platform company metadata and lifecycle summaries, not ERP data. |
| `platform.companies.manage` | Platform | Manage platform company metadata/status under state machine. |
| `platform.catalog.read` | Platform | Read product and plan catalogue. |
| `platform.catalog.manage` | Platform | Create/edit drafts and product metadata. |
| `platform.catalog.publish` | Platform | Publish/retire immutable plan versions. |
| `platform.admins.read` | Platform | Read platform administrator summaries. |
| `platform.admins.invite` | Platform | Issue restricted administrator invitation. |
| `platform.admins.roles.manage` | Platform | Change platform roles through independent controlled authorization. |
| `platform.admins.sessions.revoke` | Platform | Revoke administrator sessions. |
| `platform.dashboard.read` | Platform | Read authorized aggregates and explicitly available metrics. |
| `platform.audit.read` | Platform | Read redacted, paginated platform audit history. |
| `platform.support.read` | Platform | Read tickets within assigned/authorized support scope. |
| `platform.support.manage` | Platform | Assign/update/reply to support tickets without tenant access. |

## Proposed role mapping

`R` read, `M` manage, `A` approve one, `J` reject one, `B` bounded bulk,
`P` publish, `I` invite, `S` session revoke, `D` dashboard, `U` audit. Empty
means no access; each cell resolves to the specific permissions above, not
an implicit family wildcard.

| Capability | Super administrator | Platform administrator | Billing officer | Support officer | Technical operator | Auditor |
| --- | --- | --- | --- | --- | --- | --- |
| Customer directory/details | R | R | — | R (minimum fields) | — | R (redacted) |
| Approve/reject customer | A,J | A,J | — | — | — | — |
| Bulk account approval | B with independent approver | B only if specifically granted | — | — | — | — |
| Suspend/reactivate account | M with step-up | — unless explicitly granted | — | — | — | — |
| Registration policy read/change | R/M with mandatory step-up; dual approval recommended | R | — | — | — | R |
| Company metadata/status | R/M | R | R (billing fields only) | R (support fields only) | R (operational fields only) | R (redacted) |
| Billing catalogue/financial administration | R/M only if assigned | R | R/M | — | — | R (redacted) |
| Product/plan catalogue | R/M/P | R | R/M (commercial content only) | — | — | R |
| Admin lifecycle/roles/sessions | R/M, independent controls | R; no self-grant | — | — | — | R (audit view) |
| Dashboard | D | D | D (billing subset) | D (support subset) | D (operational subset) | D (read-only) |
| Audit history | U | U within need | U billing subset | U assigned support subset | U operational subset | U (read-only) |
| Support tickets | — | R/M | — | R/M assigned scope | — | R (redacted) |
| Tenant ERP data / impersonation | **None by default** | **None** | **None** | **None** | **None** | **None** |

The table recommends no unrestricted tenant access for any platform role,
including super administrator. Exception access, if ever required, needs a
separate approved, customer-visible, time-bounded and audited design; generic
impersonation is prohibited.

## Enforcement and governance

- Every permission is checked against an active role assignment, the current
  hardware-attested platform session, current account security version,
  exact `admin.hich.com` host, current permission mapping and non-revoked
  PostgreSQL state. Client claims and cached grants do not authorize.
- The existing platform authorizer currently checks a subset of permissions
  and the platform session foundation fails closed; the proposed codes are
  not presently granted or functional.
- Permission changes use additive migration and narrow controlled functions;
  runtime cannot directly mutate role grants or permission mappings.
- Approver must be distinct from requester for dual-approved operations;
  where required, target must also differ from both. Prevent self-grant and
  last-super-admin lockout. Emergency access is a separate audited break-glass
  process and does not weaken routine MFA or independent approval.
- Exact permission/API/action mappings are tested for positive and negative
  cases, including role removal, inactive role, cross-scope call, stale
  session, wrong host, missing hardware evidence and policy storage outage.

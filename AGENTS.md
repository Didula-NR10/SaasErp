# Hich SaaS ERP - Engineering Instructions

## Project Architecture

- Use a modular monolith.
- Follow pragmatic Clean Architecture.
- Backend: Java 21 and Spring Boot.
- Frontend: React and Vite.
- Database: PostgreSQL.
- Cache: Redis.
- Database migrations: Flyway.
- Base Java package: com.saaserp.erp.
- REST API prefix: /api/v1.

## Module Organization

Organize backend features under:

- platform
- erpcore
- verticals
- shared
- config

Each business feature should use appropriate layers:

- api
- application
- domain
- infrastructure

Create packages and classes only when needed.

## Dependency Rules

- Domain logic must remain framework independent.
- Domain must not depend on outer layers.
- Application must not depend on infrastructure.
- Application must not depend on API controllers.
- API must not directly access infrastructure.
- Define repository ports in the application layer.
- Implement repository ports in infrastructure.
- Keep JPA entities separate from domain models.
- Avoid circular module dependencies.
- Keep shared code minimal.
- Communicate across modules through explicit contracts.

## Multi-Tenancy

- Use one PostgreSQL database with schema-per-tenant isolation.
- Each company owns its own tenant schema.
- Employees belong to authorized company memberships.
- Keep platform and billing data in separate schemas.
- Never trust a client-supplied tenant identifier alone.
- Validate authenticated tenant membership.
- Never fall back to the public schema for tenant operations.
- Validate schema identifiers before database operations.
- Reset tenant-specific connection state before returning
  connections to the pool.
- Include tenant identifiers in cache keys.
- Test cross-tenant access prevention.

## Billing and Subscription

- Verify payment webhook signatures.
- Process webhook events idempotently.
- Never trust frontend payment confirmation.
- Provision tenant resources only after verified payment
  and entitlement checks.
- Enforce subscription access on the server.
- Preserve customer data when subscriptions expire.

## Security

- Never hardcode passwords, tokens or API keys.
- Never expose secrets in logs or API responses.
- Use environment variables for sensitive configuration.
- Validate all external input.
- Enforce authentication and authorization server-side.
- Do not disable security controls to make tests pass.
- Follow least privilege principles.

## Database

- Use Flyway for schema changes.
- Never use Hibernate automatic schema updates in production.
- Never modify previously applied migrations.
- Separate platform, billing and tenant migrations.
- Do not execute tenant migrations through an unrestricted
  recursive Flyway migration location.
- Use transactions for consistent business operations.

## API Standards

- Use versioned REST endpoints.
- Use request and response DTOs.
- Never expose persistence entities directly.
- Use appropriate HTTP status codes.
- Use consistent error responses.
- Use pagination for potentially large collections.

## Testing

- Write unit tests for business rules.
- Write integration tests for persistence and APIs.
- Write tenant isolation tests.
- Maintain ArchUnit architecture rules.
- Do not remove tests to conceal failures.
- Verify changes using Maven.
- Prefer offline Maven when dependencies are cached.

## Git and CI

- Only the project owner may perform Git operations that modify repository
  history, staging state or remote repositories. This permanent policy is
  non-negotiable and overrides all previous conditional commit authorizations.
- Codex must never execute `git add`, `git commit`, `git push`, `git merge`,
  `git rebase`, `git reset`, `git tag`, `git stash`, `git cherry-pick`,
  `git revert`, `git commit --amend`, force-push or remote publishing operations.
- Codex may perform read-only Git inspection, implementation, testing,
  security scanning and documentation updates.
- Leave all implementation changes unstaged and uncommitted for project-owner
  review. Do not undo, amend or remove existing commits.
- Codex must never trigger production deployment.
- Use feature branches.
- Do not commit directly to main.
- Do not commit environment secrets.
- Do not commit generated build artifacts.
- Do not bypass required CI checks.
- Preserve existing frontend functionality.
- Keep changes focused on the requested task.

## Development Environment

- Use the existing Docker Dev Container.
- Do not rebuild Docker images unnecessarily.
- Do not remove containers or database volumes without approval.
- Do not install unnecessary dependencies.
- Reuse downloaded Maven and Node.js dependencies.

## Agent Behavior

- Inspect existing code before making changes.
- Explain significant architectural decisions.
- Do not introduce microservices or Kubernetes.
- Do not create speculative abstractions.
- Do not modify unrelated files.
- Report changed files and test results.
- Clearly report incomplete work and unresolved errors.

## CI and Quality-Gate Regression Checklist

- Inspect configuration-dependent tests whenever changing CI, scanners, analysis settings, or allowlists.
- Update each reviewed exact allowlist and its independent strict assertion together; never derive expected values from the configuration under test.
- Preserve fresh-database initialization, restricted identities, and generated test-resource setup.
- Run all affected CI guard suites before handing back changes.
- Preserve applied migration contents and Flyway checksums; use additive migrations for schema changes.
- Distinguish local verification from GitHub Actions, SonarCloud, or other remote verification.
- Never weaken tests, scanners, database privileges, or quality gates to obtain a green result.
- Report unverified conditions and any required owner actions explicitly.

## Execution Efficiency and Token Optimization

These rules preserve all existing architecture, security, development and business
requirements and project-owner approvals.

### 1. Execution efficiency

- Complete assigned tasks using the shortest reliable execution path.
- Avoid unnecessary repository-wide analysis.
- Do not repeatedly inspect unchanged files.
- Read only files relevant to the current task.
- Use targeted searches instead of recursively reading entire directories.
- Reuse previously verified implementation evidence when applicable.
- Avoid unnecessary tool calls and repeated terminal commands.
- Batch independent operations where safe.
- Do not overengineer straightforward requirements.

### 2. Token optimization

- Treat AGENTS.md as the primary development instruction source.
- Use existing handoff documents as persistent development context.
- Read relevant sections instead of entire large documents.
- Do not repeatedly explain established architectural decisions.
- Avoid verbose intermediate summaries.
- Keep implementation reports concise and evidence-based.
- Do not generate duplicate documentation.
- Maintain compact stage handoffs for future sessions.

### 3. Testing strategy

During implementation:

- Run targeted tests for modified functionality.
- Reuse existing test infrastructure and fixtures.
- Avoid running the complete Maven suite after every minor modification.
- Run affected architecture and security guards when relevant.
- Run independent verification commands concurrently where resource usage and database isolation permit.

At stage completion:

- Run the full required Maven verification once after implementation stabilizes.
- Run all required architecture and security guards.
- Rerun affected verification when subsequent modifications invalidate previous evidence.
- Never skip mandatory tests or report unexecuted tests as passed.

### 4. Docker and build optimization

- Reuse existing running Docker containers.
- Reuse downloaded Docker images.
- Preserve Maven and Node dependency caches.
- Do not rebuild Docker images unless required by relevant configuration changes.
- Do not restart healthy PostgreSQL or Redis services unnecessarily.
- Avoid repeated dependency downloads.
- Avoid unnecessary Maven clean operations during incremental development.
- Use clean verification when required by the repository's acceptance policy.
- Preserve the fully containerized development environment.

### 5. Avoid unnecessary development blockers

Classify discovered issues as:

- CRITICAL: Security vulnerabilities, financial correctness, tenant isolation or data integrity defects.
- BLOCKING: Failed required tests or incomplete functional acceptance requirements.
- NON-BLOCKING: Minor documentation gaps, optional improvements or unrelated technical debt.
- PRODUCTION GATE: External verification or deployment requirements that do not prevent local development.

Do not block local development because of unrelated production gates.

Do not repeatedly investigate an unavailable historical document after a reasonable documented search.

When an acceptance requirement cannot be recovered, report the issue once and request an explicit project-owner decision if necessary.

Never silently waive mandatory requirements.

### 6. Autonomous execution

- Execute straightforward implementation decisions without unnecessary confirmation.
- Fix relevant test failures directly when the solution is clear.
- Preserve existing architectural decisions.
- Avoid unrelated refactoring.
- Do not expand the assigned stage beyond its approved scope.
- Request clarification only for genuinely blocking business, security or architectural decisions.

### 7. Efficient verification evidence

Maintain one canonical handoff document per stage containing:

- Implementation status.
- Acceptance criteria.
- Test evidence.
- Architectural decisions.
- Modified files.
- Outstanding blockers.
- Production gates.
- Next-stage readiness.

Update the existing handoff instead of creating redundant documents.

Distinguish verified facts from assumptions.

### 8. Time and resource management

- Identify slow commands and unnecessary repeated work.
- Investigate the actual cause of unusually slow builds.
- Use safe incremental compilation and dependency caching.
- Avoid excessive parallelism that exhausts Docker CPU or memory.
- Do not repeatedly execute identical commands without a meaningful state change.
- Continue useful independent work while long-running commands execute when safe.
- Never terminate required verification simply to reduce execution time.

### 9. Non-negotiable requirements

Execution speed must never compromise:

- Financial correctness.
- Tenant isolation.
- Authentication and authorization.
- Database integrity.
- Payment idempotency.
- Transaction consistency.
- Concurrency safety.
- Migration integrity.
- Mandatory test coverage.
- Production security requirements.

Do not remove tests, weaken assertions, bypass security guards, introduce fake evidence or hide failures.

### 10. Final reporting format

At the end of every implementation task, provide:

1. Implementation status.
2. Verification results.
3. Modified files.
4. Exact recommended `git add` commands.
5. Recommended `git commit` command.
6. Recommended `git push` command when appropriate.

Avoid repeating information already recorded in the canonical handoff.
Report actual blockers and remaining production gates when applicable.
Provide Git commands for the project owner to execute; never execute them.

These instructions apply permanently to all subsequent development stages.

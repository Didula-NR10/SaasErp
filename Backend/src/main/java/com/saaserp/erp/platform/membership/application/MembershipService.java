package com.saaserp.erp.platform.membership.application;

import com.saaserp.erp.platform.audit.application.SecurityAudit;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent.Action;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent.Outcome;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent.Target;
import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.application.DualApprovalService;
import com.saaserp.erp.platform.authorization.application.StepUpAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.OperationIntent;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.identity.application.FactorCryptography;
import com.saaserp.erp.platform.identity.application.PasswordVerification;
import com.saaserp.erp.platform.identity.application.ProtectionRateLimit;
import com.saaserp.erp.platform.identity.domain.AccountIdentity;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.membership.domain.MembershipOperation;
import com.saaserp.erp.platform.membership.domain.MembershipStatus;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.core.AuthenticationException;

public final class MembershipService {
    private static final Permission MEMBERS_READ = new Permission("company.members.read");
    private static final Permission INVITE = new Permission("company.members.invite");

    private final AuthorizationService authorization;
    private final MembershipRepository repository;
    private final FactorCryptography crypto;
    private final PasswordVerification passwords;
    private final ProtectionRateLimit rateLimit;
    private final StepUpAuthorizationService stepUp;
    private final DualApprovalService dualApprovals;
    private final SecurityAudit audit;

    public MembershipService(AuthorizationService authorization, MembershipRepository repository,
            FactorCryptography crypto, PasswordVerification passwords, ProtectionRateLimit rateLimit,
            StepUpAuthorizationService stepUp, DualApprovalService dualApprovals, SecurityAudit audit) {
        this.authorization = Objects.requireNonNull(authorization);
        this.repository = Objects.requireNonNull(repository);
        this.crypto = Objects.requireNonNull(crypto);
        this.passwords = Objects.requireNonNull(passwords);
        this.rateLimit = Objects.requireNonNull(rateLimit);
        this.stepUp = Objects.requireNonNull(stepUp);
        this.dualApprovals = Objects.requireNonNull(dualApprovals);
        this.audit = Objects.requireNonNull(audit);
    }

    public MembershipRepository.Page<MembershipRepository.Member> members(SessionGrant actor,
            String search, MembershipStatus status, String role, int page, int size) {
        authorization.requireCompany(actor, actor.companyId(), MEMBERS_READ);
        validatePage(page, size);
        if (role != null && !java.util.Set.of("OWNER", "ADMIN", "MANAGER", "CASHIER", "EMPLOYEE").contains(role)) {
            throw new IllegalArgumentException("Invalid role filter");
        }
        return repository.members(actor.companyId(), normalizeSearch(search), status, role, page, size);
    }

    public MembershipRepository.Page<MembershipRepository.Invitation> invitations(SessionGrant actor,
            String search, int page, int size) {
        authorization.requireCompany(actor, actor.companyId(), MEMBERS_READ);
        validatePage(page, size);
        return repository.invitations(actor.companyId(), normalizeSearch(search), page, size);
    }

    public MembershipRepository.Invitation invite(SessionGrant actor, String suppliedEmail, String idempotencyKey) {
        authorization.requireCompany(actor, actor.companyId(), INVITE);
        String email = new AccountIdentity(suppliedEmail).value();
        if (idempotencyKey == null || idempotencyKey.length() < 16 || idempotencyKey.length() > 128
                || !idempotencyKey.matches("[A-Za-z0-9._~-]+")) {
            throw new IllegalArgumentException("Invalid idempotency key");
        }
        String idempotencyDigest = crypto.digest(idempotencyKey);
        var prior = repository.findInvitationByIdempotency(actor.companyId(), actor.accountId(), idempotencyDigest);
        if (prior.isPresent()) {
            if (!prior.get().email().equals(email)) throw new MembershipConflict();
            return prior.get();
        }

        UUID id = UUID.randomUUID();
        String token = crypto.randomToken();
        String sealed = crypto.seal("company-invitation:" + id + ":" + actor.hostname(), token);
        UUID created = repository.createInvitation(actor, id, email, crypto.digest(token),
            idempotencyDigest, sealed);
        if (created == null) throw denied(actor, id.toString());
        return repository.findInvitationByIdempotency(actor.companyId(), actor.accountId(), idempotencyDigest)
            .filter(value -> value.id().equals(created))
            .orElseThrow(() -> new IllegalStateException("Created invitation is unavailable"));
    }

    public void revokeInvitation(SessionGrant actor, UUID invitationId) {
        authorization.requireCompany(actor, actor.companyId(), INVITE);
        if (!repository.revokeInvitation(actor, invitationId)) throw denied(actor, invitationId.toString());
    }

    public void acceptInvitation(String suppliedEmail, String password, String token, String hostname, String source) {
        String email = new AccountIdentity(suppliedEmail).value();
        if (!rateLimit.allow(source, "invitation-accept:" + email)) throw new ProtectionRateLimit.Exceeded();
        if (token == null || token.length() != 43 || !token.matches("[A-Za-z0-9_-]{43}")) {
            audit.record(new SecurityAuditEvent(null, null, Action.LOGIN_DENIED, Target.ACCOUNT, null, Outcome.DENIED));
            throw new InvitationDenied();
        }
        final PasswordVerification.Verified verified;
        try {
            verified = passwords.verify(email, password);
        } catch (AuthenticationException rejected) {
            audit.record(new SecurityAuditEvent(null, null, Action.LOGIN_DENIED, Target.ACCOUNT, null, Outcome.DENIED));
            throw new InvitationDenied();
        }
        if (!repository.acceptInvitation(crypto.digest(token), verified.accountId(), verified.securityVersion(), hostname)) {
            audit.record(new SecurityAuditEvent(verified.accountId(), null, Action.AUTHORIZATION_DENIED,
                Target.RESOURCE, null, Outcome.DENIED));
            throw new InvitationDenied();
        }
    }

    public StepUpAuthorizationService.Challenge beginTransition(SessionGrant actor, UUID target,
            MembershipOperation operation, MembershipStatus expected) {
        OperationIntent intent = transitionIntent(actor, target, operation, expected);
        return stepUp.begin(actor, intent);
    }

    public void verifyTransition(SessionGrant actor, UUID stepUpId, String credential) {
        stepUp.verify(actor, stepUpId, credential);
    }

    public UUID requestTransition(SessionGrant actor, UUID target, MembershipOperation operation,
            MembershipStatus expected, String idempotencyKey, UUID stepUpId) {
        OperationIntent intent = transitionIntent(actor, target, operation, expected);
        return dualApprovals.request(actor, intent, idempotencyKey, stepUpId);
    }

    public boolean approveTransition(SessionGrant approver, UUID approvalId, UUID target,
            MembershipOperation operation, MembershipStatus expected, UUID stepUpId) {
        OperationIntent intent = transitionIntent(approver, target, operation, expected);
        return dualApprovals.approve(approver, approvalId, intent, stepUpId);
    }

    public void applyTransition(SessionGrant actor, UUID approvalId, UUID target,
            MembershipOperation operation, MembershipStatus expected) {
        OperationIntent intent = transitionIntent(actor, target, operation, expected);
        if (!repository.transition(actor, target, expected.name(), operation.requestedStatus(),
                operation.name(), approvalId, intent.digest())) {
            throw denied(actor, target.toString());
        }
    }

    private OperationIntent transitionIntent(SessionGrant actor, UUID target, MembershipOperation operation,
            MembershipStatus expected) {
        Objects.requireNonNull(target);
        Objects.requireNonNull(operation);
        Objects.requireNonNull(expected);
        authorization.requireCompany(actor, actor.companyId(), new Permission(operation.permission()));
        if (actor.accountId().equals(target) || !operation.accepts(expected.name())) {
            throw denied(actor, target.toString());
        }
        MembershipStatus current = repository.status(actor.companyId(), target)
            .orElseThrow(() -> denied(actor, target.toString()));
        if (current != expected) throw denied(actor, target.toString());
        return new OperationIntent(new Permission(operation.permission()), OperationIntent.Target.MEMBERSHIP,
            target.toString(), Map.of("companyId", actor.companyId().toString(),
                "currentStatus", expected.name(), "operation", operation.name(),
                "requestedStatus", operation.requestedStatus()));
    }

    private AuthorizationService.AuthorizationDenied denied(SessionGrant actor, String target) {
        audit.record(new SecurityAuditEvent(actor.accountId(), actor.companyId(), Action.AUTHORIZATION_DENIED,
            Target.MEMBERSHIP, target, Outcome.DENIED));
        return new AuthorizationService.AuthorizationDenied();
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid page");
        }
    }

    private static String normalizeSearch(String search) {
        if (search == null || search.isBlank()) return null;
        String value = search.strip().toLowerCase(java.util.Locale.ROOT);
        if (value.length() > 80 || value.indexOf('%') >= 0 || value.indexOf('_') >= 0 || value.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("Invalid search");
        }
        return value;
    }

    public static final class InvitationDenied extends RuntimeException {
        public InvitationDenied() { super("Invitation acceptance failed"); }
    }
    public static final class MembershipConflict extends RuntimeException {
        public MembershipConflict() { super("Membership operation conflicts with current state"); }
    }
}

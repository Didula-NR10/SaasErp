package com.saaserp.erp.platform.membership.api;

import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.authorization.application.CompanyRoleAssignmentService;
import com.saaserp.erp.platform.authorization.domain.CompanyRole;
import com.saaserp.erp.platform.membership.application.MembershipRepository;
import com.saaserp.erp.platform.membership.application.MembershipService;
import com.saaserp.erp.platform.membership.domain.MembershipOperation;
import com.saaserp.erp.platform.membership.domain.MembershipStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/company")
public final class CompanyMembershipController {
    private final MembershipService membership;
    private final CompanyRoleAssignmentService roleAssignments;
    private final ObjectMapper json;

    public CompanyMembershipController(MembershipService membership, CompanyRoleAssignmentService roleAssignments,
            ObjectMapper json) {
        this.membership = membership;
        this.roleAssignments = roleAssignments;
        this.json = json;
    }

    @GetMapping("/members")
    public MemberPage members(@AuthenticationPrincipal SessionGrant actor,
            @RequestParam(required=false) String search,
            @RequestParam(required=false) MembershipStatus status,
            @RequestParam(required=false) String role,
            @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        var result = membership.members(actor, search, status, role, page, size);
        return new MemberPage(result.items().stream().map(CompanyMembershipController::member).toList(),
            result.page(), result.size(), result.totalElements(), result.counts());
    }

    @GetMapping("/invitations")
    public InvitationPage invitations(@AuthenticationPrincipal SessionGrant actor,
            @RequestParam(required=false) String search,
            @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        var result = membership.invitations(actor, search, page, size);
        return new InvitationPage(result.items().stream().map(CompanyMembershipController::invitation).toList(),
            result.page(), result.size(), result.totalElements(), result.counts());
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public InvitationReceipt invite(@AuthenticationPrincipal SessionGrant actor,
            @Valid @RequestBody InviteRequest body,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        var invitation = membership.invite(actor, body.email(), idempotencyKey);
        return new InvitationReceipt(invitation.id(), invitation.expiresAt(), "queued");
    }

    @DeleteMapping("/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal SessionGrant actor, @PathVariable UUID invitationId) {
        membership.revokeInvitation(actor, invitationId);
    }

    @PostMapping("/invitations/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@Valid @RequestBody AcceptInvitationRequest body,
            jakarta.servlet.http.HttpServletRequest request) {
        membership.acceptInvitation(body.email(), body.password(), body.token(),
            request.getHeader("Host"), request.getRemoteAddr());
    }

    @PostMapping("/members/{accountId}/transitions/step-up")
    public StepUpChallenge beginTransition(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @Valid @RequestBody TransitionRequest body) {
        var challenge = membership.beginTransition(actor, accountId, body.operation(), body.expectedStatus());
        return stepUpChallenge(challenge);
    }

    @PostMapping("/members/{accountId}/transitions/step-up/{stepUpId}/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyTransition(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID stepUpId,
            @Valid @RequestBody CredentialRequest body) {
        membership.verifyTransition(actor, stepUpId, body.credential());
    }

    @PostMapping("/members/{accountId}/transitions")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApprovalReceipt requestTransition(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @Valid @RequestBody TransitionApprovalRequest body,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        UUID approval = membership.requestTransition(actor, accountId, body.operation(),
            body.expectedStatus(), idempotencyKey, body.stepUpId());
        return new ApprovalReceipt(approval);
    }

    @PostMapping("/members/{accountId}/transitions/approvals/{approvalId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approveTransition(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID approvalId,
            @Valid @RequestBody TransitionApprovalRequest body) {
        membership.approveTransition(actor, approvalId, accountId, body.operation(),
            body.expectedStatus(), body.stepUpId());
    }

    @PostMapping("/members/{accountId}/transitions/approvals/{approvalId}/apply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void applyTransition(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID approvalId,
            @Valid @RequestBody TransitionSelection body) {
        membership.applyTransition(actor, approvalId, accountId, body.operation(), body.expectedStatus());
    }

    @PostMapping("/members/{accountId}/role-change/step-up")
    public StepUpChallenge beginRoleChange(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @Valid @RequestBody RoleRequest body) {
        var challenge = roleAssignments.beginRequest(actor, accountId, body.requestedRole());
        return stepUpChallenge(challenge);
    }

    @PostMapping("/members/{accountId}/role-change/step-up/{stepUpId}/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyRoleChange(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID stepUpId, @PathVariable UUID accountId,
            @Valid @RequestBody CredentialRequest body) {
        roleAssignments.verifyStepUp(actor, stepUpId, body.credential());
    }

    @PostMapping("/members/{accountId}/role-change")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApprovalReceipt requestRoleChange(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @Valid @RequestBody RoleApprovalRequest body,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        UUID approval = roleAssignments.request(actor, accountId, body.requestedRole(),
            idempotencyKey, body.stepUpId());
        return new ApprovalReceipt(approval);
    }

    @PostMapping("/members/{accountId}/role-change/approvals/{approvalId}/step-up")
    public StepUpChallenge beginRoleApproval(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID approvalId,
            @Valid @RequestBody RoleRequest body) {
        var challenge = roleAssignments.beginApproval(actor, accountId, body.requestedRole());
        return stepUpChallenge(challenge);
    }

    @PostMapping("/members/{accountId}/role-change/approvals/{approvalId}/step-up/{stepUpId}/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyRoleApproval(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID approvalId, @PathVariable UUID stepUpId,
            @Valid @RequestBody CredentialRequest body) {
        roleAssignments.verifyStepUp(actor, stepUpId, body.credential());
    }

    @PostMapping("/members/{accountId}/role-change/approvals/{approvalId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approveRoleChange(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID approvalId,
            @Valid @RequestBody RoleApprovalRequest body) {
        roleAssignments.approve(actor, approvalId, accountId, body.requestedRole(), body.stepUpId());
    }

    @PostMapping("/members/{accountId}/role-change/approvals/{approvalId}/apply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void applyRoleChange(@AuthenticationPrincipal SessionGrant actor,
            @PathVariable UUID accountId, @PathVariable UUID approvalId,
            @Valid @RequestBody RoleRequest body) {
        roleAssignments.assign(actor, approvalId, accountId, body.requestedRole());
    }

    private static MemberDto member(MembershipRepository.Member value) {
        return new MemberDto(value.accountId(), value.email(), value.role(), value.status(),
            value.mfaRequired(), value.mfaEnrolled());
    }

    private static InvitationDto invitation(MembershipRepository.Invitation value) {
        return new InvitationDto(value.id(), value.email(), value.status(), value.expiresAt());
    }

    private StepUpChallenge stepUpChallenge(
            com.saaserp.erp.platform.authorization.application.StepUpAuthorizationService.Challenge value) {
        try {
            return new StepUpChallenge(value.id(), json.readTree(value.publicKey()));
        } catch (JacksonException invalidChallenge) {
            throw new IllegalStateException("Unable to encode step-up challenge", invalidChallenge);
        }
    }

    public record InviteRequest(@NotBlank @Size(max=254) String email) { }
    public record AcceptInvitationRequest(@NotBlank @Size(max=254) String email,
            @NotBlank @Size(min=15,max=128) String password, @NotBlank @Size(min=43,max=43) String token) {
        @Override public String toString() { return "AcceptInvitationRequest[redacted]"; }
    }
    public record TransitionRequest(@NotNull MembershipOperation operation,
            @NotNull MembershipStatus expectedStatus) { }
    public record TransitionApprovalRequest(@NotNull MembershipOperation operation,
            @NotNull MembershipStatus expectedStatus, @NotNull UUID stepUpId) { }
    public record TransitionSelection(@NotNull MembershipOperation operation,
            @NotNull MembershipStatus expectedStatus) { }
    public record RoleRequest(@NotNull CompanyRole requestedRole) { }
    public record RoleApprovalRequest(@NotNull CompanyRole requestedRole, @NotNull UUID stepUpId) { }
    public record CredentialRequest(@NotBlank @Size(max=65536) String credential) {
        @Override public String toString() { return "CredentialRequest[redacted]"; }
    }
    public record StepUpChallenge(UUID id, JsonNode publicKey) { }
    public record ApprovalReceipt(UUID approvalId) { }
    public record InvitationReceipt(UUID invitationId, Instant expiresAt, String deliveryStatus) { }
    public record MemberDto(UUID accountId, String email, String role, MembershipStatus status,
            boolean mfaRequired, boolean mfaEnrolled) { }
    public record InvitationDto(UUID invitationId, String email, String status, Instant expiresAt) { }
    public record MemberPage(List<MemberDto> items, int page, int size, long totalElements,
            MembershipRepository.Counts counts) { }
    public record InvitationPage(List<InvitationDto> items, int page, int size, long totalElements,
            MembershipRepository.Counts counts) { }
}

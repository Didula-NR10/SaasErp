package com.saaserp.erp.platform.administration;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/platform")
public class PlatformAdminController {
    private final PlatformAdminService admins;
    private final PlatformAdminLoginService login;
    private final PlatformAdminCeremonies ceremonies;
    public PlatformAdminController(PlatformAdminService admins,PlatformAdminLoginService login,PlatformAdminCeremonies ceremonies){
        this.admins=admins;this.login=login;this.ceremonies=ceremonies;
    }

    @PostMapping("/bootstrap/enroll/options")
    public PlatformAdminCeremonies.Challenge enrollmentOptions(HttpSession session,@Valid @RequestBody EnrollmentOptions request) {
        return ceremonies.enrollmentOptions("BOOTSTRAP",request.token(),request.email(),null,session);
    }
    @PostMapping("/bootstrap/enroll")
    public void enroll(HttpSession session,@Valid @RequestBody BootstrapEnrollRequest request) {
        if(!ceremonies.enroll(request.challengeId(),"BOOTSTRAP",request.token(),request.email(),request.password(),request.attestation(),session))
            throw new IllegalStateException("Bootstrap denied");
    }

    @PostMapping("/auth/login")
    public PlatformAdminLoginService.LoginChallenge login(HttpSession session,@Valid @RequestBody PlatformLoginRequest request) {
        return login.begin(request.email(),request.password(),session);
    }
    @PostMapping("/auth/login/verify")
    public Map<String,UUID> loginVerify(HttpServletRequest httpRequest,HttpServletResponse httpResponse,@Valid @RequestBody PlatformLoginVerifyRequest request) {
        var session=login.verify(request.challengeId(),request.assertion(),httpRequest,httpResponse);
        return Map.of("sessionId",session.sessionId(),"accountId",session.accountId());
    }

    @PostMapping("/administrators/invitations/accept/options")
    public PlatformAdminCeremonies.Challenge invitationOptions(HttpSession session,@Valid @RequestBody InvitationOptions request) {
        return ceremonies.enrollmentOptions("INVITATION",request.token(),request.email(),request.invitationId(),session);
    }
    @PostMapping("/administrators/invitations/accept")
    public void acceptInvitation(HttpSession session,@Valid @RequestBody AdministratorInvitationAcceptRequest request) {
        if(!ceremonies.enroll(request.challengeId(),"INVITATION",request.token(),request.email(),request.password(),request.attestation(),session))
            throw new IllegalStateException("Administrator invitation denied");
    }

    @PostMapping("/step-up")
    public PlatformAdminCeremonies.Challenge stepUp(Authentication authentication,@Valid @RequestBody StepUpRequest request) {
        return admins.beginStepUp(session(authentication),request.permission(),request.targetType(),
            request.targetId(),request.parameters()==null?Map.of():request.parameters());
    }

    @PostMapping("/step-up/{stepUpId}/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(Authentication authentication,@PathVariable UUID stepUpId,
            @Valid @RequestBody StepUpVerifyRequest request) {
        if(!admins.verifyStepUp(session(authentication),stepUpId,request.assertion()))
            throw new IllegalStateException("Platform step-up denied");
    }

    @GetMapping("/registration-policy")
    public Map<String,Object> policy(Authentication authentication) {
        return admins.registrationPolicy(session(authentication));
    }

    @PutMapping("/registration-policy")
    public void policy(Authentication authentication,@Valid @RequestBody PolicyRequest request) {
        if(!admins.changeRegistrationPolicy(session(authentication),request.manualApprovalRequired(),
            request.expectedVersion(),request.stepUpId(),request.approvalId(),request.idempotencyKey()))
            throw new IllegalStateException("Policy change denied");
    }
    @PostMapping("/registration-policy/changes")
    public java.util.Map<String,UUID> requestPolicyChange(Authentication authentication,
            @Valid @RequestBody PolicyChangeRequest request) {
        UUID id=admins.requestPolicyChange(session(authentication),request.expectedVersion(),request.manualApprovalRequired(),
            request.stepUpId(),request.idempotencyDigest());
        boolean created=id!=null;
        if(!created) throw new IllegalStateException("Policy change request denied");
        return java.util.Map.of("approvalId",id);
    }
    @PostMapping("/registration-policy/changes/{approvalId}/approve")
    public void approvePolicyChange(Authentication authentication,@PathVariable UUID approvalId,
            @Valid @RequestBody PolicyApproveRequest request) {
        boolean approved=admins.approvePolicyChange(session(authentication),approvalId,request.stepUpId());
        if(!approved) throw new IllegalStateException("Policy approval denied");
    }

    @PostMapping("/administrators/invitations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public java.util.Map<String,UUID> invite(Authentication authentication,@Valid @RequestBody InvitationRequest request) {
        UUID id=admins.invite(session(authentication),request.email(),request.role(),request.token(),
            request.idempotencyKey(),request.expiresAt());
        if(id==null) throw new IllegalStateException("Invitation denied");
        return java.util.Map.of("invitationId",id);
    }

    private static PlatformSessionContext session(Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof PlatformSessionContext session))
            throw new IllegalStateException("Platform session required");
        return session;
    }

    public record EnrollmentOptions(@NotBlank @Size(min=43,max=43) String token,@NotBlank @Size(max=254) String email){ @Override public String toString(){return "[REDACTED]";} }
    public record InvitationOptions(@NotNull UUID invitationId,@NotBlank @Size(min=43,max=43) String token,
        @NotBlank @Size(max=254) String email){ @Override public String toString(){return "[REDACTED]";} }
    public record BootstrapEnrollRequest(@NotNull UUID challengeId,@NotBlank @Size(max=254) String email,
        @NotBlank @Size(min=15,max=128) String password,@NotBlank @Size(min=43,max=43) String token,
        @NotBlank @Size(max=65536) String attestation){ @Override public String toString(){return "[REDACTED]";} }
    public record PlatformLoginRequest(@NotBlank @Size(max=254) String email,
        @NotBlank @Size(min=15,max=128) String password){ @Override public String toString(){return "[REDACTED]";} }
    public record PlatformLoginVerifyRequest(@NotNull UUID challengeId,@NotBlank @Size(max=65536) String assertion){ @Override public String toString(){return "[REDACTED]";} }
    public record StepUpRequest(@NotBlank String permission,@NotBlank String targetType,
        @NotBlank @Size(max=128) String targetId,Map<String,String> parameters){}
    public record StepUpVerifyRequest(@NotBlank @Size(max=65536) String assertion){ @Override public String toString(){return "[REDACTED]";} }
    public record PolicyRequest(boolean manualApprovalRequired,long expectedVersion,
        @NotNull UUID stepUpId,@NotNull UUID approvalId,@NotBlank @Size(min=16,max=128) String idempotencyKey){}
    public record PolicyChangeRequest(boolean manualApprovalRequired,long expectedVersion,
        @NotNull UUID stepUpId,@NotBlank @Size(min=64,max=64) String idempotencyDigest){}
    public record PolicyApproveRequest(@NotNull UUID stepUpId){}
    public record InvitationRequest(@NotBlank @Size(max=254) String email,@NotBlank String role,
        @NotBlank @Size(min=43,max=43) String token,@NotBlank @Size(min=16,max=128) String idempotencyKey,@NotNull Instant expiresAt){ @Override public String toString(){return "[REDACTED]";} }
    public record AdministratorInvitationAcceptRequest(@NotNull UUID challengeId,
        @NotBlank @Size(min=43,max=43) String token,@NotBlank @Size(max=254) String email,
        @NotBlank @Size(min=15,max=128) String password,@NotBlank @Size(max=65536) String attestation){ @Override public String toString(){return "[REDACTED]";} }
}

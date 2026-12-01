package com.saaserp.erp.platform.membership.api;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.membership.application.MembershipService;
import com.saaserp.erp.platform.identity.application.ProtectionRateLimit;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes=CompanyMembershipController.class)
public final class MembershipApiExceptionHandler {
    @ExceptionHandler(MembershipService.InvitationDenied.class)
    ProblemDetail invitationDenied() {
        return problem(HttpStatus.UNAUTHORIZED, "invitation_acceptance_failed");
    }

    @ExceptionHandler(AuthorizationService.AuthorizationDenied.class)
    ProblemDetail denied() {
        return problem(HttpStatus.FORBIDDEN, "access_denied");
    }

    @ExceptionHandler(MembershipService.MembershipConflict.class)
    ProblemDetail conflict() {
        return problem(HttpStatus.CONFLICT, "membership_conflict");
    }

    @ExceptionHandler(ProtectionRateLimit.Exceeded.class)
    ProblemDetail limited() {
        return problem(HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalidRequest() {
        return problem(HttpStatus.BAD_REQUEST, "invalid_request");
    }

    private static ProblemDetail problem(HttpStatus status, String code) {
        ProblemDetail detail = ProblemDetail.forStatus(status);
        detail.setProperty("code", code);
        return detail;
    }
}

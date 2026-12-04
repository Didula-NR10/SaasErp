package com.saaserp.erp.platform.billing.api;

import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.billing.application.BillingService;
import java.sql.SQLException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {BillingController.class,HostedPaymentController.class,SubscriptionController.class,PlatformBillingController.class})
public final class BillingApiExceptionHandler {
    @ExceptionHandler({AuthorizationService.AuthorizationDenied.class,com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService.PlatformAuthorizationDenied.class})
    ProblemDetail denied() {
        return problem(HttpStatus.FORBIDDEN, "billing_authorization_required");
    }

    @ExceptionHandler(BillingService.BillingOrderNotFound.class)
    ProblemDetail missing() {
        return problem(HttpStatus.NOT_FOUND, "billing_order_not_found");
    }

    @ExceptionHandler(BillingService.BillingConflict.class)
    ProblemDetail conflict() {
        return problem(HttpStatus.CONFLICT, "billing_conflict");
    }

    @ExceptionHandler(BillingService.BillingUnavailable.class)
    ProblemDetail unavailable() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "billing_unavailable");
    }

    @ExceptionHandler({
        IllegalArgumentException.class,
        MethodArgumentNotValidException.class,
        MissingRequestHeaderException.class
    })
    ProblemDetail invalid() {
        return problem(HttpStatus.BAD_REQUEST, "invalid_billing_request");
    }

    @ExceptionHandler(DataAccessException.class)
    ProblemDetail database(DataAccessException error) {
        String sqlState = sqlState(error);
        if ("BL001".equals(sqlState) || isBillingStateConflict(error)
                || "40001".equals(sqlState) || "23505".equals(sqlState)) {
            return problem(HttpStatus.CONFLICT, "billing_conflict");
        }
        if ("42501".equals(sqlState)) {
            return problem(HttpStatus.FORBIDDEN, "billing_authorization_required");
        }
        if ("P0002".equals(sqlState)) {
            return problem(HttpStatus.NOT_FOUND, "billing_order_not_found");
        }
        if ("BL002".equals(sqlState)) {
            return problem(HttpStatus.SERVICE_UNAVAILABLE, "billing_unavailable");
        }
        if ("P0003".equals(sqlState)) {
            return problem(HttpStatus.CONFLICT, "billing_order_expired");
        }
        if ("22023".equals(sqlState) || "23514".equals(sqlState)) {
            return problem(HttpStatus.BAD_REQUEST, "invalid_billing_request");
        }
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "billing_unavailable");
    }

    private static String sqlState(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) return sqlException.getSQLState();
        }
        return null;
    }

    private static boolean isBillingStateConflict(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException
                    && "P0001".equals(sqlException.getSQLState())) {
                String message = sqlException.getMessage();
                return message != null && (message.contains("Billing order cannot be cancelled")
                        || message.contains("Billing order cannot accept payment")
                        || message.contains("Billing order has unresolved payment activity"));
            }
        }
        return false;
    }

    private static ProblemDetail problem(HttpStatus status, String code) {
        ProblemDetail detail = ProblemDetail.forStatus(status);
        detail.setProperty("code", code);
        return detail;
    }
}

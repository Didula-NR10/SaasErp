package com.saaserp.erp.platform.administration;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes=PlatformAdminController.class)
public class PlatformAdminErrors {
    @ExceptionHandler({IllegalStateException.class,com.webauthn4j.util.exception.WebAuthnException.class,
        com.saaserp.erp.platform.identity.application.ProtectionFailure.class,
        org.springframework.security.core.AuthenticationException.class})
    ResponseEntity<Map<String,String>> denied() {
        return ResponseEntity.status(401).body(Map.of("code","authentication_failed"));
    }
    @ExceptionHandler({IllegalArgumentException.class,org.springframework.web.bind.MethodArgumentNotValidException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class,tools.jackson.core.JacksonException.class})
    ResponseEntity<Map<String,String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("code","invalid_request"));
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class,org.springframework.transaction.TransactionException.class})
    ResponseEntity<Map<String,String>> unavailable() {
        return ResponseEntity.status(503).body(Map.of("code","security_unavailable"));
    }
}

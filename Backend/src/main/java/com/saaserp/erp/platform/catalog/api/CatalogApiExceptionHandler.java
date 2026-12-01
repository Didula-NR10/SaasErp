package com.saaserp.erp.platform.catalog.api;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.catalog.application.CatalogService;
import java.sql.SQLException;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = PublicCatalogController.class)
public final class CatalogApiExceptionHandler {
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException error) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalidDto(MethodArgumentNotValidException error) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
    }

    @ExceptionHandler({
        CatalogService.CatalogProductNotFound.class,
        PlatformCatalogController.PlatformSessionRequired.class,
        PlatformAuthorizationService.PlatformAuthorizationDenied.class
    })
    public ResponseEntity<Map<String, String>> forbiddenOrMissing(RuntimeException error) {
        if (error instanceof CatalogService.CatalogProductNotFound) {
            return error(HttpStatus.NOT_FOUND, "CATALOG_PRODUCT_NOT_FOUND");
        }
        if (error instanceof PlatformCatalogController.PlatformSessionRequired
                || error instanceof PlatformAuthorizationService.PlatformAuthorizationDenied) {
            return error(HttpStatus.FORBIDDEN, "PLATFORM_AUTHORIZATION_REQUIRED");
        }
        throw error;
    }

    @ExceptionHandler(CatalogService.PlatformStepUpUnavailable.class)
    public ResponseEntity<Map<String, String>> stepUpUnavailable(
            CatalogService.PlatformStepUpUnavailable error) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "PLATFORM_STEP_UP_UNAVAILABLE");
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, String>> databaseFailure(DataAccessException error) {
        String sqlState = sqlState(error);
        if ("40001".equals(sqlState) || "23505".equals(sqlState)) {
            return error(HttpStatus.CONFLICT, "CATALOG_CONCURRENT_CHANGE");
        }
        if ("42501".equals(sqlState)) {
            return error(HttpStatus.FORBIDDEN, "PLATFORM_AUTHORIZATION_REQUIRED");
        }
        if ("P0002".equals(sqlState)) {
            return error(HttpStatus.NOT_FOUND, "CATALOG_RESOURCE_NOT_FOUND");
        }
        if ("22023".equals(sqlState) || "23514".equals(sqlState)) {
            return error(HttpStatus.BAD_REQUEST, "INVALID_CATALOG_CONFIGURATION");
        }
        if ("55000".equals(sqlState)) {
            return error(HttpStatus.CONFLICT, "CATALOG_VERSION_IMMUTABLE");
        }
        return error(HttpStatus.SERVICE_UNAVAILABLE, "CATALOG_UNAVAILABLE");
    }

    private static String sqlState(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
        }
        return null;
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String code) {
        return ResponseEntity.status(status).body(Map.of("code", code));
    }
}

package com.oneqms.shared.web;

import com.oneqms.shared.QmsException;
import com.oneqms.shared.TenantContext;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Global RFC 9457 (application/problem+json) error handler (INT-API-003).
 * Never exposes stack traces, SQL internals, or secrets.
 */
@RestControllerAdvice
public class GlobalProblemExceptionHandler {

    @ExceptionHandler(QmsException.class)
    public ProblemDetail handleQmsException(QmsException ex) {
        return buildProblem(ex.getStatus(), ex.getErrorCode(), ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
            .findFirst()
            .map(err -> err.getField() + ": " + err.getDefaultMessage())
            .orElse("Request validation failed");
        return buildProblem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(HttpMessageNotReadableException ex) {
        return buildProblem(
            HttpStatus.BAD_REQUEST,
            "MALFORMED_OR_UNKNOWN_FIELD",
            "Request payload is malformed or contains unknown fields"
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return buildProblem(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Insufficient permissions for requested resource");
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuth(AuthenticationException ex) {
        return buildProblem(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Valid authentication credentials are required");
    }

    @ExceptionHandler(java.time.DateTimeException.class)
    public ProblemDetail handleInvalidTimeZone(java.time.DateTimeException ex) {
        return buildProblem(HttpStatus.BAD_REQUEST, "INVALID_TIMEZONE", "Invalid IANA timezone or date/time value");
    }

    @ExceptionHandler(java.util.NoSuchElementException.class)
    public ProblemDetail handleMissingTenantContext(java.util.NoSuchElementException ex) {
        return buildProblem(HttpStatus.UNAUTHORIZED, "TENANT_CONTEXT_MISSING", "Authenticated tenant context is required");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        return buildProblem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }

    private ProblemDetail buildProblem(HttpStatus status, String errorCode, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("https://oneqms.io/problems/" + errorCode.toLowerCase().replace('_', '-')));
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("errorCode", errorCode);
        String traceId = TenantContext.get()
            .map(TenantContext.Context::traceId)
            .orElseGet(() -> UUID.randomUUID().toString());
        problem.setProperty("traceId", traceId);
        return problem;
    }
}

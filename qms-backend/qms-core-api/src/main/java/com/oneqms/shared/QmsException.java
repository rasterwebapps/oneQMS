package com.oneqms.shared;

import org.springframework.http.HttpStatus;

/**
 * Domain and security exception mapped deterministically to RFC 9457 application/problem+json (INT-API-003).
 */
public class QmsException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public QmsException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public static QmsException badRequest(String errorCode, String message) {
        return new QmsException(HttpStatus.BAD_REQUEST, errorCode, message);
    }

    public static QmsException unauthorized(String errorCode, String message) {
        return new QmsException(HttpStatus.UNAUTHORIZED, errorCode, message);
    }

    public static QmsException forbidden(String errorCode, String message) {
        return new QmsException(HttpStatus.FORBIDDEN, errorCode, message);
    }

    public static QmsException notFound(String errorCode, String message) {
        return new QmsException(HttpStatus.NOT_FOUND, errorCode, message);
    }

    public static QmsException conflict(String errorCode, String message) {
        return new QmsException(HttpStatus.CONFLICT, errorCode, message);
    }

    public static QmsException unprocessable(String errorCode, String message) {
        return new QmsException(HttpStatus.UNPROCESSABLE_CONTENT, errorCode, message);
    }
}

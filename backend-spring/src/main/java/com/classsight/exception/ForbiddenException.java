package com.classsight.exception;

/** Mapped to HTTP 403 by GlobalApiExceptionHandler. */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}

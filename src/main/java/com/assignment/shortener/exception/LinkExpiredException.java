package com.assignment.shortener.exception;

/** Thrown when a code exists but has passed its expiry. Mapped to HTTP 410 by GlobalExceptionHandler. */
public class LinkExpiredException extends RuntimeException {
    public LinkExpiredException(String message) {
        super(message);
    }
}

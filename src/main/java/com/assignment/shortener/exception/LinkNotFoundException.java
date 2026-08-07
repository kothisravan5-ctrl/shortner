package com.assignment.shortener.exception;

/** Thrown when a code has no matching (active) link. Mapped to HTTP 404 by GlobalExceptionHandler. */
public class LinkNotFoundException extends RuntimeException {
    public LinkNotFoundException(String message) {
        super(message);
    }
}

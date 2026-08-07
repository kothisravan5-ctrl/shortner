package com.assignment.shortener.exception;

/** Thrown when a caller-supplied custom alias already exists. Mapped to HTTP 409 by GlobalExceptionHandler. */
public class AliasTakenException extends RuntimeException {
    public AliasTakenException(String message) {
        super(message);
    }
}

package com.assignment.orchestrator;

/** Raised to halt an entire run immediately (e.g. deadlock guard tripped). */
public class SafeStopException extends RuntimeException {
    public SafeStopException(String message) {
        super(message);
    }
}

package com.assignment.shortener.exception;

/**
 * Thrown for request validation failures. Mapped to HTTP 422 by GlobalExceptionHandler.
 *
 * NOTE: a full Spring Boot setup would normally express these as Bean Validation
 * (JSR-380 / jakarta.validation) annotations on the request DTO, enforced
 * automatically via @Valid on the controller method. That library
 * (hibernate-validator) isn't available offline in this build environment (see
 * README), so validation here is explicit, imperative code in
 * RequestValidator instead. The validation rules themselves are identical;
 * only the enforcement mechanism differs.
 */
public class ValidationException extends RuntimeException {
    public ValidationException(String message) {
        super(message);
    }
}

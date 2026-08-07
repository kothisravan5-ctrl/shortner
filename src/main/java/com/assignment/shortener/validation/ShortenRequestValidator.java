package com.assignment.shortener.validation;

import com.assignment.shortener.dto.ShortenRequest;
import com.assignment.shortener.exception.ValidationException;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Validates {@link ShortenRequest}.
 *
 * A full Spring Boot project would normally express these rules as Bean
 * Validation (JSR-380) annotations directly on the DTO --
 * {@code @NotBlank}, {@code @Pattern}, {@code @Positive} -- enforced
 * automatically by adding {@code @Valid} to the controller method
 * parameter. That requires hibernate-validator (or another JSR-380
 * implementation), which isn't available offline in this build
 * environment (no Maven Central access -- see README's dependency
 * table). This class enforces the identical rules imperatively instead.
 * If moved to an environment with Maven Central access, the natural
 * next step is deleting this class and annotating ShortenRequest
 * directly.
 */
@Component
public class ShortenRequestValidator {

    private static final Pattern URL_PATTERN = Pattern.compile("^https?://.+");
    private static final Pattern ALIAS_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{3,32}$");
    private static final int MAX_URL_LENGTH = 4096;

    public void validate(ShortenRequest request) {
        if (request == null) {
            throw new ValidationException("request body is required");
        }

        String longUrl = request.getLongUrl();
        if (longUrl == null || !URL_PATTERN.matcher(longUrl).matches()) {
            throw new ValidationException("long_url must start with http:// or https://");
        }
        if (longUrl.length() > MAX_URL_LENGTH) {
            throw new ValidationException("long_url exceeds maximum length of " + MAX_URL_LENGTH + " characters");
        }

        String alias = request.getCustomAlias();
        if (alias != null && !ALIAS_PATTERN.matcher(alias).matches()) {
            throw new ValidationException(
                    "custom_alias must be 3-32 chars, alphanumeric/underscore/hyphen only");
        }

        Long ttl = request.getTtlSeconds();
        if (ttl != null && ttl <= 0) {
            throw new ValidationException("ttl_seconds must be a positive integer");
        }
    }
}

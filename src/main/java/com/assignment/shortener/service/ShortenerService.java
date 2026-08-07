package com.assignment.shortener.service;

import com.assignment.shortener.exception.AliasTakenException;
import com.assignment.shortener.exception.LinkExpiredException;
import com.assignment.shortener.exception.LinkNotFoundException;
import com.assignment.shortener.model.ClickRecord;
import com.assignment.shortener.model.LinkRecord;
import com.assignment.shortener.repository.LinkStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Domain layer for the shortener -- constructor-injected Spring bean,
 * framework-free otherwise (no HTTP/servlet types leak in here), so it's
 * directly unit-testable without standing up a web context.
 */
@Service
public class ShortenerService {

    private static final String ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int CODE_LENGTH = 7;
    private static final int MAX_GENERATION_ATTEMPTS = 5;

    private final LinkStore store;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public ShortenerService(LinkStore store) {
        this.store = store;
    }

    public record CreateResult(String code, String longUrl, Instant createdAt, Instant expiresAt) {
    }

    public CreateResult createShortLink(String longUrl, String customAlias, Long ttlSeconds, String owner) {
        Instant now = Instant.now();
        Instant expiresAt = ttlSeconds == null ? null : now.plusSeconds(ttlSeconds);

        String code;
        boolean isCustom;
        if (customAlias != null) {
            if (store.exists(customAlias)) {
                throw new AliasTakenException("alias '" + customAlias + "' is already in use");
            }
            code = customAlias;
            isCustom = true;
        } else {
            code = generateCode();
            int attempts = 1;
            while (store.exists(code)) {
                if (attempts >= MAX_GENERATION_ATTEMPTS) {
                    throw new IllegalStateException("failed to allocate a unique code; retry request");
                }
                code = generateCode();
                attempts++;
            }
            isCustom = false;
        }

        store.putLink(new LinkRecord(code, longUrl, now, expiresAt, isCustom, owner, true));
        return new CreateResult(code, longUrl, now, expiresAt);
    }

    public String resolveLink(String code, String referrer, String userAgent, String ip) {
        LinkRecord link = store.get(code);
        if (link == null) {
            throw new LinkNotFoundException("no link found for code '" + code + "'");
        }
        if (!link.active) {
            throw new LinkNotFoundException("link '" + code + "' has been deactivated");
        }
        if (link.expiresAt != null && Instant.now().isAfter(link.expiresAt)) {
            throw new LinkExpiredException("link '" + code + "' expired at " + link.expiresAt);
        }

        String ipHash = ip == null ? null : sha256Prefix(ip, 16);
        store.addClick(new ClickRecord(code, Instant.now(), referrer, userAgent, ipHash));
        return link.longUrl;
    }

    public void deactivateLink(String code) {
        if (!store.exists(code)) {
            throw new LinkNotFoundException("no link found for code '" + code + "'");
        }
        store.deactivate(code);
    }

    private String generateCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String sha256Prefix(String input, int length) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes());
            return HexFormat.of().formatHex(hash).substring(0, length);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}

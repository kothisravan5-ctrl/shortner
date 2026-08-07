package com.assignment.shortener.dto;

import java.time.Instant;

public class ShortenResponse {

    private String code;
    private String shortUrl;
    private String longUrl;
    private Instant createdAt;
    private Instant expiresAt;

    public ShortenResponse() {
    }

    public ShortenResponse(String code, String shortUrl, String longUrl, Instant createdAt, Instant expiresAt) {
        this.code = code;
        this.shortUrl = shortUrl;
        this.longUrl = longUrl;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public String getCode() {
        return code;
    }

    public String getShortUrl() {
        return shortUrl;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}

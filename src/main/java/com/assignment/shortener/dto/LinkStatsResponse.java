package com.assignment.shortener.dto;

import java.time.Instant;

public class LinkStatsResponse {

    private String code;
    private String longUrl;
    private Instant createdAt;
    private Instant expiresAt;
    private boolean isActive;
    private int totalClicks;
    private Instant lastClickedAt;

    public LinkStatsResponse() {
    }

    public LinkStatsResponse(String code, String longUrl, Instant createdAt, Instant expiresAt,
                              boolean isActive, int totalClicks, Instant lastClickedAt) {
        this.code = code;
        this.longUrl = longUrl;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.isActive = isActive;
        this.totalClicks = totalClicks;
        this.lastClickedAt = lastClickedAt;
    }

    public String getCode() {
        return code;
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

    public boolean isActive() {
        return isActive;
    }

    public int getTotalClicks() {
        return totalClicks;
    }

    public Instant getLastClickedAt() {
        return lastClickedAt;
    }
}

package com.assignment.shortener.model;

import java.time.Instant;

public final class ClickRecord {
    public final String code;
    public final Instant clickedAt;
    public final String referrer;   // nullable
    public final String userAgent;  // nullable
    public final String ipHash;     // nullable

    public ClickRecord(String code, Instant clickedAt, String referrer, String userAgent, String ipHash) {
        this.code = code;
        this.clickedAt = clickedAt;
        this.referrer = referrer;
        this.userAgent = userAgent;
        this.ipHash = ipHash;
    }
}

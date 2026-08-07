package com.assignment.shortener.model;

import java.time.Instant;

/** A single shortened link. Immutable except for `active`, which soft-deletes it. */
public final class LinkRecord {
    public final String code;
    public final String longUrl;
    public final Instant createdAt;
    public final Instant expiresAt;   // nullable
    public final boolean custom;
    public final String owner;        // nullable
    public volatile boolean active;

    public LinkRecord(String code, String longUrl, Instant createdAt, Instant expiresAt,
                       boolean custom, String owner, boolean active) {
        this.code = code;
        this.longUrl = longUrl;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.custom = custom;
        this.owner = owner;
        this.active = active;
    }
}

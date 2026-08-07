package com.assignment.shortener.dto;

import java.time.Instant;

public class ClickEventResponse {

    private Instant clickedAt;
    private String referrer;
    private String userAgent;

    public ClickEventResponse() {
    }

    public ClickEventResponse(Instant clickedAt, String referrer, String userAgent) {
        this.clickedAt = clickedAt;
        this.referrer = referrer;
        this.userAgent = userAgent;
    }

    public Instant getClickedAt() {
        return clickedAt;
    }

    public String getReferrer() {
        return referrer;
    }

    public String getUserAgent() {
        return userAgent;
    }
}

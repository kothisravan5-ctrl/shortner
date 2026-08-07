package com.assignment.shortener.dto;

/**
 * Request body for POST /api/shorten. Plain POJO with a no-arg constructor
 * and getters/setters so Jackson can bind it directly -- Spring MVC's
 * MappingJackson2HttpMessageConverter handles the (de)serialization; no
 * hand-rolled JSON parsing needed here (contrast with the earlier
 * plain-JDK port, which had to hand-roll a JSON parser since Jackson
 * wasn't available then).
 */
public class ShortenRequest {

    private String longUrl;
    private String customAlias;
    private Long ttlSeconds;
    private String owner;

    public ShortenRequest() {
    }

    public String getLongUrl() {
        return longUrl;
    }

    public void setLongUrl(String longUrl) {
        this.longUrl = longUrl;
    }

    public String getCustomAlias() {
        return customAlias;
    }

    public void setCustomAlias(String customAlias) {
        this.customAlias = customAlias;
    }

    public Long getTtlSeconds() {
        return ttlSeconds;
    }

    public void setTtlSeconds(Long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }
}

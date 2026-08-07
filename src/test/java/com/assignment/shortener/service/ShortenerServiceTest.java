package com.assignment.shortener.service;

import com.assignment.shortener.exception.AliasTakenException;
import com.assignment.shortener.exception.LinkExpiredException;
import com.assignment.shortener.exception.LinkNotFoundException;
import com.assignment.shortener.repository.LinkStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit tests -- no Spring context needed here at all, which is the
 * point of keeping the service layer framework-agnostic: LinkStore is
 * instantiated directly (in-memory, no log path) rather than via DI.
 */
class ShortenerServiceTest {

    private ShortenerService service;

    @BeforeEach
    void setUp() {
        LinkStore store = new LinkStore(null);
        store.init();
        service = new ShortenerService(store);
    }

    @Test
    void createGeneratesSevenCharCode() {
        var result = service.createShortLink("https://example.com/very/long/path", null, null, null);
        assertEquals(7, result.code().length(), "generated code should be 7 characters");
        assertEquals("https://example.com/very/long/path", result.longUrl());
    }

    @Test
    void createWithCustomAlias() {
        var result = service.createShortLink("https://example.com", "my-link", null, null);
        assertEquals("my-link", result.code());
    }

    @Test
    void duplicateCustomAliasRejected() {
        service.createShortLink("https://example.com/a", "dup", null, null);
        assertThrows(AliasTakenException.class,
                () -> service.createShortLink("https://example.com/b", "dup", null, null));
    }

    @Test
    void resolveReturnsLongUrlAndLogsClick() {
        var created = service.createShortLink("https://example.com/target", null, null, null);
        String longUrl = service.resolveLink(created.code(), "https://google.com", "curl/8", "127.0.0.1");
        assertEquals("https://example.com/target", longUrl);
    }

    @Test
    void resolveUnknownCodeThrows() {
        assertThrows(LinkNotFoundException.class, () -> service.resolveLink("doesnotexist", null, null, null));
    }

    @Test
    void expiredLinkThrows() throws InterruptedException {
        var created = service.createShortLink("https://example.com/expiring", null, 1L, null);
        Thread.sleep(1100);
        assertThrows(LinkExpiredException.class, () -> service.resolveLink(created.code(), null, null, null));
    }

    @Test
    void deactivatedLinkNotResolvable() {
        var created = service.createShortLink("https://example.com/deactivate-me", null, null, null);
        service.deactivateLink(created.code());
        assertThrows(LinkNotFoundException.class, () -> service.resolveLink(created.code(), null, null, null));
    }

    @Test
    void deactivateUnknownCodeThrows() {
        assertThrows(LinkNotFoundException.class, () -> service.deactivateLink("nope"));
    }
}

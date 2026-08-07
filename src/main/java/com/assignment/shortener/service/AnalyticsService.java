package com.assignment.shortener.service;

import com.assignment.shortener.exception.LinkNotFoundException;
import com.assignment.shortener.model.ClickRecord;
import com.assignment.shortener.model.LinkRecord;
import com.assignment.shortener.repository.LinkStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/** Read-model: aggregates click data for a given short code. */
@Service
public class AnalyticsService {

    private final LinkStore store;

    @Autowired
    public AnalyticsService(LinkStore store) {
        this.store = store;
    }

    public record LinkStats(String code, String longUrl, Instant createdAt, Instant expiresAt,
                             boolean active, int totalClicks, Instant lastClickedAt) {
    }

    public LinkStats getLinkStats(String code) {
        LinkRecord link = store.get(code);
        if (link == null) {
            throw new LinkNotFoundException("no link found for code '" + code + "'");
        }
        List<ClickRecord> events = store.clicksFor(code);
        Instant last = events.stream().map(c -> c.clickedAt).max(Instant::compareTo).orElse(null);
        return new LinkStats(link.code, link.longUrl, link.createdAt, link.expiresAt,
                link.active, events.size(), last);
    }

    public List<ClickRecord> getClickEvents(String code, int limit) {
        if (!store.exists(code)) {
            throw new LinkNotFoundException("no link found for code '" + code + "'");
        }
        List<ClickRecord> events = store.clicksFor(code);
        int from = Math.max(0, events.size() - limit);
        return events.subList(from, events.size()).reversed();
    }
}

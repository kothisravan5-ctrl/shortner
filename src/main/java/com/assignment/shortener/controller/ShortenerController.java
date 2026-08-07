package com.assignment.shortener.controller;

import com.assignment.shortener.dto.ClickEventResponse;
import com.assignment.shortener.dto.LinkStatsResponse;
import com.assignment.shortener.dto.ShortenRequest;
import com.assignment.shortener.dto.ShortenResponse;
import com.assignment.shortener.model.ClickRecord;
import com.assignment.shortener.service.AnalyticsService;
import com.assignment.shortener.service.ShortenerService;
import com.assignment.shortener.validation.ShortenRequestValidator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.view.RedirectView;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/**
 * URL Shortener REST API -- real Spring MVC, dispatched by a real
 * embedded Tomcat + DispatcherServlet (see WebAppInitializer / WebConfig).
 *
 * Routes (same contract as the plain-JDK port, so existing docs/clients
 * still apply):
 *   POST   /api/shorten
 *   GET    /{code}                          (redirect + log a click)
 *   GET    /api/analytics/{code}
 *   GET    /api/analytics/{code}/events
 *   DELETE /api/links/{code}
 *   GET    /health
 */
@RestController
public class ShortenerController {

    private final ShortenerService shortenerService;
    private final AnalyticsService analyticsService;
    private final ShortenRequestValidator validator;
    private final String baseUrl;

    @Autowired
    public ShortenerController(ShortenerService shortenerService, AnalyticsService analyticsService,
                                ShortenRequestValidator validator,
                                @Value("${shortener.base-url:http://localhost:8080}") String baseUrl) {
        this.shortenerService = shortenerService;
        this.analyticsService = analyticsService;
        this.validator = validator;
        this.baseUrl = baseUrl;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    @PostMapping("/api/shorten")
    public ResponseEntity<ShortenResponse> shorten(@RequestBody ShortenRequest request) {
        validator.validate(request);

        ShortenerService.CreateResult result = shortenerService.createShortLink(
                request.getLongUrl(), request.getCustomAlias(), request.getTtlSeconds(), request.getOwner());

        ShortenResponse body = new ShortenResponse(
                result.code(), baseUrl + "/" + result.code(), result.longUrl(),
                result.createdAt(), result.expiresAt());
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    // Constrained by regex so this catch-all doesn't shadow /api/... or /health,
    // which Spring's DispatcherServlet would otherwise happily match here too.
    @GetMapping("/{code:[a-zA-Z0-9_-]{3,32}}")
    public RedirectView redirect(@PathVariable("code") String code, HttpServletRequest request) {
        String longUrl = shortenerService.resolveLink(
                code, request.getHeader("Referer"), request.getHeader("User-Agent"), request.getRemoteAddr());
        RedirectView view = new RedirectView(longUrl);
        view.setStatusCode(HttpStatus.FOUND);
        return view;
    }

    @GetMapping("/api/analytics/{code}")
    public LinkStatsResponse analytics(@PathVariable("code") String code) {
        AnalyticsService.LinkStats stats = analyticsService.getLinkStats(code);
        return new LinkStatsResponse(stats.code(), stats.longUrl(), stats.createdAt(), stats.expiresAt(),
                stats.active(), stats.totalClicks(), stats.lastClickedAt());
    }

    @GetMapping("/api/analytics/{code}/events")
    public List<ClickEventResponse> analyticsEvents(
            @PathVariable("code") String code,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        List<ClickRecord> events = analyticsService.getClickEvents(code, limit);
        return events.stream()
                .map(e -> new ClickEventResponse(e.clickedAt, e.referrer, e.userAgent))
                .toList();
    }

    @DeleteMapping("/api/links/{code}")
    public ResponseEntity<Void> deleteLink(@PathVariable("code") String code) {
        shortenerService.deactivateLink(code);
        return ResponseEntity.noContent().build();
    }
}

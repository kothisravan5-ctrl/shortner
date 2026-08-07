package com.assignment.shortener.repository;

import com.assignment.shortener.model.ClickRecord;
import com.assignment.shortener.model.LinkRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.PostConstruct;

/**
 * Storage layer for the shortener, wired as a Spring @Repository bean.
 *
 * Design note (trade-off, documented rather than hidden): a full Spring
 * Boot setup would typically reach for spring-boot-starter-data-jpa +
 * an embedded/file database. That's not available offline in this build
 * environment (see README) -- no JDBC driver, no Spring Data. So this
 * keeps the same durable design as the plain-JDK port: live state in
 * thread-safe in-memory maps, every write durably appended to a
 * newline-delimited log file, replayed in full on startup. The
 * @Repository stereotype and constructor-based configuration are the
 * genuinely Spring-idiomatic parts here; the persistence mechanism
 * itself is a documented substitution.
 */
@Repository
public class LinkStore {

    private final Map<String, LinkRecord> links = new ConcurrentHashMap<>();
    private final Map<String, List<ClickRecord>> clicks = new ConcurrentHashMap<>();
    private final Path logPath;

    public LinkStore(@Value("${shortener.store.log-path:data/shortener.log}") String logPathConfig) {
        this.logPath = logPathConfig == null || logPathConfig.isBlank() ? null : Path.of(logPathConfig);
    }

    @PostConstruct
    public void init() {
        if (logPath != null && logPath.getParent() != null) {
            try {
                Files.createDirectories(logPath.getParent());
            } catch (IOException e) {
                throw new UncheckedIOException("failed to create store directory", e);
            }
        }
        replay();
    }

    public boolean exists(String code) {
        return links.containsKey(code);
    }

    public LinkRecord get(String code) {
        return links.get(code);
    }

    public List<ClickRecord> clicksFor(String code) {
        return clicks.getOrDefault(code, List.of());
    }

    public synchronized void putLink(LinkRecord link) {
        links.put(link.code, link);
        append(serializeLink(link));
    }

    public synchronized void addClick(ClickRecord click) {
        clicks.computeIfAbsent(click.code, k -> new CopyOnWriteArrayList<>()).add(click);
        append(serializeClick(click));
    }

    public synchronized void deactivate(String code) {
        LinkRecord existing = links.get(code);
        if (existing == null) return;
        existing.active = false;
        append("DEACTIVATE|" + code);
    }

    // ------------------------------------------------------------------

    private void append(String line) {
        if (logPath == null) return;
        try {
            Files.writeString(logPath, line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to persist store write", e);
        }
    }

    private void replay() {
        if (logPath == null || !Files.exists(logPath)) return;
        try {
            List<String> lines = Files.readAllLines(logPath, StandardCharsets.UTF_8);
            for (String line : lines) {
                if (line.isBlank()) continue;
                String[] parts = line.split("\\|", -1);
                switch (parts[0]) {
                    case "LINK" -> {
                        LinkRecord l = new LinkRecord(
                                parts[1], parts[2], Instant.parse(parts[3]),
                                parts[4].isEmpty() ? null : Instant.parse(parts[4]),
                                Boolean.parseBoolean(parts[5]),
                                parts[6].isEmpty() ? null : parts[6],
                                Boolean.parseBoolean(parts[7]));
                        links.put(l.code, l);
                    }
                    case "CLICK" -> {
                        ClickRecord c = new ClickRecord(
                                parts[1], Instant.parse(parts[2]),
                                nullable(parts[3]), nullable(parts[4]), nullable(parts[5]));
                        clicks.computeIfAbsent(c.code, k -> new CopyOnWriteArrayList<>()).add(c);
                    }
                    case "DEACTIVATE" -> {
                        LinkRecord existing = links.get(parts[1]);
                        if (existing != null) existing.active = false;
                    }
                    default -> {
                        // forward-compat: ignore unrecognized line types rather than fail startup
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("failed to replay store log", e);
        }
    }

    private static String nullable(String s) {
        return s.isEmpty() ? null : s;
    }

    private static String serializeLink(LinkRecord l) {
        return String.join("|", "LINK", l.code, escape(l.longUrl), l.createdAt.toString(),
                l.expiresAt == null ? "" : l.expiresAt.toString(),
                String.valueOf(l.custom), l.owner == null ? "" : l.owner, String.valueOf(l.active));
    }

    private static String serializeClick(ClickRecord c) {
        return String.join("|", "CLICK", c.code, c.clickedAt.toString(),
                c.referrer == null ? "" : escape(c.referrer),
                c.userAgent == null ? "" : escape(c.userAgent),
                c.ipHash == null ? "" : c.ipHash);
    }

    private static String escape(String s) {
        return s.replace("|", "%7C").replace("\n", " ").replace("\r", " ");
    }
}

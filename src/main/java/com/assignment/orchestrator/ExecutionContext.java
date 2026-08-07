package com.assignment.orchestrator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Carries state ACROSS stages (so a later node can read what an earlier
 * node produced) and records a decision lineage: an append-only, ordered,
 * timestamped audit trail of everything that happened during a run, with
 * rationale attached. This is what makes a run auditable after the fact
 * instead of "trust the logs" -- metrics.java reads this same lineage.
 */
public final class ExecutionContext {

    public record LineageEntry(String timestamp, String nodeId, String event, String detail,
                                Map<String, Object> data) {
    }

    public final String runId;
    public final String scenario;
    public final String startedAt;
    public final Map<String, Map<String, Object>> outputs = new ConcurrentHashMap<>();
    public final List<LineageEntry> lineage = new CopyOnWriteArrayList<>();
    public final Map<String, Object> metadata = new ConcurrentHashMap<>();

    public ExecutionContext(String scenario) {
        this(scenario, UUID.randomUUID().toString().substring(0, 8));
    }

    public ExecutionContext(String scenario, String runId) {
        this.scenario = scenario;
        this.runId = runId;
        this.startedAt = Instant.now().toString();
    }

    public void setOutput(String nodeId, Map<String, Object> result) {
        outputs.put(nodeId, result);
    }

    public Map<String, Object> getOutput(String nodeId) {
        return outputs.get(nodeId);
    }

    public void record(String nodeId, String event, String detail, Map<String, Object> data) {
        lineage.add(new LineageEntry(Instant.now().toString(), nodeId, event, detail, data));
    }

    public void record(String nodeId, String event, String detail) {
        record(nodeId, event, detail, Map.of());
    }

    // ------------------------------------------------------------------
    // Persistence: saved as a human-readable JSON audit log.
    // ------------------------------------------------------------------

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("run_id", runId);
        map.put("scenario", scenario);
        map.put("started_at", startedAt);
        map.put("metadata", new LinkedHashMap<>(metadata));
        map.put("outputs", new LinkedHashMap<>(outputs));

        List<Object> lineageOut = new ArrayList<>();
        for (LineageEntry e : lineage) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("timestamp", e.timestamp());
            entry.put("node_id", e.nodeId());
            entry.put("event", e.event());
            entry.put("detail", e.detail());
            entry.put("data", e.data());
            lineageOut.add(entry);
        }
        map.put("lineage", lineageOut);
        return map;
    }

    private static final ObjectMapper RUN_LOG_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public Path save(Path directory) {
        try {
            Files.createDirectories(directory);
            Path path = directory.resolve(runId + ".json");
            Files.writeString(path, RUN_LOG_MAPPER.writeValueAsString(toMap()));
            return path;
        } catch (IOException e) {
            throw new UncheckedIOException("failed to save run log", e);
        }
    }
}

package com.assignment.orchestrator;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory registry of every ExecutionContext saved during this JVM's
 * lifetime, keyed by run id. Contexts are also durably written to disk as
 * JSON (see ExecutionContext.save) for a human-readable audit trail, but
 * metrics aggregation (Metrics.aggregateAcrossRuns) reads from here rather
 * than re-parsing that JSON back -- avoiding writing a second, redundant
 * JSON round-trip path for what's already in memory within one process.
 */
public final class RunRegistry {

    private static final Map<String, ExecutionContext> RUNS = new ConcurrentHashMap<>();

    private RunRegistry() {
    }

    public static void register(ExecutionContext ctx) {
        RUNS.put(ctx.runId, ctx);
    }

    public static Map<String, ExecutionContext> all() {
        return new LinkedHashMap<>(RUNS);
    }

    public static void clear() {
        RUNS.clear();
    }
}

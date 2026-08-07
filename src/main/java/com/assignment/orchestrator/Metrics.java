package com.assignment.orchestrator;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Metrics {

    private Metrics() {
    }

    public record RunMetrics(String runId, String scenario, int totalNodes, int succeeded, int failed,
                              int retriedNodes, int totalRetries, int rollbacks, int approvalsRequested,
                              int approvalsRejected, double successRate, double retryFrequency,
                              double rollbackFrequency, Double mttrSeconds, Double latencySeconds) {
    }

    public static RunMetrics compute(ExecutionContext ctx) {
        List<ExecutionContext.LineageEntry> lineage = ctx.lineage;
        Set<String> nodeIds = new HashSet<>();
        for (var e : lineage) nodeIds.add(e.nodeId());
        int totalNodes = Math.max(1, nodeIds.size());

        // Success/failure reflects each node's FINAL state, not a raw count of
        // "succeeded" events -- a node re-run via replan() emits a second
        // succeeded event for the same node id, which would otherwise let
        // successRate exceed 1.0. (This was a real bug caught while building
        // the Python version of this project; ported forward as a fix, not
        // reintroduced.)
        Map<String, String> finalStatus = new HashMap<>();
        for (var e : lineage) {
            if (e.event().equals("succeeded") || e.event().equals("failed_terminal")) {
                finalStatus.put(e.nodeId(), e.event());
            }
        }
        int succeeded = (int) finalStatus.values().stream().filter(s -> s.equals("succeeded")).count();
        int failed = (int) finalStatus.values().stream().filter(s -> s.equals("failed_terminal")).count();

        List<ExecutionContext.LineageEntry> retries = filterByEvent(lineage, "retry");
        List<ExecutionContext.LineageEntry> rollbacks = filterByEvent(lineage, "rollback");
        List<ExecutionContext.LineageEntry> approvals = new ArrayList<>();
        int approvalsRejected = 0;
        for (var e : lineage) {
            if (e.event().equals("approval_granted") || e.event().equals("approval_rejected")) {
                approvals.add(e);
            }
            if (e.event().equals("approval_rejected")) approvalsRejected++;
        }

        Set<String> retriedNodeIds = new HashSet<>();
        for (var e : retries) retriedNodeIds.add(e.nodeId());

        // MTTR: for each node, time from its first retry/failed_attempt to its
        // eventual success, averaged across nodes that recovered.
        List<Double> recoveryTimes = new ArrayList<>();
        Map<String, List<ExecutionContext.LineageEntry>> byNode = new HashMap<>();
        for (var e : lineage) byNode.computeIfAbsent(e.nodeId(), k -> new ArrayList<>()).add(e);
        for (var entry : byNode.entrySet()) {
            Instant failureTs = null;
            for (var e : entry.getValue()) {
                if ((e.event().equals("failed_attempt") || e.event().equals("retry")) && failureTs == null) {
                    failureTs = Instant.parse(e.timestamp());
                }
                if (e.event().equals("succeeded") && failureTs != null) {
                    recoveryTimes.add(Duration.between(failureTs, Instant.parse(e.timestamp())).toNanos() / 1e9);
                    failureTs = null;
                }
            }
        }
        Double mttr = recoveryTimes.isEmpty() ? null
                : recoveryTimes.stream().mapToDouble(Double::doubleValue).average().orElse(0);

        Double latency = null;
        if (!lineage.isEmpty()) {
            Instant start = Instant.parse(ctx.startedAt);
            Instant end = lineage.stream().map(e -> Instant.parse(e.timestamp())).max(Instant::compareTo).get();
            latency = Duration.between(start, end).toNanos() / 1e9;
        }

        return new RunMetrics(
                ctx.runId, ctx.scenario, totalNodes, succeeded, failed,
                retriedNodeIds.size(), retries.size(), rollbacks.size(),
                approvals.size(), approvalsRejected,
                (double) succeeded / totalNodes,
                (double) retries.size() / totalNodes,
                (double) rollbacks.size() / totalNodes,
                mttr, latency
        );
    }

    public static Map<String, Object> aggregateAcrossRuns(Map<String, ExecutionContext> runs) {
        if (runs.isEmpty()) {
            return Map.of("runs", 0);
        }
        List<RunMetrics> all = new ArrayList<>();
        for (ExecutionContext ctx : runs.values()) all.add(compute(ctx));

        double avgSuccess = all.stream().mapToDouble(RunMetrics::successRate).average().orElse(0);
        double avgRetry = all.stream().mapToDouble(RunMetrics::retryFrequency).average().orElse(0);
        double avgRollback = all.stream().mapToDouble(RunMetrics::rollbackFrequency).average().orElse(0);
        List<Double> latencies = all.stream().map(RunMetrics::latencySeconds)
                .filter(java.util.Objects::nonNull).toList();
        double avgLatency = latencies.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        int totalRollbacks = all.stream().mapToInt(RunMetrics::rollbacks).sum();
        int totalApprovalsRejected = all.stream().mapToInt(RunMetrics::approvalsRejected).sum();

        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("runs", all.size());
        out.put("avg_success_rate", avgSuccess);
        out.put("avg_retry_frequency", avgRetry);
        out.put("avg_rollback_frequency", avgRollback);
        out.put("avg_latency_seconds", avgLatency);
        out.put("total_rollbacks", totalRollbacks);
        out.put("total_approvals_rejected", totalApprovalsRejected);
        return out;
    }

    private static List<ExecutionContext.LineageEntry> filterByEvent(
            List<ExecutionContext.LineageEntry> lineage, String event) {
        List<ExecutionContext.LineageEntry> out = new ArrayList<>();
        for (var e : lineage) if (e.event().equals(event)) out.add(e);
        return out;
    }
}

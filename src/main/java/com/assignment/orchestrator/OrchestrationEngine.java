package com.assignment.orchestrator;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The orchestration engine. Responsibilities map directly onto the
 * assignment's "critical differentiator" requirement:
 *
 *   explicit dependency graph, entry/exit gates      -> DependencyGraph + this class
 *   parallel paths with synchronization                -> readyBatch() + a thread-per-wave executor
 *   cross-stage context + decision lineage              -> ExecutionContext
 *   human approval checkpoints for high-impact actions   -> ApprovalProvider
 *   bounded retries, fallback, rollback, safe-stop        -> executeNode() / requestStop()
 *   policy guardrails for security/compliance              -> Policies (wired in via a node's exitGate)
 *   audit-grade observability / reliability metrics         -> Metrics (reads ctx.lineage)
 *   dynamic re-planning when upstream outputs change         -> replan()
 */
public final class OrchestrationEngine {

    public static final Path DEFAULT_RUN_DIR = Path.of("orchestrator-runs");

    private final DependencyGraph graph;
    private final ApprovalProvider approvals;
    private final Path runDir;
    private final int maxWaves;

    // Operator-triggerable safe-stop: distinct from the automatic max-wave
    // deadlock guard below. Call requestStop() from another thread (e.g. an
    // operator console, a signal handler, a monitoring alert) while run()
    // is in progress. The engine checks this between waves -- it will not
    // kill a node mid-execution, but it will not start a new wave once a
    // stop has been requested, and it does not silently run downstream
    // nodes whose dependency never got the chance to succeed.
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private final AtomicReference<String> stopReason = new AtomicReference<>();

    public OrchestrationEngine(DependencyGraph graph) {
        this(graph, new AutoApproval(), DEFAULT_RUN_DIR, 50);
    }

    public OrchestrationEngine(DependencyGraph graph, ApprovalProvider approvals) {
        this(graph, approvals, DEFAULT_RUN_DIR, 50);
    }

    public OrchestrationEngine(DependencyGraph graph, ApprovalProvider approvals, Path runDir, int maxWaves) {
        graph.validate();
        this.graph = graph;
        this.approvals = approvals;
        this.runDir = runDir;
        this.maxWaves = maxWaves;
    }

    /**
     * Requests a graceful stop: the current wave (if any) is allowed to
     * finish and synchronize normally, but no further wave is started.
     * Safe to call from any thread while run() is executing on another.
     */
    public void requestStop(String reason) {
        stopReason.compareAndSet(null, reason);
        stopRequested.set(true);
    }

    public boolean isStopRequested() {
        return stopRequested.get();
    }

    // ------------------------------------------------------------------

    public ExecutionContext run(ExecutionContext ctx) {
        int wave = 0;
        try {
            while (!graph.allTerminal()) {
                if (stopRequested.get()) {
                    ctx.record("engine", "safe_stop", "operator-requested stop: " + stopReason.get());
                    for (Node node : graph.nodes().values()) {
                        if (node.status == NodeStatus.PENDING) {
                            node.status = NodeStatus.SKIPPED;
                            ctx.record(node.id, "skipped", "run halted by operator-requested safe-stop");
                        }
                    }
                    break;
                }

                wave++;
                if (wave > maxWaves) {
                    ctx.record("engine", "safe_stop", "max wave count exceeded -- possible deadlock");
                    break;
                }

                List<String> batch = graph.readyBatch();
                if (batch.isEmpty()) {
                    // Nothing ready and not all terminal => something upstream failed and
                    // blocked the rest of the graph. That's a safe stop, not a bug.
                    for (Node node : graph.nodes().values()) {
                        if (node.status == NodeStatus.PENDING) {
                            node.status = NodeStatus.SKIPPED;
                            ctx.record(node.id, "skipped", "upstream dependency did not succeed");
                        }
                    }
                    break;
                }

                for (String id : batch) graph.get(id).status = NodeStatus.READY;

                // Nodes in the same wave have their dependencies satisfied by definition,
                // so executing them concurrently is safe. We synchronize by waiting for
                // the whole wave (all futures) before computing the next wave.
                try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
                    List<Future<?>> futures = new ArrayList<>();
                    for (String id : batch) {
                        Node node = graph.get(id);
                        futures.add(pool.submit(() -> executeNode(node, ctx)));
                    }
                    for (Future<?> f : futures) {
                        f.get(); // propagates SafeStopException if one occurred
                    }
                }
            }
        } catch (SafeStopException e) {
            ctx.record("engine", "safe_stop", e.getMessage());
        } catch (Exception e) {
            // A future.get() wraps checked exceptions in ExecutionException; unwrap SafeStop if present
            Throwable cause = e.getCause();
            if (cause instanceof SafeStopException sse) {
                ctx.record("engine", "safe_stop", sse.getMessage());
            } else {
                throw new RuntimeException("orchestration run failed unexpectedly", e);
            }
        }

        ctx.save(runDir);
        RunRegistry.register(ctx);
        return ctx;
    }

    /**
     * Dynamic re-planning: when an upstream output changes (e.g. requirements
     * were clarified after implementation started), invalidate that node and
     * everything downstream, then resume. Nodes that don't depend on the
     * change keep their prior SUCCEEDED state and are not re-executed.
     */
    public ExecutionContext replan(ExecutionContext ctx, String changedNodeId, String reason) {
        List<String> affected = graph.resetDownstream(changedNodeId);
        ctx.record(changedNodeId, "replan", reason, Map.of("affected_nodes", affected));
        return run(ctx);
    }

    // ------------------------------------------------------------------

    private void executeNode(Node node, ExecutionContext ctx) {
        if (node.entryGate != null) {
            Node.GateResult gate = node.entryGate.check(ctx);
            if (!gate.passed()) {
                node.status = NodeStatus.SKIPPED;
                ctx.record(node.id, "skipped", "entry gate failed: " + gate.detail());
                return;
            }
        }

        node.status = NodeStatus.RUNNING;
        ctx.record(node.id, "started", "stage=" + node.stage);

        while (true) {
            node.attempts++;
            long attemptStart = System.nanoTime();
            Map<String, Object> result;
            try {
                result = node.agent.run(ctx);
            } catch (Exception e) {
                ctx.record(node.id, "failed_attempt", String.valueOf(e.getMessage()),
                        Map.of("attempt", node.attempts));
                if (retryOrTerminate(node, ctx, String.valueOf(e.getMessage()))) continue;
                return;
            }

            if (node.exitGate != null) {
                Node.GateResult gate = node.exitGate.check(result, ctx);
                if (!gate.passed()) {
                    ctx.record(node.id, "failed_attempt", "exit gate failed: " + gate.detail(),
                            Map.of("attempt", node.attempts));
                    if (retryOrTerminate(node, ctx, gate.detail())) continue;
                    return;
                }
            }

            if (node.requiresApproval) {
                node.status = NodeStatus.WAITING_APPROVAL;
                String summary = "stage=" + node.stage + ", attempt=" + node.attempts
                        + ", result_keys=" + result.keySet();
                ctx.record(node.id, "approval_requested", summary);
                ApprovalDecision decision = approvals.requestApproval(node.id, summary);
                if (decision.approved()) {
                    ctx.record(node.id, "approval_granted", decision.rationale(),
                            Map.of("approver", decision.approver()));
                } else {
                    ctx.record(node.id, "approval_rejected", decision.rationale(),
                            Map.of("approver", decision.approver()));
                    node.status = NodeStatus.FAILED;
                    ctx.record(node.id, "failed_terminal", "rejected at approval checkpoint");
                    return;
                }
            }

            node.result = result;
            node.status = NodeStatus.SUCCEEDED;
            ctx.setOutput(node.id, result);
            double elapsed = (System.nanoTime() - attemptStart) / 1e9;
            ctx.record(node.id, "succeeded", String.format("completed in %.3fs", elapsed),
                    Map.of("attempt", node.attempts));
            return;
        }
    }

    /** Returns true if the node should be retried; false if it terminated (handles rollback/fallback). */
    private boolean retryOrTerminate(Node node, ExecutionContext ctx, String reason) {
        if (node.attempts <= node.maxRetries) {
            ctx.record(node.id, "retry", "attempt " + node.attempts + " failed: " + reason);
            return true;
        }

        boolean rolledBack = false;
        if (node.rollback != null) {
            try {
                node.rollback.run(ctx);
                ctx.record(node.id, "rollback", "rollback handler executed after retry exhaustion");
                rolledBack = true;
            } catch (Exception rollbackErr) {
                ctx.record(node.id, "rollback_failed", String.valueOf(rollbackErr.getMessage()));
            }
        }

        if (node.fallback != null && graph.get(node.fallback) != null) {
            Node fallbackNode = graph.get(node.fallback);
            ctx.record(node.id, "fallback_invoked", "falling back to '" + node.fallback + "'");
            try {
                Map<String, Object> fallbackResult = fallbackNode.agent.run(ctx);
                node.result = fallbackResult;
                node.status = NodeStatus.SUCCEEDED;
                ctx.setOutput(node.id, fallbackResult);
                fallbackNode.status = NodeStatus.SKIPPED; // ran inline, not as its own wave
                ctx.record(node.id, "succeeded", "recovered via fallback path");
                return false;
            } catch (Exception fallbackErr) {
                ctx.record(node.id, "fallback_failed", String.valueOf(fallbackErr.getMessage()));
            }
        }

        node.status = rolledBack ? NodeStatus.ROLLED_BACK : NodeStatus.FAILED;
        node.error = reason;
        ctx.record(node.id, "failed_terminal", "exhausted " + node.maxRetries + " retries: " + reason);
        return false;
    }
}

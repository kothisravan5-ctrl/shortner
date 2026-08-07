package com.assignment.orchestrator;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the orchestration engine itself -- independent of the
 * shortener domain -- using small synthetic graphs so failure/retry/
 * rollback/fallback/approval paths can be exercised deterministically.
 */
class EngineTest {

    private Path tempRunDir() throws Exception {
        return Files.createTempDirectory("engine-test-runs");
    }

    private ExecutionContext ctx(String scenario) {
        return new ExecutionContext(scenario);
    }

    // ------------------------------------------------------------------
    // Basic topology / parallelism
    // ------------------------------------------------------------------

    @Test
    void linearSuccessPath() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("v", 1)).build());
        graph.add(Node.builder("b", "B", "s", c -> Map.of("v", 2)).dependsOn("a").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext result = engine.run(ctx("test"));

        assertEquals(NodeStatus.SUCCEEDED, graph.get("a").status, "a should succeed");
        assertEquals(NodeStatus.SUCCEEDED, graph.get("b").status, "b should succeed");
        assertEquals(Map.of("v", 2), result.getOutput("b"), "b's output should be recorded in context");
    }

    @Test
    void independentNodesBothRun() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("v", 1)).build());
        graph.add(Node.builder("b", "B", "s", c -> Map.of("v", 2)).build());
        graph.add(Node.builder("c", "C", "s", c -> Map.of("sum",
                        (Integer) c.getOutput("a").get("v") + (Integer) c.getOutput("b").get("v")))
                .dependsOn("a", "b").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext result = engine.run(ctx("test"));

        assertEquals(Map.of("sum", 3), result.getOutput("c"), "c should see both a and b's outputs");
    }

    @Test
    void cycleDetectionThrows() {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of()).dependsOn("b").build());
        graph.add(Node.builder("b", "B", "s", c -> Map.of()).dependsOn("a").build());
        assertThrows(IllegalStateException.class, graph::validate, "a cycle should be rejected");
    }

    @Test
    void unknownDependencyThrows() {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of()).dependsOn("ghost").build());
        assertThrows(IllegalArgumentException.class, graph::validate, "an unknown dependency should be rejected");
    }

    // ------------------------------------------------------------------
    // Retries / rollback / fallback
    // ------------------------------------------------------------------

    @Test
    void retriesThenSucceeds() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> {
                    if (calls.incrementAndGet() < 3) throw new RuntimeException("transient failure");
                    return Map.of("ok", true);
                })
                .maxRetries(3).build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext result = engine.run(ctx("test"));

        assertEquals(NodeStatus.SUCCEEDED, graph.get("a").status, "should eventually succeed");
        assertEquals(3, calls.get(), "should have been called exactly 3 times");
        long retryEvents = result.lineage.stream().filter(e -> e.event().equals("retry")).count();
        assertEquals(2L, retryEvents, "should have recorded exactly 2 retry events");
    }

    @Test
    void exhaustedRetriesTriggersRollbackAndFails() throws Exception {
        AtomicBoolean rollbackCalled = new AtomicBoolean(false);
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> {
                    throw new RuntimeException("permanent failure");
                })
                .maxRetries(1)
                .rollback(c -> rollbackCalled.set(true))
                .build());
        graph.add(Node.builder("b", "B", "s", c -> Map.of("v", 1)).dependsOn("a").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        engine.run(ctx("test"));

        assertTrue(rollbackCalled.get(), "rollback handler should have run");
        assertEquals(NodeStatus.ROLLED_BACK, graph.get("a").status, "a should be marked rolled back");
        assertEquals(NodeStatus.SKIPPED, graph.get("b").status,
                "b depends on a, which never succeeded -> should be skipped, not silently run");
    }

    @Test
    void fallbackRecoversNodeAsSucceeded() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("cache_fallback", "Fallback", "s", c -> Map.of("source", "cache")).build());
        graph.add(Node.builder("a", "A", "s", c -> {
                    throw new RuntimeException("primary path broken");
                })
                .maxRetries(0)
                .fallback("cache_fallback")
                .build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext result = engine.run(ctx("test"));

        assertEquals(NodeStatus.SUCCEEDED, graph.get("a").status, "a should recover via fallback");
        assertEquals(Map.of("source", "cache"), result.getOutput("a"), "a's output should be the fallback result");
        long fallbackEvents = result.lineage.stream().filter(e -> e.event().equals("fallback_invoked")).count();
        assertEquals(1L, fallbackEvents, "should have recorded exactly one fallback_invoked event");
    }

    // ------------------------------------------------------------------
    // Gates / approvals
    // ------------------------------------------------------------------

    @Test
    void entryGateSkipsNode() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("v", 1))
                .entryGate(c -> Node.GateResult.fail("not applicable"))
                .build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        engine.run(ctx("test"));

        assertEquals(NodeStatus.SKIPPED, graph.get("a").status, "a should be skipped by its entry gate");
    }

    @Test
    void exitGateFailureExhaustsRetriesAndFails() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("quality", "low"))
                .exitGate((result, c) -> "high".equals(result.get("quality"))
                        ? Node.GateResult.ok("fine") : Node.GateResult.fail("quality too low"))
                .maxRetries(1)
                .build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        engine.run(ctx("test"));

        assertEquals(NodeStatus.FAILED, graph.get("a").status, "a should fail after its exit gate keeps rejecting it");
    }

    @Test
    void approvalRejectedFailsNode() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("v", 1)).requiresApproval(true).build());

        AutoApproval approvals = new AutoApproval(
                Map.of("a", new AutoApproval.Decision(false, "reviewer declined")));
        OrchestrationEngine engine = new OrchestrationEngine(graph, approvals, tempRunDir(), 50);
        ExecutionContext result = engine.run(ctx("test"));

        assertEquals(NodeStatus.FAILED, graph.get("a").status, "a should fail when approval is rejected");
        long rejected = result.lineage.stream().filter(e -> e.event().equals("approval_rejected")).count();
        assertEquals(1L, rejected, "should have recorded exactly one approval_rejected event");
    }

    @Test
    void approvalGrantedSucceedsNode() throws Exception {
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("v", 1)).requiresApproval(true).build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        engine.run(ctx("test"));

        assertEquals(NodeStatus.SUCCEEDED, graph.get("a").status, "a should succeed once approval is granted");
    }

    // ------------------------------------------------------------------
    // Operator-triggered safe-stop
    // ------------------------------------------------------------------

    @Test
    void operatorStopHaltsBeforeLaterWave() throws Exception {
        // a -> b -> c, three sequential waves. Request a stop from inside a's
        // agent (simulating an operator/monitor calling requestStop() while
        // the run is in progress) and confirm b/c never execute.
        AtomicInteger bCalls = new AtomicInteger(0);
        AtomicInteger cCalls = new AtomicInteger(0);

        DependencyGraph graph = new DependencyGraph();
        OrchestrationEngine[] engineHolder = new OrchestrationEngine[1];

        graph.add(Node.builder("a", "A", "s", c -> {
            engineHolder[0].requestStop("simulated operator intervention");
            return Map.of("v", 1);
        }).build());
        graph.add(Node.builder("b", "B", "s", c -> {
            bCalls.incrementAndGet();
            return Map.of("v", 2);
        }).dependsOn("a").build());
        graph.add(Node.builder("c", "C", "s", c -> {
            cCalls.incrementAndGet();
            return Map.of("v", 3);
        }).dependsOn("b").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        engineHolder[0] = engine;
        ExecutionContext result = engine.run(ctx("test"));

        assertEquals(NodeStatus.SUCCEEDED, graph.get("a").status,
                "a itself should finish -- safe-stop doesn't kill an in-flight node");
        assertEquals(0, bCalls.get(), "b should never have been called after the stop was requested");
        assertEquals(0, cCalls.get(), "c should never have been called after the stop was requested");
        assertEquals(NodeStatus.SKIPPED, graph.get("b").status, "b should be marked skipped, not left pending");
        assertEquals(NodeStatus.SKIPPED, graph.get("c").status, "c should be marked skipped, not left pending");

        boolean sawStopEvent = result.lineage.stream()
                .anyMatch(e -> e.event().equals("safe_stop") && e.detail().contains("operator-requested"));
        assertTrue(sawStopEvent, "lineage should record the operator-requested safe_stop event");
    }

    // ------------------------------------------------------------------
    // Re-planning
    // ------------------------------------------------------------------

    @Test
    void replanInvalidatesDownstreamAndReruns() throws Exception {
        AtomicInteger aCalls = new AtomicInteger(0);
        AtomicInteger bCalls = new AtomicInteger(0);

        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> {
                    aCalls.incrementAndGet();
                    return Map.of("value", c.metadata.getOrDefault("input", "v1"));
                }).build());
        graph.add(Node.builder("b", "B", "s", c -> {
                    bCalls.incrementAndGet();
                    return Map.of("derived_from", c.getOutput("a").get("value"));
                }).dependsOn("a").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext context = ctx("test");
        context.metadata.put("input", "v1");
        engine.run(context);

        assertEquals("v1", context.getOutput("b").get("derived_from"), "b should derive from a's first output");
        assertEquals(1, aCalls.get(), "a should have run once");
        assertEquals(1, bCalls.get(), "b should have run once");

        context.metadata.put("input", "v2");
        engine.replan(context, "a", "upstream input changed");

        assertEquals("v2", context.getOutput("b").get("derived_from"), "b should derive from a's re-run output");
        assertEquals(2, aCalls.get(), "a should have been re-run after replan");
        assertEquals(2, bCalls.get(), "b should have been re-run after replan (it depends on a)");
        long replanEvents = context.lineage.stream().filter(e -> e.event().equals("replan")).count();
        assertEquals(1L, replanEvents, "should have recorded exactly one replan event");
    }

    // ------------------------------------------------------------------
    // Metrics
    // ------------------------------------------------------------------

    @Test
    void metricsCaptureRetriesAndSuccessRate() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> {
                    if (calls.incrementAndGet() < 2) throw new RuntimeException("boom");
                    return Map.of("ok", true);
                }).maxRetries(2).build());
        graph.add(Node.builder("b", "B", "s", c -> Map.of("v", 1)).dependsOn("a").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext result = engine.run(ctx("test"));

        Metrics.RunMetrics m = Metrics.compute(result);
        assertEquals(2, m.totalNodes(), "graph has 2 nodes");
        assertEquals(2, m.succeeded(), "both nodes should have succeeded");
        assertEquals(1.0, m.successRate(), "success rate should be exactly 1.0");
        assertEquals(1, m.totalRetries(), "should have recorded exactly 1 retry");
        assertNotNull(m.latencySeconds(), "latency should be computed");
    }

    @Test
    void metricsSuccessRateStaysBoundedAfterReplan() throws Exception {
        // Regression guard: a node re-run via replan() emits a second "succeeded"
        // lineage event for the same node id. successRate must reflect each node's
        // FINAL state (bounded at 1.0), not a raw count of "succeeded" events.
        DependencyGraph graph = new DependencyGraph();
        graph.add(Node.builder("a", "A", "s", c -> Map.of("v", c.metadata.getOrDefault("x", 1))).build());
        graph.add(Node.builder("b", "B", "s", c -> Map.of("v", (Integer) c.getOutput("a").get("v") * 2))
                .dependsOn("a").build());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(), tempRunDir(), 50);
        ExecutionContext context = ctx("test");
        engine.run(context);

        context.metadata.put("x", 2);
        engine.replan(context, "a", "input changed");

        Metrics.RunMetrics m = Metrics.compute(context);
        assertEquals(2, m.totalNodes(), "graph has 2 nodes");
        assertEquals(2, m.succeeded(), "both nodes should show succeeded as their final state");
        assertEquals(1.0, m.successRate(), "success rate must not exceed 1.0 after a replan");
        assertEquals(4, context.getOutput("b").get("v"), "b should reflect the re-planned value");
    }
}

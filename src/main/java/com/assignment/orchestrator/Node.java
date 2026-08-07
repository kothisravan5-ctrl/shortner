package com.assignment.orchestrator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A single stage in the SDLC dependency graph.
 *
 * Deliberately mutable (status/attempts/result/error) -- a Node instance
 * represents one node's state *for a single run*. `scenarios/GraphBuilder`
 * constructs a fresh DependencyGraph (and therefore fresh Nodes) per run,
 * so this mutability never leaks across runs.
 */
public final class Node {

    @FunctionalInterface
    public interface Agent {
        Map<String, Object> run(ExecutionContext ctx) throws Exception;
    }

    @FunctionalInterface
    public interface EntryGate {
        GateResult check(ExecutionContext ctx);
    }

    @FunctionalInterface
    public interface ExitGate {
        GateResult check(Map<String, Object> result, ExecutionContext ctx);
    }

    @FunctionalInterface
    public interface RollbackHandler {
        void run(ExecutionContext ctx) throws Exception;
    }

    public record GateResult(boolean passed, String detail) {
        public static GateResult ok(String detail) {
            return new GateResult(true, detail);
        }

        public static GateResult fail(String detail) {
            return new GateResult(false, detail);
        }
    }

    public final String id;
    public final String name;
    public final String stage;
    public final Agent agent;
    public final List<String> dependsOn;

    public EntryGate entryGate;
    public ExitGate exitGate;
    public boolean requiresApproval;
    public int maxRetries = 2;
    public String fallback;              // id of another node whose agent substitutes on exhaustion
    public RollbackHandler rollback;
    public String parallelGroup;         // informational only; wave computation is dependency-driven

    // Per-run mutable state
    public volatile NodeStatus status = NodeStatus.PENDING;
    public volatile int attempts = 0;
    public volatile Map<String, Object> result;
    public volatile String error;

    public Node(String id, String name, String stage, Agent agent, List<String> dependsOn) {
        this.id = id;
        this.name = name;
        this.stage = stage;
        this.agent = agent;
        this.dependsOn = dependsOn == null ? new ArrayList<>() : dependsOn;
    }

    public static Builder builder(String id, String name, String stage, Agent agent) {
        return new Builder(id, name, stage, agent);
    }

    /** Fluent builder so scenario code reads like the Python @dataclass construction did. */
    public static final class Builder {
        private final Node node;

        Builder(String id, String name, String stage, Agent agent) {
            this.node = new Node(id, name, stage, agent, new ArrayList<>());
        }

        public Builder dependsOn(String... ids) {
            node.dependsOn.addAll(List.of(ids));
            return this;
        }

        public Builder entryGate(EntryGate g) {
            node.entryGate = g;
            return this;
        }

        public Builder exitGate(ExitGate g) {
            node.exitGate = g;
            return this;
        }

        public Builder requiresApproval(boolean v) {
            node.requiresApproval = v;
            return this;
        }

        public Builder maxRetries(int n) {
            node.maxRetries = n;
            return this;
        }

        public Builder fallback(String nodeId) {
            node.fallback = nodeId;
            return this;
        }

        public Builder rollback(RollbackHandler r) {
            node.rollback = r;
            return this;
        }

        public Builder parallelGroup(String group) {
            node.parallelGroup = group;
            return this;
        }

        public Node build() {
            return node;
        }
    }
}

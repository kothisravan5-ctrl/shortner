package com.assignment.orchestrator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class DependencyGraph {

    private final Map<String, Node> nodes = new LinkedHashMap<>();

    public void add(Node node) {
        if (nodes.containsKey(node.id)) {
            throw new IllegalArgumentException("duplicate node id: " + node.id);
        }
        nodes.put(node.id, node);
    }

    public Node get(String id) {
        return nodes.get(id);
    }

    public Map<String, Node> nodes() {
        return nodes;
    }

    /** Fail fast on unknown dependencies or cycles, mirroring the Python version's validate(). */
    public void validate() {
        for (Node node : nodes.values()) {
            for (String dep : node.dependsOn) {
                if (!nodes.containsKey(dep)) {
                    throw new IllegalArgumentException(
                            "node '" + node.id + "' depends on unknown node '" + dep + "'");
                }
            }
        }
        assertAcyclic();
    }

    private void assertAcyclic() {
        Map<String, Integer> color = new HashMap<>(); // 0=white 1=gray 2=black
        for (String id : nodes.keySet()) color.put(id, 0);

        for (String id : nodes.keySet()) {
            if (color.get(id) == 0) {
                visit(id, color, new ArrayDeque<>());
            }
        }
    }

    private void visit(String id, Map<String, Integer> color, Deque<String> stack) {
        color.put(id, 1);
        stack.push(id);
        for (String dep : nodes.get(id).dependsOn) {
            if (color.get(dep) == 1) {
                List<String> path = new ArrayList<>(stack.reversed());
                path.add(dep);
                throw new IllegalStateException("cycle detected: " + String.join(" -> ", path));
            }
            if (color.get(dep) == 0) {
                visit(dep, color, stack);
            }
        }
        stack.pop();
        color.put(id, 2);
    }

    /** All nodes (direct + transitive) that depend on nodeId -- used for re-planning. */
    public List<String> dependentsOf(String nodeId) {
        Set<String> result = new HashSet<>();
        Deque<String> frontier = new ArrayDeque<>();
        frontier.push(nodeId);
        while (!frontier.isEmpty()) {
            String current = frontier.pop();
            for (Node node : nodes.values()) {
                if (node.dependsOn.contains(current) && !result.contains(node.id)) {
                    result.add(node.id);
                    frontier.push(node.id);
                }
            }
        }
        return new ArrayList<>(result);
    }

    public boolean isReady(String nodeId) {
        Node node = nodes.get(nodeId);
        for (String dep : node.dependsOn) {
            if (nodes.get(dep).status != NodeStatus.SUCCEEDED) return false;
        }
        return true;
    }

    /**
     * One "wave" of node ids simultaneously eligible to run. The engine
     * executes a wave concurrently -- this is what gives real (not
     * simulated) parallel paths with synchronization.
     */
    public List<String> readyBatch() {
        List<String> batch = new ArrayList<>();
        for (Node node : nodes.values()) {
            if ((node.status == NodeStatus.PENDING || node.status == NodeStatus.READY)
                    && isReady(node.id)) {
                batch.add(node.id);
            }
        }
        return batch;
    }

    public boolean allTerminal() {
        Set<NodeStatus> terminal = EnumSet.of(
                NodeStatus.SUCCEEDED, NodeStatus.FAILED, NodeStatus.SKIPPED, NodeStatus.ROLLED_BACK);
        return nodes.values().stream().allMatch(n -> terminal.contains(n.status));
    }

    /** Marks a node and everything depending on it PENDING again, for re-planning. */
    public List<String> resetDownstream(String nodeId) {
        List<String> affected = new ArrayList<>();
        affected.add(nodeId);
        affected.addAll(dependentsOf(nodeId));
        for (String id : affected) {
            Node n = nodes.get(id);
            n.status = NodeStatus.PENDING;
            n.attempts = 0;
            n.result = null;
            n.error = null;
        }
        return affected;
    }
}

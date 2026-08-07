package com.assignment.orchestrator.scenarios;

import com.assignment.orchestrator.DependencyGraph;
import com.assignment.orchestrator.Node;
import com.assignment.orchestrator.Policies;
import com.assignment.orchestrator.agents.CodebaseReasoningAgent;
import com.assignment.orchestrator.agents.DesignAgent;
import com.assignment.orchestrator.agents.DocumentationAgent;
import com.assignment.orchestrator.agents.ImplementationAgent;
import com.assignment.orchestrator.agents.ReleaseAgent;
import com.assignment.orchestrator.agents.RequirementsAgent;
import com.assignment.orchestrator.agents.TestingAgent;

/**
 * Builds the SDLC dependency graph shared by all three scenarios.
 *
 * Shape (brownfield shown; greenfield/ambiguous omit codebase_reasoning):
 *
 *   requirements
 *       |-- design ------------------\
 *       |-- codebase_reasoning ------> implementation --|-- testing --------\
 *                                                         |-- documentation --> release
 *
 * `design` and `codebase_reasoning` run in the same wave (parallel, no
 * mutual dependency). `testing` and `documentation` likewise. `release`
 * synchronizes on both before it's eligible.
 */
public final class GraphBuilder {

    private GraphBuilder() {
    }

    public static DependencyGraph build(boolean brownfield) {
        DependencyGraph graph = new DependencyGraph();

        graph.add(Node.builder("requirements", "Requirements Understanding", "requirements",
                RequirementsAgent::run).build());

        graph.add(Node.builder("design", "Architecture & Design", "design", DesignAgent::run)
                .dependsOn("requirements")
                .parallelGroup("planning")
                .build());

        java.util.List<String> implDeps = new java.util.ArrayList<>(java.util.List.of("design"));
        if (brownfield) {
            graph.add(Node.builder("codebase_reasoning", "Codebase Impact Analysis", "codebase_reasoning",
                            CodebaseReasoningAgent::run)
                    .dependsOn("requirements")
                    .parallelGroup("planning")
                    .build());
            implDeps.add("codebase_reasoning");
        }

        graph.add(Node.builder("implementation", "Implementation", "implementation", ImplementationAgent::run)
                .dependsOn(implDeps.toArray(new String[0]))
                .maxRetries(2)
                .build());

        graph.add(Node.builder("testing", "Testing", "testing", TestingAgent::run)
                .dependsOn("implementation")
                .parallelGroup("validation")
                .maxRetries(1)
                .build());

        graph.add(Node.builder("documentation", "Documentation", "documentation", DocumentationAgent::run)
                .dependsOn("implementation")
                .parallelGroup("validation")
                .build());

        graph.add(Node.builder("release", "Release Readiness", "release", ReleaseAgent::run)
                .dependsOn("testing", "documentation")
                .requiresApproval(true)
                .maxRetries(0)
                .exitGate(GraphBuilder::releaseExitGate)
                .build());

        return graph;
    }

    private static Node.GateResult releaseExitGate(java.util.Map<String, Object> result,
                                                     com.assignment.orchestrator.ExecutionContext ctx) {
        var results = Policies.evaluate(Policies.RELEASE_POLICY, result, ctx);
        StringBuilder failures = new StringBuilder();
        boolean allPassed = true;
        for (var r : results) {
            if (!r.passed()) {
                allPassed = false;
                if (failures.length() > 0) failures.append("; ");
                failures.append(r.rule()).append(": ").append(r.detail());
            }
        }
        return allPassed ? Node.GateResult.ok("all release policies passed")
                          : Node.GateResult.fail(failures.toString());
    }
}

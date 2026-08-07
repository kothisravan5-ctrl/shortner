package com.assignment.orchestrator.scenarios;

import com.assignment.orchestrator.AutoApproval;
import com.assignment.orchestrator.DependencyGraph;
import com.assignment.orchestrator.ExecutionContext;
import com.assignment.orchestrator.OrchestrationEngine;

import java.util.List;
import java.util.Map;

/**
 * Greenfield scenario: "Build a URL shortener with create, redirect, and
 * click analytics, from nothing."
 *
 * Run: java -cp out:lib/* com.assignment.orchestrator.scenarios.GreenfieldScenario
 */
public final class GreenfieldScenario {

    public static ExecutionContext run() {
        DependencyGraph graph = GraphBuilder.build(false);
        ExecutionContext ctx = new ExecutionContext("greenfield");

        ctx.metadata.put("raw_requirement",
                "Build a URL shortener service with an API to create short links, "
                        + "a redirect endpoint, and basic click analytics.");

        ctx.metadata.put("design_plan", Map.of(
                "summary", "Spring MVC (embedded Tomcat) service, in-memory + append-log storage, "
                        + "7-char base62 code generation with collision retry, click events recorded "
                        + "synchronously on the redirect path, layered controller/service/repository "
                        + "architecture with a global exception handler.",
                "components", List.of("controller/ShortenerController.java (API)",
                        "service/ShortenerService.java (domain logic)",
                        "service/AnalyticsService.java (read model)",
                        "repository/LinkStore.java (persistence)"),
                "trade_offs", List.of(
                        "In-memory + append-log storage chosen over Spring Data JPA because this "
                                + "sandbox has no route to Maven Central for a JDBC driver; would swap for a "
                                + "real database via Spring Data for multi-instance deployment."),
                "risks", List.of(
                        "Random code collisions at scale -- mitigated with bounded retry and a plan "
                                + "to move to a counter-based scheme if collision rate rises.")
        ));

        ctx.metadata.put("code_artifact", Map.of(
                "summary", "Core shorten/redirect/analytics implementation",
                "files_touched", List.of(
                        "src/main/java/com/assignment/shortener/controller/ShortenerController.java",
                        "src/main/java/com/assignment/shortener/service/ShortenerService.java",
                        "src/main/java/com/assignment/shortener/service/AnalyticsService.java",
                        "src/main/java/com/assignment/shortener/repository/LinkStore.java"),
                "diff_summary", "Initial implementation of all four modules (see files_touched)."
        ));

        ctx.metadata.put("test_targets", List.of(
                "com.assignment.shortener.service.ShortenerServiceTest",
                "com.assignment.shortener.ShortenerControllerMockMvcTest"));

        OrchestrationEngine engine = new OrchestrationEngine(
                graph,
                new AutoApproval(Map.of("release", new AutoApproval.Decision(
                        true, "core APIs verified by test suite"))));
        return engine.run(ctx);
    }

    public static void main(String[] args) {
        ExecutionContext ctx = run();
        System.out.println("Run " + ctx.runId + " (" + ctx.scenario + ") finished.");
        for (var entry : ctx.outputs.entrySet()) {
            System.out.println("  [" + entry.getKey() + "] -> " + entry.getValue().keySet());
        }
    }
}

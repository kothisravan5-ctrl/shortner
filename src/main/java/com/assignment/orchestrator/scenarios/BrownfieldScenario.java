package com.assignment.orchestrator.scenarios;

import com.assignment.orchestrator.AutoApproval;
import com.assignment.orchestrator.DependencyGraph;
import com.assignment.orchestrator.ExecutionContext;
import com.assignment.orchestrator.OrchestrationEngine;

import java.util.List;
import java.util.Map;

/**
 * Brownfield scenario: "Add support for custom aliases and link
 * expiration to the existing shortener."
 *
 * Exercises the codebase-reasoning stage, which actually scans the real
 * repo for the given search terms rather than trusting a pre-written
 * impact analysis (see CodebaseReasoningAgent's Javadoc).
 *
 * Run: java -cp out:lib/* com.assignment.orchestrator.scenarios.BrownfieldScenario
 */
public final class BrownfieldScenario {

    public static ExecutionContext run() {
        DependencyGraph graph = GraphBuilder.build(true);
        ExecutionContext ctx = new ExecutionContext("brownfield");

        ctx.metadata.put("raw_requirement",
                "Product wants two enhancements to the existing shortener: "
                        + "(1) let callers choose a custom alias instead of a random code, "
                        + "(2) let a link optionally expire after N seconds.");

        ctx.metadata.put("design_plan", Map.of(
                "summary", "Extend the shorten request DTO with optional customAlias/ttlSeconds "
                        + "fields. ShortenerService.createShortLink() branches on customAlias presence; "
                        + "expiry is checked at resolve time rather than via a background sweep, keeping "
                        + "the change additive to the existing LinkRecord shape.",
                "components", List.of("dto/ShortenRequest.java", "service/ShortenerService.java"),
                "trade_offs", List.of(
                        "Checking expiry lazily at resolve-time avoids a scheduler dependency, at the "
                                + "cost of expired entries lingering in the store until a future cleanup job."),
                "risks", List.of(
                        "Custom alias namespace shared with generated codes -- mitigated by keeping "
                                + "generated codes at 7 chars vs alias min-length 3, and uniqueness is "
                                + "enforced at the store level either way.")
        ));

        // Real scan: these are genuine field/method names in the actual repo.
        ctx.metadata.put("impact_search_terms", List.of("customAlias", "ttlSeconds"));
        ctx.metadata.put("claimed_modules", List.of(
                "src/main/java/com/assignment/shortener/service/ShortenerService.java",
                "src/main/java/com/assignment/shortener/dto/ShortenRequest.java"));
        ctx.metadata.put("declared_breaking_change", false);
        ctx.metadata.put("impact_scan_root", "src/main/java/com/assignment/shortener");

        ctx.metadata.put("code_artifact", Map.of(
                "summary", "Custom alias + TTL expiration support",
                "files_touched", List.of(
                        "src/main/java/com/assignment/shortener/service/ShortenerService.java",
                        "src/main/java/com/assignment/shortener/dto/ShortenRequest.java"),
                "diff_summary", "ShortenerService.createShortLink() branches on customAlias, throws "
                        + "AliasTakenException on conflict; resolveLink() checks expiresAt and throws "
                        + "LinkExpiredException. ShortenRequest gained customAlias/ttlSeconds fields."
        ));

        ctx.metadata.put("test_targets", List.of(
                "com.assignment.shortener.service.ShortenerServiceTest",
                "com.assignment.shortener.ShortenerControllerMockMvcTest"));

        ctx.metadata.put("breaking_change_acknowledged", true);

        OrchestrationEngine engine = new OrchestrationEngine(
                graph,
                new AutoApproval(Map.of("release", new AutoApproval.Decision(
                        true, "additive change, non-breaking, covered by regression tests"))));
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

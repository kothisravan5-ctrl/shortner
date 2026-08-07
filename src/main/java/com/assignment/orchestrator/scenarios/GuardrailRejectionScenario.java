package com.assignment.orchestrator.scenarios;

import com.assignment.orchestrator.AutoApproval;
import com.assignment.orchestrator.DependencyGraph;
import com.assignment.orchestrator.ExecutionContext;
import com.assignment.orchestrator.OrchestrationEngine;

import java.util.List;
import java.util.Map;

/**
 * Fourth, committed scenario -- demonstrates the release policy guardrail
 * genuinely blocking a release, reproducibly, not just quoted in docs.
 *
 * Requirement: rename the analytics response field. Declared a breaking
 * change, acknowledgement deliberately withheld -- the release node's
 * exit gate should fail before any approval is even requested.
 *
 * Run: java -cp out:lib/* com.assignment.orchestrator.scenarios.GuardrailRejectionScenario
 */
public final class GuardrailRejectionScenario {

    public static ExecutionContext run() {
        DependencyGraph graph = GraphBuilder.build(true);
        ExecutionContext ctx = new ExecutionContext("guardrail_rejection");

        ctx.metadata.put("raw_requirement",
                "Rename the analytics endpoint response field from totalClicks to clicks, "
                        + "for naming consistency with the rest of the API.");

        ctx.metadata.put("design_plan", Map.of(
                "summary", "Rename the totalClicks field in AnalyticsService.LinkStats and its "
                        + "JSON serialization in LinkStatsResponse to clicks.",
                "components", List.of("service/AnalyticsService.java", "dto/LinkStatsResponse.java"),
                "trade_offs", List.of("Simpler field name, but breaks any existing API consumer "
                        + "parsing the old key."),
                "risks", List.of("No deprecation window / dual-field transition period planned -- "
                        + "this is a hard cutover.")
        ));

        ctx.metadata.put("impact_search_terms", List.of("totalClicks"));
        ctx.metadata.put("claimed_modules", List.of(
                "src/main/java/com/assignment/shortener/service/AnalyticsService.java",
                "src/main/java/com/assignment/shortener/dto/LinkStatsResponse.java"));
        ctx.metadata.put("declared_breaking_change", true);
        ctx.metadata.put("impact_scan_root", "src/main/java/com/assignment/shortener");

        ctx.metadata.put("code_artifact", Map.of(
                "summary", "Rename totalClicks -> clicks in the analytics response",
                "files_touched", List.of("src/main/java/com/assignment/shortener/dto/LinkStatsResponse.java"),
                "diff_summary", "totalClicks -> clicks in LinkStatsResponse's JSON serialization"
        ));

        ctx.metadata.put("test_targets", List.of("com.assignment.shortener.service.ShortenerServiceTest"));

        // Deliberately NOT set: ctx.metadata.put("breaking_change_acknowledged", true);

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval());
        return engine.run(ctx);
    }

    public static void main(String[] args) {
        ExecutionContext ctx = run();
        System.out.println("Run " + ctx.runId + " (" + ctx.scenario + ") finished.");
        System.out.println("release status recorded in lineage:");
        for (var e : ctx.lineage) {
            if (e.nodeId().equals("release")) {
                System.out.println("  " + e.event() + " - " + e.detail());
            }
        }
        boolean blocked = ctx.lineage.stream().anyMatch(e ->
                e.nodeId().equals("release") && e.event().equals("failed_terminal"));
        System.out.println();
        System.out.println(blocked
                ? "CONFIRMED: release was blocked by the breaking-change-acknowledged policy gate, "
                        + "before any human approval was even requested."
                : "UNEXPECTED: release was not blocked -- this scenario is meant to demonstrate the "
                        + "guardrail firing; if you see this, something regressed.");
    }
}

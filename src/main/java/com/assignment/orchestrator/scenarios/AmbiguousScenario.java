package com.assignment.orchestrator.scenarios;

import com.assignment.orchestrator.AutoApproval;
import com.assignment.orchestrator.DependencyGraph;
import com.assignment.orchestrator.ExecutionContext;
import com.assignment.orchestrator.OrchestrationEngine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ambiguous scenario: "Add analytics to the shortener, and make sure
 * it's secure." Both "analytics" and "secure" are underspecified.
 *
 * Run: java -cp out:lib/* com.assignment.orchestrator.scenarios.AmbiguousScenario
 */
public final class AmbiguousScenario {

    private static final String RAW_REQUIREMENT =
            "Add analytics to the shortener, and make sure it's secure.";

    private static Map<String, Object> baseMetadata() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("raw_requirement", RAW_REQUIREMENT);
        meta.put("design_plan", Map.of(
                "summary", "Analytics scoped to click-count + referrer + timestamp per the "
                        + "requirements-stage default (no geo/device fingerprinting). Security scoped "
                        + "to input validation on long_url + alias, already present in "
                        + "ShortenRequestValidator.",
                "components", List.of("service/AnalyticsService.java", "validation/ShortenRequestValidator.java"),
                "trade_offs", List.of("Narrower analytics scope reduces PII exposure but may "
                        + "under-deliver if the requester actually wanted device/geo data."),
                "risks", List.of("Assumption may not match requester intent -- flagged for review.")
        ));
        meta.put("code_artifact", Map.of(
                "summary", "Analytics read-model + input validation (already present)",
                "files_touched", List.of(
                        "src/main/java/com/assignment/shortener/service/AnalyticsService.java",
                        "src/main/java/com/assignment/shortener/validation/ShortenRequestValidator.java"),
                "diff_summary", "No net-new files; validates existing implementation against the "
                        + "(assumed) scope."
        ));
        meta.put("test_targets", List.of(
                "com.assignment.shortener.service.ShortenerServiceTest",
                "com.assignment.shortener.ShortenerControllerMockMvcTest"));
        return meta;
    }

    public record Result(OrchestrationEngine engine, ExecutionContext ctx) {
    }

    public static Result runInitial() {
        DependencyGraph graph = GraphBuilder.build(false);
        ExecutionContext ctx = new ExecutionContext("ambiguous");
        ctx.metadata.putAll(baseMetadata());

        OrchestrationEngine engine = new OrchestrationEngine(graph, new AutoApproval(
                Map.of("release", new AutoApproval.Decision(
                        true, "released under documented assumption pending reviewer confirmation"))));
        engine.run(ctx);
        return new Result(engine, ctx);
    }

    public static ExecutionContext applyClarificationAndReplan(Result initial) {
        initial.ctx().metadata.put("clarification_answer",
                "Analytics should also capture device/user-agent (already supported) but explicitly "
                        + "exclude geo-IP; security scope is limited to input validation, no auth "
                        + "changes in this iteration.");
        return initial.engine().replan(initial.ctx(), "requirements",
                "human clarification received after initial (assumption-based) run");
    }

    public static void main(String[] args) {
        Result initial = runInitial();
        ExecutionContext ctx = initial.ctx();
        System.out.println("Initial run " + ctx.runId + ": requirements ambiguous="
                + ctx.outputs.get("requirements").get("ambiguous")
                + ", assumption='" + ctx.outputs.get("requirements").get("assumption_used") + "'");

        ctx = applyClarificationAndReplan(initial);
        System.out.println("After re-plan: requirements clarification_used='"
                + ctx.outputs.get("requirements").get("clarification_used") + "'");
        System.out.println("Final release status recorded for run " + ctx.runId + ".");
    }
}

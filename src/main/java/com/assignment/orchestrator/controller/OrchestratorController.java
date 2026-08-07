package com.assignment.orchestrator.controller;

import com.assignment.orchestrator.ExecutionContext;
import com.assignment.orchestrator.Metrics;
import com.assignment.orchestrator.RunRegistry;
import com.assignment.orchestrator.scenarios.AmbiguousScenario;
import com.assignment.orchestrator.scenarios.BrownfieldScenario;
import com.assignment.orchestrator.scenarios.GreenfieldScenario;
import com.assignment.orchestrator.scenarios.GuardrailRejectionScenario;
import com.assignment.orchestrator.scenarios.ResilienceScenario;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Triggers orchestrator scenarios and exposes their results over HTTP --
 * real Spring wiring on top of the orchestration engine, not just a
 * bolt-on. The engine and scenarios themselves stay framework-agnostic
 * (see docs/architecture.md); this controller is the thin Spring layer
 * that makes them reachable the same way the rest of the application is,
 * rather than only runnable from the command line via run-scenario.sh.
 *
 * Routes:
 *   POST /api/orchestrator/scenarios/{name}/run   run one scenario, return a summary
 *   GET  /api/orchestrator/runs                    list every run this JVM has produced
 *   GET  /api/orchestrator/runs/{runId}/metrics      reliability metrics for one run
 *   GET  /api/orchestrator/metrics                    fleet-level metrics across all runs
 */
@RestController
public class OrchestratorController {

    @PostMapping("/api/orchestrator/scenarios/{name}/run")
    public ResponseEntity<Map<String, Object>> runScenario(@PathVariable("name") String name) {
        ExecutionContext ctx;
        switch (name) {
            case "greenfield" -> ctx = GreenfieldScenario.run();
            case "brownfield" -> ctx = BrownfieldScenario.run();
            case "guardrail" -> ctx = GuardrailRejectionScenario.run();
            case "resilience" -> ctx = ResilienceScenario.run();
            case "ambiguous" -> {
                AmbiguousScenario.Result initial = AmbiguousScenario.runInitial();
                ctx = AmbiguousScenario.applyClarificationAndReplan(initial);
            }
            default -> {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "detail", "unknown scenario '" + name + "'",
                        "available", List.of("greenfield", "brownfield", "ambiguous", "guardrail", "resilience")));
            }
        }
        return ResponseEntity.ok(summarize(ctx));
    }

    @GetMapping("/api/orchestrator/runs")
    public List<Map<String, Object>> listRuns() {
        return RunRegistry.all().values().stream().map(this::summarize).toList();
    }

    @GetMapping("/api/orchestrator/runs/{runId}/metrics")
    public ResponseEntity<Object> runMetrics(@PathVariable("runId") String runId) {
        ExecutionContext ctx = RunRegistry.all().get(runId);
        if (ctx == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("detail", "no run found with id '" + runId + "'"));
        }
        return ResponseEntity.ok(Metrics.compute(ctx));
    }

    @GetMapping("/api/orchestrator/metrics")
    public Map<String, Object> fleetMetrics() {
        return Metrics.aggregateAcrossRuns(RunRegistry.all());
    }

    private Map<String, Object> summarize(ExecutionContext ctx) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("runId", ctx.runId);
        summary.put("scenario", ctx.scenario);
        summary.put("startedAt", ctx.startedAt);
        summary.put("stages", ctx.outputs.keySet());

        long succeeded = ctx.lineage.stream().filter(e -> e.event().equals("succeeded")).count();
        long failed = ctx.lineage.stream().filter(e -> e.event().equals("failed_terminal")).count();
        summary.put("succeededEvents", succeeded);
        summary.put("failedTerminalEvents", failed);
        return summary;
    }
}

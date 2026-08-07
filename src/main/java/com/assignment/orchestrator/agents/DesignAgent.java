package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Design stage: turns the normalized requirement into a concrete technical plan. */
public final class DesignAgent {

    private DesignAgent() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(ExecutionContext ctx) {
        Map<String, Object> req = ctx.getOutput("requirements");
        if (req == null) throw new IllegalStateException("design stage requires requirements output");

        Object planObj = ctx.metadata.get("design_plan");
        if (planObj == null) throw new IllegalStateException("no design_plan supplied in scenario metadata");
        Map<String, Object> plan = (Map<String, Object>) planObj;

        ctx.record("design", "decision_recorded", (String) plan.get("summary"),
                Map.of("components", plan.getOrDefault("components", List.of())));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("summary", plan.get("summary"));
        out.put("components", plan.get("components"));
        out.put("trade_offs", plan.getOrDefault("trade_offs", List.of()));
        out.put("risks", plan.getOrDefault("risks", List.of()));
        return out;
    }
}

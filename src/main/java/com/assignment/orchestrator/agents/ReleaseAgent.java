package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Release stage. Guardrail enforcement itself lives in Policies.java and
 * is wired as this node's exit gate (see scenarios/GraphBuilder), so a
 * failed policy check blocks release the same way a failed test would --
 * not as an afterthought bolted onto this function.
 */
public final class ReleaseAgent {

    private ReleaseAgent() {
    }

    public static Map<String, Object> run(ExecutionContext ctx) {
        Map<String, Object> impl = ctx.getOutput("implementation");
        Map<String, Object> doc = ctx.getOutput("documentation");
        if (impl == null) impl = Map.of();
        if (doc == null) doc = Map.of();

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("scenario", ctx.scenario);
        manifest.put("released_at", Instant.now().toString());
        manifest.put("files", impl.getOrDefault("files_touched", List.of()));
        manifest.put("changelog", doc.getOrDefault("doc_text", ""));

        ctx.record("release", "manifest_built", "release manifest prepared", manifest);
        return manifest;
    }
}

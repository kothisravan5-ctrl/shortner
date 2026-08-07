package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Documentation stage: produces a changelog-style artifact from prior stage outputs. */
public final class DocumentationAgent {

    private DocumentationAgent() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(ExecutionContext ctx) {
        Map<String, Object> req = ctx.getOutput("requirements");
        Map<String, Object> design = ctx.getOutput("design");
        Map<String, Object> impl = ctx.getOutput("implementation");
        if (req == null) req = Map.of();
        if (design == null) design = Map.of();
        if (impl == null) impl = Map.of();

        StringBuilder sb = new StringBuilder();
        sb.append("## ").append(capitalize(ctx.scenario)).append(" change\n\n");
        sb.append("**Requirement:** ").append(req.getOrDefault("normalized_requirement", "n/a")).append("\n");
        sb.append("**Design:** ").append(design.getOrDefault("summary", "n/a")).append("\n");
        List<String> files = (List<String>) impl.getOrDefault("files_touched", List.of());
        sb.append("**Files touched:** ").append(files.isEmpty() ? "n/a" : String.join(", ", files));

        if (Boolean.TRUE.equals(req.get("ambiguous"))) {
            Object resolution = req.get("clarification_used") != null
                    ? req.get("clarification_used") : req.get("assumption_used");
            sb.append("\n**Ambiguity resolved via:** ").append(resolution);
        }

        String docText = sb.toString();
        ctx.record("documentation", "doc_generated", "changelog entry produced",
                Map.of("length", docText.length()));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("doc_text", docText);
        return out;
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}

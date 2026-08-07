package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Requirements stage: turns a raw, human-phrased ask into a normalized
 * engineering problem statement. Flags ambiguity explicitly rather than
 * silently guessing -- downstream stages can see exactly what was
 * assumed and why.
 */
public final class RequirementsAgent {

    private static final List<String> AMBIGUITY_SIGNALS = List.of(
            "faster", "better", "improve", "optimize", "some kind of", "etc",
            "analytics", "secure", "scalable", "soon", "robust");

    private RequirementsAgent() {
    }

    public static Map<String, Object> run(ExecutionContext ctx) {
        String rawRequirement = (String) ctx.metadata.get("raw_requirement");
        String lower = rawRequirement.toLowerCase();

        List<String> ambiguousTerms = new ArrayList<>();
        for (String signal : AMBIGUITY_SIGNALS) {
            if (lower.contains(signal)) ambiguousTerms.add(signal);
        }
        boolean isAmbiguous = !ambiguousTerms.isEmpty();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("raw_requirement", rawRequirement);

        if (!isAmbiguous) {
            out.put("normalized_requirement", rawRequirement.trim());
            out.put("ambiguous", false);
            return out;
        }

        List<String> clarifyingQuestions = clarifyingQuestionsFor(ambiguousTerms);
        ctx.record("requirements", "ambiguity_detected", "terms flagged: " + ambiguousTerms,
                Map.of("questions", clarifyingQuestions));

        String clarification = (String) ctx.metadata.get("clarification_answer");
        out.put("ambiguous", true);
        out.put("clarifying_questions", clarifyingQuestions);

        if (clarification == null) {
            String assumption = defaultAssumptionFor(ambiguousTerms);
            ctx.record("requirements", "assumption_made",
                    "no clarification provided; defaulting: " + assumption);
            out.put("normalized_requirement", normalize(rawRequirement, assumption));
            out.put("assumption_used", assumption);
        } else {
            ctx.record("requirements", "clarification_applied", clarification);
            out.put("normalized_requirement", normalize(rawRequirement, clarification));
            out.put("clarification_used", clarification);
        }
        return out;
    }

    private static List<String> clarifyingQuestionsFor(List<String> terms) {
        List<String> q = new ArrayList<>();
        if (terms.contains("analytics")) {
            q.add("Which metrics specifically: click count, referrer, device/geo, or all of these?");
        }
        if (terms.contains("faster") || terms.contains("optimize") || terms.contains("improve")
                || terms.contains("better")) {
            q.add("What is the current measured baseline, and what target should we hit?");
        }
        if (terms.contains("secure")) {
            q.add("Which threat model applies -- auth, rate limiting, input validation, or all?");
        }
        if (terms.contains("scalable")) {
            q.add("What request volume / growth horizon should this design target?");
        }
        if (q.isEmpty()) {
            q.add("Can you provide a concrete, measurable acceptance criterion for this ask?");
        }
        return q;
    }

    private static String defaultAssumptionFor(List<String> terms) {
        if (terms.contains("analytics")) {
            return "scope analytics to click-count + referrer + timestamp only "
                    + "(no geo/device fingerprinting, to limit PII exposure)";
        }
        if (terms.contains("faster") || terms.contains("optimize") || terms.contains("improve")
                || terms.contains("better")) {
            return "treat as a non-functional requirement targeting p95 redirect latency < 50ms, "
                    + "re-measure post-implementation";
        }
        return "interpret literally and flag for human review before release";
    }

    private static String normalize(String raw, String resolution) {
        return raw.trim() + " [resolved: " + resolution + "]";
    }
}

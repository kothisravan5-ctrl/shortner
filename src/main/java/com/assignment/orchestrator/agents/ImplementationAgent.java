package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Implementation stage. Scenario metadata supplies a `code_artifact`
 * describing what was (or should be) changed, pointing at the *actual*
 * files in this repo so the trail stays honest -- these aren't throwaway
 * strings, they reference real source that the testing stage then
 * actually compiles/runs.
 */
public final class ImplementationAgent {

    private ImplementationAgent() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(ExecutionContext ctx) {
        // Optional, explicit fault injection: a scenario can set
        // simulate_transient_failure_attempts=N to make this stage genuinely
        // fail on its first N invocations before succeeding, so a real run log
        // (not just the synthetic EngineTest fixtures) shows retry events and
        // a non-null MTTR. This models a real class of implementation-stage
        // failure -- a flaky artifact registry, a transient network blip
        // during a dependency fetch -- without faking the eventual success.
        Object simulateAttemptsObj = ctx.metadata.get("simulate_transient_failure_attempts");
        if (simulateAttemptsObj != null) {
            int failuresRemaining = ((Number) simulateAttemptsObj).intValue();
            AtomicInteger counter = (AtomicInteger) ctx.metadata.computeIfAbsent(
                    "__implementation_attempt_counter", k -> new AtomicInteger(0));
            int attempt = counter.incrementAndGet();
            if (attempt <= failuresRemaining) {
                throw new IllegalStateException(
                        "simulated transient failure (attempt " + attempt + " of " + failuresRemaining
                                + " expected failures) -- e.g. artifact registry timeout during dependency fetch");
            }
        }

        Object artifactObj = ctx.metadata.get("code_artifact");
        if (artifactObj == null) throw new IllegalStateException("no code_artifact supplied in scenario metadata");
        Map<String, Object> artifact = (Map<String, Object>) artifactObj;

        List<String> filesTouched = (List<String>) (List<?>) artifact.get("files_touched");
        Path repoRoot = Path.of(System.getProperty("user.dir"));

        List<String> missing = new ArrayList<>();
        for (String f : filesTouched) {
            if (!Files.exists(repoRoot.resolve(f))) missing.add(f);
        }
        if (!missing.isEmpty()) {
            // Simulates a real implementation-stage failure: referenced files don't
            // exist. This is what the retry/rollback path in the engine is for.
            throw new IllegalStateException("referenced source files not found: " + missing);
        }

        String codeSample = "";
        if (!filesTouched.isEmpty()) {
            try {
                String content = Files.readString(repoRoot.resolve(filesTouched.get(0)));
                codeSample = content.substring(0, Math.min(2000, content.length()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        ctx.record("implementation", "code_written", filesTouched.size() + " file(s) touched",
                Map.of("files", filesTouched));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("files_touched", filesTouched);
        out.put("summary", artifact.get("summary"));
        out.put("code", codeSample);
        out.put("code_diff", artifact.getOrDefault("diff_summary", ""));
        return out;
    }
}

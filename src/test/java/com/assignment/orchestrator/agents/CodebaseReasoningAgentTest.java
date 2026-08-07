package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests CodebaseReasoningAgent against the REAL repository on disk (this
 * test runs from the repo root, same as the scenarios do) -- these
 * aren't synthetic fixtures, they assert against the actual shortener
 * source tree, so if that tree changes shape these tests are the
 * tripwire.
 */
class CodebaseReasoningAgentTest {

    @Test
    void scanFindsRealFilesReferencingGivenTerms() {
        ExecutionContext ctx = new ExecutionContext("test");
        ctx.metadata.put("impact_search_terms", List.of("customAlias"));
        ctx.metadata.put("claimed_modules", List.of(
                "src/main/java/com/assignment/shortener/service/ShortenerService.java",
                "src/main/java/com/assignment/shortener/dto/ShortenRequest.java"));
        ctx.metadata.put("declared_breaking_change", false);

        Map<String, Object> result = CodebaseReasoningAgent.run(ctx);

        @SuppressWarnings("unchecked")
        List<String> impacted = (List<String>) result.get("impacted_modules");
        assertTrue(impacted.contains("src/main/java/com/assignment/shortener/service/ShortenerService.java"),
                "the real ShortenerService.java genuinely references customAlias and must be found");
        assertTrue(impacted.contains("src/main/java/com/assignment/shortener/dto/ShortenRequest.java"),
                "the real ShortenRequest.java genuinely references customAlias and must be found");
    }

    @Test
    void scanCatchesUndeclaredImpactAgainstAnIncompleteClaim() {
        // Deliberately omit ShortenRequest.java from the claim, even though it
        // genuinely references the search term -- this is the agent's core
        // value: catching a PR description that understates its own blast radius.
        ExecutionContext ctx = new ExecutionContext("test");
        ctx.metadata.put("impact_search_terms", List.of("customAlias"));
        ctx.metadata.put("claimed_modules", List.of(
                "src/main/java/com/assignment/shortener/service/ShortenerService.java"));
        ctx.metadata.put("declared_breaking_change", false);

        Map<String, Object> result = CodebaseReasoningAgent.run(ctx);

        @SuppressWarnings("unchecked")
        List<String> undeclared = (List<String>) result.get("undeclared_impact");
        assertTrue(undeclared.contains("src/main/java/com/assignment/shortener/dto/ShortenRequest.java"),
                "the incomplete claim should be caught: ShortenRequest.java references the term but wasn't declared");

        long undeclaredEvents = ctx.lineage.stream()
                .filter(e -> e.event().equals("undeclared_impact_found")).count();
        assertEquals(1L, undeclaredEvents, "should have recorded exactly one undeclared_impact_found event");
    }

    @Test
    void extractsRealRoutesFromShortenerControllerWhenItsImpacted() {
        ExecutionContext ctx = new ExecutionContext("test");
        // present throughout ShortenerController.java's constructor/fields
        ctx.metadata.put("impact_search_terms", List.of("shortenerService"));
        ctx.metadata.put("claimed_modules", List.of());
        ctx.metadata.put("declared_breaking_change", false);

        Map<String, Object> result = CodebaseReasoningAgent.run(ctx);

        assertEquals(true, result.get("touches_http_layer"), "ShortenerController.java should be detected as impacted");
        @SuppressWarnings("unchecked")
        List<String> apis = (List<String>) result.get("impacted_apis");
        assertTrue(apis.contains("/api/shorten"),
                "the real route /api/shorten should be extracted from the actual @PostMapping annotation");
        assertTrue(apis.contains("/health"),
                "the real route /health should be extracted from the actual @GetMapping annotation");
    }

    @Test
    void missingSearchTermsThrows() {
        ExecutionContext ctx = new ExecutionContext("test");
        assertThrows(IllegalStateException.class, () -> CodebaseReasoningAgent.run(ctx),
                "the agent should refuse to fabricate an impact analysis with no search terms to scan for");
    }
}

package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Codebase reasoning stage (brownfield only): identifies which
 * modules/APIs an enhancement touches by actually scanning the repo,
 * rather than trusting a pre-written impact analysis handed to it.
 *
 * The scenario supplies `impact_search_terms` -- the symbols (method
 * names, class names, field names) the change is expected to touch --
 * and this agent greps the real source tree for them. This is a
 * legitimate limitation, not a full static-analysis engine (no AST, no
 * call-graph traversal, no cross-module type resolution): it's a
 * word-boundary text search, so it can both over-match (a comment
 * mentioning a term) and under-match (a rename via reflection, a term
 * split across a line wrap). What it buys over the original
 * metadata-trusting version: the impacted-files list is now grounded in
 * what's actually in the repository at the time the pipeline runs, and
 * a scenario's *claimed* impact can be checked against what's *actually*
 * found -- catching the case where a PR description understates or
 * misdescribes its own blast radius.
 */
public final class CodebaseReasoningAgent {

    private static final Pattern ROUTE_PATTERN =
            Pattern.compile("@(?:Get|Post|Put|Delete|Patch|Request)Mapping\\(\\s*(?:value\\s*=\\s*)?\"([^\"]+)\"");

    private CodebaseReasoningAgent() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(ExecutionContext ctx) {
        List<String> searchTerms = (List<String>) ctx.metadata.get("impact_search_terms");
        if (searchTerms == null || searchTerms.isEmpty()) {
            throw new IllegalStateException(
                    "no impact_search_terms supplied in scenario metadata -- codebase reasoning "
                            + "needs concrete symbols to search the repo for, not just a hand-written claim");
        }

        Path repoRoot = Path.of(System.getProperty("user.dir"));
        // Scoped to the product source tree under change, not the orchestrator/
        // scenario harness driving this demo -- scanning the harness too would
        // find false "impact" on scenario files that merely *mention* the
        // search terms as configuration (e.g. the string "customAlias" appears
        // literally in a scenario's own metadata). A real impact-analysis tool
        // scans the codebase being changed, not the test harness invoking it.
        String scanRootConfig = (String) ctx.metadata.getOrDefault(
                "impact_scan_root", "src/main/java/com/assignment/shortener");
        Path srcRoot = repoRoot.resolve(scanRootConfig);

        // term -> set of relative file paths that reference it (word-boundary match)
        Map<String, Set<String>> hits = new LinkedHashMap<>();
        for (String term : searchTerms) hits.put(term, new LinkedHashSet<>());

        List<Path> javaFiles = listJavaFiles(srcRoot);
        for (Path file : javaFiles) {
            String content = readFile(file);
            String relative = repoRoot.relativize(file).toString().replace('\\', '/');
            for (String term : searchTerms) {
                Pattern p = Pattern.compile("\\b" + Pattern.quote(term) + "\\b");
                if (p.matcher(content).find()) {
                    hits.get(term).add(relative);
                }
            }
        }

        Set<String> impactedModules = new LinkedHashSet<>();
        for (Set<String> files : hits.values()) impactedModules.addAll(files);

        // Real extraction, not a hardcoded string: if the REST controller is among the
        // impacted files, parse its actual @GetMapping/@PostMapping/etc. annotation
        // values to report which routes exist today, rather than trusting a claimed list.
        List<String> impactedApis = new ArrayList<>();
        boolean touchesHttpLayer = false;
        for (String file : impactedModules) {
            if (file.endsWith("ShortenerController.java")) {
                touchesHttpLayer = true;
                impactedApis.addAll(extractRoutes(repoRoot.resolve(file)));
            }
        }

        // The agent can verify overlap and disagreement, but it does not itself
        // pronounce a semantic "is this a breaking change" judgment -- that's a
        // product/engineering call informed by more context than a text search
        // has. What it CAN do reliably: report whether the change surface
        // touches the public HTTP API layer at all, as a signal the human
        // decision should account for.
        Object declaredBreaking = ctx.metadata.get("declared_breaking_change");
        boolean breakingChange = Boolean.TRUE.equals(declaredBreaking);

        List<String> claimedModules = (List<String>) ctx.metadata.getOrDefault("claimed_modules", List.of());
        List<String> undeclaredImpact = new ArrayList<>();
        for (String found : impactedModules) {
            if (!claimedModules.contains(found)) undeclaredImpact.add(found);
        }

        Map<String, Object> termHits = new LinkedHashMap<>();
        for (var e : hits.entrySet()) termHits.put(e.getKey(), List.copyOf(e.getValue()));

        ctx.record("codebase_reasoning", "impact_identified",
                impactedModules.size() + " modules impacted (scanned " + javaFiles.size() + " files)",
                Map.of("modules", List.copyOf(impactedModules), "term_hits", termHits,
                        "touches_http_layer", touchesHttpLayer));

        if (!undeclaredImpact.isEmpty()) {
            ctx.record("codebase_reasoning", "undeclared_impact_found",
                    "scan found " + undeclaredImpact.size() + " impacted file(s) not in the claimed module list: "
                            + undeclaredImpact,
                    Map.of("undeclared", undeclaredImpact));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("impacted_modules", List.copyOf(impactedModules));
        out.put("impacted_apis", impactedApis);
        out.put("touches_http_layer", touchesHttpLayer);
        out.put("undeclared_impact", undeclaredImpact);
        out.put("term_hits", termHits);
        out.put("breaking_change", breakingChange);
        return out;
    }

    private static List<Path> listJavaFiles(Path srcRoot) {
        if (!Files.exists(srcRoot)) return List.of();
        try (Stream<Path> stream = Files.walk(srcRoot)) {
            return stream.filter(p -> p.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("failed to walk source tree for impact analysis", e);
        }
    }

    private static String readFile(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read " + file + " during impact analysis", e);
        }
    }

    private static List<String> extractRoutes(Path httpServerAppFile) {
        if (!Files.exists(httpServerAppFile)) return List.of();
        String content = readFile(httpServerAppFile);
        List<String> routes = new ArrayList<>();
        Matcher m = ROUTE_PATTERN.matcher(content);
        while (m.find()) routes.add(m.group(1));
        return routes;
    }
}

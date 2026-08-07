package com.assignment.orchestrator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Policy guardrails: automated checks run as part of a node's exit gate.
 * Each Rule is a small, deterministic predicate over the node's result
 * plus the run context -- auditable, not "the model judged this fine."
 */
public final class Policies {

    private Policies() {
    }

    private static final List<Pattern> SECRET_PATTERNS = List.of(
            Pattern.compile("AKIA[0-9A-Z]{16}"),                                   // AWS access key
            Pattern.compile("(?i)api[_-]?key\\s*[:=]\\s*['\"][^'\"]{8,}['\"]"),
            Pattern.compile("(?i)password\\s*[:=]\\s*['\"][^'\"]{4,}['\"]"),
            Pattern.compile("-----BEGIN (RSA|EC|OPENSSH) PRIVATE KEY-----")
    );

    public record PolicyResult(String rule, boolean passed, String detail) {
    }

    @FunctionalInterface
    public interface Rule {
        Node.GateResult check(Map<String, Object> result, ExecutionContext ctx);
    }

    public record NamedRule(String name, Rule rule) {
    }

    private static Node.GateResult noHardcodedSecrets(Map<String, Object> result, ExecutionContext ctx) {
        String code = String.valueOf(result.getOrDefault("code_diff", ""))
                + String.valueOf(result.getOrDefault("code", ""));
        for (Pattern p : SECRET_PATTERNS) {
            if (p.matcher(code).find()) {
                return Node.GateResult.fail("potential hardcoded secret matching " + p.pattern());
            }
        }
        return Node.GateResult.ok("no secret patterns detected");
    }

    private static Node.GateResult testsMustPass(Map<String, Object> result, ExecutionContext ctx) {
        Map<String, Object> testOutput = ctx.getOutput("testing");
        if (testOutput == null) {
            return Node.GateResult.fail("no testing stage output found -- cannot release untested changes");
        }
        Object allPassed = testOutput.get("all_passed");
        if (!(allPassed instanceof Boolean b) || !b) {
            return Node.GateResult.fail("test stage reported failures: " + testOutput.get("summary"));
        }
        return Node.GateResult.ok("all tests passed");
    }

    private static Node.GateResult designReviewedBeforeRelease(Map<String, Object> result, ExecutionContext ctx) {
        Map<String, Object> design = ctx.getOutput("design");
        if (design == null) {
            return Node.GateResult.fail("no design decision recorded -- release blocked (change-control)");
        }
        return Node.GateResult.ok("design decision present in lineage");
    }

    private static Node.GateResult breakingChangeAcknowledged(Map<String, Object> result, ExecutionContext ctx) {
        Map<String, Object> impact = ctx.getOutput("codebase_reasoning");
        boolean breaking = impact != null && Boolean.TRUE.equals(impact.get("breaking_change"));
        boolean acknowledged = Boolean.TRUE.equals(ctx.metadata.get("breaking_change_acknowledged"));
        if (breaking && !acknowledged) {
            return Node.GateResult.fail("breaking change identified but not acknowledged by an approver");
        }
        return Node.GateResult.ok("no unacknowledged breaking change");
    }

    public static final List<NamedRule> RELEASE_POLICY = List.of(
            new NamedRule("no-hardcoded-secrets", Policies::noHardcodedSecrets),
            new NamedRule("tests-must-pass", Policies::testsMustPass),
            new NamedRule("design-reviewed", Policies::designReviewedBeforeRelease),
            new NamedRule("breaking-change-acknowledged", Policies::breakingChangeAcknowledged)
    );

    public static List<PolicyResult> evaluate(List<NamedRule> rules, Map<String, Object> result,
                                               ExecutionContext ctx) {
        List<PolicyResult> out = new ArrayList<>();
        for (NamedRule r : rules) {
            Node.GateResult gr = r.rule().check(result, ctx);
            out.add(new PolicyResult(r.name(), gr.passed(), gr.detail()));
        }
        return out;
    }

    public static boolean allPassed(List<PolicyResult> results) {
        return results.stream().allMatch(PolicyResult::passed);
    }
}

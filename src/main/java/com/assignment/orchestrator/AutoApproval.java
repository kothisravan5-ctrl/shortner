package com.assignment.orchestrator;

import java.util.Map;

/**
 * Deterministic, pre-seeded approvals for automated runs (tests, demos).
 * Anything not listed in `decisions` falls back to `defaultApprove`.
 */
public final class AutoApproval implements ApprovalProvider {

    public record Decision(boolean approved, String rationale) {
    }

    private final Map<String, Decision> decisions;
    private final boolean defaultApprove;

    public AutoApproval() {
        this(Map.of(), true);
    }

    public AutoApproval(Map<String, Decision> decisions) {
        this(decisions, true);
    }

    public AutoApproval(Map<String, Decision> decisions, boolean defaultApprove) {
        this.decisions = decisions;
        this.defaultApprove = defaultApprove;
    }

    @Override
    public ApprovalDecision requestApproval(String nodeId, String summary) {
        Decision d = decisions.get(nodeId);
        if (d != null) {
            return new ApprovalDecision(d.approved(), "system:auto", d.rationale());
        }
        return new ApprovalDecision(defaultApprove, "system:auto", "auto-approved by policy default");
    }
}

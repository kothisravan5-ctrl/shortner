package com.assignment.orchestrator;

/**
 * Human approval checkpoint. A one-method interface so it's trivially
 * swappable between "block on a real human" and "pre-seeded decision for
 * automated runs" -- the engine doesn't know or care which it has.
 */
public interface ApprovalProvider {
    ApprovalDecision requestApproval(String nodeId, String summary);
}

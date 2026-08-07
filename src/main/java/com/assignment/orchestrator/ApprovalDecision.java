package com.assignment.orchestrator;

public record ApprovalDecision(boolean approved, String approver, String rationale) {
}

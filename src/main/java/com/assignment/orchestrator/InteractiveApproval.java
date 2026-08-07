package com.assignment.orchestrator;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Blocks on real stdin input -- for a human running a scenario by hand. */
public final class InteractiveApproval implements ApprovalProvider {

    @Override
    public ApprovalDecision requestApproval(String nodeId, String summary) {
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
            System.out.println();
            System.out.println("[APPROVAL REQUIRED] node='" + nodeId + "'");
            System.out.println(summary);
            System.out.print("Approve? [y/N]: ");
            String raw = reader.readLine();
            boolean approved = raw != null && raw.trim().equalsIgnoreCase("y");
            String rationale = "rejected by reviewer";
            if (approved) {
                System.out.print("Rationale: ");
                String r = reader.readLine();
                rationale = r == null ? "" : r.trim();
            }
            return new ApprovalDecision(approved, "human:cli", rationale);
        } catch (Exception e) {
            return new ApprovalDecision(false, "human:cli", "input error: " + e.getMessage());
        }
    }
}

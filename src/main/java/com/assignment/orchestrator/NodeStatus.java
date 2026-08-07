package com.assignment.orchestrator;

public enum NodeStatus {
    PENDING,           // not yet eligible (deps unmet)
    READY,             // deps satisfied, not started
    RUNNING,
    WAITING_APPROVAL,
    SUCCEEDED,
    FAILED,
    ROLLED_BACK,
    SKIPPED,
    STALE              // succeeded previously, invalidated by re-plan
}

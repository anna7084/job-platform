package com.edlin.jobplatform.domain;

/** How a single attempt (one row in job_executions) ended. */
public enum ExecutionOutcome {
    COMPLETED,
    FAILED,
    RETRY_SCHEDULED,
    CANCELLED
}

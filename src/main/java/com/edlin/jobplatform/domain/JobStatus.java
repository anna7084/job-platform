package com.edlin.jobplatform.domain;

/**
 * Lifecycle of a job.
 *
 * <pre>
 *   PENDING ──claim──▶ PROCESSING ──success──▶ COMPLETED
 *      ▲                   │
 *      └──retry (backoff)──┤
 *                          └──no retries left──▶ FAILED
 *   PENDING / PROCESSING ──cancel──▶ CANCELLED
 * </pre>
 */
public enum JobStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED;

    /** A terminal job will never change status again. */
    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == CANCELLED;
    }
}

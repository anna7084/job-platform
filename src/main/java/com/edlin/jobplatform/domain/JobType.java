package com.edlin.jobplatform.domain;

/**
 * The kinds of work the platform knows how to run. Each type has exactly one
 * {@link com.edlin.jobplatform.handler.JobHandler} (Strategy pattern).
 */
public enum JobType {
    /** Builds a (simulated) sales report. Payload: reportName, rows. */
    REPORT_GENERATION,
    /** Computes statistics over a list of numbers. Payload: numbers. */
    DATA_PROCESSING,
    /** Sends a (simulated) e-mail; can be told to fail to demo retries. Payload: to, subject, failUntilAttempt. */
    EMAIL_NOTIFICATION
}

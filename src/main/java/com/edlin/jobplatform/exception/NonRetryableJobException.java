package com.edlin.jobplatform.exception;

/**
 * Thrown by a handler when running the job again cannot succeed
 * (bad input, unsupported type...). The job goes straight to FAILED.
 * Any other exception is treated as transient and retried with backoff.
 */
public class NonRetryableJobException extends RuntimeException {

    public NonRetryableJobException(String message) {
        super(message);
    }
}

package com.edlin.jobplatform.exception;

/**
 * The payload is wrong for this job type. Returned as 400 when caught at submit time.
 * If it happens while running, retrying would not help, so it is non-retryable.
 */
public class InvalidJobPayloadException extends NonRetryableJobException {

    public InvalidJobPayloadException(String message) {
        super(message);
    }
}

package com.edlin.jobplatform.exception;

/** A temporary failure (timeout, service down...). The job is retried with exponential backoff. */
public class TransientJobException extends RuntimeException {

    public TransientJobException(String message) {
        super(message);
    }
}

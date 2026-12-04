package com.edlin.jobplatform.exception;

/** 409 – the operation is not allowed in the job's current status (e.g. cancelling a COMPLETED job). */
public class InvalidJobStateException extends RuntimeException {

    public InvalidJobStateException(String message) {
        super(message);
    }
}

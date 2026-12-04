package com.edlin.jobplatform.exception;

import java.util.UUID;

/** 404 – the job does not exist, or belongs to another user. */
public class JobNotFoundException extends RuntimeException {

    public JobNotFoundException(UUID id) {
        super("Job not found: " + id);
    }
}

package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.domain.JobType;

import java.util.Map;

/**
 * Strategy pattern: one implementation per {@link JobType}.
 * Adding a new kind of job = one new class annotated with @Component. Nothing else changes
 * (open/closed principle) – the {@link JobHandlerFactory} discovers it automatically.
 */
public interface JobHandler {

    /** The job type this handler runs. */
    JobType type();

    /**
     * Checks the payload. Called at submit time (so the API can answer 400 straight away)
     * and again before running.
     *
     * @throws com.edlin.jobplatform.exception.InvalidJobPayloadException if the payload is wrong
     */
    void validate(Map<String, Object> payload);

    /**
     * Runs one attempt. Long-running work must check for interruption so that a
     * cancelled job actually stops.
     *
     * @return the result, stored as JSON on the job
     * @throws InterruptedException if the job was cancelled while running
     */
    Map<String, Object> execute(JobContext context) throws InterruptedException;
}

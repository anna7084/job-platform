package com.edlin.jobplatform.worker;

import com.edlin.jobplatform.config.ExecutorConfig;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.exception.NonRetryableJobException;
import com.edlin.jobplatform.handler.JobContext;
import com.edlin.jobplatform.handler.JobHandler;
import com.edlin.jobplatform.handler.JobHandlerFactory;
import com.edlin.jobplatform.queue.JobQueue;
import com.edlin.jobplatform.service.JobStateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs ONE attempt of ONE job on a worker thread:
 * claim → pick handler → execute → save result, or decide retry vs fail.
 */
@Component
public class JobProcessor {

    private static final Logger log = LoggerFactory.getLogger(JobProcessor.class);
    private static final int MAX_ERROR_LENGTH = 2000;

    private final JobStateService stateService;
    private final JobHandlerFactory handlerFactory;
    private final JobQueue queue;
    private final RetryPolicy retryPolicy;
    private final ScheduledExecutorService retryScheduler;
    private final Clock clock;

    public JobProcessor(JobStateService stateService,
                        JobHandlerFactory handlerFactory,
                        JobQueue queue,
                        RetryPolicy retryPolicy,
                        @Qualifier(ExecutorConfig.RETRY_SCHEDULER) ScheduledExecutorService retryScheduler,
                        Clock clock) {
        this.stateService = stateService;
        this.handlerFactory = handlerFactory;
        this.queue = queue;
        this.retryPolicy = retryPolicy;
        this.retryScheduler = retryScheduler;
        this.clock = clock;
    }

    public void process(UUID jobId) {
        MDC.put("jobId", jobId.toString());
        try {
            Optional<Job> claimed = stateService.claim(jobId);
            if (claimed.isEmpty()) {
                log.debug("Job {} is no longer PENDING (cancelled or taken); skipping", jobId);
                return;
            }
            run(claimed.get());
        } finally {
            MDC.remove("jobId");
        }
    }

    private void run(Job job) {
        log.info("Starting {} job, attempt {}/{}", job.getType(), job.getAttempts(), job.getMaxRetries() + 1);

        Map<String, Object> result = null;
        Exception failure = null;
        boolean cancelled = false;
        try {
            JobHandler handler = handlerFactory.getHandler(job.getType());
            result = handler.execute(new JobContext(job.getId(), job.getPayload(), job.getAttempts()));
        } catch (InterruptedException e) {
            cancelled = true;
        } catch (Exception e) {
            failure = e;
        }

        // A cancel interrupts this thread. Clear the flag before talking to the database
        // (the connection pool refuses to hand out connections to interrupted threads),
        // and restore it afterwards so the executor still sees the interruption.
        boolean interrupted = Thread.interrupted();
        try {
            if (cancelled) {
                log.info("Job interrupted (cancelled by user, or the app is shutting down)");
            } else if (failure == null) {
                onSuccess(job, result);
            } else {
                onFailure(job, failure);
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void onSuccess(Job job, Map<String, Object> result) {
        if (stateService.complete(job.getId(), result)) {
            log.info("Job completed");
        } else {
            log.info("Job finished but was cancelled meanwhile; result discarded");
        }
    }

    private void onFailure(Job job, Exception failure) {
        String error = describe(failure);
        boolean retryable = !(failure instanceof NonRetryableJobException);

        if (retryable && job.hasRetriesLeft()) {
            Duration delay = retryPolicy.delayBeforeNextAttempt(job.getAttempts());
            if (stateService.scheduleRetry(job.getId(), error, clock.instant().plus(delay))) {
                log.warn("Attempt {} failed ({}); retrying in {} ms", job.getAttempts(), error, delay.toMillis());
                retryScheduler.schedule(() -> queue.enqueue(job.getId(), job.getPriority()),
                        delay.toMillis(), TimeUnit.MILLISECONDS);
            }
        } else {
            if (stateService.fail(job.getId(), error)) {
                log.error("Job failed permanently after {} attempt(s): {}", job.getAttempts(), error);
            }
        }
    }

    private static String describe(Exception e) {
        String message = e.getClass().getSimpleName() + ": " + e.getMessage();
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) : message;
    }
}

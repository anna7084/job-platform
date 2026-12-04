package com.edlin.jobplatform.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A background job. State changes go through the methods below (not public setters),
 * so an illegal transition such as COMPLETED -> PROCESSING cannot happen by accident.
 */
@Entity
@Table(name = "jobs")
public class Job {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private JobType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JobStatus status;

    @Column(nullable = false)
    private int priority;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries;

    @Column(name = "submitted_by", nullable = false, length = 100)
    private String submittedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "next_run_at")
    private Instant nextRunAt;

    @Column(name = "execution_time_ms")
    private Long executionTimeMs;

    protected Job() {
        // for JPA
    }

    /** Factory method: the only way to create a new job. */
    public static Job create(JobType type, Map<String, Object> payload, int priority,
                             int maxRetries, String submittedBy, Instant now) {
        Job job = new Job();
        job.id = UUID.randomUUID();
        job.type = type;
        job.payload = payload == null ? new HashMap<>() : new HashMap<>(payload);
        job.priority = priority;
        job.maxRetries = maxRetries;
        job.submittedBy = submittedBy;
        job.status = JobStatus.PENDING;
        job.attempts = 0;
        job.createdAt = now;
        return job;
    }

    // ---------- state transitions ----------

    /** PENDING -> PROCESSING. Counts the attempt. */
    public void markProcessing(Instant now) {
        requireStatus(JobStatus.PENDING);
        this.status = JobStatus.PROCESSING;
        this.attempts++;
        this.startedAt = now;
        this.nextRunAt = null;
    }

    /** PROCESSING -> COMPLETED. */
    public void markCompleted(Map<String, Object> result, Instant now) {
        requireStatus(JobStatus.PROCESSING);
        this.status = JobStatus.COMPLETED;
        this.result = result;
        this.errorMessage = null;
        finish(now);
    }

    /** PROCESSING -> FAILED (no retries left, or the error is not retryable). */
    public void markFailed(String error, Instant now) {
        requireStatus(JobStatus.PROCESSING);
        this.status = JobStatus.FAILED;
        this.errorMessage = error;
        finish(now);
    }

    /** PROCESSING -> PENDING, to be run again at {@code nextRunAt}. */
    public void scheduleRetry(String error, Instant nextRunAt) {
        requireStatus(JobStatus.PROCESSING);
        this.status = JobStatus.PENDING;
        this.errorMessage = error;
        this.nextRunAt = nextRunAt;
    }

    /** PENDING|PROCESSING -> CANCELLED. */
    public void markCancelled(Instant now) {
        if (status.isTerminal()) {
            throw new IllegalStateException("Job " + id + " is already " + status);
        }
        this.status = JobStatus.CANCELLED;
        this.nextRunAt = null;
        finish(now);
    }

    /** Used on startup: a job left PROCESSING by a crashed instance goes back to PENDING. */
    public void resetAfterCrash() {
        requireStatus(JobStatus.PROCESSING);
        this.status = JobStatus.PENDING;
        this.errorMessage = "Worker stopped unexpectedly; job re-queued";
    }

    public boolean hasRetriesLeft() {
        // attempts counts the run that just failed, so attempt 1 + 3 retries = 4 runs max
        return attempts <= maxRetries;
    }

    private void finish(Instant now) {
        this.completedAt = now;
        if (startedAt != null) {
            this.executionTimeMs = Duration.between(startedAt, now).toMillis();
        }
    }

    private void requireStatus(JobStatus expected) {
        if (status != expected) {
            throw new IllegalStateException(
                    "Job " + id + " must be " + expected + " but is " + status);
        }
    }

    // ---------- getters ----------

    public UUID getId() { return id; }
    public JobType getType() { return type; }
    public JobStatus getStatus() { return status; }
    public int getPriority() { return priority; }
    public Map<String, Object> getPayload() { return payload; }
    public Map<String, Object> getResult() { return result; }
    public String getErrorMessage() { return errorMessage; }
    public int getAttempts() { return attempts; }
    public int getMaxRetries() { return maxRetries; }
    public String getSubmittedBy() { return submittedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getNextRunAt() { return nextRunAt; }
    public Long getExecutionTimeMs() { return executionTimeMs; }
}

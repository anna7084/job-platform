package com.edlin.jobplatform.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** One attempt at running a job. A job retried twice has three rows here. */
@Entity
@Table(name = "job_executions")
public class JobExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(nullable = false)
    private int attempt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExecutionOutcome outcome;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at", nullable = false)
    private Instant finishedAt;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "worker_thread", length = 100)
    private String workerThread;

    protected JobExecution() {
        // for JPA
    }

    public static JobExecution of(UUID jobId, int attempt, ExecutionOutcome outcome,
                                  Instant startedAt, Instant finishedAt, String errorMessage) {
        JobExecution e = new JobExecution();
        e.jobId = jobId;
        e.attempt = attempt;
        e.outcome = outcome;
        e.startedAt = startedAt;
        e.finishedAt = finishedAt;
        e.durationMs = Duration.between(startedAt, finishedAt).toMillis();
        e.errorMessage = errorMessage;
        e.workerThread = Thread.currentThread().getName();
        return e;
    }

    public Long getId() { return id; }
    public UUID getJobId() { return jobId; }
    public int getAttempt() { return attempt; }
    public ExecutionOutcome getOutcome() { return outcome; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public long getDurationMs() { return durationMs; }
    public String getErrorMessage() { return errorMessage; }
    public String getWorkerThread() { return workerThread; }
}

package com.edlin.jobplatform.service;

import com.edlin.jobplatform.domain.ExecutionOutcome;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobExecution;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.event.JobStatusChangedEvent;
import com.edlin.jobplatform.exception.InvalidJobStateException;
import com.edlin.jobplatform.exception.JobNotFoundException;
import com.edlin.jobplatform.repository.JobExecutionRepository;
import com.edlin.jobplatform.repository.JobRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The only place that changes a job's status. Each method:
 * <ol>
 *   <li>locks the row (SELECT ... FOR UPDATE),</li>
 *   <li>checks the job is in the expected status,</li>
 *   <li>applies the transition and records the attempt in job_executions,</li>
 *   <li>publishes a {@link JobStatusChangedEvent}.</li>
 * </ol>
 * Because of the lock, two threads (or two app instances) can never both claim the same job,
 * and a worker finishing a job cannot overwrite a cancellation that happened meanwhile.
 */
@Service
public class JobStateService {

    private final JobRepository jobRepository;
    private final JobExecutionRepository executionRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public JobStateService(JobRepository jobRepository,
                           JobExecutionRepository executionRepository,
                           ApplicationEventPublisher events,
                           Clock clock) {
        this.jobRepository = jobRepository;
        this.executionRepository = executionRepository;
        this.events = events;
        this.clock = clock;
    }

    /**
     * PENDING -> PROCESSING. Returns empty if the job is gone, cancelled or already taken
     * by another worker – the caller then simply skips it.
     */
    @Transactional
    public Optional<Job> claim(UUID jobId) {
        Optional<Job> found = jobRepository.findByIdForUpdate(jobId);
        if (found.isEmpty() || found.get().getStatus() != JobStatus.PENDING) {
            return Optional.empty();
        }
        Job job = found.get();
        job.markProcessing(clock.instant());
        publish(job, JobStatus.PENDING);
        return Optional.of(job);
    }

    /** PROCESSING -> COMPLETED. Returns false if the job was cancelled while running. */
    @Transactional
    public boolean complete(UUID jobId, Map<String, Object> result) {
        Job job = lock(jobId);
        if (job.getStatus() != JobStatus.PROCESSING) {
            return false;
        }
        Instant now = clock.instant();
        job.markCompleted(result, now);
        recordExecution(job, ExecutionOutcome.COMPLETED, now, null);
        publish(job, JobStatus.PROCESSING);
        return true;
    }

    /** PROCESSING -> FAILED. Returns false if the job was cancelled while running. */
    @Transactional
    public boolean fail(UUID jobId, String error) {
        Job job = lock(jobId);
        if (job.getStatus() != JobStatus.PROCESSING) {
            return false;
        }
        Instant now = clock.instant();
        job.markFailed(error, now);
        recordExecution(job, ExecutionOutcome.FAILED, now, error);
        publish(job, JobStatus.PROCESSING);
        return true;
    }

    /** PROCESSING -> PENDING with a nextRunAt in the future. Returns false if cancelled meanwhile. */
    @Transactional
    public boolean scheduleRetry(UUID jobId, String error, Instant nextRunAt) {
        Job job = lock(jobId);
        if (job.getStatus() != JobStatus.PROCESSING) {
            return false;
        }
        recordExecution(job, ExecutionOutcome.RETRY_SCHEDULED, clock.instant(), error);
        job.scheduleRetry(error, nextRunAt);
        publish(job, JobStatus.PROCESSING);
        return true;
    }

    /**
     * PENDING|PROCESSING -> CANCELLED.
     *
     * @return the status the job had before it was cancelled
     * @throws InvalidJobStateException if the job already finished
     */
    @Transactional
    public JobStatus cancel(UUID jobId) {
        Job job = lock(jobId);
        JobStatus previous = job.getStatus();
        if (previous.isTerminal()) {
            throw new InvalidJobStateException("Job " + jobId + " cannot be cancelled because it is already " + previous);
        }
        Instant now = clock.instant();
        job.markCancelled(now);
        if (previous == JobStatus.PROCESSING && job.getStartedAt() != null) {
            recordExecution(job, ExecutionOutcome.CANCELLED, now, "Cancelled by user");
        }
        publish(job, previous);
        return previous;
    }

    /** Startup recovery: PROCESSING jobs left behind by a crash go back to PENDING. */
    @Transactional
    public int resetOrphanedJobs() {
        int count = 0;
        for (Job job : jobRepository.findByStatusOrderByPriorityDescCreatedAtAsc(JobStatus.PROCESSING)) {
            job.resetAfterCrash();
            publish(job, JobStatus.PROCESSING);
            count++;
        }
        return count;
    }

    private Job lock(UUID jobId) {
        return jobRepository.findByIdForUpdate(jobId).orElseThrow(() -> new JobNotFoundException(jobId));
    }

    private void recordExecution(Job job, ExecutionOutcome outcome, Instant finishedAt, String error) {
        Instant startedAt = job.getStartedAt() != null ? job.getStartedAt() : finishedAt;
        executionRepository.save(JobExecution.of(job.getId(), job.getAttempts(), outcome, startedAt, finishedAt, error));
    }

    private void publish(Job job, JobStatus from) {
        events.publishEvent(new JobStatusChangedEvent(job.getId(), job.getType(), from, job.getStatus(),
                job.getAttempts(), job.getSubmittedBy(), clock.instant()));
    }
}

package com.edlin.jobplatform.worker;

import com.edlin.jobplatform.config.ExecutorConfig;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.queue.JobQueue;
import com.edlin.jobplatform.repository.JobRepository;
import com.edlin.jobplatform.service.JobStateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The queue lives in memory, the jobs live in PostgreSQL. On startup this puts every
 * unfinished job back on the queue, so a restart or crash never loses work.
 * <p>Assumes a single app instance: with several instances you would only reset
 * PROCESSING jobs whose worker is known to be dead (e.g. via a heartbeat column).
 */
@Component
public class JobRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(JobRecoveryService.class);

    private final JobStateService stateService;
    private final JobRepository jobRepository;
    private final JobQueue queue;
    private final ScheduledExecutorService retryScheduler;
    private final Clock clock;

    public JobRecoveryService(JobStateService stateService,
                              JobRepository jobRepository,
                              JobQueue queue,
                              @Qualifier(ExecutorConfig.RETRY_SCHEDULER) ScheduledExecutorService retryScheduler,
                              Clock clock) {
        this.stateService = stateService;
        this.jobRepository = jobRepository;
        this.queue = queue;
        this.retryScheduler = retryScheduler;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        int orphaned = stateService.resetOrphanedJobs();
        List<Job> pending = jobRepository.findByStatusOrderByPriorityDescCreatedAtAsc(JobStatus.PENDING);
        Instant now = clock.instant();
        for (Job job : pending) {
            Instant runAt = job.getNextRunAt();
            if (runAt != null && runAt.isAfter(now)) {
                long delay = Duration.between(now, runAt).toMillis();
                retryScheduler.schedule(() -> queue.enqueue(job.getId(), job.getPriority()), delay, TimeUnit.MILLISECONDS);
            } else {
                queue.enqueue(job.getId(), job.getPriority());
            }
        }
        if (orphaned > 0 || !pending.isEmpty()) {
            log.info("Recovery: reset {} orphaned job(s), re-queued {} pending job(s)", orphaned, pending.size());
        }
    }
}

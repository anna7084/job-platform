package com.edlin.jobplatform.service;

import com.edlin.jobplatform.config.JobProperties;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.dto.JobStatsResponse;
import com.edlin.jobplatform.dto.SubmitJobRequest;
import com.edlin.jobplatform.exception.JobNotFoundException;
import com.edlin.jobplatform.domain.JobExecution;
import com.edlin.jobplatform.handler.JobHandlerFactory;
import com.edlin.jobplatform.queue.JobQueue;
import com.edlin.jobplatform.repository.JobExecutionRepository;
import com.edlin.jobplatform.repository.JobRepository;
import com.edlin.jobplatform.worker.JobDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Use cases behind the REST API: submit, look up, list, cancel, stats. */
@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);
    static final int DEFAULT_PRIORITY = 5;

    private final JobRepository jobRepository;
    private final JobExecutionRepository executionRepository;
    private final JobStateService stateService;
    private final JobHandlerFactory handlerFactory;
    private final JobQueue queue;
    private final JobDispatcher dispatcher;
    private final JobProperties properties;
    private final Clock clock;

    public JobService(JobRepository jobRepository,
                      JobExecutionRepository executionRepository,
                      JobStateService stateService,
                      JobHandlerFactory handlerFactory,
                      JobQueue queue,
                      JobDispatcher dispatcher,
                      JobProperties properties,
                      Clock clock) {
        this.jobRepository = jobRepository;
        this.executionRepository = executionRepository;
        this.stateService = stateService;
        this.handlerFactory = handlerFactory;
        this.queue = queue;
        this.dispatcher = dispatcher;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Validates, saves (status PENDING) and queues a job.
     * Deliberately NOT @Transactional: save() commits first, and only then is the job put on
     * the queue. Otherwise a fast worker could pick it up before the row is visible.
     */
    public Job submit(SubmitJobRequest request, Requester requester) {
        Map<String, Object> payload = request.payload() == null ? Map.of() : request.payload();
        handlerFactory.getHandler(request.type()).validate(payload); // 400 on bad payload

        int priority = request.priority() != null ? request.priority() : DEFAULT_PRIORITY;
        int maxRetries = request.maxRetries() != null ? request.maxRetries() : properties.defaultMaxRetries();

        Job job = jobRepository.save(
                Job.create(request.type(), payload, priority, maxRetries, requester.username(), clock.instant()));
        queue.enqueue(job.getId(), job.getPriority());
        log.info("Job {} ({}) submitted by {} with priority {}", job.getId(), job.getType(), requester.username(), priority);
        return job;
    }

    public Job getJob(UUID id, Requester requester) {
        Job job = jobRepository.findById(id).orElseThrow(() -> new JobNotFoundException(id));
        if (!requester.canAccess(job.getSubmittedBy())) {
            throw new JobNotFoundException(id); // 404, not 403: don't reveal other users' job ids
        }
        return job;
    }

    public Page<Job> listJobs(JobStatus status, int page, int size, Requester requester) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        if (requester.admin()) {
            return status == null ? jobRepository.findAll(pageable) : jobRepository.findByStatus(status, pageable);
        }
        return status == null
                ? jobRepository.findBySubmittedBy(requester.username(), pageable)
                : jobRepository.findBySubmittedByAndStatus(requester.username(), status, pageable);
    }

    public List<JobExecution> getExecutions(UUID id, Requester requester) {
        getJob(id, requester); // access check
        return executionRepository.findByJobIdOrderByAttemptAsc(id);
    }

    /** Cancels a waiting job, or interrupts a running one. 409 if it already finished. */
    public Job cancel(UUID id, Requester requester) {
        getJob(id, requester); // access check
        JobStatus previous = stateService.cancel(id);
        if (previous == JobStatus.PENDING) {
            queue.remove(id);
        } else if (previous == JobStatus.PROCESSING) {
            dispatcher.interruptIfRunning(id);
        }
        log.info("Job {} cancelled by {} (was {})", id, requester.username(), previous);
        return jobRepository.findById(id).orElseThrow(() -> new JobNotFoundException(id));
    }

    public JobStatsResponse stats() {
        Map<JobStatus, Long> byStatus = new EnumMap<>(JobStatus.class);
        for (JobStatus s : JobStatus.values()) {
            byStatus.put(s, 0L);
        }
        jobRepository.countByStatus().forEach(c -> byStatus.put(c.getStatus(), c.getTotal()));
        Double avg = jobRepository.averageExecutionTimeMs(JobStatus.COMPLETED);
        return new JobStatsResponse(byStatus, avg, queue.size(), dispatcher.activeWorkers(), dispatcher.workerThreads());
    }
}

package com.edlin.jobplatform.service;

import com.edlin.jobplatform.TestData;
import com.edlin.jobplatform.config.JobProperties;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.domain.JobType;
import com.edlin.jobplatform.dto.JobStatsResponse;
import com.edlin.jobplatform.dto.SubmitJobRequest;
import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import com.edlin.jobplatform.exception.InvalidJobStateException;
import com.edlin.jobplatform.exception.JobNotFoundException;
import com.edlin.jobplatform.handler.JobHandler;
import com.edlin.jobplatform.handler.JobHandlerFactory;
import com.edlin.jobplatform.queue.JobQueue;
import com.edlin.jobplatform.repository.JobExecutionRepository;
import com.edlin.jobplatform.repository.JobRepository;
import com.edlin.jobplatform.worker.JobDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    private static final Requester USER = new Requester("user", false);
    private static final Requester OTHER_USER = new Requester("mallory", false);
    private static final Requester ADMIN = new Requester("admin", true);

    @Mock JobRepository jobRepository;
    @Mock JobExecutionRepository executionRepository;
    @Mock JobStateService stateService;
    @Mock JobHandlerFactory handlerFactory;
    @Mock JobHandler handler;
    @Mock JobQueue queue;
    @Mock JobDispatcher dispatcher;

    private JobService service;

    @BeforeEach
    void setUp() {
        JobProperties properties = new JobProperties(4, 3, Duration.ofSeconds(2), Duration.ofSeconds(60), Duration.ofSeconds(30));
        service = new JobService(jobRepository, executionRepository, stateService, handlerFactory,
                queue, dispatcher, properties, TestData.CLOCK);
    }

    @Test
    void submitSavesThenQueuesWithDefaults() {
        when(handlerFactory.getHandler(JobType.DATA_PROCESSING)).thenReturn(handler);
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        Job job = service.submit(new SubmitJobRequest(JobType.DATA_PROCESSING,
                Map.of("numbers", List.of(1, 2)), null, null), USER);

        assertThat(job.getStatus()).isEqualTo(JobStatus.PENDING);
        assertThat(job.getPriority()).isEqualTo(5);
        assertThat(job.getMaxRetries()).isEqualTo(3);
        assertThat(job.getSubmittedBy()).isEqualTo("user");
        InOrder order = inOrder(jobRepository, queue);
        order.verify(jobRepository).save(job);              // committed first...
        order.verify(queue).enqueue(job.getId(), 5);        // ...then visible to workers
    }

    @Test
    void submitWithInvalidPayloadSavesNothing() {
        when(handlerFactory.getHandler(JobType.DATA_PROCESSING)).thenReturn(handler);
        doThrow(new InvalidJobPayloadException("'numbers' is required")).when(handler).validate(any());

        assertThatThrownBy(() -> service.submit(
                new SubmitJobRequest(JobType.DATA_PROCESSING, Map.of(), 5, 3), USER))
                .isInstanceOf(InvalidJobPayloadException.class);

        verify(jobRepository, never()).save(any());
        verifyNoInteractions(queue);
    }

    @Test
    void usersCannotSeeOtherUsersJobsButAdminsCan() {
        Job job = TestData.pendingJob("user", 3);
        when(jobRepository.findById(job.getId())).thenReturn(Optional.of(job));

        assertThat(service.getJob(job.getId(), USER)).isSameAs(job);
        assertThat(service.getJob(job.getId(), ADMIN)).isSameAs(job);
        assertThatThrownBy(() -> service.getJob(job.getId(), OTHER_USER))
                .isInstanceOf(JobNotFoundException.class);
    }

    @Test
    void cancellingAPendingJobRemovesItFromTheQueue() {
        Job job = TestData.pendingJob("user", 3);
        when(jobRepository.findById(job.getId())).thenReturn(Optional.of(job));
        when(stateService.cancel(job.getId())).thenReturn(JobStatus.PENDING);

        service.cancel(job.getId(), USER);

        verify(queue).remove(job.getId());
        verify(dispatcher, never()).interruptIfRunning(any());
    }

    @Test
    void cancellingARunningJobInterruptsItsWorker() {
        Job job = TestData.processingJob("user", 3);
        when(jobRepository.findById(job.getId())).thenReturn(Optional.of(job));
        when(stateService.cancel(job.getId())).thenReturn(JobStatus.PROCESSING);

        service.cancel(job.getId(), USER);

        verify(dispatcher).interruptIfRunning(job.getId());
        verify(queue, never()).remove(any());
    }

    @Test
    void cancellingAFinishedJobIsAConflict() {
        Job job = TestData.processingJob("user", 3);
        when(jobRepository.findById(job.getId())).thenReturn(Optional.of(job));
        when(stateService.cancel(job.getId())).thenThrow(new InvalidJobStateException("already COMPLETED"));

        assertThatThrownBy(() -> service.cancel(job.getId(), USER)).isInstanceOf(InvalidJobStateException.class);
        verifyNoInteractions(queue, dispatcher);
    }

    @Test
    void statsIncludeEveryStatusEvenWhenZero() {
        when(jobRepository.countByStatus()).thenReturn(List.of(count(JobStatus.COMPLETED, 7), count(JobStatus.FAILED, 1)));
        when(jobRepository.averageExecutionTimeMs(JobStatus.COMPLETED)).thenReturn(120.5);
        when(queue.size()).thenReturn(2);
        when(dispatcher.activeWorkers()).thenReturn(1);
        when(dispatcher.workerThreads()).thenReturn(4);

        JobStatsResponse stats = service.stats();

        assertThat(stats.jobsByStatus())
                .containsEntry(JobStatus.COMPLETED, 7L)
                .containsEntry(JobStatus.FAILED, 1L)
                .containsEntry(JobStatus.PENDING, 0L)
                .hasSize(JobStatus.values().length);
        assertThat(stats.averageExecutionTimeMs()).isEqualTo(120.5);
        assertThat(stats.queuedJobs()).isEqualTo(2);
    }

    private static JobRepository.StatusCount count(JobStatus status, long total) {
        return new JobRepository.StatusCount() {
            @Override public JobStatus getStatus() { return status; }
            @Override public long getTotal() { return total; }
        };
    }
}

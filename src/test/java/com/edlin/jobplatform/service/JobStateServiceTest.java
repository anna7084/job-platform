package com.edlin.jobplatform.service;

import com.edlin.jobplatform.TestData;
import com.edlin.jobplatform.domain.ExecutionOutcome;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobExecution;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.event.JobStatusChangedEvent;
import com.edlin.jobplatform.exception.InvalidJobStateException;
import com.edlin.jobplatform.repository.JobExecutionRepository;
import com.edlin.jobplatform.repository.JobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobStateServiceTest {

    @Mock JobRepository jobRepository;
    @Mock JobExecutionRepository executionRepository;
    @Mock ApplicationEventPublisher events;

    private JobStateService stateService;

    @BeforeEach
    void setUp() {
        stateService = new JobStateService(jobRepository, executionRepository, events, TestData.CLOCK);
    }

    @Test
    void claimMovesPendingToProcessingAndPublishesEvent() {
        Job job = TestData.pendingJob("user", 3);
        when(jobRepository.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        Optional<Job> claimed = stateService.claim(job.getId());

        assertThat(claimed).isPresent();
        assertThat(job.getStatus()).isEqualTo(JobStatus.PROCESSING);
        assertThat(job.getAttempts()).isEqualTo(1);
        ArgumentCaptor<JobStatusChangedEvent> event = ArgumentCaptor.forClass(JobStatusChangedEvent.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().from()).isEqualTo(JobStatus.PENDING);
        assertThat(event.getValue().to()).isEqualTo(JobStatus.PROCESSING);
    }

    @Test
    void claimSkipsJobsThatAreNotPending() {
        Job job = TestData.processingJob("user", 3); // already taken by another worker
        when(jobRepository.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        assertThat(stateService.claim(job.getId())).isEmpty();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void completeRecordsResultAndExecution() {
        Job job = TestData.processingJob("user", 3);
        when(jobRepository.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        assertThat(stateService.complete(job.getId(), Map.of("ok", true))).isTrue();

        assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
        assertThat(job.getResult()).containsEntry("ok", true);
        ArgumentCaptor<JobExecution> execution = ArgumentCaptor.forClass(JobExecution.class);
        verify(executionRepository).save(execution.capture());
        assertThat(execution.getValue().getOutcome()).isEqualTo(ExecutionOutcome.COMPLETED);
    }

    @Test
    void completeDoesNotOverwriteACancellation() {
        Job job = TestData.processingJob("user", 3);
        job.markCancelled(TestData.NOW);
        when(jobRepository.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        assertThat(stateService.complete(job.getId(), Map.of("ok", true))).isFalse();
        assertThat(job.getStatus()).isEqualTo(JobStatus.CANCELLED);
    }

    @Test
    void cancellingAFinishedJobIsRejected() {
        Job job = TestData.processingJob("user", 3);
        job.markCompleted(Map.of(), TestData.NOW);
        when(jobRepository.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> stateService.cancel(job.getId()))
                .isInstanceOf(InvalidJobStateException.class)
                .hasMessageContaining("COMPLETED");
    }

    @Test
    void scheduleRetryPutsJobBackToPending() {
        Job job = TestData.processingJob("user", 3);
        when(jobRepository.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        assertThat(stateService.scheduleRetry(job.getId(), "boom", TestData.NOW.plusSeconds(2))).isTrue();

        assertThat(job.getStatus()).isEqualTo(JobStatus.PENDING);
        assertThat(job.getNextRunAt()).isEqualTo(TestData.NOW.plusSeconds(2));
        assertThat(job.getErrorMessage()).isEqualTo("boom");
    }
}

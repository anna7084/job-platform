package com.edlin.jobplatform.worker;

import com.edlin.jobplatform.TestData;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobType;
import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import com.edlin.jobplatform.exception.TransientJobException;
import com.edlin.jobplatform.handler.JobHandler;
import com.edlin.jobplatform.handler.JobHandlerFactory;
import com.edlin.jobplatform.queue.JobQueue;
import com.edlin.jobplatform.service.JobStateService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobProcessorTest {

    @Mock JobStateService stateService;
    @Mock JobHandlerFactory handlerFactory;
    @Mock JobHandler handler;
    @Mock JobQueue queue;
    @Mock ScheduledExecutorService retryScheduler;

    private JobProcessor processor;

    @BeforeEach
    void setUp() {
        RetryPolicy retryPolicy = new RetryPolicy(Duration.ofMillis(100), Duration.ofSeconds(1));
        processor = new JobProcessor(stateService, handlerFactory, queue, retryPolicy, retryScheduler, TestData.CLOCK);
    }

    @AfterEach
    void clearInterruptFlag() {
        Thread.interrupted();
    }

    private Job claimed(int maxRetries) {
        Job job = TestData.processingJob("user", maxRetries);
        when(stateService.claim(job.getId())).thenReturn(Optional.of(job));
        when(handlerFactory.getHandler(JobType.DATA_PROCESSING)).thenReturn(handler);
        return job;
    }

    @Test
    void successfulRunCompletesTheJob() throws Exception {
        Job job = claimed(3);
        Map<String, Object> result = Map.of("sum", 6.0);
        when(handler.execute(any())).thenReturn(result);
        when(stateService.complete(job.getId(), result)).thenReturn(true);

        processor.process(job.getId());

        verify(stateService).complete(job.getId(), result);
        verify(stateService, never()).fail(any(), anyString());
        verify(stateService, never()).scheduleRetry(any(), anyString(), any());
    }

    @Test
    void transientFailureWithRetriesLeftSchedulesARetryWithBackoff() throws Exception {
        Job job = claimed(3);
        when(handler.execute(any())).thenThrow(new TransientJobException("mail server down"));
        when(stateService.scheduleRetry(eq(job.getId()), contains("mail server down"), any())).thenReturn(true);

        processor.process(job.getId());

        // attempt 1 failed -> wait base delay (100 ms), then put it back on the queue
        ArgumentCaptor<Runnable> requeue = ArgumentCaptor.forClass(Runnable.class);
        verify(retryScheduler).schedule(requeue.capture(), eq(100L), eq(TimeUnit.MILLISECONDS));
        verify(stateService, never()).fail(any(), anyString());

        requeue.getValue().run();
        verify(queue).enqueue(job.getId(), job.getPriority());
    }

    @Test
    void failureWithNoRetriesLeftFailsTheJob() throws Exception {
        Job job = claimed(0);
        when(handler.execute(any())).thenThrow(new TransientJobException("still down"));
        when(stateService.fail(eq(job.getId()), anyString())).thenReturn(true);

        processor.process(job.getId());

        verify(stateService).fail(eq(job.getId()), contains("still down"));
        verifyNoInteractions(retryScheduler);
    }

    @Test
    void nonRetryableFailureFailsImmediatelyEvenWithRetriesLeft() throws Exception {
        Job job = claimed(5);
        when(handler.execute(any())).thenThrow(new InvalidJobPayloadException("bad numbers"));
        when(stateService.fail(eq(job.getId()), anyString())).thenReturn(true);

        processor.process(job.getId());

        verify(stateService).fail(eq(job.getId()), contains("bad numbers"));
        verify(stateService, never()).scheduleRetry(any(), anyString(), any());
        verifyNoInteractions(retryScheduler);
    }

    @Test
    void interruptedJobIsNotMarkedCompletedOrFailed() throws Exception {
        Job job = claimed(3);
        when(handler.execute(any())).thenThrow(new InterruptedException("cancelled"));

        processor.process(job.getId());

        verify(stateService, never()).complete(any(), any());
        verify(stateService, never()).fail(any(), anyString());
        verify(stateService, never()).scheduleRetry(any(), anyString(), any());
    }

    @Test
    void jobThatCannotBeClaimedIsSkipped() {
        UUID id = UUID.randomUUID();
        when(stateService.claim(id)).thenReturn(Optional.empty());

        processor.process(id);

        verifyNoInteractions(handlerFactory, retryScheduler, queue);
    }
}

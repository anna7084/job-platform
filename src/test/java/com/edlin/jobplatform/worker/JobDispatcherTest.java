package com.edlin.jobplatform.worker;

import com.edlin.jobplatform.config.JobProperties;
import com.edlin.jobplatform.queue.InMemoryJobQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Uses real threads: proves jobs really run in parallel, bounded by the pool size. */
class JobDispatcherTest {

    private static final int WORKERS = 3;

    private final InMemoryJobQueue queue = new InMemoryJobQueue();
    private final JobProcessor processor = mock(JobProcessor.class);
    private ExecutorService pool;
    private JobDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        pool = Executors.newFixedThreadPool(WORKERS);
        JobProperties properties = new JobProperties(WORKERS, 3, Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ofSeconds(5));
        dispatcher = new JobDispatcher(queue, processor, pool, properties);
    }

    @AfterEach
    void tearDown() {
        dispatcher.stop();
    }

    @Test
    void runsJobsConcurrentlyButNeverMoreThanThePoolSize() {
        AtomicInteger current = new AtomicInteger();
        AtomicInteger maxSeen = new AtomicInteger();
        doAnswer(inv -> {
            int now = current.incrementAndGet();
            maxSeen.accumulateAndGet(now, Math::max);
            Thread.sleep(200);
            current.decrementAndGet();
            return null;
        }).when(processor).process(any());

        for (int i = 0; i < 9; i++) {
            queue.enqueue(UUID.randomUUID(), 5);
        }
        dispatcher.start();

        verify(processor, timeout(5_000).times(9)).process(any());
        assertThat(maxSeen.get()).isEqualTo(WORKERS);
    }

    @Test
    void cancellingARunningJobInterruptsItsThread() throws InterruptedException {
        UUID jobId = UUID.randomUUID();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        doAnswer(inv -> {
            started.countDown();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
            return null;
        }).when(processor).process(jobId);

        dispatcher.start();
        queue.enqueue(jobId, 5);
        assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(dispatcher.activeWorkers()).isEqualTo(1);

        assertThat(dispatcher.interruptIfRunning(jobId)).isTrue();
        assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
        await().atMost(Duration.ofSeconds(3)).until(() -> dispatcher.activeWorkers() == 0);
        assertThat(dispatcher.interruptIfRunning(jobId)).as("finished jobs cannot be interrupted").isFalse();
    }

    @Test
    void freedWorkersPickUpNewJobs() {
        dispatcher.start();
        for (int i = 0; i < 20; i++) {
            queue.enqueue(UUID.randomUUID(), (i % 10) + 1);
        }
        verify(processor, timeout(5_000).times(20)).process(any());
        await().atMost(Duration.ofSeconds(3)).until(() -> dispatcher.activeWorkers() == 0 && queue.size() == 0);
    }
}

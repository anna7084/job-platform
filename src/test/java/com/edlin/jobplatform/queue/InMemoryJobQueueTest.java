package com.edlin.jobplatform.queue;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryJobQueueTest {

    private final InMemoryJobQueue queue = new InMemoryJobQueue();

    @Test
    void higherPriorityComesOutFirst() throws InterruptedException {
        UUID low = UUID.randomUUID();
        UUID high = UUID.randomUUID();
        UUID medium = UUID.randomUUID();
        queue.enqueue(low, 1);
        queue.enqueue(high, 10);
        queue.enqueue(medium, 5);

        assertThat(queue.take().jobId()).isEqualTo(high);
        assertThat(queue.take().jobId()).isEqualTo(medium);
        assertThat(queue.take().jobId()).isEqualTo(low);
    }

    @Test
    void samePriorityIsFifo() throws InterruptedException {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            queue.enqueue(id, 5);
        }
        for (UUID expected : ids) {
            assertThat(queue.take().jobId()).isEqualTo(expected);
        }
    }

    @Test
    void removeTakesAWaitingJobOut() {
        UUID keep = UUID.randomUUID();
        UUID cancel = UUID.randomUUID();
        queue.enqueue(keep, 5);
        queue.enqueue(cancel, 5);

        assertThat(queue.remove(cancel)).isTrue();
        assertThat(queue.remove(cancel)).isFalse();
        assertThat(queue.size()).isEqualTo(1);
    }

    @Test
    void takeBlocksUntilAJobArrives() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch taken = new CountDownLatch(1);
        executor.submit(() -> {
            queue.take();
            taken.countDown();
            return null;
        });

        assertThat(taken.await(200, TimeUnit.MILLISECONDS)).as("nothing to take yet").isFalse();
        queue.enqueue(UUID.randomUUID(), 5);
        assertThat(taken.await(2, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();
    }

    @Test
    void isSafeUnderConcurrentProducers() throws Exception {
        ExecutorService producers = Executors.newFixedThreadPool(8);
        int perThread = 500;
        CountDownLatch done = new CountDownLatch(8);
        for (int t = 0; t < 8; t++) {
            producers.submit(() -> {
                for (int i = 0; i < perThread; i++) {
                    queue.enqueue(UUID.randomUUID(), (i % 10) + 1);
                }
                done.countDown();
            });
        }
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        producers.shutdown();

        assertThat(queue.size()).isEqualTo(8 * perThread);
        int previousPriority = Integer.MAX_VALUE;
        while (queue.size() > 0) {
            int p = queue.take().priority();
            assertThat(p).isLessThanOrEqualTo(previousPriority);
            previousPriority = p;
        }
    }
}

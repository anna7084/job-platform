package com.edlin.jobplatform.queue;

import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe priority queue backed by {@link PriorityBlockingQueue} (a binary heap):
 * enqueue and take are O(log n). take() blocks the dispatcher thread while the queue is
 * empty, so there is no busy polling.
 */
@Component
public class InMemoryJobQueue implements JobQueue {

    private final PriorityBlockingQueue<QueuedJob> queue = new PriorityBlockingQueue<>(64, QueuedJob.ORDER);
    private final AtomicLong sequence = new AtomicLong();

    @Override
    public void enqueue(UUID jobId, int priority) {
        queue.put(new QueuedJob(jobId, priority, sequence.incrementAndGet()));
    }

    @Override
    public QueuedJob take() throws InterruptedException {
        return queue.take();
    }

    @Override
    public boolean remove(UUID jobId) {
        // O(n), acceptable: cancelling is rare compared with enqueue/take
        return queue.removeIf(q -> q.jobId().equals(jobId));
    }

    @Override
    public int size() {
        return queue.size();
    }
}

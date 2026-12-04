package com.edlin.jobplatform.queue;

import java.util.UUID;

/**
 * Where submitted jobs wait for a free worker.
 * <p>The rest of the system only talks to this interface, so the in-memory implementation
 * can be swapped for a Redis- or RabbitMQ-backed one (to share work between several
 * instances) without touching the service or the workers.
 */
public interface JobQueue {

    void enqueue(UUID jobId, int priority);

    /** Blocks until a job is available, then removes and returns the highest-priority one. */
    QueuedJob take() throws InterruptedException;

    /** Removes a waiting job (used when it is cancelled). Returns true if it was in the queue. */
    boolean remove(UUID jobId);

    int size();
}

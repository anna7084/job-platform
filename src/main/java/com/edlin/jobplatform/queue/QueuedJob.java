package com.edlin.jobplatform.queue;

import java.util.Comparator;
import java.util.UUID;

/**
 * An entry in the job queue. {@code sequence} is a ticket number given out at enqueue
 * time; it makes jobs with equal priority come out in FIFO order (a PriorityQueue on
 * its own does not guarantee that).
 */
public record QueuedJob(UUID jobId, int priority, long sequence) {

    /** Higher priority first; for equal priority, whoever was enqueued first. */
    public static final Comparator<QueuedJob> ORDER =
            Comparator.comparingInt(QueuedJob::priority).reversed()
                    .thenComparingLong(QueuedJob::sequence);
}

package com.edlin.jobplatform.worker;

import com.edlin.jobplatform.config.ExecutorConfig;
import com.edlin.jobplatform.config.JobProperties;
import com.edlin.jobplatform.queue.JobQueue;
import com.edlin.jobplatform.queue.QueuedJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Moves jobs from the queue to the worker pool.
 *
 * <p>One dedicated thread loops: wait for a free worker (Semaphore) → take the
 * highest-priority job (blocks while the queue is empty) → submit it to the
 * {@link ExecutorService}. Waiting for a free worker <em>before</em> taking from the queue
 * means a job that arrives later with a higher priority still overtakes waiting ones.
 *
 * <p>Running jobs are tracked in a ConcurrentHashMap (job id → worker thread) so they can be
 * interrupted on cancel.
 * Implements {@link SmartLifecycle} so Spring starts it after the context is ready and
 * stops it gracefully (letting running jobs finish) on shutdown.
 */
@Component
public class JobDispatcher implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(JobDispatcher.class);

    private final JobQueue queue;
    private final JobProcessor processor;
    private final ExecutorService workerPool;
    private final JobProperties properties;
    private final Semaphore freeWorkers;
    private final Map<UUID, RunningJob> running = new ConcurrentHashMap<>();

    private volatile boolean active;
    private Thread dispatcherThread;

    public JobDispatcher(JobQueue queue,
                         JobProcessor processor,
                         @Qualifier(ExecutorConfig.WORKER_POOL) ExecutorService workerPool,
                         JobProperties properties) {
        this.queue = queue;
        this.processor = processor;
        this.workerPool = workerPool;
        this.properties = properties;
        this.freeWorkers = new Semaphore(properties.workerThreads());
    }

    @Override
    public synchronized void start() {
        if (active) {
            return;
        }
        active = true;
        dispatcherThread = new Thread(this::dispatchLoop, "job-dispatcher");
        dispatcherThread.start();
        log.info("Job dispatcher started with {} worker threads", properties.workerThreads());
    }

    private void dispatchLoop() {
        while (active) {
            boolean permitHeld = false;
            QueuedJob next = null;
            try {
                freeWorkers.acquire();           // 1. wait until a worker is free
                permitHeld = true;
                next = queue.take();             // 2. wait for a job (highest priority first)
                submit(next);                    // 3. hand it to the pool; the task releases the permit
                permitHeld = false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;                           // stop() interrupts this thread
            } catch (RejectedExecutionException e) {
                if (next != null) {
                    queue.enqueue(next.jobId(), next.priority()); // pool is shutting down; recovered on restart
                }
                break;
            } catch (RuntimeException e) {
                log.error("Dispatcher error; continuing", e);
            } finally {
                if (permitHeld) {
                    freeWorkers.release();
                }
            }
        }
        log.info("Job dispatcher loop exited");
    }

    private void submit(QueuedJob queued) {
        UUID jobId = queued.jobId();
        RunningJob runningJob = new RunningJob();
        // registered BEFORE the task can start, so a cancel never misses it
        running.put(jobId, runningJob);
        try {
            workerPool.execute(() -> {
                runningJob.attach(Thread.currentThread());
                try {
                    processor.process(jobId);
                } catch (RuntimeException e) {
                    log.error("Unexpected error while processing job {}", jobId, e);
                } finally {
                    runningJob.detach();
                    running.remove(jobId);
                    freeWorkers.release();
                }
            });
        } catch (RejectedExecutionException e) {
            running.remove(jobId);
            throw e;
        }
    }

    /**
     * Interrupts the worker thread running this job, if any. Returns false when no thread
     * is running it (it already finished, or has not started – then the worker's claim sees
     * the CANCELLED status and skips it).
     */
    public boolean interruptIfRunning(UUID jobId) {
        RunningJob runningJob = running.get(jobId);
        return runningJob != null && runningJob.interrupt();
    }

    /**
     * Links a job to the pool thread running it. The lock guarantees we never interrupt a
     * thread after it has moved on to a different job.
     */
    private static final class RunningJob {
        private Thread thread;

        synchronized void attach(Thread t) {
            this.thread = t;
        }

        synchronized void detach() {
            this.thread = null;
            Thread.interrupted(); // clear a late interrupt so it can't leak into the next job on this thread
        }

        synchronized boolean interrupt() {
            if (thread == null) {
                return false;
            }
            thread.interrupt();
            return true;
        }
    }

    public int activeWorkers() {
        return running.size();
    }

    public int workerThreads() {
        return properties.workerThreads();
    }

    @Override
    public void stop() {
        synchronized (this) {
            if (!active) {
                return;
            }
            active = false;
            dispatcherThread.interrupt();
        }
        log.info("Stopping dispatcher; waiting up to {} for {} running job(s)",
                properties.shutdownTimeout(), running.size());
        workerPool.shutdown();
        try {
            if (!workerPool.awaitTermination(properties.shutdownTimeout().toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("Jobs still running after timeout; interrupting them. They will be re-queued on next start.");
                workerPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            workerPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return active;
    }
}

package com.edlin.jobplatform.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The thread pools. Declared explicitly (rather than Executors.newFixedThreadPool)
 * so that the threads have readable names in logs: job-worker-1, job-worker-2 ...
 */
@Configuration
public class ExecutorConfig {

    public static final String WORKER_POOL = "jobWorkerPool";
    public static final String RETRY_SCHEDULER = "jobRetryScheduler";

    /**
     * Fixed-size worker pool. The dispatcher only hands it a job when a worker is free
     * (see JobDispatcher), so its internal queue stays empty and our own priority queue
     * decides the order.
     */
    @Bean(name = WORKER_POOL, destroyMethod = "shutdown")
    public ExecutorService jobWorkerPool(JobProperties properties) {
        int threads = properties.workerThreads();
        return new ThreadPoolExecutor(
                threads, threads,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                namedThreads("job-worker-"));
    }

    /** Single thread that puts failed jobs back on the queue after their backoff delay. */
    @Bean(name = RETRY_SCHEDULER, destroyMethod = "shutdownNow")
    public ScheduledExecutorService jobRetryScheduler() {
        return new ScheduledThreadPoolExecutor(1, namedThreads("job-retry-"));
    }

    private static ThreadFactory namedThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread t = new Thread(runnable, prefix + counter.getAndIncrement());
            t.setDaemon(false);
            return t;
        };
    }
}

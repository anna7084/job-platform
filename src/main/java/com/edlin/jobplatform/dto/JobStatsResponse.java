package com.edlin.jobplatform.dto;

import com.edlin.jobplatform.domain.JobStatus;

import java.util.Map;

public record JobStatsResponse(
        Map<JobStatus, Long> jobsByStatus,
        Double averageExecutionTimeMs,
        int queuedJobs,
        int activeWorkers,
        int workerThreads
) {
}

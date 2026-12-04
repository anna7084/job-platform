package com.edlin.jobplatform.dto;

import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.domain.JobType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record JobResponse(
        UUID id,
        JobType type,
        JobStatus status,
        int priority,
        Map<String, Object> payload,
        int attempts,
        int maxRetries,
        String errorMessage,
        String submittedBy,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt,
        Instant nextRunAt,
        Long executionTimeMs
) {
    public static JobResponse from(Job job) {
        return new JobResponse(job.getId(), job.getType(), job.getStatus(), job.getPriority(),
                job.getPayload(), job.getAttempts(), job.getMaxRetries(), job.getErrorMessage(),
                job.getSubmittedBy(), job.getCreatedAt(), job.getStartedAt(), job.getCompletedAt(),
                job.getNextRunAt(), job.getExecutionTimeMs());
    }
}

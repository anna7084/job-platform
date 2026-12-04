package com.edlin.jobplatform.dto;

import com.edlin.jobplatform.domain.ExecutionOutcome;
import com.edlin.jobplatform.domain.JobExecution;

import java.time.Instant;

public record JobExecutionResponse(
        int attempt,
        ExecutionOutcome outcome,
        Instant startedAt,
        Instant finishedAt,
        long durationMs,
        String errorMessage,
        String workerThread
) {
    public static JobExecutionResponse from(JobExecution e) {
        return new JobExecutionResponse(e.getAttempt(), e.getOutcome(), e.getStartedAt(), e.getFinishedAt(),
                e.getDurationMs(), e.getErrorMessage(), e.getWorkerThread());
    }
}

package com.edlin.jobplatform.dto;

import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;

import java.util.Map;
import java.util.UUID;

public record JobResultResponse(UUID jobId, JobStatus status, Map<String, Object> result, String errorMessage) {

    public static JobResultResponse from(Job job) {
        return new JobResultResponse(job.getId(), job.getStatus(), job.getResult(), job.getErrorMessage());
    }
}

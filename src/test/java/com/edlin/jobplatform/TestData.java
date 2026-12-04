package com.edlin.jobplatform;

import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobType;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/** Small helpers shared by unit tests. */
public final class TestData {

    public static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private TestData() {
    }

    public static Job pendingJob(String owner, int maxRetries) {
        return Job.create(JobType.DATA_PROCESSING, Map.of("numbers", List.of(1, 2, 3)), 5, maxRetries, owner, NOW);
    }

    public static Job processingJob(String owner, int maxRetries) {
        Job job = pendingJob(owner, maxRetries);
        job.markProcessing(NOW);
        return job;
    }
}

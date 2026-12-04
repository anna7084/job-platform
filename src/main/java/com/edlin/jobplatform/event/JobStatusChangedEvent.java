package com.edlin.jobplatform.event;

import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.domain.JobType;

import java.time.Instant;
import java.util.UUID;

/**
 * Published every time a job changes status (Observer pattern via Spring's event bus).
 * The code that changes the status does not know or care who is listening – today a
 * logger, tomorrow a webhook/e-mail notifier or a metrics counter.
 */
public record JobStatusChangedEvent(
        UUID jobId,
        JobType type,
        JobStatus from,
        JobStatus to,
        int attempt,
        String submittedBy,
        Instant occurredAt) {
}

package com.edlin.jobplatform.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Observer that writes an audit line per status change.
 * {@link TransactionalEventListener} runs only AFTER the database transaction commits,
 * so we never log a change that was rolled back.
 */
@Component
public class JobEventLogger {

    private static final Logger log = LoggerFactory.getLogger(JobEventLogger.class);

    @TransactionalEventListener(fallbackExecution = true)
    public void onStatusChanged(JobStatusChangedEvent event) {
        log.info("AUDIT job={} type={} {} -> {} attempt={} user={}",
                event.jobId(), event.type(), event.from(), event.to(), event.attempt(), event.submittedBy());
    }
}

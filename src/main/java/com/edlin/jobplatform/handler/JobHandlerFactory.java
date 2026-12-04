package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.domain.JobType;
import com.edlin.jobplatform.exception.NonRetryableJobException;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Factory pattern: returns the right {@link JobHandler} for a {@link JobType}.
 * Spring injects every JobHandler bean; we index them in an EnumMap (O(1) lookup)
 * and fail fast at startup if two handlers claim the same type.
 */
@Component
public class JobHandlerFactory {

    private final Map<JobType, JobHandler> handlers;

    public JobHandlerFactory(List<JobHandler> handlerList) {
        Map<JobType, JobHandler> map = new EnumMap<>(JobType.class);
        for (JobHandler handler : handlerList) {
            JobHandler previous = map.put(handler.type(), handler);
            if (previous != null) {
                throw new IllegalStateException("Two handlers registered for " + handler.type() + ": "
                        + previous.getClass().getSimpleName() + " and " + handler.getClass().getSimpleName());
            }
        }
        this.handlers = Collections.unmodifiableMap(map);
    }

    public JobHandler getHandler(JobType type) {
        JobHandler handler = handlers.get(type);
        if (handler == null) {
            throw new NonRetryableJobException("No handler registered for job type " + type);
        }
        return handler;
    }

    public Set<JobType> supportedTypes() {
        return handlers.keySet();
    }
}

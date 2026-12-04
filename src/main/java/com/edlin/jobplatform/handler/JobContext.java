package com.edlin.jobplatform.handler;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** What a handler is given to run one attempt of a job. The payload is a read-only copy. */
public record JobContext(UUID jobId, Map<String, Object> payload, int attempt) {

    public JobContext {
        // HashMap (not Map.copyOf) because JSON payloads may contain null values
        payload = payload == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(payload));
    }
}

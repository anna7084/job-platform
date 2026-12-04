package com.edlin.jobplatform.worker;

import com.edlin.jobplatform.config.JobProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Exponential backoff: wait base, 2×base, 4×base ... capped at max.
 * With base=2s: retry 1 after 2s, retry 2 after 4s, retry 3 after 8s.
 * Backing off gives a struggling downstream service time to recover instead of
 * hammering it.
 */
@Component
public class RetryPolicy {

    private final Duration baseDelay;
    private final Duration maxDelay;

    @Autowired
    public RetryPolicy(JobProperties properties) {
        this(properties.retryBaseDelay(), properties.retryMaxDelay());
    }

    public RetryPolicy(Duration baseDelay, Duration maxDelay) {
        this.baseDelay = baseDelay;
        this.maxDelay = maxDelay;
    }

    /**
     * @param failedAttempt the attempt that just failed (1 for the first run)
     */
    public Duration delayBeforeNextAttempt(int failedAttempt) {
        int exponent = Math.max(0, Math.min(failedAttempt - 1, 20)); // cap exponent to avoid overflow
        long millis = baseDelay.toMillis() * (1L << exponent);
        return millis >= maxDelay.toMillis() ? maxDelay : Duration.ofMillis(millis);
    }
}

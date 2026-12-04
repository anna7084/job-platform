package com.edlin.jobplatform.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** Settings under {@code jobs.*} in application.yml. */
@Validated
@ConfigurationProperties(prefix = "jobs")
public record JobProperties(
        @DefaultValue("4") @Min(1) @Max(64) int workerThreads,
        @DefaultValue("3") @Min(0) @Max(10) int defaultMaxRetries,
        @DefaultValue("2s") @NotNull Duration retryBaseDelay,
        @DefaultValue("60s") @NotNull Duration retryMaxDelay,
        @DefaultValue("30s") @NotNull Duration shutdownTimeout
) {
}

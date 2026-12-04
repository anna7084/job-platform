package com.edlin.jobplatform.dto;

import com.edlin.jobplatform.domain.JobType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

@Schema(description = "A job to run in the background")
public record SubmitJobRequest(
        @Schema(example = "DATA_PROCESSING")
        @NotNull(message = "type is required")
        JobType type,

        @Schema(description = "Input for the job; fields depend on the type",
                example = "{\"numbers\": [4, 8, 15, 16, 23, 42]}")
        Map<String, Object> payload,

        @Schema(description = "1 (lowest) to 10 (highest). Default 5", example = "5")
        @Min(value = 1, message = "priority must be between 1 and 10")
        @Max(value = 10, message = "priority must be between 1 and 10")
        Integer priority,

        @Schema(description = "How many times to retry after a failure (0-10). Default 3", example = "3")
        @Min(value = 0, message = "maxRetries must be between 0 and 10")
        @Max(value = 10, message = "maxRetries must be between 0 and 10")
        Integer maxRetries
) {
}

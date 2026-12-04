package com.edlin.jobplatform.api;

import com.edlin.jobplatform.dto.JobStatsResponse;
import com.edlin.jobplatform.service.JobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ADMIN-only endpoints (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin", description = "Platform statistics (ADMIN role)")
public class AdminController {

    private final JobService jobService;

    public AdminController(JobService jobService) {
        this.jobService = jobService;
    }

    @GetMapping("/stats")
    @Operation(summary = "Job counts by status, average run time, queue size and busy workers")
    public JobStatsResponse stats() {
        return jobService.stats();
    }
}

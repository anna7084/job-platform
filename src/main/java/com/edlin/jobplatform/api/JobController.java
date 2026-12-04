package com.edlin.jobplatform.api;

import com.edlin.jobplatform.config.SecurityConfig;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.dto.JobExecutionResponse;
import com.edlin.jobplatform.dto.JobResponse;
import com.edlin.jobplatform.dto.JobResultResponse;
import com.edlin.jobplatform.dto.PageResponse;
import com.edlin.jobplatform.dto.SubmitJobRequest;
import com.edlin.jobplatform.service.JobService;
import com.edlin.jobplatform.service.Requester;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
@Validated
@Tag(name = "Jobs", description = "Submit and track background jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @PostMapping
    @Operation(summary = "Submit a job", description = "Saves the job as PENDING and queues it. Returns 201 with a Location header.")
    public ResponseEntity<JobResponse> submit(@Valid @RequestBody SubmitJobRequest request, Authentication auth) {
        Job job = jobService.submit(request, requester(auth));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(job.getId()).toUri();
        return ResponseEntity.created(location).body(JobResponse.from(job));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a job's status and details")
    public JobResponse get(@PathVariable UUID id, Authentication auth) {
        return JobResponse.from(jobService.getJob(id, requester(auth)));
    }

    @GetMapping
    @Operation(summary = "List jobs (yours, or all for admins), newest first")
    public PageResponse<JobResponse> list(@RequestParam(required = false) JobStatus status,
                                          @RequestParam(defaultValue = "0") @Min(0) int page,
                                          @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                          Authentication auth) {
        return PageResponse.from(jobService.listJobs(status, page, size, requester(auth)), JobResponse::from);
    }

    @GetMapping("/{id}/result")
    @Operation(summary = "Get a job's result",
            description = "200 when the job has finished (COMPLETED, FAILED or CANCELLED); 202 while it is still PENDING or PROCESSING.")
    public ResponseEntity<JobResultResponse> result(@PathVariable UUID id, Authentication auth) {
        Job job = jobService.getJob(id, requester(auth));
        HttpStatus status = job.getStatus().isTerminal() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(JobResultResponse.from(job));
    }

    @GetMapping("/{id}/executions")
    @Operation(summary = "Execution history: one entry per attempt")
    public List<JobExecutionResponse> executions(@PathVariable UUID id, Authentication auth) {
        return jobService.getExecutions(id, requester(auth)).stream().map(JobExecutionResponse::from).toList();
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a job", description = "Removes a PENDING job from the queue or interrupts a PROCESSING one. 409 if already finished.")
    public JobResponse cancel(@PathVariable UUID id, Authentication auth) {
        return JobResponse.from(jobService.cancel(id, requester(auth)));
    }

    static Requester requester(Authentication auth) {
        boolean admin = auth.getAuthorities().stream()
                .anyMatch(a -> ("ROLE_" + SecurityConfig.ROLE_ADMIN).equals(a.getAuthority()));
        return new Requester(auth.getName(), admin);
    }
}

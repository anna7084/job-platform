package com.edlin.jobplatform.api;

import com.edlin.jobplatform.TestData;
import com.edlin.jobplatform.config.SecurityConfig;
import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import com.edlin.jobplatform.dto.JobStatsResponse;
import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import com.edlin.jobplatform.exception.InvalidJobStateException;
import com.edlin.jobplatform.exception.JobNotFoundException;
import com.edlin.jobplatform.service.JobService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web layer only: HTTP mapping, validation, error format and security rules. JobService is mocked. */
@WebMvcTest(controllers = {JobController.class, AdminController.class})
@Import(SecurityConfig.class)
class JobControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean JobService jobService;

    // ---------- security ----------

    @Test
    void requestsWithoutCredentialsAreRejected() throws Exception {
        mvc.perform(get("/api/v1/jobs/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mvc.perform(get("/api/v1/jobs").with(httpBasic("user", "wrong")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void usersCannotReachAdminEndpoints() throws Exception {
        mvc.perform(get("/api/v1/admin/stats")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"USER", "ADMIN"})
    void adminsCanReadStats() throws Exception {
        when(jobService.stats()).thenReturn(new JobStatsResponse(Map.of(JobStatus.COMPLETED, 3L), 50.0, 0, 0, 4));

        mvc.perform(get("/api/v1/admin/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobsByStatus.COMPLETED").value(3))
                .andExpect(jsonPath("$.workerThreads").value(4));
    }

    // ---------- submit ----------

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void submitReturns201WithLocation() throws Exception {
        Job job = TestData.pendingJob("user", 3);
        when(jobService.submit(any(), any())).thenReturn(job);

        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"DATA_PROCESSING\",\"payload\":{\"numbers\":[1,2,3]}}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/jobs/" + job.getId()))
                .andExpect(jsonPath("$.id").value(job.getId().toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void submitWithoutTypeIs400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payload\":{},\"priority\":11}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors.type").value("type is required"))
                .andExpect(jsonPath("$.errors.priority").exists());
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void unknownJobTypeIs400() throws Exception {
        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"MINE_BITCOIN\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void invalidPayloadIs400() throws Exception {
        when(jobService.submit(any(), any())).thenThrow(new InvalidJobPayloadException("'numbers' is required"));

        mvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"DATA_PROCESSING\",\"payload\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("'numbers' is required"));
    }

    // ---------- read / cancel ----------

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void unknownJobIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(jobService.getJob(eq(id), any())).thenThrow(new JobNotFoundException(id));

        mvc.perform(get("/api/v1/jobs/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Job not found"));
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void malformedIdIs400() throws Exception {
        mvc.perform(get("/api/v1/jobs/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void resultOfUnfinishedJobIs202() throws Exception {
        Job job = TestData.processingJob("user", 3);
        when(jobService.getJob(eq(job.getId()), any())).thenReturn(job);

        mvc.perform(get("/api/v1/jobs/{id}/result", job.getId()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void resultOfCompletedJobIs200() throws Exception {
        Job job = TestData.processingJob("user", 3);
        job.markCompleted(Map.of("sum", 6), TestData.NOW);
        when(jobService.getJob(eq(job.getId()), any())).thenReturn(job);

        mvc.perform(get("/api/v1/jobs/{id}/result", job.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.sum").value(6));
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void cancellingAFinishedJobIs409() throws Exception {
        UUID id = UUID.randomUUID();
        when(jobService.cancel(eq(id), any())).thenThrow(new InvalidJobStateException("already COMPLETED"));

        mvc.perform(post("/api/v1/jobs/{id}/cancel", id))
                .andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void pageSizeAbove100IsRejected() throws Exception {
        mvc.perform(get("/api/v1/jobs").param("size", "500"))
                .andExpect(status().isBadRequest());
    }
}

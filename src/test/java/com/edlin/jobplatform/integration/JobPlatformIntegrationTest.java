package com.edlin.jobplatform.integration;

import com.edlin.jobplatform.repository.JobExecutionRepository;
import com.edlin.jobplatform.repository.JobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * End-to-end: real HTTP, real PostgreSQL, real worker threads.
 * Needs PostgreSQL on localhost:5432 (db/user/password: jobplatform/jobs/jobs), e.g.
 * {@code docker compose up -d postgres}. Run with: {@code mvn verify -Pintegration}
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"jobs.retry-base-delay=100ms", "jobs.retry-max-delay=500ms"})
@SuppressWarnings({"rawtypes", "unchecked"})
class JobPlatformIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Autowired TestRestTemplate rest;
    @Autowired JobRepository jobRepository;
    @Autowired JobExecutionRepository executionRepository;

    private TestRestTemplate user;
    private TestRestTemplate admin;

    @BeforeEach
    void setUp() {
        executionRepository.deleteAllInBatch();
        jobRepository.deleteAllInBatch();
        user = rest.withBasicAuth("user", "user123");
        admin = rest.withBasicAuth("admin", "admin123");
    }

    @Test
    void submittedJobIsProcessedAndResultCanBeFetched() {
        String id = submit(user, Map.of("type", "DATA_PROCESSING",
                "payload", Map.of("numbers", List.of(1, 2, 3, 4))));

        awaitStatus(user, id, "COMPLETED");

        ResponseEntity<Map> result = user.getForEntity("/api/v1/jobs/" + id + "/result", Map.class);
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map body = (Map) result.getBody().get("result");
        assertThat(((Number) body.get("sum")).doubleValue()).isEqualTo(10.0);

        Map job = user.getForObject("/api/v1/jobs/" + id, Map.class);
        assertThat(job.get("executionTimeMs")).isNotNull();
    }

    @Test
    void transientFailuresAreRetriedUntilSuccess() {
        String id = submit(user, Map.of("type", "EMAIL_NOTIFICATION", "maxRetries", 3,
                "payload", Map.of("to", "a@b.com", "subject", "Hi", "failUntilAttempt", 3)));

        Map job = awaitStatus(user, id, "COMPLETED");
        assertThat(job.get("attempts")).isEqualTo(3);

        List<Map> executions = user.getForObject("/api/v1/jobs/" + id + "/executions", List.class);
        assertThat(executions).extracting(e -> e.get("outcome"))
                .containsExactly("RETRY_SCHEDULED", "RETRY_SCHEDULED", "COMPLETED");
    }

    @Test
    void jobFailsWhenRetriesAreExhausted() {
        String id = submit(user, Map.of("type", "EMAIL_NOTIFICATION", "maxRetries", 1,
                "payload", Map.of("to", "a@b.com", "subject", "Hi", "failUntilAttempt", 10)));

        Map job = awaitStatus(user, id, "FAILED");
        assertThat(job.get("attempts")).isEqualTo(2);
        assertThat((String) job.get("errorMessage")).contains("Mail server unavailable");
    }

    @Test
    void runningJobCanBeCancelled() {
        String id = submit(user, Map.of("type", "REPORT_GENERATION",
                "payload", Map.of("reportName", "Huge", "rows", 100000)));
        awaitStatus(user, id, "PROCESSING");

        ResponseEntity<Map> cancel = user.postForEntity("/api/v1/jobs/" + id + "/cancel", null, Map.class);
        assertThat(cancel.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancel.getBody().get("status")).isEqualTo("CANCELLED");

        // cancelling again is a conflict
        ResponseEntity<Map> again = user.postForEntity("/api/v1/jobs/" + id + "/cancel", null, Map.class);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void usersOnlySeeTheirOwnJobs() {
        String adminJob = submit(admin, Map.of("type", "DATA_PROCESSING", "payload", Map.of("numbers", List.of(1))));

        assertThat(user.getForEntity("/api/v1/jobs/" + adminJob, Map.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(admin.getForEntity("/api/v1/jobs/" + adminJob, Map.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(user.getForEntity("/api/v1/admin/stats", Map.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(admin.getForEntity("/api/v1/admin/stats", Map.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void invalidPayloadIsRejectedUpFront() {
        ResponseEntity<Map> response = user.postForEntity("/api/v1/jobs",
                Map.of("type", "DATA_PROCESSING", "payload", Map.of("numbers", List.of())), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(jobRepository.count()).isZero();
    }

    // ---------- helpers ----------

    private String submit(TestRestTemplate client, Map<String, Object> body) {
        ResponseEntity<Map> response = client.postForEntity("/api/v1/jobs", body, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return (String) response.getBody().get("id");
    }

    private Map awaitStatus(TestRestTemplate client, String id, String expected) {
        await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(100)).until(() ->
                expected.equals(client.getForObject("/api/v1/jobs/" + id, Map.class).get("status")));
        return client.getForObject("/api/v1/jobs/" + id, Map.class);
    }
}

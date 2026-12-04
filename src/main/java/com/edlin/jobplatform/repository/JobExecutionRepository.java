package com.edlin.jobplatform.repository;

import com.edlin.jobplatform.domain.JobExecution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JobExecutionRepository extends JpaRepository<JobExecution, Long> {

    List<JobExecution> findByJobIdOrderByAttemptAsc(UUID jobId);
}

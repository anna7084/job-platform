package com.edlin.jobplatform.repository;

import com.edlin.jobplatform.domain.Job;
import com.edlin.jobplatform.domain.JobStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID> {

    /**
     * SELECT ... FOR UPDATE. Every status change goes through this, so a worker
     * finishing a job and a user cancelling it can never overwrite each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.id = :id")
    Optional<Job> findByIdForUpdate(@Param("id") UUID id);

    Page<Job> findBySubmittedBy(String submittedBy, Pageable pageable);

    Page<Job> findByStatus(JobStatus status, Pageable pageable);

    Page<Job> findBySubmittedByAndStatus(String submittedBy, JobStatus status, Pageable pageable);

    List<Job> findByStatusOrderByPriorityDescCreatedAtAsc(JobStatus status);

    @Query("select j.status as status, count(j) as total from Job j group by j.status")
    List<StatusCount> countByStatus();

    @Query("select avg(j.executionTimeMs) from Job j where j.status = :status")
    Double averageExecutionTimeMs(@Param("status") JobStatus status);

    /** Projection for the GROUP BY query above. */
    interface StatusCount {
        JobStatus getStatus();
        long getTotal();
    }
}

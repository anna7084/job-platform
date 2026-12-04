-- Jobs submitted by users. One row per job; its status moves through
-- PENDING -> PROCESSING -> COMPLETED | FAILED (or CANCELLED).
CREATE TABLE jobs (
    id                UUID         PRIMARY KEY,
    type              VARCHAR(50)  NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    priority          INT          NOT NULL DEFAULT 5,
    payload           JSONB        NOT NULL DEFAULT '{}'::jsonb,
    result            JSONB,
    error_message     TEXT,
    attempts          INT          NOT NULL DEFAULT 0,
    max_retries       INT          NOT NULL DEFAULT 3,
    submitted_by      VARCHAR(100) NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL,
    started_at        TIMESTAMPTZ,
    completed_at      TIMESTAMPTZ,
    next_run_at       TIMESTAMPTZ,
    execution_time_ms BIGINT,
    CONSTRAINT chk_jobs_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    CONSTRAINT chk_jobs_priority    CHECK (priority BETWEEN 1 AND 10),
    CONSTRAINT chk_jobs_attempts    CHECK (attempts >= 0),
    CONSTRAINT chk_jobs_max_retries CHECK (max_retries BETWEEN 0 AND 10)
);

-- Used by recovery on startup ("give me all PENDING jobs, highest priority first")
CREATE INDEX idx_jobs_status_priority ON jobs (status, priority DESC, created_at);
-- Used by "list my jobs, newest first"
CREATE INDEX idx_jobs_submitted_by_created ON jobs (submitted_by, created_at DESC);

-- Execution history: one row per attempt, so retries are visible.
CREATE TABLE job_executions (
    id             BIGSERIAL    PRIMARY KEY,
    job_id         UUID         NOT NULL REFERENCES jobs (id) ON DELETE CASCADE,
    attempt        INT          NOT NULL,
    outcome        VARCHAR(20)  NOT NULL,
    started_at     TIMESTAMPTZ  NOT NULL,
    finished_at    TIMESTAMPTZ  NOT NULL,
    duration_ms    BIGINT       NOT NULL,
    error_message  TEXT,
    worker_thread  VARCHAR(100),
    CONSTRAINT chk_exec_outcome CHECK (outcome IN ('COMPLETED', 'FAILED', 'RETRY_SCHEDULED', 'CANCELLED'))
);

CREATE INDEX idx_job_executions_job_id ON job_executions (job_id, attempt);

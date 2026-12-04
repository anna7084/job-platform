# Job Processing Platform

A small version of the background-job systems companies use to run thousands of tasks
(report generation, e-mails, data crunching) outside the web request.

Users submit a job over a REST API, it is stored in PostgreSQL and placed on a priority
queue, a pool of worker threads runs it, and the user polls for the status and result:

```
PENDING ──▶ PROCESSING ──▶ COMPLETED
   ▲             │
   └── retry ────┤ (exponential backoff)
                 └──▶ FAILED
PENDING / PROCESSING ──cancel──▶ CANCELLED
```

**Stack:** Java 17 · Spring Boot 3.5 · Spring Data JPA · PostgreSQL 16 · Flyway ·
`ExecutorService` · Spring Security · springdoc OpenAPI · JUnit 5 · Mockito · Docker · GitHub Actions

---

## 1. Run it

### Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 17 or newer | `java -version` |
| Maven | 3.9+ (or use your IDE's bundled Maven) | `mvn -version` |
| Docker Desktop | any recent | `docker --version` |

### Option A — everything in Docker (quickest)

```bash
docker compose up --build
```

App: http://localhost:8080 · Swagger UI: http://localhost:8080/swagger-ui.html

### Option B — database in Docker, app from your IDE / Maven (best while developing)

```bash
docker compose up -d postgres     # PostgreSQL on localhost:5432
mvn spring-boot:run               # or run JobPlatformApplication in IntelliJ
```

Flyway creates the tables automatically on first start.

### Log in

HTTP Basic auth with two demo users (change them with `APP_USER_PASSWORD` / `APP_ADMIN_PASSWORD`):

| User | Password | Can do |
|---|---|---|
| `user` | `user123` | submit jobs, see/cancel **own** jobs |
| `admin` | `admin123` | everything on **all** jobs + `/api/v1/admin/stats` |

In Swagger UI click **Authorize** and enter one of these.

### Try it

```bash
./scripts/demo.sh            # needs curl + jq; runs every feature end to end
```

Or by hand:

```bash
# submit
curl -u user:user123 -H 'Content-Type: application/json' \
  -d '{"type":"DATA_PROCESSING","payload":{"numbers":[4,8,15,16,23,42]}}' \
  http://localhost:8080/api/v1/jobs

# status / result / attempt history (use the id from the response)
curl -u user:user123 http://localhost:8080/api/v1/jobs/<id>
curl -u user:user123 http://localhost:8080/api/v1/jobs/<id>/result
curl -u user:user123 http://localhost:8080/api/v1/jobs/<id>/executions
```

### Run the tests

```bash
mvn test                                   # unit + web-layer tests, no database needed
docker compose up -d postgres
mvn verify -Pintegration                   # adds end-to-end tests against real PostgreSQL
```

---

## 2. API

| Method | Path | Description | Responses |
|---|---|---|---|
| POST | `/api/v1/jobs` | Submit a job | 201 + `Location`, 400 |
| GET | `/api/v1/jobs/{id}` | Status, attempts, timings | 200, 404 |
| GET | `/api/v1/jobs?status=&page=&size=` | List (own jobs, or all for admin), newest first | 200 |
| GET | `/api/v1/jobs/{id}/result` | Result | 200 finished · 202 still running |
| GET | `/api/v1/jobs/{id}/executions` | One row per attempt | 200 |
| POST | `/api/v1/jobs/{id}/cancel` | Cancel waiting or running job | 200, 409 if finished |
| GET | `/api/v1/admin/stats` | Counts by status, avg run time, queue size, busy workers | 200, 403 |

Submit body:

```json
{ "type": "EMAIL_NOTIFICATION", "priority": 8, "maxRetries": 3,
  "payload": { "to": "a@b.com", "subject": "Hi", "failUntilAttempt": 3 } }
```

| `type` | `payload` | What it does |
|---|---|---|
| `DATA_PROCESSING` | `numbers` (array) | count, sum, min, max, mean, median, std-dev |
| `REPORT_GENERATION` | `reportName`, `rows` (1–100000) | simulated slow report, ~0.2 s per 100 rows — good for testing cancel |
| `EMAIL_NOTIFICATION` | `to`, `subject`, `failUntilAttempt` (optional) | simulated flaky mail server — attempts before `failUntilAttempt` fail, to demo retries |

`priority` 1–10 (default 5, higher runs first). `maxRetries` 0–10 (default 3).

Errors use the RFC 7807 problem format:

```json
{ "status": 400, "title": "Validation failed", "detail": "One or more fields are invalid",
  "errors": { "type": "type is required", "priority": "priority must be between 1 and 10" } }
```

---

## 3. Architecture

```mermaid
flowchart LR
    C[Client / curl / Swagger] -->|REST + Basic auth| API[JobController<br/>validation · error handling]
    API --> S[JobService]
    S -->|1. save PENDING| DB[(PostgreSQL<br/>jobs · job_executions)]
    S -->|2. enqueue| Q[JobQueue<br/>PriorityBlockingQueue]
    D[JobDispatcher<br/>1 thread] -->|take highest priority| Q
    D -->|submit when a worker is free| W[Worker pool<br/>ExecutorService, N threads]
    W --> P[JobProcessor]
    P -->|claim / complete / fail / retry<br/>SELECT ... FOR UPDATE| ST[JobStateService]
    ST --> DB
    P -->|picks strategy| F[JobHandlerFactory]
    F --> H1[ReportGenerationHandler]
    F --> H2[DataProcessingHandler]
    F --> H3[EmailNotificationHandler]
    P -->|failed, retries left| R[Retry scheduler<br/>exponential backoff] -->|re-enqueue later| Q
    ST -.->|JobStatusChangedEvent| L[JobEventLogger<br/>observer]
```

### What happens when you submit a job

1. **`JobController`** validates the body (`@Valid`) and works out who is calling.
2. **`JobService.submit`** asks the job type's handler to validate the payload (bad input → 400
   right away, nothing saved), saves the job as `PENDING`, **then** puts its id on the queue.
   Saving first matters: if the id were queued before the row was committed, a fast worker
   could look for a row that doesn't exist yet.
3. **`JobDispatcher`** (one background thread) waits until a worker is free (`Semaphore`),
   takes the highest-priority job from the queue, and hands it to the `ExecutorService`.
4. **`JobProcessor`** (on a worker thread) *claims* the job: `JobStateService.claim` locks
   the row with `SELECT … FOR UPDATE` and only proceeds if it is still `PENDING`. So a job
   can never run twice, even with several app instances on one database.
5. The processor gets the right **handler** from `JobHandlerFactory` and runs it.
6. Outcome:
   - success → `COMPLETED`, result saved as JSON (`jsonb`), execution time recorded;
   - `NonRetryableJobException` (e.g. bad payload) → `FAILED` straight away;
   - any other exception with retries left → back to `PENDING` with `nextRunAt`; the retry
     scheduler re-queues it after 2 s, 4 s, 8 s … (capped at 60 s);
   - no retries left → `FAILED`.
   Every attempt adds a row to `job_executions`.
7. Every status change publishes a `JobStatusChangedEvent`; `JobEventLogger` writes an audit
   log line after the transaction commits.

### Cancellation

- `PENDING`: status → `CANCELLED`, id removed from the queue. (If it was waiting for a retry,
  the later re-queue is harmless: the claim sees `CANCELLED` and skips it.)
- `PROCESSING`: status → `CANCELLED`, then the worker thread is **interrupted**
  (the dispatcher keeps a job-id → thread map). Handlers do their work in small slices and check for interruption,
  so they stop within ~50 ms. If a handler finishes anyway, `complete()` sees `CANCELLED` and
  discards the result — the row lock makes this race-free.

### Crash safety

The queue is in memory but the truth is in PostgreSQL. On startup `JobRecoveryService` puts
every `PENDING` job back on the queue (respecting `nextRunAt`) and resets jobs stuck in
`PROCESSING` (their worker died with the old process). On normal shutdown the dispatcher stops
taking work and gives running jobs up to 30 s to finish.

---

## 4. Design decisions (what to say in an interview)

| Pattern / idea | Where | Why it's there (the real problem it solves) |
|---|---|---|
| **Strategy** | `JobHandler` + 3 implementations | Each job type runs differently. Without it, `JobProcessor` would be a growing `switch`. New job type = one new class, no other change (open/closed). |
| **Factory** | `JobHandlerFactory` | Picks the strategy for a `JobType`. Spring injects all handlers; we index them in an `EnumMap` and fail at startup if two claim the same type. |
| **Template Method** | `AbstractJobHandler.execute` | Guarantees every handler validates its payload before running; shares parsing helpers. |
| **Observer** | `JobStatusChangedEvent` → `JobEventLogger` | Status changes notify listeners without the state code knowing them. Adding webhooks/metrics = new listener. `@TransactionalEventListener` fires only after commit. |
| **Factory method + guarded transitions** | `Job.create`, `Job.markCompleted` … | No public setters; illegal transitions (e.g. `COMPLETED → PROCESSING`) throw. |
| **Repository** | Spring Data interfaces | Persistence behind an interface; services are unit-tested with Mockito. |
| **Dependency inversion** | `JobQueue` interface | In-memory today; a Redis/RabbitMQ implementation can replace it without touching services or workers. |

**DSA used:** priority queue (binary heap, `O(log n)` insert/take) with a sequence number so equal
priorities stay FIFO; `EnumMap` for O(1) handler lookup; `ConcurrentHashMap` of running futures;
sorting for the median.

**Concurrency used:** `ThreadPoolExecutor` with named threads; `Semaphore` for back-pressure
(the dispatcher only takes a job when a worker is free, so a later high-priority job still
overtakes waiting low-priority ones); `PriorityBlockingQueue.take()` blocks instead of busy
polling; a job → worker-thread map guarded by a lock, so a cancel can never interrupt a thread that has
already moved on to another job; thread
interruption for cancellation; `ScheduledExecutorService` for delayed retries; pessimistic row
locks so the database decides races; `SmartLifecycle` for graceful start/stop.

### Likely interview questions

- **Why not just `@Async`?** You can't control priority, back-pressure, cancellation, retries
  or see what's running. Here each of those is explicit.
- **How does cancel stop a running thread?** Java can't kill threads; we *interrupt* it, and
  handlers check `isInterrupted()` / get `InterruptedException` from `sleep`, then exit cleanly.
- **How do you stop a job running twice?** The claim is a conditional state change under
  `SELECT … FOR UPDATE`; only one transaction sees `PENDING`.
- **What if the app crashes mid-job?** The row stays `PROCESSING`; recovery on next start resets
  it to `PENDING` and re-queues it. Handlers should therefore be idempotent.
- **Why exponential backoff?** Retrying instantly hammers a service that is already down;
  growing waits give it time to recover. (Next step: add random *jitter* so many failed jobs
  don't retry at the same moment.)
- **Why does a bad payload not retry?** It will fail the same way every time; retrying wastes
  workers. `NonRetryableJobException` marks those.
- **How would you scale to many instances?** Replace `InMemoryJobQueue` with Redis/RabbitMQ so
  all instances share one queue; the DB claim already prevents double execution. Replace
  startup recovery with a heartbeat/lease column so only dead workers' jobs are reset.
- **Why 404 instead of 403 for another user's job?** Doesn't reveal that the id exists.

---

## 5. Project layout

```
src/main/java/com/edlin/jobplatform
├── api/          JobController, AdminController, GlobalExceptionHandler
├── config/       ExecutorConfig (thread pools), SecurityConfig, OpenApiConfig, JobProperties
├── domain/       Job, JobExecution, JobStatus, JobType, ExecutionOutcome
├── dto/          request/response records
├── event/        JobStatusChangedEvent, JobEventLogger (observer)
├── exception/    NotFound / InvalidState / InvalidPayload / Transient / NonRetryable
├── handler/      JobHandler (strategy), AbstractJobHandler, JobHandlerFactory, 3 handlers
├── queue/        JobQueue, InMemoryJobQueue, QueuedJob
├── repository/   JobRepository, JobExecutionRepository
├── service/      JobService (use cases), JobStateService (all status changes)
└── worker/       JobDispatcher, JobProcessor, RetryPolicy, JobRecoveryService
src/main/resources/db/migration/V1__create_jobs_schema.sql   tables, CHECK constraints, indexes
src/test/java/...  unit tests (Mockito), concurrency tests (real threads),
                   web tests (MockMvc + security), integration tests (real PostgreSQL)
```

## 6. Configuration

| Property | Env var | Default |
|---|---|---|
| `spring.datasource.url` | `DB_URL` | `jdbc:postgresql://localhost:5432/jobplatform` |
| `spring.datasource.username` / `password` | `DB_USERNAME` / `DB_PASSWORD` | `jobs` / `jobs` |
| `jobs.worker-threads` | `JOB_WORKER_THREADS` | 4 |
| `jobs.default-max-retries` | | 3 |
| `jobs.retry-base-delay` / `retry-max-delay` | | 2s / 60s |
| `jobs.shutdown-timeout` | | 30s |

## 7. Possible next steps

- `RedisJobQueue` implementing `JobQueue` (sorted set by priority) for multi-instance work sharing
- Per-job timeouts; jitter on backoff; dead-letter view of failed jobs
- JWT instead of Basic auth; users in the database
- Micrometer metrics (jobs/sec, queue depth) exposed to Prometheus

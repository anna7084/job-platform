# AI-assisted development log

The IBM JD asks for experience with AI coding assistants. Keep this file honest and current:
note what the assistant produced, what you checked or changed, and what you learned.
Interviewers care far more about how you *verified* AI output than about the fact you used it.

## How AI was used

| Date | Task | Tool | What I accepted | What I changed / rejected, and why |
|---|---|---|---|---|
| | Initial project scaffold and design | Claude | | |
| | Test generation | | | |
| | Debugging the first build | | | |
| | Code review of concurrency code | | | |

## Things I verified myself

- [ ] Ran `mvn verify -Pintegration` locally and in GitHub Actions
- [ ] Watched retries in the logs (`./scripts/demo.sh`, step 2) and in `/executions`
- [ ] Cancelled a running report and confirmed the worker thread stopped
- [ ] Killed the app mid-job (`docker compose kill app`), restarted, and saw the job recovered
- [ ] Can explain every class in `worker/` without notes

## Bugs found during review

<!-- Example entry:
- Dispatcher released a semaphore permit it never acquired when interrupted during acquire().
  Fixed by tracking `permitHeld`. Found while reading the shutdown path. -->

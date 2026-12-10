# Deploying to Render

Free hosting for the app and a PostgreSQL database. About 15 minutes, no card needed to start.

## What you get

| | Free tier |
|---|---|
| Web service | 512 MB RAM, 0.1 CPU, sleeps after 15 minutes idle |
| First request after sleep | 30-60 seconds while the JVM starts |
| PostgreSQL | 1 GB, **expires 30 days after creation** |
| URL | `https://job-platform-xxxx.onrender.com`, HTTPS included |

Good enough for a portfolio link a recruiter clicks once. Not production.

## Steps

**1. Push this repository to GitHub**, including the new `render.yaml`, `entrypoint.sh`
and the updated `Dockerfile`.

```bash
git add render.yaml entrypoint.sh Dockerfile src/main/resources/application.yml DEPLOY.md
git commit -m "Add Render deployment"
git push
```

**2. Sign up at https://render.com** with your GitHub account.

**3. New → Blueprint → select your `job-platform` repository → Apply.**

Render reads `render.yaml` and creates both the database and the web service, wires the
connection string between them, and generates the two login passwords.

**4. Wait for the first build.** 5-10 minutes: it runs Maven inside Docker. Watch the
Logs tab. You are looking for:

```
Successfully applied 1 migration to schema "public"
Job dispatcher started with 2 worker threads
Started JobPlatformApplication
```

**5. Get your passwords.** Dashboard → job-platform → Environment. Copy the generated
values of `APP_USER_PASSWORD` and `APP_ADMIN_PASSWORD`.

**6. Open `https://<your-service>.onrender.com/swagger-ui.html`** and log in with
`user` plus the generated password.

## What had to change for this to work

Three things, all in this commit, and all worth being able to explain:

- **Port binding.** Render assigns a port through `PORT` and routes to that one only.
  `server.port: ${PORT:8080}` reads it, falling back to 8080 locally.
- **Database URL format.** Render supplies `DATABASE_URL` as
  `postgres://user:pass@host/db`. JDBC cannot parse that, so `entrypoint.sh` splits it
  into `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` at startup. The same image therefore
  runs locally and on Render with no code change.
- **Memory and concurrency.** 512 MB and 0.1 CPU will not run four worker threads or a
  ten-connection pool, so `render.yaml` sets 2 and 5. The JVM uses the serial collector
  and a 70% heap cap, because the default parallel collector sizes itself for a machine
  that isn't there.

## After 30 days

The free database expires. You get an email first. Either delete it and create a new free
one (the app recreates its schema on the next deploy, but the complaint data is gone), or
move it to the $7/month plan.

If you would rather the link never breaks, put a line in your README saying the demo
sleeps and may take a minute to wake, and keep the GitHub repo as the real artefact.

## Keeping it awake (optional)

A free service sleeps after 15 minutes. If you want it responsive when a recruiter clicks:

- Add a free uptime monitor (UptimeRobot, cron-job.org) hitting
  `https://<your-service>.onrender.com/actuator/health` every 10 minutes.
- Note that this consumes your 750 free instance hours; one service running non-stop uses
  about 720, so it fits, but only one.

## If the build fails

| Symptom | Cause | Fix |
|---|---|---|
| Build times out or runs out of memory | Maven build inside Docker on a small builder | Commit the built jar and switch the Dockerfile to a single `FROM eclipse-temurin:17-jre-alpine` stage that copies it |
| `Connection to localhost:5432 refused` | `DATABASE_URL` not reaching the service | Dashboard → Environment: confirm it is present and linked to the database |
| Service starts then is killed | Out of memory | Lower `-XX:MaxRAMPercentage` to 60 in `entrypoint.sh` |
| 502 on every request | App not listening on `$PORT` | Confirm `server.port: ${PORT:8080}` is in `application.yml` |

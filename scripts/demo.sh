#!/usr/bin/env bash
# End-to-end demo against a running app. Usage: ./scripts/demo.sh [base-url]
# Needs: curl, jq   (sudo apt install jq  /  brew install jq)
set -euo pipefail
BASE=${1:-http://localhost:8080}
U="user:user123"
A="admin:admin123"

wait_for() { # wait_for <id> <status>
  for _ in $(seq 1 60); do
    s=$(curl -s -u "$U" "$BASE/api/v1/jobs/$1" | jq -r .status)
    [ "$s" = "$2" ] && return 0
    sleep 0.5
  done
  echo "timed out waiting for $2 (last: $s)"; return 1
}

echo "== 1. Data processing job"
ID=$(curl -s -u "$U" -H 'Content-Type: application/json' \
  -d '{"type":"DATA_PROCESSING","payload":{"numbers":[4,8,15,16,23,42]}}' \
  "$BASE/api/v1/jobs" | jq -r .id)
echo "submitted $ID"; wait_for "$ID" COMPLETED
curl -s -u "$U" "$BASE/api/v1/jobs/$ID/result" | jq

echo "== 2. Flaky e-mail job: fails twice, succeeds on attempt 3 (watch the retries)"
ID=$(curl -s -u "$U" -H 'Content-Type: application/json' \
  -d '{"type":"EMAIL_NOTIFICATION","maxRetries":3,"payload":{"to":"hr@example.com","subject":"Hello","failUntilAttempt":3}}' \
  "$BASE/api/v1/jobs" | jq -r .id)
wait_for "$ID" COMPLETED
curl -s -u "$U" "$BASE/api/v1/jobs/$ID/executions" | jq '.[] | {attempt, outcome, durationMs, workerThread}'

echo "== 3. Long report, cancelled while running"
ID=$(curl -s -u "$U" -H 'Content-Type: application/json' \
  -d '{"type":"REPORT_GENERATION","payload":{"reportName":"Annual","rows":100000}}' \
  "$BASE/api/v1/jobs" | jq -r .id)
wait_for "$ID" PROCESSING
curl -s -u "$U" -X POST "$BASE/api/v1/jobs/$ID/cancel" | jq '{id, status}'

echo "== 4. Ten jobs at once (4 workers -> they run 4 at a time)"
for i in $(seq 1 10); do
  curl -s -o /dev/null -u "$U" -H 'Content-Type: application/json' \
    -d "{\"type\":\"REPORT_GENERATION\",\"priority\":$(( (i % 10) + 1 )),\"payload\":{\"reportName\":\"R$i\",\"rows\":1000}}" \
    "$BASE/api/v1/jobs"
done
sleep 1
curl -s -u "$A" "$BASE/api/v1/admin/stats" | jq

echo "== 5. Validation error"
curl -s -u "$U" -H 'Content-Type: application/json' -d '{"priority":42}' "$BASE/api/v1/jobs" | jq

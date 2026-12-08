#!/usr/bin/env bash
# Usage: run-local.sh <label> <rate>  -- one local stage with MySQL CPU sampling and a digest snapshot.
set -u
# LOCAL_DB_PASSWORD: root password of the throwaway local MySQL container (lt-local-mysql).
label=$1; rate=$2
repo=/Users/serendipity/projects/meetjyou-backend-tasks/20261207-loadtest-round-2
out=$repo/build/loadtest-local
cd "$repo" || exit 2
docker exec lt-local-mysql mysql -uroot -p"$LOCAL_DB_PASSWORD" -e "TRUNCATE performance_schema.events_statements_summary_by_digest" 2>/dev/null
( while true; do echo "$(date -u +%FT%TZ) $(docker stats --no-stream --format '{{.CPUPerc}}' lt-local-mysql)"; sleep 5; done ) > "$out/$label.mysqlcpu.txt" &
mon=$!
SERVER_COMMIT=$(git rev-parse HEAD) RESULT_DIR=$out/results \
LOADTEST_OPTS="-DBASE_URL=http://localhost:8080 -DTOKEN_MODE=dev -DPAR_SESSIONS=0 -DPAR_BUDGET=0" \
  scripts/loadtest/run-stages.sh build/loadtest-local/accounts.csv build/loadtest-local/fixture.json "$label" "$rate" > "$out/$label.run.log" 2>&1
kill $mon
docker exec lt-local-mysql mysql -uroot -p"$LOCAL_DB_PASSWORD" --table -e "
SELECT ROUND(SUM_TIMER_WAIT/1e12,2) total_s, COUNT_STAR cnt, ROUND(AVG_TIMER_WAIT/1e9,2) avg_ms, SUM_ROWS_EXAMINED rows_ex, SUM_NO_INDEX_USED noidx, LEFT(DIGEST_TEXT,120) q
FROM performance_schema.events_statements_summary_by_digest WHERE SCHEMA_NAME='meetjyou' ORDER BY SUM_TIMER_WAIT DESC LIMIT 15;
SELECT ROUND(SUM(SUM_TIMER_WAIT)/1e12,2) all_s, SUM(COUNT_STAR) all_cnt, SUM(SUM_ROWS_EXAMINED) all_rows FROM performance_schema.events_statements_summary_by_digest WHERE SCHEMA_NAME='meetjyou';" 2>/dev/null > "$out/$label.digest.txt"
grep "=== stage" "$out/$label.run.log"

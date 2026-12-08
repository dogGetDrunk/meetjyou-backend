#!/usr/bin/env bash
# Runs repetitions <first>..R5 of the round-3 production measurement, with cleanup, token reissue and
# fixture preparation between repetitions. Stops on the first unexpected error.
# Saves each repetition's app log right after it ends: recreating the app container (to turn token
# issuance off) discards the container's log, and round 2 lost its server-side counts that way.
set -u
first=${1:-1}
repo=/Users/serendipity/projects/meetjyou-backend-tasks/20261207-loadtest-round-3
here=$repo/.pipeline/tasks/20261207-loadtest-round-3/measurement
cd "$repo" || exit 2
export RESULT_DIR=$repo/build/loadtest-results/round3
mkdir -p "$RESULT_DIR"
export SERVER_COMMIT=889574ba51258d29aec8e50140d44646d301e74d
export LOADTEST_OPTS="-DBASE_URL=https://meetjyou.duckdns.org -DTOKEN_MODE=file -DPAR_SESSIONS=30 -DPAR_BUDGET=600"
export LOADTEST_DB_URL='jdbc:mysql://127.0.0.1:13306/meetjyou?characterEncoding=UTF-8&serverTimezone=Asia/Seoul&sslMode=REQUIRED'
export LOADTEST_DB_USER=lt_data
LOADTEST_DB_PASSWORD="$(cat ~/.meetjyou-lt-db-password)"
export LOADTEST_DB_PASSWORD
log=$RESULT_DIR/rep.log
STAGES="1 2 2.5 3 3.5 4 5 6 8 10 13"

say() { echo "$(date -u +%FT%TZ) $*" | tee -a "$log"; }
deployed() { ssh meetjyou-web 'cat ~/meetjyou/CURRENT_TAG' 2>/dev/null | tr -d '[:space:]'; }

db_stable() {
  for attempt in 1 2 3 4 5; do
    out=$("$here/dbcheck.sh")
    echo "$out" >> "$log"
    max=$(echo "$out" | sed -E 's/.*=//' | sort -n | tail -1)
    [ -n "$max" ] && [ "$max" -le 2 ] && { say "db stable (max Threads_running $max)"; return 0; }
    say "db not stable (max $max), retry $attempt"
  done
  return 1
}

prepare() {
  say "cleanup start"
  ./gradlew -q loadtestData --args="cleanup --confirm meetjyou" > "$RESULT_DIR/cleanup-before-$1.txt" 2>&1 \
    || { say "cleanup failed"; return 1; }
  tail -1 "$RESULT_DIR/cleanup-before-$1.txt" | tee -a "$log"
  grep -q "cleanup verified" "$RESULT_DIR/cleanup-before-$1.txt" || { say "cleanup not verified"; return 1; }
  secret=$(tr -d '"' < ~/.meetjyou-lt-secret)
  code=$(curl -s -o build/loadtest/tokens.json -w "%{http_code}" -X POST https://meetjyou.duckdns.org/api/v1/internal/load-test-tokens \
    -H "X-Load-Test-Secret: $secret" -H 'Content-Type: application/json' -d '{"count":1872}')
  [ "$code" = 200 ] || { say "token issue HTTP $code"; return 1; }
  scripts/loadtest/to-account-file.py build/loadtest/tokens.json build/loadtest/accounts.csv | tee -a "$log"
  ./gradlew -q loadtestFixture -PTOKEN_MODE=file -PBASE_URL=https://meetjyou.duckdns.org \
    -PACCOUNT_FILE="$repo/build/loadtest/accounts.csv" -PFIXTURE_FILE="$repo/build/loadtest/fixture.json" \
    > "$RESULT_DIR/fixture-$1.txt" 2>&1 || { say "fixture failed"; return 1; }
  tail -2 "$RESULT_DIR/fixture-$1.txt" | tee -a "$log"
  [ "$1" = R1 ] && explain_with_fixture
  return 0
}

# Round 2 could only show the full-scan plan locally. With the fixture loaded (one post per account,
# plan table empty) production has the data shape that made the old join query skip the index.
explain_with_fixture() {
  MYSQL_PWD="$LOADTEST_DB_PASSWORD" mysql -h127.0.0.1 -P13306 -ult_data meetjyou -t -e "
SELECT NOW() AS at_db;
SELECT (SELECT COUNT(*) FROM post) posts, (SELECT COUNT(*) FROM plan) plans;
EXPLAIN SELECT p.*, pa.*, pl.*, u.*, pn.* FROM post p JOIN party pa ON pa.id=p.party_id LEFT JOIN place pl ON pl.id=pa.place_id LEFT JOIN \`user\` u ON u.id=p.author_id LEFT JOIN plan pn ON pn.id=p.plan_id ORDER BY p.created_at DESC LIMIT 10;
EXPLAIN SELECT p.id FROM post p ORDER BY p.created_at DESC LIMIT 10;
" 2>&1 | grep -v Warning > "$here/explain-prod-fixture.txt"
  say "explain saved"
}

# Raw app log stays out of git (public repo); only the counts go into the task folder.
save_app_log() {
  local rep=$1 since=$2 until=$3 raw=$RESULT_DIR/$1.app.log
  ssh meetjyou-web "docker logs --since $since --until $until spring_boot" > "$raw" 2>&1
  {
    echo "$rep window $since..$until lines=$(wc -l < "$raw" | tr -d ' ')"
    echo "par_created=$(grep -c 'Creating OCI PAR.' "$raw")"
    echo "pool_timeout=$(grep -c 'Connection is not available, request timed out' "$raw")"
    echo "unexpected_exception=$(grep -c 'Handling unexpected Exception.' "$raw")"
    echo "handled_error=$(grep -E ' ERROR ' "$raw" | grep -c 'Handling [A-Za-z]*\.')"
    echo "oci_errors=$(grep -E ' (ERROR|WARN) ' "$raw" | grep -ci 'oci\|par')"
  } | tee "$here/$rep.app-log-counts.txt" | tee -a "$log"
  gzip -f "$raw"
}

for n in $(seq "$first" 5); do
  rep=R$n
  if [ "$n" -ne "$first" ] || [ "${PREPARED:-no}" != yes ]; then
    sleep 15   # load stopped; let the 5s auth-user cache expire before deleting synthetic users
    prepare "$rep" || exit 1
  fi
  db_stable || { say "abort: db never stable"; exit 1; }
  before=$(deployed)
  [ "$before" = "$SERVER_COMMIT" ] || { say "abort: deployed $before != $SERVER_COMMIT"; exit 1; }
  start_ts=$(date -u +%FT%TZ)
  say "$rep start (deployed $before)"
  "$here/monitor.sh" start "$RESULT_DIR/$rep" >> "$log"
  scripts/loadtest/run-stages.sh build/loadtest/accounts.csv build/loadtest/fixture.json "$rep" $STAGES \
    > "$RESULT_DIR/$rep.run.log" 2>&1
  "$here/monitor.sh" stop "$RESULT_DIR/$rep" >> "$log"
  end_ts=$(date -u +%FT%TZ)
  save_app_log "$rep" "$start_ts" "$end_ts"
  after=$(deployed)
  say "$rep end (deployed $after)"
  grep "^=== stage .*: " "$RESULT_DIR/$rep.run.log" | grep -v sessions/s | tee -a "$log"
  [ "$after" = "$SERVER_COMMIT" ] || { say "abort: deploy changed during $rep"; exit 1; }
done
sleep 15
say "final cleanup"
./gradlew -q loadtestData --args="cleanup --confirm meetjyou" > "$RESULT_DIR/cleanup-final.txt" 2>&1
tail -1 "$RESULT_DIR/cleanup-final.txt" | tee -a "$log"
say "all done"

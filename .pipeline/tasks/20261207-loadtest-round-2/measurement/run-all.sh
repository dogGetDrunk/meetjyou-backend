#!/usr/bin/env bash
# Runs repetitions <first>..R5 of the round-2 production measurement, with cleanup, token reissue and
# fixture preparation between repetitions. Stops on the first unexpected error.
set -u
first=${1:-1}
repo=/Users/serendipity/projects/meetjyou-backend-tasks/20261207-loadtest-round-2
pad=/private/tmp/claude-501/s/812408601124/scratchpad
cd "$repo" || exit 2
export RESULT_DIR=$repo/build/loadtest-results/round2
mkdir -p "$RESULT_DIR"
export SERVER_COMMIT=6de5388ec45eff51ce0940e8498c4dfe0e266d1b
export LOADTEST_OPTS="-DBASE_URL=https://meetjyou.duckdns.org -DTOKEN_MODE=file -DPAR_SESSIONS=30 -DPAR_BUDGET=600"
export LOADTEST_DB_URL='jdbc:mysql://127.0.0.1:13306/meetjyou?characterEncoding=UTF-8&serverTimezone=Asia/Seoul&sslMode=REQUIRED'
export LOADTEST_DB_USER=lt_data
export LOADTEST_DB_PASSWORD="$(cat ~/.meetjyou-lt-db-password)"
log=$RESULT_DIR/rep.log
STAGES="1 2 2.5 3 3.5 4 5 6 8 10 13"

say() { echo "$(date -u +%FT%TZ) $*" | tee -a "$log"; }
deployed() { ssh meetjyou-web 'cat ~/meetjyou/CURRENT_TAG' 2>/dev/null | tr -d '[:space:]'; }

db_stable() {
  for attempt in 1 2 3 4 5; do
    out=$("$pad/dbcheck.sh")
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
  say "$rep start (deployed $before)"
  "$pad/monitor.sh" start "$RESULT_DIR/$rep" >> "$log"
  scripts/loadtest/run-stages.sh build/loadtest/accounts.csv build/loadtest/fixture.json "$rep" $STAGES \
    > "$RESULT_DIR/$rep.run.log" 2>&1
  "$pad/monitor.sh" stop "$RESULT_DIR/$rep" >> "$log"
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

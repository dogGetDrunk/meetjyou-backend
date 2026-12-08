#!/usr/bin/env bash
# Usage: exp.sh <apc> <rate>... -- restarts the app with <apc> processors, runs each stage, takes a thread dump mid-hold.
set -u
pad=<scratch>
repo=/Users/serendipity/projects/meetjyou-backend-tasks/20261207-loadtest-round-3
apc=$1; shift
out=$repo/build/loadtest-local/exp
mkdir -p $out
$pad/start-app.sh $apc || exit 1
cd $repo
for rate in "$@"; do
  label=${LABEL:-apc$apc}
  ( sleep 210; pid=$(pgrep -f "app-pool|meetjyou-0.0.1-SNAPSHOT.jar" | head -1); jstack $pid > $out/$label-$rate.jstack.txt 2>&1 ) &
  SERVER_COMMIT=$(git rev-parse HEAD) RESULT_DIR=$out \
  LOADTEST_OPTS="-DBASE_URL=http://localhost:8080 -DTOKEN_MODE=dev -DPAR_SESSIONS=0 -DPAR_BUDGET=0" \
    scripts/loadtest/run-stages.sh build/loadtest-local/accounts.csv build/loadtest-local/fixture.json "$label" "$rate" > $out/$label-$rate.run.log 2>&1
  wait
  grep "=== stage" $out/$label-$rate.run.log | grep -v sessions/s
done

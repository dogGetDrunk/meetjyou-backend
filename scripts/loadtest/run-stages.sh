#!/usr/bin/env bash
# Runs one repetition of the realistic load test: one separate Gatling run per stage (lowest rate
# first), each judged right after it ends; stops after the first stage that fails or is invalid,
# then prints the repetition's summary tables.
#
# Usage:
#   SERVER_COMMIT=<commit of the server under test> \
#     scripts/loadtest/run-stages.sh <account-file> <fixture-file> <repetition> <rate> [<rate>...]
# Environment:
#   SERVER_COMMIT  required; the deployed server's commit (production) or this checkout's (local)
#   LOADTEST_OPTS  extra -D options for every stage, e.g. "-DBASE_URL=https://... -DHOLD_SEC=60"
#   RESULT_DIR     where stage results go (default: build/loadtest-results)
# Procedure and production values: docs/loadtest/measurement-protocol.md,
# docs/ops/loadtest-production-runbook.md.
set -u

SIMULATION="com.dogGetDrunk.meetjyou.loadtest.realistic.RealisticUsageSimulation"

if [ "$#" -lt 4 ]; then
  echo "usage: SERVER_COMMIT=<sha> $0 <account-file> <fixture-file> <repetition> <rate>..." >&2
  exit 2
fi
if [ -z "${SERVER_COMMIT:-}" ]; then
  echo "SERVER_COMMIT is required (the commit of the server being measured)" >&2
  exit 2
fi

account_file=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
fixture_file=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
repetition=$3
shift 3
repo_root=$(cd "$(dirname "$0")/../.." && pwd)
result_dir=${RESULT_DIR:-$repo_root/build/loadtest-results}
mkdir -p "$result_dir"
result_dir=$(cd "$result_dir" && pwd)
summary="$result_dir/summary-$repetition.md"
tool_commit=$(git -C "$repo_root" rev-parse HEAD)

cd "$repo_root" || exit 2

for rate in "$@"; do
  label="$repetition-$rate"
  json="$result_dir/$label.json"
  console="$result_dir/$label.console.log"
  rm -f "$json"
  echo "=== stage $label: $rate sessions/s"
  # LOADTEST_OPTS is split into separate -D options on purpose.
  # shellcheck disable=SC2086
  ./gradlew gatlingRun --simulation "$SIMULATION" --console=plain \
    -DRATE="$rate" -DACCOUNT_FILE="$account_file" -DFIXTURE_FILE="$fixture_file" \
    -DREPETITION="$repetition" -DSTAGE_LABEL="$label" -DRESULT_DIR="$result_dir" \
    -DSERVER_COMMIT="$SERVER_COMMIT" -DTOOL_COMMIT="$tool_commit" ${LOADTEST_OPTS:-} 2>&1 | tee "$console"

  if [ ! -f "$json" ]; then
    # The run aborted before writing a result (setup guard such as token expiry, or a crash).
    printf '\nStage %s: INVALID (no result file; the run aborted, see %s)\n' "$label" "$console" | tee -a "$summary"
    break
  fi
  ./gradlew -q loadtestReport -Presult="$json" -PconsoleLog="$console"
  verdict=$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1]))["verdict"])' "$json")
  echo "=== stage $label: $verdict"
  case "$verdict" in
    PASS | INSUFFICIENT) ;;
    *) break ;;
  esac
done

echo
cat "$summary"

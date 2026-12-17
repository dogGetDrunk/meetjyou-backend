#!/usr/bin/env bash
# Kover coverage for one test task (spec REQ-003): ./gradlew <task> koverXmlReport -Pkover -x <other tasks>.
# Run from the repository root: run_kover.sh <test|dockerTest|gatlingTest>
# The task keeps going past failed tests (ignoreFailures under -Pkover); check_skipped.py --junit then fails
# the run when a failure is off the allowlist. Keeps the XML report under data/kover/ and deletes the rest.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
task="${1:?test task}"
# shellcheck source=measure_lib.sh
source "${here}/measure_lib.sh"
trap 'measure_cleanup' EXIT
trap 'exit 143' TERM INT
measure_require_gate_fingerprint || exit 2
measure_start_disk_watch

others=()
for t in test dockerTest gatlingTest; do [ "${t}" != "${task}" ] && others+=(-x "${t}"); done
extra=()
[ "${task}" = "dockerTest" ] && { measure_start_mysql || exit 1; extra=(${MEASURE_MYSQL_ARGS[@]+"${MEASURE_MYSQL_ARGS[@]}"}); }
rm -rf build/kover "build/test-results/${task}"
started="$(date -u +%FT%TZ)"
./gradlew "${task}" --rerun koverXmlReport --no-daemon -q --no-build-cache \
  -Pkover "-PpitestHeap=${PIT_HEAP}" "-PtestContextCacheMax=${TEST_CONTEXT_CACHE_MAX}" ${others[@]+"${others[@]}"} ${extra[@]+"${extra[@]}"} \
  2>&1 | grep -E "MEASUREMENT_TEST_FAILED|MEASUREMENT_.*FAILED|BUILD|FAILURE" > "${MEASURE_LOGS}/kover-${task}.log"
status="${PIPESTATUS[0]}"
mkdir -p "${MEASURE_DATA}/kover"
python3 -I "${here}/check_skipped.py" --junit "build/test-results/${task}" > "${MEASURE_DATA}/kover/${task}-failed.json"
failed_status=$?
cp build/reports/kover/report.xml "${MEASURE_DATA}/kover/${task}-report.xml" 2>/dev/null
outcome="ok"
[ "${status}" -ne 0 ] && outcome="gradle-exit-${status}"
[ "${failed_status}" -ne 0 ] && outcome="failed-off-allowlist"
printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "kover-${task}" "${task}" kover all main "$(measure_fingerprint)" \
  "${started}" "$(date -u +%FT%TZ)" "${outcome}" "koverXmlReport -Pkover ${others[*]}" >> "${MEASURE_DATA}/runs.tsv"
echo "kover-${task} ${outcome}"
[ "${outcome}" = "ok" ]

#!/usr/bin/env bash
# Test-run health diagnostics (spec REQ-011). Run from the repository root, outside any sandbox:
#   bash .mortar/bricks/20261213-test-quality-reaudit/analysis/diag_runs.sh [step ...]
# Steps (default: all, in this order):
#   caponly            regular `test` with only the context cache cap (8), no ddl-auto override and no reset:
#                      what the cap alone breaks
#   uncapped           regular `test` with a cap above the context count (100) and the cache statistics log:
#                      how many distinct contexts the suite builds (the last statistics line's missCount)
#   plain-<task>       Kover over <task> (test, dockerTest, gatlingTest) without the measurement settings
#                      (-PmeasurementSettings=off): passed tests and line coverage to set beside the main Kover
#                      run (run_kover.sh), which has them (SC5a)
#   measured-<task>    the same Kover run with the measurement settings, as run_kover.sh runs it, kept here
#                      for its passed-test count (run_kover.sh keeps only the coverage XML)
# Each run keeps Gradle's JUnit XML and the Kover XML under build/reports/diag/<step>/ and one line in
# build/reports/diag/runs.tsv. Failed tests do not fail a run: they are what the comparison counts.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=measure_lib.sh
source "${here}/measure_lib.sh"
trap 'measure_cleanup' EXIT
trap 'exit 143' TERM INT
init="${here}/diag-test-props.gradle"
out="build/reports/diag"
mkdir -p "${out}"
stats="logging.level.org.springframework.test.context.cache=DEBUG"
tasks_all=(test dockerTest gatlingTest)

keep() {
  local name="$1" task="$2" status="$3" seconds="$4"
  rm -rf "${out:?}/${name}"
  mkdir -p "${out}/${name}/results"
  cp -R "build/test-results/${task}/." "${out}/${name}/results/" 2>/dev/null
  cp build/reports/kover/report.xml "${out}/${name}/kover-report.xml" 2>/dev/null
  printf '%s\t%s\t%s\t%s\n' "${name}" "${status}" "${seconds}" "$(date -u +%FT%TZ)" >> "${out}/runs.tsv"
  echo "${name} exit=${status} seconds=${seconds}"
}

run() {
  local name="$1" task="$2"; shift 2
  local started status
  # Kover merges every binary report it finds under build/kover, so a leftover from an earlier run would
  # add that run's coverage to this one.
  rm -rf build/kover
  started=$(date +%s)
  rm -rf "build/test-results/${task}" build/reports/kover
  ./gradlew --no-daemon -q --no-build-cache --continue "$@" > "${out}/${name}.log" 2>&1
  status=$?
  keep "${name}" "${task}" "${status}" "$(( $(date +%s) - started ))"
}

others_than() {
  local t
  for t in "${tasks_all[@]}"; do [ "${t}" != "$1" ] && printf -- '-x\n%s\n' "${t}"; done
}

step_caponly() {
  run caponly test test --init-script "${init}" -Pdiag.sys="spring.test.context.cache.maxSize=8;${stats}"
}

step_uncapped() {
  run uncapped test test --init-script "${init}" -Pdiag.sys="spring.test.context.cache.maxSize=100;${stats}"
}

step_plain() {
  local task="$1" others=()
  while IFS= read -r line; do others+=("${line}"); done < <(others_than "${task}")
  run "plain-${task}" "${task}" "${task}" --rerun koverXmlReport -Pkover -PmeasurementSettings=off "${others[@]}"
}

step_measured() {
  local task="$1" others=() extra=()
  while IFS= read -r line; do others+=("${line}"); done < <(others_than "${task}")
  if [ "${task}" = "dockerTest" ]; then
    measure_start_mysql || return 1
    extra=(${MEASURE_MYSQL_ARGS[@]+"${MEASURE_MYSQL_ARGS[@]}"})
  fi
  run "measured-${task}" "${task}" "${task}" --rerun koverXmlReport -Pkover "-PpitestHeap=${PIT_HEAP}" \
    "-PtestContextCacheMax=${TEST_CONTEXT_CACHE_MAX}" "${others[@]}" ${extra[@]+"${extra[@]}"}
}

measure_start_disk_watch
steps=("$@")
[ ${#steps[@]} -eq 0 ] && steps=(caponly plain-test plain-dockerTest plain-gatlingTest)
for s in "${steps[@]}"; do
  case "${s}" in
    caponly) step_caponly ;;
    uncapped) step_uncapped ;;
    plain-*) step_plain "${s#plain-}" ;;
    measured-*) step_measured "${s#measured-}" ;;
    *) echo "unknown step ${s}" >&2; exit 2 ;;
  esac
done

#!/usr/bin/env bash
# Runs PIT one top-level package at a time, so a crash or a stop keeps every finished package and a
# rerun skips packages that already have a report. Run from the repository root:
#   bash .mortar/bricks/20261210-test-quality-audit/analysis/run_pitest.sh <test|dockerTest|gatlingTest> [gregor|descartes]
# Writes build/reports/pitest/<sourceSet>-<engine>-<package>/mutations.xml and appends one timing line
# per package to build/reports/pitest/<sourceSet>-<engine>-timings.tsv.
# Extra Gradle properties (e.g. -PtestContextCacheMax=0 -PpitestThreads=2) go in PIT_EXTRA_ARGS.
# PIT runs with skipFailingTests and names a skipped test only in its verbose log, so every run is verbose
# and check_skipped.py stops the loop when a test off its allowlist was skipped.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
read -r -a extra_args <<< "${PIT_EXTRA_ARGS:-}"

source_set="${1:?source set}"
engine="${2:-gregor}"
base="build/reports/pitest"
timings="${base}/${source_set}-${engine}-timings.tsv"
mkdir -p "${base}"
repo="$(pwd)"
daemon_mark="$(mktemp)"

# --no-daemon with the project's org.gradle.jvmargs forks a single-use daemon per run, and that daemon
# copies PIT's verbose output into ~/.gradle/daemon/<version>/daemon-<pid>.out.log (up to ~2 GB each).
# The package log below already holds the same output, so each finished run's daemon log is removed:
# only logs created during the run, whose daemon has exited and whose head names this checkout.
remove_daemon_logs() {
  local log pid
  while IFS= read -r log; do
    pid="${log##*daemon-}"; pid="${pid%.out.log}"
    kill -0 "${pid}" 2>/dev/null && continue
    head -c 5000000 "${log}" | grep -qF "${repo}" && rm -f "${log}"
  done < <(find "${HOME}/.gradle/daemon" -name 'daemon-*.out.log' -newer "${daemon_mark}" 2>/dev/null)
}

if [ "${source_set}" = "gatlingTest" ]; then
  packages=("loadtest")
  root="src/gatling/java/com/dogGetDrunk/meetjyou"
else
  root="src/main/java/com/dogGetDrunk/meetjyou"
  packages=()
  for d in "${root}"/*/; do packages+=("$(basename "${d}")"); done
  packages+=("_root")
  # dockerTest also mutates the load-test data generator (spec REQ-002: mainSourceSets main + loadtestData).
  [ "${source_set}" = "dockerTest" ] && packages+=("loadtestdata")
fi

for pkg in "${packages[@]}"; do
  report="${base}/${source_set}-${engine}-${pkg}/mutations.xml"
  # PIT streams mutations.xml as results arrive, so only a closed file means a finished package.
  if grep -q "</mutations>" "${report}" 2>/dev/null; then
    echo "skip ${pkg} (report exists)"
    continue
  fi
  if [ "${pkg}" = "_root" ]; then
    target="com.dogGetDrunk.meetjyou.MeetjyouApplication*"
  else
    target="com.dogGetDrunk.meetjyou.${pkg}.*"
  fi
  started=$(date +%s)
  touch "${daemon_mark}"
  # --no-build-cache: the pitest task is cacheable, and a cache hit restores an older report without running.
  ./gradlew pitest --no-daemon -q --no-build-cache \
    -PpitestSourceSet="${source_set}" -PpitestEngine="${engine}" \
    -PpitestTargets="${target}" -PpitestReportSuffix="-${pkg}" -PpitestVerbose \
    ${extra_args[@]+"${extra_args[@]}"} \
    > "${base}/${source_set}-${engine}-${pkg}.log" 2>&1
  status=$?
  remove_daemon_logs
  python3 -I "${here}/check_skipped.py" "${base}/${source_set}-${engine}-${pkg}.log" \
    > "${base}/${source_set}-${engine}-${pkg}-skipped.json"
  skip_status=$?
  printf '%s\t%s\t%s\t%s\n' "${pkg}" "${status}" "$(( $(date +%s) - started ))" "$(date -u +%FT%TZ)" >> "${timings}"
  echo "${pkg} exit=${status} seconds=$(( $(date +%s) - started ))"
  if [ "${skip_status}" -ne 0 ]; then
    echo "stop: ${pkg} skipped a test off the allowlist, see ${base}/${source_set}-${engine}-${pkg}-skipped.json" >&2
    exit 3
  fi
done

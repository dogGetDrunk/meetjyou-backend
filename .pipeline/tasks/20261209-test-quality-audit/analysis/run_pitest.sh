#!/usr/bin/env bash
# Runs PIT one top-level package at a time, so a crash or a stop keeps every finished package and a
# rerun skips packages that already have a report. Run from the repository root:
#   bash .pipeline/tasks/20261209-test-quality-audit/analysis/run_pitest.sh <test|dockerTest|gatlingTest> [gregor|descartes]
# Writes build/reports/pitest/<sourceSet>-<engine>-<package>/mutations.xml and appends one timing line
# per package to build/reports/pitest/<sourceSet>-<engine>-timings.tsv.
set -uo pipefail

source_set="${1:?source set}"
engine="${2:-gregor}"
base="build/reports/pitest"
timings="${base}/${source_set}-${engine}-timings.tsv"
mkdir -p "${base}"

if [ "${source_set}" = "gatlingTest" ]; then
  packages=("loadtest")
  root="src/gatling/java/com/dogGetDrunk/meetjyou"
else
  root="src/main/java/com/dogGetDrunk/meetjyou"
  packages=()
  for d in "${root}"/*/; do packages+=("$(basename "${d}")"); done
  packages+=("_root")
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
  # --no-build-cache: the pitest task is cacheable, and a cache hit restores an older report without running.
  ./gradlew pitest --no-daemon -q --no-build-cache \
    -PpitestSourceSet="${source_set}" -PpitestEngine="${engine}" \
    -PpitestTargets="${target}" -PpitestReportSuffix="-${pkg}" \
    > "${base}/${source_set}-${engine}-${pkg}.log" 2>&1
  status=$?
  printf '%s\t%s\t%s\t%s\n' "${pkg}" "${status}" "$(( $(date +%s) - started ))" "$(date -u +%FT%TZ)" >> "${timings}"
  echo "${pkg} exit=${status} seconds=$(( $(date +%s) - started ))"
done

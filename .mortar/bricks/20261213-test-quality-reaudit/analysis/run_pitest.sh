#!/usr/bin/env bash
# Main measurement: PIT one top-level package at a time (spec REQ-007). Run from the repository root:
#   bash .mortar/bricks/20261213-test-quality-reaudit/analysis/run_pitest.sh <test|dockerTest|gatlingTest> [gregor|descartes]
# Refuses to start unless the measurement fingerprint equals the one the gate fixed in gate-log.md, skips a
# package pass whose .done file carries that fingerprint, and stops at the first package that stops early, breaks
# a gate limit, skips a test off the allowlist or fails: each of those is analysed before anything reruns.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
source_set="${1:?source set}"
engine="${2:-gregor}"
# shellcheck source=measure_lib.sh
source "${here}/measure_lib.sh"
trap 'measure_cleanup' EXIT
trap 'exit 143' TERM INT

fixed="$(sed -n 's/^- 고정 지문: `\([0-9a-f]*\)`.*/\1/p' "${here}/gate-log.md" 2>/dev/null | tail -1)"
current="$(measure_fingerprint)"
if [ -z "${fixed}" ] || [ "${fixed}" != "${current}" ]; then
  echo "refuse: measurement fingerprint ${current} differs from the gate's fixed value '${fixed}'" >&2
  exit 2
fi
free="$(df -k . | awk 'NR == 2 { print $4 }')"
if [ "${free}" -lt "${DISK_FREE_MIN_KB}" ]; then
  echo "refuse: ${free} KB free, below ${DISK_FREE_MIN_KB}" >&2
  exit 2
fi

measure_start_disk_watch
[ "${source_set}" = "dockerTest" ] && { measure_start_mysql || { echo "MySQL did not start" >&2; exit 1; }; }

mutators=()
[ "${engine}" = "gregor" ] && mutators=(-PpitestMutators=DEFAULTS)
for pkg in $(measure_packages "${source_set}"); do
  label="${source_set}-${engine}-${pkg}"
  # Skips each pass whose .done file carries the fingerprint (dockerTest has a second pass, <label>.solo).
  measure_run_passes "${label}" "${source_set}" "${engine}" "${pkg}" "${TIMEOUT_PCT_MAIN}" main ${mutators[@]+"${mutators[@]}"}
  status=$?
  if [ "${status}" -ne 0 ]; then
    echo "stop: ${label} ended with ${status}; see build/reports/measure/${label}.log and data/summary/${label}.json" >&2
    exit "${status}"
  fi
done

#!/usr/bin/env bash
# Rehearsal gate before the main measurement (spec REQ-006). Run from the repository root, one step at a time:
#   rehearse.sh env                         environment check, prints the fingerprint
#   rehearse.sh control <test|dockerTest|gatlingTest> [pkg ...]
#                                           control rehearsal (VOID_METHOD_CALLS only; gatlingTest: DEFAULTS baseline)
#   rehearse.sh repeat                      every dockerTest spec twice in one JVM on the shared server
#   rehearse.sh resetoff                    diagnostic: auth control rehearsal with the reset off
#   rehearse.sh calibrate <pkg>=<target glob> [...]
#                                           dockerTest timeout calibration, one mutant per unit, DEFAULTS
#   rehearse.sh pilot <source set> <pkg>    the main definition on one package (counts as main if the fingerprint holds)
# Unlike run_pitest.sh, control keeps going after a package breaks a limit, so one pass shows every problem.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
step="${1:?step}"; shift
# shellcheck source=measure_lib.sh
source "${here}/measure_lib.sh"
trap 'measure_cleanup' EXIT
trap 'exit 143' TERM INT

env_check() {
  local ok=0 free mem
  echo "fingerprint $(measure_fingerprint)"
  docker info >/dev/null 2>&1 || { echo "FAIL docker not responding"; ok=1; }
  mem="$(docker info --format '{{.MemTotal}}' 2>/dev/null)"; echo "docker memory ${mem} bytes"
  free="$(df -k . | awk 'NR == 2 { print $4 }')"; echo "free ${free} KB"
  [ "${free}" -ge "${DISK_FREE_MIN_KB}" ] || { echo "FAIL free space below ${DISK_FREE_MIN_KB} KB"; ok=1; }
  docker ps --format '{{.Names}}' | grep -qx "${MYSQL_CONTAINER}" && { echo "FAIL ${MYSQL_CONTAINER} already running"; ok=1; }
  pgrep -f "${MEASURE_REPO}.*org.pitest" >/dev/null && { echo "FAIL another PIT run of this checkout is running"; ok=1; }
  local source_set args
  for source_set in test dockerTest; do
    args="$(./gradlew -q help --init-script "${here}/pit-jvm-args.gradle" "-PpitestSourceSet=${source_set}" 2>/dev/null | sed -n 's/^PIT_JVM_ARGS //p')"
    echo "${source_set} PIT worker args: ${args}"
    case "${args}" in *,*) echo "FAIL a worker argument holds a comma (PIT splits there)"; ok=1 ;; esac
    case "${args}" in *-Dserver.address=127.0.0.1*) ;; *) echo "FAIL server.address missing"; ok=1 ;; esac
  done
  return "${ok}"
}

control() {
  local source_set="$1"; shift
  local pkgs=("$@") pkg mutators=(-PpitestMutators=VOID_METHOD_CALLS) failed=0
  [ "${#pkgs[@]}" -eq 0 ] && read -r -a pkgs <<< "$(measure_packages "${source_set}" | tr '\n' ' ')"
  [ "${source_set}" = "gatlingTest" ] && mutators=(-PpitestMutators=DEFAULTS)
  [ "${source_set}" = "dockerTest" ] && { measure_start_mysql || return 1; }
  for pkg in ${pkgs[@]+"${pkgs[@]}"}; do
    measure_run_package "rehearsal-${source_set}-${pkg}" "${source_set}" gregor "${pkg}" \
      "${TIMEOUT_PCT_REHEARSAL}" rehearsal ${mutators[@]+"${mutators[@]}"} || failed=1
  done
  return "${failed}"
}

repeat_check() {
  measure_start_mysql || return 1
  TESTCONTAINERS_RYUK_DISABLED=true ./gradlew measurementRepeat --no-daemon -q "-PpitestHeap=${PIT_HEAP}" \
    ${MEASURE_MYSQL_ARGS[@]+"${MEASURE_MYSQL_ARGS[@]}"} 2>&1 | grep -E "MEASUREMENT_REPEAT|MEASUREMENT_MYSQL_RESET_FAILED|FAILED|Exception in thread" \
    | tee "${MEASURE_LOGS}/rehearsal-repeat.log"
  return "${PIPESTATUS[0]}"
}

calibrate() {
  local spec pkg target
  measure_start_mysql || return 1
  for spec in "$@"; do
    pkg="${spec%%=*}"; target="${spec#*=}"
    # measure_target builds the glob from the package; a narrower sample goes in through -PpitestTargets last.
    measure_run_package "calibrate-dockerTest-${pkg}" dockerTest gregor "${pkg}" "${TIMEOUT_PCT_REHEARSAL}" rehearsal \
      -PpitestMutators=DEFAULTS -PpitestUnitSize=1 "-PpitestTargets=${target}"
  done
}

pilot() {
  local source_set="$1" pkg="$2"
  [ "${source_set}" = "dockerTest" ] && { measure_start_mysql || return 1; }
  measure_run_package "${source_set}-gregor-${pkg}" "${source_set}" gregor "${pkg}" "${TIMEOUT_PCT_MAIN}" main \
    -PpitestMutators=DEFAULTS
}

measure_start_disk_watch
case "${step}" in
  env) env_check ;;
  control) control "$@" ;;
  repeat) repeat_check ;;
  resetoff) measure_run_package "rehearsal-test-auth-resetoff" test gregor auth "${TIMEOUT_PCT_REHEARSAL}" diagnostic \
              -PpitestMutators=VOID_METHOD_CALLS -PmeasurementReset=off ;;
  calibrate) calibrate "$@" ;;
  pilot) pilot "$@" ;;
  *) echo "unknown step ${step}" >&2; exit 2 ;;
esac

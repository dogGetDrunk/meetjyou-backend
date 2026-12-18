#!/usr/bin/env bash
# Judge every generated test file on the fixed code (HEAD) and on the code with its defect brought back.
# Run from the repository root, outside the sandbox (dockerTest needs Docker):
#   bash docs/testing/oracle-experiment/scripts/run_eval.sh
# Generated files are copied into src/test and src/dockerTest only for the run and removed at the end;
# JUnit XML is kept under docs/testing/oracle-experiment/results/junit/<phase>/.
set -uo pipefail

EXP=docs/testing/oracle-experiment
BRICK_DEFECTS=.mortar/bricks/20261213-test-quality-reaudit/analysis/data/past-defects
RESULTS="${RESULTS:-${EXP}/results}"   # e.g. RESULTS=docs/testing/oracle-experiment/results/neutral
FILTER='*OracleExp*'
RUNS="${RUNS:-*}"   # glob over generated/<run>, e.g. RUNS='*-r1' for a pilot
diff_of() {
  case "$1" in
    a1) echo "${BRICK_DEFECTS}/defect-a1-plan-json-key-leak.diff" ;;
    a2) echo "${BRICK_DEFECTS}/defect-a2-party-time-dependent-hash.diff" ;;
    b) echo "${BRICK_DEFECTS}/defect-b-uuid-binary.diff" ;;
  esac
}
mkdir -p "${RESULTS}/junit"
: > "${RESULTS}/placed.tsv"

package_dir() { # generated file -> package path from its package line
  sed -n 's/^package \(.*\)$/\1/p' "$1" | head -1 | tr '.' '/'
}

place_all() {
  # Kept as .kt.txt so that Konsist and detekt, which scan every .kt file in the project, do not judge
  # the agents' raw output by this repository's conventions; copied back as .kt only for the run.
  for f in "${EXP}"/generated/${RUNS}/*/*.kt.txt; do
    [ -e "$f" ] || continue
    local set run dest name
    set=$(basename "$(dirname "$f")")
    run=$(basename "$(dirname "$(dirname "$f")")")
    dest="src/${set}/java/$(package_dir "$f")"
    name=$(basename "$f" .txt)
    mkdir -p "${dest}"
    cp "$f" "${dest}/${name}"
    printf '%s\t%s\t%s\n' "${run}" "${set}" "${dest}/${name}" >> "${RESULTS}/placed.tsv"
  done
}

remove_all() {
  cut -f3 "${RESULTS}/placed.tsv" | while read -r path; do rm -f "${path}"; done
}

# Compile; drop files that do not compile (recorded), repeat until the rest compiles.
compile_until_clean() {
  : > "${RESULTS}/compile-failed.txt"
  for round in 1 2 3 4 5 6; do
    if ./gradlew -q compileTestKotlin compileDockerTestKotlin > "${RESULTS}/compile-${round}.log" 2>&1; then
      echo "compile ok after round ${round}"
      return 0
    fi
    local bad
    bad=$(grep -oE 'OracleExp[A-Za-z0-9]+Test\.kt' "${RESULTS}/compile-${round}.log" | sort -u)
    if [ -z "${bad}" ]; then
      echo "compile failed outside generated files, see compile-${round}.log"
      return 1
    fi
    for name in ${bad}; do
      echo "${name%.kt}" >> "${RESULTS}/compile-failed.txt"
      grep "/${name}$" "${RESULTS}/placed.tsv" | cut -f3 | xargs rm -f
    done
  done
  return 1
}

# Kotest dies on a wildcard --tests filter (initializationError in DescriptorsKt), so every class
# is passed by its fully qualified name, per source set.
tests_args() { # source set, class-name prefix
  local set="$1" prefix="$2" path fqcn
  awk -F'\t' -v set="${set}" '$2 == set { print $3 }' "${RESULTS}/placed.tsv" | while read -r path; do
    [ -e "${path}" ] || continue
    fqcn=$(echo "${path#src/${set}/java/}" | sed 's/\.kt$//' | tr '/' '.')
    case "$(basename "${path}")" in ${prefix}*) printf -- '--tests %s ' "${fqcn}" ;; esac
  done
}

run_phase() { # phase name, class-name prefix (OracleExp for all)
  local phase="$1" prefix="$2" args_test args_docker tasks=""
  args_test=$(tests_args test "${prefix}")
  args_docker=$(tests_args dockerTest "${prefix}")
  [ -n "${args_test}" ] && tasks="test ${args_test}"
  [ -n "${args_docker}" ] && tasks="${tasks} dockerTest ${args_docker}"
  rm -rf build/test-results/test build/test-results/dockerTest
  # shellcheck disable=SC2086
  ./gradlew --continue ${tasks} > "${RESULTS}/${phase}.log" 2>&1
  echo "${phase}: gradle exit $?"
  mkdir -p "${RESULTS}/junit/${phase}"
  for task in test dockerTest; do
    [ -d "build/test-results/${task}" ] && cp build/test-results/${task}/TEST-*OracleExp*.xml "${RESULTS}/junit/${phase}/" 2>/dev/null
  done
}

place_all
compile_until_clean || { remove_all; exit 1; }
run_phase fixed OracleExp
for defect in a1 a2 b; do
  git apply "$(diff_of "${defect}")" || { echo "diff ${defect} does not apply"; continue; }
  run_phase "buggy-${defect}" "OracleExp$(echo "${defect}" | tr '[:lower:]' '[:upper:]')"
  git apply -R "$(diff_of "${defect}")"
done
remove_all
git status --short src

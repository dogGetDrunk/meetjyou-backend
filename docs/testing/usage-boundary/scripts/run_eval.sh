#!/usr/bin/env bash
# Judge every generated test file on the fixed code (HEAD) and on the code with its defect brought back
# (diffs/<key>.diff is the fix, so it is applied in reverse for the buggy phase).
# Run from the repository root, outside the sandbox (dockerTest needs Docker):
#   bash docs/testing/usage-boundary/scripts/run_eval.sh
# Generated files are copied into src/test and src/dockerTest only for the run and removed at the end;
# JUnit XML is kept under docs/testing/usage-boundary/results/junit/<phase>/.
set -uo pipefail

EXP=docs/testing/usage-boundary
RESULTS="${RESULTS:-${EXP}/results}"   # e.g. RESULTS=docs/testing/usage-boundary/results
FILTER='*UsageExp*'
RUNS="${RUNS:-*}"   # glob over generated/<run>, e.g. RUNS='*-r1' for a pilot
diff_of() { echo "${EXP}/diffs/$1.diff"; }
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
    bad=$(grep -oE 'UsageExp[A-Za-z0-9]+Test\.kt' "${RESULTS}/compile-${round}.log" | sort -u)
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

run_phase() { # phase name, class-name prefix (UsageExp for all)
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
    [ -d "build/test-results/${task}" ] && cp build/test-results/${task}/TEST-*UsageExp*.xml "${RESULTS}/junit/${phase}/" 2>/dev/null
  done
}

place_all
compile_until_clean || { remove_all; exit 1; }
run_phase fixed UsageExp
for defect in c1 c2 c3; do
  git apply -R "$(diff_of "${defect}")" || { echo "diff ${defect} does not apply"; continue; }
  run_phase "buggy-${defect}" "UsageExp$(echo "${defect}" | tr '[:lower:]' '[:upper:]')"
  git apply "$(diff_of "${defect}")"
done
remove_all
git status --short src

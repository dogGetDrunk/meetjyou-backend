#!/usr/bin/env bash
# Past real defects brought back (spec REQ-012). Run from the repository root, outside any sandbox
# (git worktree writes .git/worktrees, the tests open sockets and Docker):
#   bash .mortar/bricks/20261213-test-quality-reaudit/analysis/run_past_defects.sh [diff name ...]
# For each diff under data/past-defects/ it makes a throwaway detached worktree at HEAD, applies the diff,
# runs `test` and `dockerTest` with --continue, keeps the JUnit XML under build/reports/past-defects/<name>/
# and removes the worktree. Nothing is committed.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
defects="${here}/data/past-defects"
out="${PWD}/build/reports/past-defects"
scratch="${PAST_DEFECTS_SCRATCH:-${TMPDIR:-/tmp}/past-defects}"
mkdir -p "${out}" "${scratch}"

run_one() {
  local name="$1" tree="${scratch}/$1" started status
  git worktree add -q --detach "${tree}" HEAD || return 1
  if ! git -C "${tree}" apply "${defects}/${name}.diff"; then
    echo "${name}: diff does not apply"
    git worktree remove --force "${tree}"
    return 1
  fi
  started=$(date +%s)
  (cd "${tree}" && ./gradlew --no-daemon -q --no-build-cache --continue test dockerTest > "${out}/${name}.log" 2>&1)
  status=$?
  rm -rf "${out:?}/${name}"
  mkdir -p "${out}/${name}"
  for task in test dockerTest; do
    [ -d "${tree}/build/test-results/${task}" ] && cp -R "${tree}/build/test-results/${task}" "${out}/${name}/${task}"
  done
  printf '%s\t%s\t%s\n' "${name}" "${status}" "$(( $(date +%s) - started ))" >> "${out}/runs.tsv"
  echo "${name} exit=${status}"
  git worktree remove --force "${tree}"
}

names=("$@")
if [ ${#names[@]} -eq 0 ]; then
  for f in "${defects}"/*.diff; do names+=("$(basename "${f}" .diff)"); done
fi
for n in "${names[@]}"; do run_one "${n}"; done

#!/usr/bin/env bash
# Test-run health diagnostics (spec REQ-007). Run from the repository root, outside any sandbox:
#   bash .mortar/bricks/20261210-test-quality-audit/analysis/diag_runs.sh [step ...]
# Steps (default: all, in this order):
#   caponly   regular `test` with only the context cache cap (8), no ddl-auto override: what the cap breaks
#   kover0    Kover over `test`, no cap (Spring's default 32)        -> line coverage without the settings
#   kover8    Kover over `test`, cap 8 + ddl-auto=create             -> line coverage with the settings
#   apple1    AppleInvalidClaimsLoginIntegrationTest alone, 20 runs  -> flaky rate in isolation
#   apple2    the whole auth package, 10 runs                         -> flaky rate next to its neighbours
#   concurrent  the auth package, repeated while CONCURRENT_CHECKOUT runs `test dockerTest` (not in the default list)
# Each run keeps Gradle's JUnit XML under build/reports/diag/<step>-<n>/ and one line in build/reports/diag/runs.tsv.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
init="${here}/diag-test-props.gradle"
out="build/reports/diag"
mkdir -p "${out}"
stats="logging.level.org.springframework.test.context.cache=DEBUG"
# Logs every RestTemplate exchange (status, content type) so a failing nonce request shows what came back.
client_log="logging.level.org.springframework.web.client.RestTemplate=DEBUG;logging.level.org.springframework.web.servlet.DispatcherServlet=DEBUG"

keep() {
  local name="$1" status="$2" seconds="$3"
  rm -rf "${out:?}/${name}"
  mkdir -p "${out}/${name}"
  cp -R build/test-results/test/. "${out}/${name}/" 2>/dev/null
  [ -d build/reports/kover ] && cp -R build/reports/kover "${out}/${name}/kover"
  printf '%s\t%s\t%s\t%s\n' "${name}" "${status}" "${seconds}" "$(date -u +%FT%TZ)" >> "${out}/runs.tsv"
  echo "${name} exit=${status} seconds=${seconds}"
}

run() {
  local name="$1"; shift
  local started status
  started=$(date +%s)
  rm -rf build/test-results/test build/reports/kover
  ./gradlew --no-daemon -q --no-build-cache --continue "$@" > "${out}/${name}.log" 2>&1
  status=$?
  keep "${name}" "${status}" "$(( $(date +%s) - started ))"
}

step_caponly() {
  run caponly-1 test --init-script "${init}" -Pdiag.sys="spring.test.context.cache.maxSize=8;${stats}"
}

step_kover0() {
  run kover0-1 test koverXmlReport -Pkover -PtestContextCacheMax=0 -x dockerTest -x gatlingTest
}

step_kover8() {
  run kover8-1 test koverXmlReport -Pkover -PtestContextCacheMax=8 -x dockerTest -x gatlingTest
}

step_apple1() {
  for i in $(seq 1 20); do
    run "apple1-${i}" test --tests 'com.dogGetDrunk.meetjyou.auth.social.apple.AppleInvalidClaimsLoginIntegrationTest' \
      --init-script "${init}" -Pdiag.sys="${client_log}"
  done
}

step_apple2() {
  for i in $(seq 1 10); do
    run "apple2-${i}" test --tests 'com.dogGetDrunk.meetjyou.auth.*' --init-script "${init}" -Pdiag.sys="${client_log}"
  done
}

# Issue #375 saw the failure on a machine running a second test run beside it. This runs the full
# `test dockerTest` of another checkout (CONCURRENT_CHECKOUT) in the background and repeats the auth
# package here until it finishes.
step_concurrent() {
  local other="${CONCURRENT_CHECKOUT:?set CONCURRENT_CHECKOUT to a second checkout}" i=0 pid
  local other_log="${PWD}/${out}/concurrent-other.log"
  (cd "${other}" && ./gradlew --no-daemon -q --no-build-cache --continue test dockerTest \
    > "${other_log}" 2>&1; echo "other exit=$?" >> "${other_log}") &
  pid=$!
  while kill -0 "${pid}" 2>/dev/null; do
    i=$((i + 1))
    run "concurrent-${i}" test --tests 'com.dogGetDrunk.meetjyou.auth.*' --init-script "${init}" -Pdiag.sys="${client_log}"
  done
}

steps=("$@")
[ ${#steps[@]} -eq 0 ] && steps=(caponly kover0 kover8 apple1 apple2)
for s in "${steps[@]}"; do "step_${s}"; done

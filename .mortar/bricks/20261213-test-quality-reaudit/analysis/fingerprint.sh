#!/usr/bin/env bash
# Prints the measurement definition fingerprint: one SHA-256 over the files that decide how a measurement
# behaves (spec 용어 "측정 정의 지문"). run_pitest.sh refuses to start when it differs from the value the gate
# fixed in gate-log.md, so a definition change after the gate cannot slip into the main measurement.
# Run from the repository root. FINGERPRINT_LIST=1 prints the files instead.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
rel_here="${here#"$(pwd)"/}"

files() {
  {
    echo build.gradle.kts
    git ls-files src/measurement src/dockerTest
    git ls-files 'src/test/java/com/dogGetDrunk/meetjyou/support' src/test/resources
    for f in "${rel_here}"/*.sh "${rel_here}"/stream_filter.py "${rel_here}"/pit_summary.py \
             "${rel_here}"/gate_rules.py "${rel_here}"/measurement.env "${rel_here}"/gate-thresholds.md; do
      [ -f "${f}" ] && echo "${f}"
    done
  } | sort -u
}

if [ "${FINGERPRINT_LIST:-0}" = "1" ]; then
  files
  exit 0
fi

# Content of the working tree, not the index: an uncommitted edit changes the fingerprint too.
files | while IFS= read -r f; do
  printf '%s\n' "${f}"
  shasum -a 256 "${f}" | cut -d' ' -f1
done | shasum -a 256 | cut -c1-16

#!/usr/bin/env bash
# Records the measurement's disk use every DISK_WATCH_SECONDS and stops the measurement when it passes the
# limit (intent SC14: at most 5 GB, and at least 10 GB left on the volume). Started by measure_lib.sh with the
# measurement script's PID; run from the repository root.
#   disk use = build/ measurement outputs + Gradle daemon logs this run created + Docker's growth since the start
# Writes one row per sample to data/disk.tsv; on a breach writes data/disk-stop.txt and sends TERM to the
# measurement script, whose trap stops Gradle and the MySQL container.
set -uo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=measurement.env
source "${here}/measurement.env"
target_pid="${1:?measurement script pid}"
out="${here}/data/disk.tsv"
mark="$(mktemp)"
mkdir -p "${here}/data"
[ -f "${out}" ] || printf 'time\tbuild_kb\tdaemon_kb\tdocker_growth_kb\ttotal_kb\tfree_kb\n' > "${out}"

# docker system df prints sizes such as 1.2GB, 350MB, 12.5kB, 0B; sums them in KB.
docker_kb() {
  docker system df --format '{{.Size}}' 2>/dev/null | awk '
    { v = $1; n = v + 0; u = v; sub(/^[0-9.]+/, "", u)
      f = (u == "TB") ? 1073741824 : (u == "GB") ? 1048576 : (u == "MB") ? 1024 : (u == "kB" || u == "KB") ? 1 : (1 / 1024)
      s += n * f }
    END { printf "%d\n", s }'
}

build_kb() {
  du -sk build/reports/pitest build/reports/measure build/kover build/test-results build/tmp/pitest* 2>/dev/null \
    | awk '{ s += $1 } END { printf "%d\n", s }'
}

daemon_kb() {
  find "${HOME}/.gradle/daemon" -name 'daemon-*.out.log' -newer "${mark}" -exec du -sk {} + 2>/dev/null \
    | awk '{ s += $1 } END { printf "%d\n", s }'
}

docker_base="$(docker_kb)"
while kill -0 "${target_pid}" 2>/dev/null; do
  build="$(build_kb)"; daemon="$(daemon_kb)"
  growth=$(( $(docker_kb) - docker_base )); [ "${growth}" -lt 0 ] && growth=0
  total=$(( build + daemon + growth ))
  free="$(df -k . | awk 'NR == 2 { print $4 }')"
  printf '%s\t%s\t%s\t%s\t%s\t%s\n' "$(date -u +%FT%TZ)" "${build}" "${daemon}" "${growth}" "${total}" "${free}" >> "${out}"
  if [ "${total}" -gt "${DISK_LIMIT_KB}" ] || [ "${free}" -lt "${DISK_FREE_MIN_KB}" ]; then
    echo "$(date -u +%FT%TZ) stop: total ${total} KB (limit ${DISK_LIMIT_KB}), free ${free} KB (min ${DISK_FREE_MIN_KB})" \
      > "${here}/data/disk-stop.txt"
    # The script waits on the running Gradle, so Gradle's process group goes first; the script's trap then
    # stops the MySQL container.
    pgid_file="build/reports/measure/gradle.pgid"
    [ -f "${pgid_file}" ] && kill -TERM -- "-$(cat "${pgid_file}")" 2>/dev/null
    kill -TERM "${target_pid}" 2>/dev/null
    break
  fi
  sleep "${DISK_WATCH_SECONDS}"
done
rm -f "${mark}"

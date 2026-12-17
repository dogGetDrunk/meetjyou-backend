#!/usr/bin/env bash
# Shared pieces of the measurement scripts (rehearse.sh, run_pitest.sh). Source it from the repository root.
# Every Gradle -P value comes from measurement.env or from the caller's fixed arguments, and the exact argument
# list of each run goes into data/runs.tsv (spec 용어 "측정 정의 지문").

MEASURE_HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MEASURE_DATA="${MEASURE_HERE}/data"
MEASURE_LOGS="build/reports/measure"
PIT_REPORTS="build/reports/pitest"
EXIT_EARLY_STOP=4
EXIT_BREACH=5
# shellcheck source=measurement.env
source "${MEASURE_HERE}/measurement.env"
mkdir -p "${MEASURE_DATA}/matrix" "${MEASURE_DATA}/summary" "${MEASURE_DATA}/done" "${MEASURE_LOGS}"
MEASURE_REPO="$(pwd)"
MEASURE_DAEMON_MARK="$(mktemp)"
MEASURE_MYSQL_STARTED=""
MEASURE_STARTED_EPOCH="$(date +%s)"

measure_fingerprint() { bash "${MEASURE_HERE}/fingerprint.sh"; }

# Every main measurement (PIT and Kover) refuses to start unless the definition fingerprint equals the one the
# gate fixed in gate-log.md, so a definition change after the gate cannot slip into a main run.
measure_require_gate_fingerprint() {
  local fixed current
  fixed="$(sed -n 's/^- 고정 지문: `\([0-9a-f]*\)`.*/\1/p' "${MEASURE_HERE}/gate-log.md" 2>/dev/null | tail -1)"
  current="$(measure_fingerprint)"
  if [ -z "${fixed}" ] || [ "${fixed}" != "${current}" ]; then
    echo "refuse: measurement fingerprint ${current} differs from the gate's fixed value '${fixed}'" >&2
    return 1
  fi
}

# Gradle forks a single-use daemon for each run (its client JVM options never match org.gradle.jvmargs here), and
# the daemon writes a log. PIT output bypasses it (-PpitestOutput), so the log stays small; this removes logs created since this script started whose daemon
# has exited and whose head names this checkout, so other projects' daemon logs stay.
measure_remove_daemon_logs() {
  local log pid
  while IFS= read -r log; do
    pid="${log##*daemon-}"; pid="${pid%.out.log}"
    for _ in 1 2 3 4 5 6 7 8 9 10; do kill -0 "${pid}" 2>/dev/null || break; sleep 3; done
    kill -0 "${pid}" 2>/dev/null && continue
    # Not "head | grep -q": grep stops early, head dies of SIGPIPE, and pipefail turns the match into a failure.
    grep -qF "${MEASURE_REPO}" <(head -c 5000000 "${log}") && rm -f "${log}"
  done < <(find "${HOME}/.gradle/daemon" -name 'daemon-*.out.log' -newer "${MEASURE_DAEMON_MARK}" 2>/dev/null)
}

# One MySQL server for every PIT worker of a dockerTest run (SharedMySql's external mode). No --rm: a server
# that dies mid-package keeps its exit state and log for measure_mysql_down to read; measure_cleanup and the
# next start remove it with its anonymous volume (-v), so the disk still gets the space back.
measure_start_mysql() {
  local password port
  password="measure-$(date +%s)"
  docker rm -f -v "${MYSQL_CONTAINER}" >/dev/null 2>&1
  # shellcheck disable=SC2086
  docker run -d --name "${MYSQL_CONTAINER}" -e MYSQL_ROOT_PASSWORD="${password}" \
    -p 127.0.0.1::3306 "${MYSQL_IMAGE}" ${MYSQL_FLAGS} >/dev/null || return 1
  MEASURE_MYSQL_STARTED=1
  port="$(docker port "${MYSQL_CONTAINER}" 3306/tcp | head -1 | sed 's/.*://')"
  MEASURE_MYSQL_PORT="${port}"
  for _ in $(seq 1 90); do
    docker exec "${MYSQL_CONTAINER}" mysql -uroot -p"${password}" -e 'SELECT 1' >/dev/null 2>&1 && break
    sleep 2
  done
  MEASURE_MYSQL_ARGS=(
    "-PmeasurementMysqlUrl=jdbc:mysql://127.0.0.1:${port}/?useSSL=false&allowPublicKeyRetrieval=true"
    "-PmeasurementMysqlUser=root"
    "-PmeasurementMysqlPassword=${password}"
  )
}

# Root SQL on the measurement server; the password stays inside the container's environment.
measure_mysql_sql() {
  docker exec "${MYSQL_CONTAINER}" sh -c 'mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" -N -B -e "$0" 2>/dev/null' "$1"
}

# Drops the spec databases (spec_<worker pid>_<n>) of worker JVMs that have exited, or all of them with "all".
# A worker drops only the databases it stops holding while it runs; the ones its cached Spring contexts hold
# stay until the JVM exits, and nothing dropped them after that: one 9-minute dockerTest package left 41 of
# them (243 MB of 292 MB growth), and a full control pass grew the server past the 5 GB disk limit.
# The migrated template (tpl_<hash>) is shared by every worker and kept.
measure_mysql_sweep() {
  local which="${1:-dead}" name pid dropped=0
  [ -n "${MEASURE_MYSQL_STARTED}" ] || return 0
  while IFS= read -r name; do
    pid="${name#spec_}"; pid="${pid%%_*}"
    [ "${which}" = "all" ] || ! kill -0 "${pid}" 2>/dev/null || continue
    measure_mysql_sql "DROP DATABASE IF EXISTS \`${name}\`" && dropped=$((dropped + 1))
  done < <(measure_mysql_sql "SELECT schema_name FROM information_schema.schemata WHERE schema_name REGEXP '^spec_[0-9]+_[0-9]+$'")
  echo "${dropped}"
}

measure_mysql_running() {
  [ "$(docker inspect -f '{{.State.Running}}' "${MYSQL_CONTAINER}" 2>/dev/null)" = "true" ]
}

# One row of data/watch.tsv about every MYSQL_WATCH_TICKS checks while a dockerTest package runs: whether the
# server runs, its connection counters, how many test containers are up, client sockets to it left in
# TIME_WAIT, and its memory. Read when a package fails on its environment (a dead server, refused connections).
measure_mysql_watch() {
  local label="$1" out="${MEASURE_DATA}/watch.tsv" running status containers time_wait mem
  [ -f "${out}" ] || printf 'label\ttime\trunning\taborted_clients\taborted_connects\tthreads_connected\ttest_containers\ttime_wait\tmem_usage\n' > "${out}"
  running="$(docker inspect -f '{{.State.Running}}' "${MYSQL_CONTAINER}" 2>/dev/null || echo missing)"
  status="$(measure_mysql_sql "SHOW GLOBAL STATUS WHERE Variable_name IN ('Aborted_clients','Aborted_connects','Threads_connected')" \
    | sort | awk '{ printf "%s\t", $2 }')"
  [ -n "${status}" ] || status="\t\t\t"
  containers="$(docker ps -q --filter label=org.testcontainers=true --filter "ancestor=${MYSQL_IMAGE}" 2>/dev/null | wc -l | tr -d ' ')"
  time_wait="$(netstat -an -p tcp 2>/dev/null | grep -c "127\.0\.0\.1\.${MEASURE_MYSQL_PORT:-x} .*TIME_WAIT")"
  mem="$(docker stats --no-stream --format '{{.MemUsage}}' "${MYSQL_CONTAINER}" 2>/dev/null)"
  printf '%s\t%s\t%s\t%s%s\t%s\t%s\n' "${label}" "$(date -u +%FT%TZ)" "${running}" "${status}" "${containers}" \
    "${time_wait}" "${mem}" >> "${out}"
}

# The live-heap histogram of each PIT worker of this checkout: its total and largest classes, rows in
# data/heap.tsv. A worker that dies with MEMORY_ERROR leaves no trace of what filled it; these rows show which
# class kept growing (place diagnosis r4 and r5, 2026-12-15: MockK mocks holding the region list).
measure_heap_watch() {
  local label="$1" out="${MEASURE_DATA}/heap.tsv" pid java histogram
  [ -f "${out}" ] || printf 'label\ttime\tpid\trank\tinstances\tbytes\tclass\n' > "${out}"
  for pid in $(pgrep -f 'org\.pitest\.mutationtest\.execute\.MutationTestMinion' 2>/dev/null); do
    lsof -a -p "${pid}" -d cwd -Fn 2>/dev/null | grep -qxF "n${MEASURE_REPO}" || continue
    java="$(ps -o command= -p "${pid}" | awk '{ print $1 }')"
    histogram="$("$(dirname "${java}")/jcmd" "${pid}" GC.class_histogram 2>/dev/null)" || continue
    printf '%s\n' "${histogram}" | awk -v l="${label}" -v t="$(date -u +%FT%TZ)" -v p="${pid}" -v n="${HEAP_WATCH_TOP:-8}" '
      NF >= 4 && $1 ~ /^[0-9]+:$/ && ++rows <= n { sub(":", "", $1); printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\n", l, t, p, $1, $2, $3, $4 }
      $1 == "Total" { printf "%s\t%s\t%s\ttotal\t%s\t%s\t\n", l, t, p, $2, $3 }' >> "${out}"
  done
}

# The shared server stopped while a package ran: every later test run of the package would fail on the lost
# connection and count as a kill (loadtestdata rehearsal, 2026-12-14: 16 of 25 control mutants). Keeps why it
# stopped (OOM kill, exit code, the server's last log lines) next to the package log.
measure_mysql_down() {
  local label="$1" out="${MEASURE_LOGS}/$1.mysql-down.txt"
  {
    echo "label=${label} detected=$(date -u +%FT%TZ)"
    docker inspect -f 'oom_killed={{.State.OOMKilled}} exit_code={{.State.ExitCode}} finished={{.State.FinishedAt}} error={{.State.Error}}' \
      "${MYSQL_CONTAINER}" 2>&1
    echo "test_containers=$(docker ps -q --filter label=org.testcontainers=true 2>/dev/null | wc -l | tr -d ' ')"
    docker logs --tail 40 "${MYSQL_CONTAINER}" 2>&1
  } > "${out}"
  head -3 "${out}"
}

# After a dockerTest package: the peak connection count and server memory (max_connections is sized from
# them, measurement.env), then every spec database goes and the counters start again for the next package.
measure_mysql_after_package() {
  local label="$1" out="${MEASURE_DATA}/mysql.tsv" used mem dropped
  [ -f "${out}" ] || printf 'label\ttime\tmax_connections_errors\tmax_used_connections\tmem_usage\tdropped_databases\n' > "${out}"
  used="$(measure_mysql_sql "SHOW GLOBAL STATUS WHERE Variable_name IN ('Max_used_connections','Connection_errors_max_connections')" \
    | sort | awk '{ printf "%s\t", $2 }')"
  mem="$(docker stats --no-stream --format '{{.MemUsage}}' "${MYSQL_CONTAINER}" 2>/dev/null)"
  dropped="$(measure_mysql_sweep all)"
  measure_mysql_sql "FLUSH STATUS" >/dev/null
  printf '%s\t%s\t%s%s\t%s\n' "${label}" "$(date -u +%FT%TZ)" "${used}" "${mem}" "${dropped}" >> "${out}"
}

# LoadtestSeedDockerTest keeps its own small-buffer container (its assertion needs that server setting); with
# Ryuk off nothing removes it when PIT kills a worker mid-test, so containers of that kind started during this
# run are removed here: all of them after a package, or with [min age in s] only those older than that while
# the package runs.
measure_remove_test_containers() {
  local min_age="${1:-}" id created now
  now="$(date +%s)"
  while IFS= read -r id; do
    [ -n "${id}" ] || continue
    created="$(docker inspect -f '{{.Created}}' "${id}" 2>/dev/null | cut -c1-19)"
    created="$(date -j -u -f '%Y-%m-%dT%H:%M:%S' "${created}" +%s 2>/dev/null || echo 0)"
    [ "${created}" -ge "${MEASURE_STARTED_EPOCH}" ] || continue
    [ -z "${min_age}" ] || [ $((now - created)) -ge "${min_age}" ] || continue
    docker rm -f -v "${id}" >/dev/null
  done < <(docker ps -aq --filter label=org.testcontainers=true --filter "ancestor=${MYSQL_IMAGE}" 2>/dev/null)
}

# Gradle forks a single-use daemon that may leave the script's process group, and PIT's JVMs are its children,
# so their command lines (this checkout's build paths and PIT's main class) find them too.
measure_stop_gradle() {
  [ -n "${MEASURE_GRADLE_PGID:-}" ] && kill -TERM -- "-${MEASURE_GRADLE_PGID}" 2>/dev/null
  pkill -TERM -f "${MEASURE_REPO}/build/.*org\.pitest" 2>/dev/null
  measure_stop_minions
}

# PIT's worker JVMs take their arguments from a temporary file (java @file), so no command-line match above sees
# them, and they outlive a stopped package with init as parent: four stopped at 15:07 were still up at 20:20
# (2026-12-14), and their Ryuk containers with them. Their working directory is this checkout.
measure_stop_minions() {
  local pid
  for pid in $(pgrep -f 'org\.pitest\.mutationtest\.execute\.MutationTestMinion' 2>/dev/null); do
    lsof -a -p "${pid}" -d cwd -Fn 2>/dev/null | grep -qxF "n${MEASURE_REPO}" && kill -TERM "${pid}" 2>/dev/null
  done
}

measure_cleanup() {
  measure_stop_gradle
  [ -n "${MEASURE_MYSQL_STARTED}" ] && docker rm -f -v "${MYSQL_CONTAINER}" >/dev/null 2>&1
  MEASURE_MYSQL_STARTED=""
  measure_remove_test_containers
  measure_remove_daemon_logs
  [ -n "${MEASURE_WATCH_PID:-}" ] && kill "${MEASURE_WATCH_PID}" 2>/dev/null
  rm -f "${MEASURE_DAEMON_MARK}"
}

measure_start_disk_watch() {
  bash "${MEASURE_HERE}/disk_watch.sh" "$$" &
  MEASURE_WATCH_PID=$!
}

measure_target() {
  if [ "$1" = "_root" ]; then echo "com.dogGetDrunk.meetjyou.MeetjyouApplication*"
  elif [ "$1" = "loadtest" ]; then echo "com.dogGetDrunk.meetjyou.loadtest.*"
  else echo "com.dogGetDrunk.meetjyou.$1.*"; fi
}

measure_packages() {
  local d
  if [ "$1" = "gatlingTest" ]; then echo loadtest; return; fi
  for d in src/main/java/com/dogGetDrunk/meetjyou/*/; do basename "${d}"; done
  echo _root
  [ "$1" = "dockerTest" ] && echo loadtestdata
}

# measure_run_package <label> <source set> <engine> <package> <timeout pct> <mode> [gradle -P args ...]
#   mode: main | rehearsal | diagnostic. Diagnostic runs never stop early and never fail on limits or skips.
# Streams PIT through stream_filter.py, summarizes the report, deletes it, writes the .done file and a runs.tsv
# row. Returns 0, EXIT_EARLY_STOP, EXIT_BREACH, 3 (skipped test off the allowlist) or Gradle's failure code.
measure_run_package() {
  local label="$1" source_set="$2" engine="$3" pkg="$4" timeout_pct="$5" mode="$6"
  shift 6
  local fingerprint report kept state fifo started status filter_status summary_status skip_status diag_flag=()
  fingerprint="$(measure_fingerprint)"
  report="${PIT_REPORTS}/${source_set}-${engine}-${label}"
  kept="${MEASURE_LOGS}/${label}.log"
  state="${MEASURE_LOGS}/${label}.state.json"
  [ "${mode}" = "diagnostic" ] && diag_flag=(--diagnostic)
  local args=(pitest --no-daemon -q --no-build-cache
    "-PpitestSourceSet=${source_set}" "-PpitestEngine=${engine}" "-PpitestTargets=$(measure_target "${pkg}")"
    "-PpitestReportSuffix=-${label}" -PpitestVerbose
    "-PpitestThreads=${PIT_THREADS}" "-PpitestHeap=${PIT_HEAP}" "-PtestContextCacheMax=${TEST_CONTEXT_CACHE_MAX}"
    "$@")
  # A package whose real detections outlast the default time limit gets its own (PIT_TIMEOUT_CONST_MS_<pkg>).
  local timeout_var="PIT_TIMEOUT_CONST_MS_${pkg}"
  [ -n "${!timeout_var:-}" ] && args+=("-PpitestTimeoutConst=${!timeout_var}")
  # A server that went down in the previous package is started again (new address), not reused.
  if [ "${source_set}" = "dockerTest" ] && [ -n "${MEASURE_MYSQL_STARTED}" ] && ! measure_mysql_running; then
    measure_start_mysql || return 1
  fi
  [ "${source_set}" = "dockerTest" ] && args+=(${MEASURE_MYSQL_ARGS[@]+"${MEASURE_MYSQL_ARGS[@]}"})
  rm -rf "${report}"
  fifo="$(mktemp -u)"; mkfifo "${fifo}"
  started="$(date -u +%FT%TZ)"
  # PIT writes to the pipe itself (-PpitestOutput), so Gradle's daemon log never holds its output; Gradle's own
  # lines go to a small file.
  args+=("-PpitestOutput=${fifo}")
  # This script holds the pipe open itself (fd 7), so neither side blocks on open: when Gradle fails before PIT
  # opens the pipe, closing fd 7 still gives the filter its end of input instead of leaving it waiting forever.
  # Both children close their inherited fd 7; a copy left open in either would keep the pipe from ever ending.
  exec 7<>"${fifo}"
  python3 -I "${MEASURE_HERE}/stream_filter.py" "${kept}" "${state}" "${timeout_pct}" \
    ${diag_flag[@]+"${diag_flag[@]}"} < "${fifo}" 7>&- &
  local filter_pid=$!
  set -m
  # Ryuk is off: its connection failed now and then at the start of a package (plan and _root control
  # rehearsal, 2026-12-15: "Could not connect to Ryuk"), which fails LoadtestSeedDockerTest without any
  # mutant and rejects the package. A worker that lives on removes its own container after the spec class
  # (MeasurementTestContainers); measure_follow removes the ones a killed worker left (ORPHAN_CONTAINER_AGE_S).
  TESTCONTAINERS_RYUK_DISABLED=true ./gradlew "${args[@]}" > "${MEASURE_LOGS}/${label}.gradle.log" 2>&1 7>&- &
  MEASURE_GRADLE_PGID=$!
  set +m
  echo "${MEASURE_GRADLE_PGID}" > "${MEASURE_LOGS}/gradle.pgid"
  MEASURE_MYSQL_DOWN=""
  measure_follow "${filter_pid}" "${label}" "${source_set}"
  wait "${filter_pid}"; filter_status=$?
  wait "${MEASURE_GRADLE_PGID}"; status=$?
  MEASURE_GRADLE_PGID=""
  # Workers and test containers never carry over into the next package.
  measure_stop_minions
  measure_remove_test_containers
  rm -f "${fifo}" "${MEASURE_LOGS}/gradle.pgid"
  measure_remove_daemon_logs
  [ "${source_set}" = "dockerTest" ] && [ -z "${MEASURE_MYSQL_DOWN}" ] && measure_mysql_after_package "${label}"
  python3 -I "${MEASURE_HERE}/check_skipped.py" "${kept}" > "${MEASURE_DATA}/summary/${label}-skipped.json"
  skip_status=$?
  python3 -I "${MEASURE_HERE}/pit_summary.py" "${report}" "${MEASURE_DATA}/matrix/${label}.json.gz" \
    "${MEASURE_DATA}/summary/${label}.json" "${timeout_pct}" ${diag_flag[@]+"${diag_flag[@]}"}
  summary_status=$?
  rm -rf "${report}"
  local outcome="ok"
  [ "${status}" -ne 0 ] && outcome="gradle-exit-${status}"
  [ "${summary_status}" -ne 0 ] && outcome="summary-exit-${summary_status}"
  [ "${skip_status}" -ne 0 ] && [ "${mode}" != "diagnostic" ] && outcome="skipped-off-allowlist"
  [ "${filter_status}" -eq "${EXIT_EARLY_STOP}" ] && outcome="early-stop"
  [ -n "${MEASURE_MYSQL_DOWN}" ] && outcome="mysql-down"
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "${label}" "${source_set}" "${engine}" "${pkg}" "${mode}" \
    "${fingerprint}" "${started}" "$(date -u +%FT%TZ)" "${outcome}" "${args[*]}" \
    | sed 's/measurementMysqlPassword=[^ ]*/measurementMysqlPassword=***/' >> "${MEASURE_DATA}/runs.tsv"
  if [ "${outcome}" = "ok" ]; then
    printf '{"fingerprint":"%s","label":"%s","finished":"%s"}\n' "${fingerprint}" "${label}" "$(date -u +%FT%TZ)" \
      > "${MEASURE_DATA}/done/${label}.done"
  fi
  echo "${label} ${outcome}"
  case "${outcome}" in
    ok) return 0 ;;
    early-stop) return "${EXIT_EARLY_STOP}" ;;
    skipped-off-allowlist) return 3 ;;
    summary-exit-${EXIT_BREACH}) return "${EXIT_BREACH}" ;;
    *) return 1 ;;
  esac
}

# measure_run_passes: same arguments as measure_run_package. A dockerTest package runs in two passes: the shared
# pass without PIT_SOLO_SPECS, then those specs alone on one worker, labelled <label>.solo. The analysis merges
# the two matrices by mutant (pit_matrix.py merge_mutants), so the packages' results are the same mutants with
# every test. In main mode a pass whose .done file holds the fingerprint is skipped, and a failed shared pass
# stops there; rehearsal and diagnostic modes run both passes. Returns the first non-zero status.
measure_run_passes() {
  local label="$1" source_set="$2" engine="$3" pkg="$4" timeout_pct="$5" mode="$6"
  shift 6
  local status=0 solo_status=0
  if [ "${source_set}" != "dockerTest" ] || [ -z "${PIT_SOLO_SPECS:-}" ]; then
    measure_run_one_pass "${label}" "${source_set}" "${engine}" "${pkg}" "${timeout_pct}" "${mode}" "$@"
    return
  fi
  measure_run_one_pass "${label}" "${source_set}" "${engine}" "${pkg}" "${timeout_pct}" "${mode}" "$@" \
    "-PpitestExcludedTests=${PIT_SOLO_SPECS}" || status=$?
  [ "${status}" -ne 0 ] && [ "${mode}" = "main" ] && return "${status}"
  measure_run_one_pass "${label}.solo" "${source_set}" "${engine}" "${pkg}" "${timeout_pct}" "${mode}" "$@" \
    "-PpitestTests=${PIT_SOLO_SPECS}" -PpitestThreads=1 || solo_status=$?
  [ "${status}" -ne 0 ] && return "${status}"
  return "${solo_status}"
}

measure_run_one_pass() {
  if [ "$6" = "main" ] && measure_is_done "$1"; then echo "skip $1 (done)"; return 0; fi
  measure_run_package "$@"
}

# Waits until Gradle or the filter ends. The filter ending first means an early stop (or a crash): Gradle is
# stopped. Gradle ending first: fd 7 is closed so the filter reads to the end of the pipe and exits.
# While a dockerTest package runs, it drops the spec databases of exited workers about once a minute
# (measure_mysql_sweep), writes a watch row, and stops the package as soon as the shared server is down.
measure_follow() {
  local filter_pid="$1" label="$2" source_set="$3" ticks=0
  while kill -0 "${filter_pid}" 2>/dev/null && kill -0 "${MEASURE_GRADLE_PGID}" 2>/dev/null; do
    sleep 2
    ticks=$((ticks + 1))
    [ $((ticks % HEAP_WATCH_TICKS)) -eq 0 ] && measure_heap_watch "${label}"
    [ "${source_set}" = "dockerTest" ] || continue
    if [ $((ticks % MYSQL_SWEEP_TICKS)) -eq 0 ]; then
      measure_mysql_sweep dead >/dev/null
      measure_remove_test_containers "${ORPHAN_CONTAINER_AGE_S}"
    fi
    [ $((ticks % MYSQL_WATCH_TICKS)) -eq 0 ] || continue
    measure_mysql_watch "${label}"
    if ! measure_mysql_running; then
      MEASURE_MYSQL_DOWN=1
      measure_mysql_down "${label}"
      measure_stop_gradle
      break
    fi
  done
  if ! kill -0 "${filter_pid}" 2>/dev/null; then
    measure_stop_gradle
  fi
  exec 7>&-
}

# A package is done when its .done file carries the current fingerprint (spec REQ-007).
measure_is_done() {
  local done_file="${MEASURE_DATA}/done/$1.done"
  [ -f "${done_file}" ] && grep -qF "\"fingerprint\":\"$(measure_fingerprint)\"" "${done_file}"
}

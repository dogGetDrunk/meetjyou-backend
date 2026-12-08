#!/usr/bin/env bash
# Usage: monitor.sh start <out-prefix> | stop <out-prefix>
# Records app and DB vmstat (timestamped), app docker stats and DB status counters for one repetition.
set -u
cmd=$1; prefix=$2
pidfile="$prefix.monitor.pids"
if [ "$cmd" = start ]; then
  ssh meetjyou-web 'vmstat -t 5' > "$prefix.app.vmstat.txt" 2>&1 & echo $! > "$pidfile"
  ssh meetjyou-db 'vmstat -t 5' > "$prefix.db.vmstat.txt" 2>&1 & echo $! >> "$pidfile"
  ( while true; do
      echo "$(date -u +%FT%TZ) $(ssh meetjyou-web 'docker stats --no-stream --format "{{.Name}} {{.CPUPerc}} {{.MemUsage}}" spring_boot' 2>&1)"
      sleep 30
    done ) > "$prefix.app.dockerstats.txt" & echo $! >> "$pidfile"
  ( while true; do
      echo "$(date -u +%FT%TZ) $(MYSQL_PWD="$(cat ~/.meetjyou-lt-db-password)" mysql -h127.0.0.1 -P13306 -ult_data -N -e "SHOW GLOBAL STATUS WHERE Variable_name IN ('Innodb_buffer_pool_reads','Innodb_buffer_pool_read_requests','Threads_running','Threads_connected')" 2>/dev/null | tr '\t\n' '= ')"
      sleep 30
    done ) > "$prefix.db.status.txt" & echo $! >> "$pidfile"
  echo "monitor started: $(tr '\n' ' ' < "$pidfile")"
else
  while read -r p; do pkill -P "$p" 2>/dev/null; kill "$p" 2>/dev/null; done < "$pidfile"
  rm -f "$pidfile"
  echo "monitor stopped"
fi

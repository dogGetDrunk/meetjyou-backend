#!/usr/bin/env bash
# Pre-repetition DB stability: 6 samples, 10s apart. Threads_running counts this query and the event scheduler daemon,
# so <= 2 means no other statement is running at that moment (lt_data lacks PROCESS, so processlist only shows itself).
for i in 1 2 3 4 5 6; do
  echo "$(date -u +%TZ) $(MYSQL_PWD="$(cat ~/.meetjyou-lt-db-password)" mysql -h127.0.0.1 -P13306 -ult_data -N -e "SHOW GLOBAL STATUS LIKE 'Threads_running'" 2>/dev/null | tr '\t' '=')"
  [ $i -lt 6 ] && sleep 10
done

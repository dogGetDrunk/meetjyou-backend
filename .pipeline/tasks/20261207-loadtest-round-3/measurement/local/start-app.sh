#!/usr/bin/env bash
# Usage: start-app.sh <active-processor-count>  -- (re)starts the local app jar on :8080
pad=<scratch>
repo=/Users/serendipity/projects/meetjyou-backend-tasks/20261207-loadtest-round-3
pkill -f "meetjyou-0.0.1-SNAPSHOT.jar"; pkill -f "app-pool" ; sleep 3
cd "$repo"
GOOGLE_APPLICATION_CREDENTIALS=<scratch>/fake-firebase.json nohup java -XX:ActiveProcessorCount=$1 -Xmx1g -jar ${JAR:-build/libs/meetjyou-0.0.1-SNAPSHOT.jar} \
  --spring.profiles.active=dev --spring.config.additional-location=file:$pad/application-lt.yml \
  > $pad/app-apc$1.log 2>&1 &
for i in $(seq 1 60); do grep -q "Started MeetjyouApplicationKt" $pad/app-apc$1.log && { echo "app up (apc=$1)"; exit 0; }; grep -q "APPLICATION FAILED\|Application run failed" $pad/app-apc$1.log && { echo failed; exit 1; }; sleep 3; done; echo timeout; exit 1

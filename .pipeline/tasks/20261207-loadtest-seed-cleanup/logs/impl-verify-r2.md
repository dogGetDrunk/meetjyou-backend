## Closure

- V-r1-01: closed — `src/loadtestData/kotlin/com/dogGetDrunk/meetjyou/loadtestdata/TableReport.kt:74` prints `real before` and `real present` next to `synthetic`, `real missing` and `real new`. The values come from `TableReport.kt:61` (snapshot size, and snapshot size minus missing). `src/dockerTest/java/com/dogGetDrunk/meetjyou/loadtestdata/LoadtestCleanupDockerTest.kt:45` checks each cleanup table's post-cleanup line. `LoadtestCleanupDockerTest.kt:147` checks the refused case. `docs/ops/loadtest-data.md` §5 describes the same five columns.
- V-r1-02: closed — `src/loadtestData/kotlin/com/dogGetDrunk/meetjyou/loadtestdata/Seeder.kt:101` now takes `ANALYZE TABLE` from the `analyze-tables` template in `seed.sql`. `TableReport.kt:41` and `TableReport.kt:48` fill the `count-matching`, `count-not-matching` and `keys-not-matching` templates in the new `report.sql`. A search of `src/loadtestData/kotlin` finds no SQL statement keyword left in the Kotlin code. `src/test/java/com/dogGetDrunk/meetjyou/convention/LoadtestDataSqlLocationTest.kt:256` guards this.

No defects found.

## Follow-ups

- `LoadtestDataSqlLocationTest` matches line by line, and only where a literal opens with a statement keyword. It would miss a statement inside a multi-line raw string whose keyword sits on a later line.
- The tests that pin both fixes are in `src/dockerTest`. The task gate runs only `./gradlew test build`, so the gate does not run them.

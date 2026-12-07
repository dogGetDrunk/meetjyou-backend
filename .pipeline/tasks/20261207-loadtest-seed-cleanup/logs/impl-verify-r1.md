### V-r1-01 Cleanup's final report does not print the real rows still present per table

- **Kind:** acceptance criterion not met, and an intent line not carried out.
- **Grounds:** REQ-003 requires the post-delete report to show, per table, four things: "fake count (must be 0), snapshot real rows still present, snapshot real rows missing (listed by key), real rows created during the run (count, informational)". The code prints only three columns: `synthetic`, `real missing` and `real new`. See `TableReport.printDiffs` in `src/loadtestData/kotlin/com/dogGetDrunk/meetjyou/loadtestdata/TableReport.kt` (diff lines 1716-1722). `RealRowDiff` holds no count of rows still present (diff line 1672). `docs/ops/loadtest-data.md` §5 describes the same three columns (diff line 138).
- **Decision broken:** REQ-003 (AT-003). Intent 포함 범위, 확인 line: "표별 가짜 행 수(정리 뒤 0)와 실제 행 수(정리 전후 같음)를 출력".
- **Impact:** After cleanup, the report has no real-row number per table. An operator cannot read "real rows before = real rows after" from the output. The intent asks the tool to show that by numbers per table. Only the missing count and the new count are shown.

### V-r1-02 Some SQL the tool sends is built in Kotlin, not kept in the SQL resource files

- **Kind:** a fixed interface that differs from the code. The operating document also states otherwise.
- **Grounds:**
  - The spec's Fixed interfaces say "SQL in `src/loadtestData/resources/loadtestdata/*.sql`". The intent says "SQL은 파일로 분리".
  - `Seeder.dataSize` builds `ANALYZE TABLE ...` in code (diff lines 1517-1522).
  - `TableReport.counts`, `fakeCounts` and `realKeys` build their `SELECT COUNT(*) FROM ... WHERE ...` and `SELECT CONCAT_WS(...) FROM ... WHERE NOT (...)` statements in code. Only the predicates come from `closure.sql` (diff lines 1680-1695).
  - `docs/ops/loadtest-data.md` claims "실제로 보내는 SQL은 `src/loadtestData/resources/loadtestdata/*.sql` 에 그대로 있음" (diff line 47).
- **Decision broken:** spec Fixed interfaces (Code). Intent 선택지, 도구 형태: "SQL은 파일로 분리".
- **Impact:** Every DELETE and INSERT is in the files. But an operator who reviews only the files before a production run does not see the `ANALYZE TABLE` the seed runs on every cleanup table. The document itself warns that `ANALYZE TABLE` flushes the table definition cache on the production DB. The document's "그대로 있음" claim is therefore false.

## Follow-ups

- In `LoadtestSeedDockerTest`, the small-buffer-pool container is stopped only in the last `Then`. If an earlier assertion fails, the container stays running until the JVM exits.
- `LoadtestCleanupDockerTest` checks that the fixture covered every cleanup table inside the post-cleanup `Then`, while AT-002 says "before cleanup". The recorded key sets are fixed when rows are inserted, so the check means the same thing. Only its position differs.

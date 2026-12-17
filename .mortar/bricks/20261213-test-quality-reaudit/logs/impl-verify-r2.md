## Closure

- V-r1-01: closed — `src/dockerTest/java/com/dogGetDrunk/meetjyou/support/MeasurementMySqlResetListener.kt:56` returns before `clearAllMocks()` unless `MEASUREMENT_RUN` is set, and `executionStarted` also returns at its first statement (`MeasurementMySqlResetListener.kt:26`). Pool closing moved to `src/dockerTest/java/com/dogGetDrunk/meetjyou/support/PlaceDbPoolsListener.kt:367`, and the report now says so (`docs/testing/test-quality-audit.md:660`). Reproducing test: `src/dockerTest/java/com/dogGetDrunk/meetjyou/support/MeasurementListenersRegularRunDockerTest.kt:238`
- V-r1-02: closed — `.mortar/bricks/20261213-test-quality-reaudit/analysis/run_kover.sh:14` refuses to start through the shared `measure_require_gate_fingerprint` (`.mortar/bricks/20261213-test-quality-reaudit/analysis/measure_lib.sh:24`), which compares against the gate's `고정 지문` line (`analysis/gate-log.md:37`). Kover was re-run on the gate fingerprint `d3195ed7ed3c273e` (`analysis/data/runs.tsv:249`). The earlier rows are marked `superseded` (`analysis/data/runs.tsv:246`). The human decision is recorded (decisions.md V-r1-02 row, "관문 커밋에서 재측정", and `analysis/gate-log.md:52`)
- V-r1-03: closed — `docs/testing/test-quality-audit.md:661` begins the limits-section list of dockerTest specs that read server-wide state, one line per category: lock waits, schema info, InnoDB status, statement digests and buffer-pool counter, each with how it is scoped (lines 661-665)
- V-r1-04: closed — `.mortar/bricks/20261213-test-quality-reaudit/decisions.md:34` records the human decision to run the `artifact-check` judgement code once in headless Chromium at five widths, with 0 findings after the fix. The table fix is in the generator (`.mortar/bricks/20261213-test-quality-reaudit/analysis/build_report.py:416`) and the HTML (`docs/testing/test-quality-audit.html:80`). The generator test is updated (`.mortar/bricks/20261213-test-quality-reaudit/analysis/test_analysis.py:227`), and `result.md:45` no longer reports the check as skipped

No defects found.

## Follow-ups

- In a measurement run, `MeasurementListenersRegularRunDockerTest` calls `clearAllMocks()` through the listener while its own spec is still running. Today that is harmless, because the spec holds no other MockK stubs. A later stub added to this spec would be wiped mid-spec in measurement runs only.

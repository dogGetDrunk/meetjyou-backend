### V-r1-01 The dockerTest measurement listener does work in regular `dockerTest` runs instead of returning at its first statement

- **Kind:** an accepted critique item not implemented, plus a silent reversal (the docs say the opposite of what the code does).
- **Grounds:** In `src/dockerTest/java/com/dogGetDrunk/meetjyou/support/MeasurementMySqlResetListener.kt`, `executionFinished` calls `PlaceDbPools.closeAll()` and `clearAllMocks()` for every spec-class container (diff.patch lines 1867-1871). It does this before the `if (!MeasurementContextRegistry.MEASUREMENT_RUN) return` guard (diff.patch line 1872), so both calls also run in a plain `./gradlew dockerTest` with no measurement property. The text still claims the listener is a no-op:
  - The class KDoc says "A regular `dockerTest` run returns at the first statement" (diff.patch line 1827).
  - `result.md` says "측정 속성이 없는 평소 실행에서는 첫 문장에서 반환".
  - The report's limits section (`docs/testing/test-quality-audit.md:659`) says "평소 실행에서는 아무것도 하지 않는 측정 전용 리스너".
  - The spec-changelog row (2026-12-15) records the `clearAllMocks()` addition as "측정 리스너가 스펙 클래스가 끝날 때마다 MockK `clearAllMocks()` 를 부름". It records no decision to run it outside measurement runs.
- **Decision broken:**
  - C-r1-13 (decisions.md): "측정 프로퍼티가 없으면 리스너가 첫 문장에서 반환해 DB와 빈에 접근하지 않음을 코드로 보장".
  - REQ-005 acceptance criterion: "측정 프로퍼티가 없으면 리스너가 첫 문장에서 반환해 DB와 빈에 접근하지 않음(코드)".
- **Impact:**
  - The regular CI `dockerTest` path now clears every MockK mock in the JVM after each spec class and closes connection pools. That changes CI test behaviour beyond the declared no-op.
  - A spec whose companion or class-init MockK stubs were set up before an earlier spec ended can lose those stubs. The place module rules already warn that `clearAllMocks()` wipes stubs.
  - The C-r1-13 guarantee, that a regular run is unaffected, is reported as met when it isn't.

### V-r1-02 Kover main runs started on a measurement fingerprint different from the gate-locked one, and `run_kover.sh` has no fingerprint guard

- **Kind:** silent reversal (the deviation is explained away in the gate log, with no recorded human decision) and an acceptance criterion not met.
- **Grounds:**
  - `analysis/gate-log.md:37` locks the fingerprint `d3195ed7ed3c273e`.
  - `analysis/gate-log.md:48` records that Kover ran on fingerprint `7af5a7d7dddffcaa`. The reason given: `build.gradle.kts` gained the `-PmeasurementSettings` switch after the gate, and `diag_runs.sh` was rewritten. The log then argues this does not count as a re-measure.
  - `analysis/run_kover.sh` never compares the current fingerprint with the gate's fixed value. It only writes it into `runs.tsv` (line 33). By contrast, `run_pitest.sh` lines 17-20 refuse to start on a mismatch.
  - decisions.md has no `사람 결정` line for changing the measurement definition after the gate.
- **Decision broken:**
  - REQ-007 says "순서: … → Kover 셋" and, per package, "시작 전: 측정 정의 지문이 관문 고정값과 같지 않으면 시작하지 않음(SC13을 기계적으로 지킴)".
  - REQ-007 also says "측정 정의를 고쳐야 하면 SC13 위반이므로 사람에게 알림".
  - C-r1-05 says "관문 통과 뒤 추가 인자는 거부".
  - Intent SC13 lists "측정용 빌드 설정" as part of the measurement definition that must not change after the gate.
- **Impact:**
  - The SC13 claim that every main-measurement run used the gate-passed definition is false for the three Kover runs.
  - The mechanical guard REQ-007 requires is missing for one of the three main-measurement engines.
  - Whether this definition change is acceptable was decided by the implementer rather than escalated to a human.

### V-r1-03 The report's limits section lacks the list of dockerTest specs that read server-wide state and whether each is scoped

- **Kind:** an accepted critique item not implemented, and an acceptance criterion not met.
- **Grounds:** `docs/testing/test-quality-audit.md` section 6 (lines 651-666) has no such list. A search of the report for `PostListRowsExamined`, `JdbcSessionStateRoundTrip`, `countLockWaits`, `SHOW ENGINE` and `performance_schema` finds nothing. The only related mention is `PlaceSearchCostDockerTest` in section 2.2 (line 28), as the spec run alone. The survey result exists only in spec.md (REQ-004, "서버 전역 상태 조사 결과").
- **Decision broken:**
  - C-r1-01 (decisions.md): "…전수 목록화하고 … 목록은 SC6 한계 절에".
  - REQ-004: "목록은 보고서 한계 절(SC6)".
  - REQ-004 / AT-004 acceptance criterion: "서버 전역 상태를 읽는 스펙 목록과 각 한정 여부".
- **Impact:** Readers of the report can't see which dockerTest assertions could be distorted by other workers on the shared server, or how each was isolated. That is a measurement limit SC6 requires the report to state.

### V-r1-04 The HTML deliverable was not checked with `artifact-check`, and the gap was recorded only as a follow-up

- **Kind:** an acceptance criterion not met, recorded away without a human decision.
- **Grounds:** `result.md` under "남은 후속 작업" says: "HTML 레이아웃 브라우저 검사(`artifact-check`)는 … 못 돌림. 정적 확인(…)만 함". decisions.md has no `사람 결정` or `기각-감수` line for skipping it.
- **Decision broken:** REQ-014 says "이전 REQ-009와 같음(… 수치는 같은 생성기, `artifact-check`, 외부 게시 안 함)".
- **Impact:** `docs/testing/test-quality-audit.html` is merged without the layout check the spec requires: no horizontal overflow, no clipped or overlapping text, no broken Korean wrapping. Skipping a required check needs a human decision, and none is recorded.

## Follow-ups

- `docs/testing/test-quality-audit.md:491` says "시간 초과는 패키지별 최대 1.4%", but the table directly above it (line 481) shows 2.2% for dockerTest Descartes.
- `MeasurementMySqlResetListener` drops unreachable databases when the next class starts. REQ-005 says this should happen "테스트 클래스가 끝날 때". So the last class's databases are left to the script's end-of-package cleanup.
- `result.md` says "기존 dockerTest 스펙 9개". The spec's fixed list of changed spec files has 8, and the other changed files (`LoadtestFixture`, `PlaceDb`) are support files.
- SC5a: production-code covered lines differ by 4 between measurement-on and measurement-off runs for `test` (gate-log line 51, report section 3.3). The report explains the difference, but the criterion is worded as "같다는 비교".

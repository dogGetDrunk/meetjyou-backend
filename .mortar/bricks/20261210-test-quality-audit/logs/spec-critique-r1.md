### C-r1-01 The measurement-only `ddl-auto=create` override would also hit dockerTest and replace its Flyway schema

- **Grounds:** REQ-002 sends the measurement settings to the PIT worker JVM (`jvmArgs`) for every source set. `-PtestContextCacheMax=<n>` defaults to 8, and only `0` turns off "상한과 `ddl-auto` 덮어쓰기". `-PpitestSourceSet=dockerTest` gets no separate rule. The same holds for `-Pkover` ("대상 테스트 태스크에 같은 측정용 설정"). Yet 사전 확인 says dockerTest runs on `ddl-auto=none` + Flyway and that "캐시 상한만으로 충분할 것으로 봄". The intent asks for dockerTest settings to be fitted to dockerTest ("dockerTest 설정에 맞춰").
- **Impact:** A `-Dspring.jpa.hibernate.ddl-auto=create` system property can win over a profile YAML value. Hibernate would then drop and recreate the Flyway tables in the Testcontainers MySQL. MySQL-only objects would be lost: CHECK constraints such as `chk_<table>_single_place` and `chk_user_withdrawn_at`, and the generated column behind `uk_terms_active_type`. dockerTests that exist to guard those objects (`TourContentRefSchemaDockerTest`, `TermsPublishConcurrencyDockerTest`, `UserTermsConsentHistoryDockerTest`) would fail or measure a different schema. The dockerTest mutation scores and the SC5a equivalence would then describe a configuration that never runs in CI.
- **Suggested fix:** Scope the `ddl-auto` override to the `test` source set (H2) only. Give dockerTest the cache cap and stats logging only. State this split in REQ-002 and the Gradle-property interface. Add an acceptance check that the dockerTest PIT and Kover JVM args contain no `ddl-auto`.

### C-r1-02 The skipped-test guard depends on a PIT log format nobody has confirmed

- **Grounds:** REQ-002: "기준 실행에서 건너뛴 테스트는 PIT 로그에서 뽑아 허용 건너뜀 목록과 대조하는 검사 스크립트(`analysis/check_skipped.py`)". P1 only confirmed that the `skipFailingTests` option string exists in the jars. It did not confirm that PIT logs each skipped test by a name the script can parse. The only test planned is a `unittest` with hand-written inputs (one inside the allowlist, one outside).
- **Impact:** Suppose PIT does not log skipped tests by name, or logs them in a format the parser misses. The guard then passes silently, and the intent's protection ("알려진 간헐 실패 테스트 밖의 테스트가 건너뛰어지면 측정 실행을 실패로 끝내는 검사") is gone. That makes SC5a's "그 목록이 허용 목록 밖으로 나가지 않음" impossible to verify.
- **Suggested fix:** In milestone 1, run one uncommitted baseline with a deliberately failing leaf test. Confirm the real log line and freeze it as a fixture for the `unittest`. If PIT gives no per-test name, derive the skipped set another way: Gradle leaf ids minus PIT baseline-executed ids. Record which source was used.

### C-r1-03 The identifier check in the AT-002 acceptance cannot pass as written

- **Grounds:** REQ-002 acceptance requires "행렬의 서로 다른 테스트 식별자 수 = Gradle 테스트 보고서 leaf 수". The PIT matrix only names tests in each mutant's `killingTests` and `succeedingTests`. Some tests never appear in it:
  - tests that cover no mutant (REQ-004's own "커버 0" category)
  - skipped tests (`skipFailingTests`)
  - out-of-scope convention and file-reading tests

  Runs are also split per top-level package (`run_pitest.sh`), so one test's ids are spread over several reports.
- **Impact:** The equality fails by construction for any real code base. Otherwise the implementer has to redefine it silently. REQ-004's denominator ("각 행렬의 leaf 수") and the "커버 0" list also need leaf ids that the matrix cannot supply, and the spec never names where they come from.
- **Suggested fix:** Redefine the check:
  - matrix ids, unioned over package runs, ⊆ Gradle leaf ids after name mapping, with zero unmapped ids
  - Gradle leaves missing from the matrix = 커버 0 ∪ out of scope ∪ skipped, with each part counted

  State that leaf ids and denominators come from the Gradle test reports.

### C-r1-04 The corrected score's test set and coverage differ from the intent and SC5a

- **Grounds:** REQ-007: "통합 행렬에서 허용 건너뜀 목록 클래스만 검출한 변이를 미검출로 바꾼 점수". The intent defines the correction as mutants "간헐 실패 테스트만 잡은" (the flaky test). `PostIdempotencyIntegrationTest` fails deterministically in the PIT shared JVM, and REQ-007 tries to bring it back into measurement. SC5a also requires the corrected score next to "뮤테이션 점수", and SC4 and REQ-003 report those per source set and per package, not only for the combined matrix.
- **Impact:**
  - If the Post test is re-included, its genuine unique kills are counted as noise, which lowers the corrected score with no basis in the intent.
  - The per-source-set and per-package scores have no corrected value, so SC5a is only partly met.
- **Suggested fix:** Define the correction set as the tests shown to be flaky: `AppleInvalidClaimsLoginIntegrationTest`, plus any test the REQ-007 repeat runs prove flaky. Do not reuse the allowlist. Compute the corrected score wherever a score is reported (per source set, per package, combined matrix).

### C-r1-05 REQ-007 never says which runner and heap produce the unbounded and settings-off runs

- **Grounds:** REQ-007 asks for an unbounded (`-PtestContextCacheMax=0`) full `test` baseline with cache stats, and for SC5a baseline runs "측정용 설정 유무로" with line coverage. It does not say whether these are PIT baselines (`pitestHeap`, default 3g) or Gradle `test -Pkover` runs. A Gradle `test -Pkover` run keeps the 1g heap, because SC9 and REQ-002 leave the heap unchanged. The intent records that the full run exhausts the 1g heap (#376). Intent rebuttal 9 calls these "기준 실행", which is PIT terminology, while REQ-002 and REQ-003 measure line coverage with Kover through Gradle.
- **Impact:**
  - A settings-off or unbounded run on the 1g Gradle task can die of OOM before the last cache-stats line, which leaves SC5's context count and SC5a's comparison without data.
  - Proving equivalence under Gradle does not prove it in PIT's shared-JVM runner, and PIT is where the settings actually change scores.
- **Suggested fix:** For each REQ-007 run, name the runner, heap and the property values passed. Do the SC5a equivalence in the runner that produces the scores (PIT baseline), or in both. If a Gradle run needs more heap, raise it only under `-Pkover` and mention it in SC9's verification.

### C-r1-06 The SC9 check (`--dry-run -i`) cannot show test-task system properties or heap, and it skips dockerTest and gatlingTest

- **Grounds:** REQ-002 acceptance: "`-Pkover` 없는 `./gradlew test --dry-run -i` 와 base의 테스트 태스크 설정(시스템 프로퍼티, 힙)이 같음". A dry run does not run task actions, and `-i` does not print a `Test` task's `systemProperties`, `jvmArgs` or `maxHeapSize`. The spec's 용어 section also promises that the regular `dockerTest` and `gatlingTest` tasks stay unchanged, but only `test` is compared.
- **Impact:** The SC9 promise ("평소 `test` 태스크의 설정 ... 바뀌지 않음") would be "verified" by output that never contains the compared values, so a leak of measurement settings into normal tasks would go unnoticed.
- **Suggested fix:** Print the resolved `systemProperties`, `allJvmArgs` and `maxHeapSize` of `test`, `dockerTest` and `gatlingTest` through an uncommitted `--init-script`, on base and on the brick branch, without `-Pkover`. Diff the outputs. Keep the command in the result.

### C-r1-07 Sample selection and manual labels are not reproducible, which breaks SC7 for the precision numbers

- **Grounds:**
  - REQ-004: "무검출과 중복 각각 최대 20개 표본"
  - REQ-005: edge-case candidates "최대 20건", smells "최대 10건"
  - REQ-009: "md와 HTML 수치는 `analysis/data/` 요약에서 같은 스크립트가 생성"

  SC7: "모든 수치는 재실행 가능한 명령과 함께". The spec does not define how samples are drawn (first N, random with seed, stratified) or where the per-sample judgments and grounds are stored.
- **Impact:** The precision values, and the "검출 규칙 신뢰 불가" verdicts that hinge on them, cannot be regenerated or audited by command. That makes them unverifiable under SC7 and outside the md-to-data consistency check.
- **Suggested fix:** Fix a deterministic sampling rule (for example, a seeded random draw in the script). Store the labels and one-line grounds as a data file under `analysis/data/`. Have the report generator compute precision from that file.

### C-r1-08 Descartes source-set scope is left open (main designer to decide)

- **Grounds:** REQ-005: "Descartes 엔진 별도 실행" and milestone 3 "→ Descartes". The spec does not say which source sets it runs on, or whether pseudo-tested methods are judged per source set or across `test`+`dockerTest`. For unique kills, REQ-004 deliberately merges the two because they share main.
- **Impact:** A method that `test` only pseudo-tests may be fully tested by dockerTest. A per-set list would overstate the problem, and a `test`-only list would ignore dockerTest. SC4's "가짜로 테스트된 메서드 목록" therefore has no defined meaning, and run time and memory can't be planned.
- **Suggested fix:** The main designer decides the Descartes scope (which sets, per set and/or combined) and the join rule, and states it in REQ-005.

### C-r1-09 REQ-001 changes more test code than SC9's one-line exception allows

- **Grounds:** SC9 allows exactly one change to test code: "줄 번호 참조 금지 검사의 예외 목록 한 줄은 예외". REQ-001 also adds an entry to `EXCLUDED_EXAMPLES` ("자기 점검 예시 ... 에 `.mortar/bricks/x/spec.md` 를 넣음"), so two lines change. REQ-001 also says the CLAUDE.md text is to be "브릭 폴더로 맞춤" without saying whether the old `.pipeline/tasks/` exemption stays. The intent only says "넣고".
- **Impact:** A literal SC9 check fails. The CLAUDE.md edit could also drop the documented `.pipeline/tasks/` exemption while the code keeps it, so the rule text and the enforced behaviour would diverge.
- **Suggested fix:** Either drop the example line, or record the SC9 reading as a human decision. State that `.pipeline/tasks/` stays exempt in both code and CLAUDE.md, with `.mortar/bricks/` added.

### C-r1-10 REQ-008 has no comparison rule when the defect sits outside mutable bytecode, and its "temporary branch" option conflicts with "uncommitted"

- **Grounds:**
  - REQ-008 compares "결함 위치의 변이가 PIT에서 검출됐는지". Defect B is an H2-pass, MySQL-500 failure, so its cause may be schema, migration or annotation level, which PIT never mutates. The fallback only covers "원인 커밋을 특정할 수 없거나 ... 만들 수 없으면".
  - The method allows "stash 없이 임시 브랜치", which implies commits, while the intent says "커밋하지 않는 임시 작업".
- **Impact:** SC10's "뮤테이션 측정 결과와 비교" has no defined outcome when no mutant exists at the defect location. The implementer would either invent a comparison or skip it. A temporary branch with commits also risks leftover refs, contrary to the intent.
- **Suggested fix:** Define the comparison for the no-matching-mutant case (for example, report "변이로 표현 불가" plus the nearest covered mutants in the same method and whether they were killed). Restrict the method to an uncommitted temporary worktree that is removed afterwards.

### C-r1-01 "Redundant" definition flags both tests when two tests kill the identical mutant set

- **Defect:** REQ-003 defines 중복 as "검출 1 이상이지만 고유 검출 0이고, 검출 집합이 다른 한 테스트의 검출 집합에 포함됨". When tests A and B have equal kill sets, each set is contained in the other. Both tests have 0 unique kills, so both are classified 중복, and the spec gives no tie-break. The same applies to groups of three or more identical sets.
- **Impact:** The headline SC3 ratio (무의미 = 무검출 ∪ 중복) counts tests that cannot all be removed. Removing every test in a group loses the group's kills. In Kotest `BehaviorSpec` suites where several `Then` leaves share one `When` setup, identical kill sets are likely common, so the inflation may be large. The precision sampling would mark these as "실제로 쓸모없음" individually and not catch the problem.
- **Suggested fix:** Pick one of these and pin it with a case in the REQ-003 `unittest`:
  - Count each equal-set group with one representative kept, for example the first by a fixed order.
  - Report a separate "동일 집합 그룹" category, kept apart from strict-subset redundancy.

  The small hand-made matrix ("무검출 1, 중복 1, 고유 1, 커버 0 1") currently has no equal-set case.

### C-r1-02 Test identity in the mutation matrix is unverified (leaf-name collisions, double discovery by two engines)

- **Defect (part 1):** P1 says the Kotest extension records `killingTests`/`succeedingTests` "leaf 이름으로". In `BehaviorSpec`, the same leaf text (for example the same `Then` wording under different `When`s) often repeats within one spec. If the recorded name lacks the full Given/When/Then path, two tests merge into one row.
- **Defect (part 2):** REQ-001 adds both the Kotest PIT plugin and the JUnit5 PIT plugin. The JUnit5 plugin launches the JUnit Platform, and Kotest also runs as a JUnit Platform engine, so the Kotest specs may be discovered and run twice under two different names. The P1 trial ran on the `version` package only and does not show that either case is absent.
- **Impact:** A merged row distorts kill counts. A doubled test makes both copies have 0 unique kills with identical sets, so both are flagged 중복 (compounding C-r1-01). Either one silently corrupts the SC3 ratio and the test lists.
- **Suggested fix:** Add a pre-check to REQ-001/REQ-002 and make it an acceptance criterion:
  - The number of distinct test identifiers in the matrix equals the leaf-test count from the Gradle test report for the same source set.
  - No spec appears under two engine name formats.

  Define the identifier as spec class plus full leaf path.

### C-r1-03 Uniqueness, redundancy and the SC3 denominator are undefined across the three source sets

- **Defect:** REQ-001/REQ-002 run PIT separately per source set (`-PpitestSourceSet=dockerTest|gatlingTest`). REQ-003 computes 고유 검출 and 중복 "from full mutation matrix" without saying which matrix.
- **Impact:** Uniqueness computed per run gives different answers from a merged matrix. A `test` leaf whose only kills are also made by a dockerTest test is "unique" per run and redundant once merged, and the reverse also happens. The SC3 "비율" denominator (전체 leaf 테스트 수) is also undefined: per source set, or all three combined. Either reading changes the reported numbers, so this is an open design choice for the main designer.
- **Suggested fix:** State the choice. Options:
  - Per source set only.
  - A merged matrix keyed by mutant identity (class, method, description, index, mutator), with the per-source-set and merged ratios reported side by side.

  Add a unittest case for whichever is chosen.

### C-r1-04 No rule assigns a test to "측정 범위 밖" versus "커버 0"

- **Defect:** 용어 defines 측정 범위 밖 by example (Konsist, 설정과 배포 파일 검사, 줄 번호 참조 검사 등). REQ-003 counts it separately from "커버한 변이가 0인 테스트". These tests read source or config files instead of running production code, so they also cover 0 mutants. Nothing says how a zero-coverage test is put in one bucket or the other.
- **Impact:** The two counts come from judgement made during implementation, which breaks SC6 (재실행 가능한 명령). It also lets the bucket boundary absorb tests that should count as meaningless or untested.
- **Suggested fix:** Put a fixed rule (an explicit class list or a path/annotation pattern) as a constant in the analysis script and print it in the report. Add a unittest case.

### C-r1-05 PIT mutator set is unspecified, yet REQ-004 categories depend on it

- **Defect:** REQ-001's PIT settings list targets, matrix, timeouts and `avoidCallsTo`, but no mutator group. REQ-004's 검증 누락 category includes "getter ... 제거 생존". Removing a non-void call such as a getter is `NON_VOID_METHOD_CALLS`, which is not in PIT's `DEFAULTS` group. The P1 trial numbers (98 mutants) also came from an unstated set.
- **Impact:** Under defaults, that part of the REQ-004 category is always empty, and the reader can't tell an empty category from a missing measurement. Mutation scores also aren't reproducible or comparable without the mutator list (SC6).
- **Suggested fix:** Name the mutator group or explicit mutators in REQ-001 and in the report's 재실행 절. Make REQ-004's categories reference only mutators in that set.

### C-r1-06 Per-source-set Kover coverage has no defined mechanism

- **Defect:** REQ-002 requires Kover line and branch coverage "test, dockerTest, gatlingTest 별로". The 확정 인터페이스 lists only the default `koverXmlReport` / `koverHtmlReport`. The default total report aggregates every instrumented `Test` task in the project (dockerTest included), and the spec defines no per-task variant, filter or separate invocation.
- **Impact:** The per-source-set table can't be produced as specified. If the default report pulls dockerTest into the graph, it may also need Docker unexpectedly.
- **Suggested fix:** Specify how each source set's coverage is isolated (custom report variants, or a defined invocation per test task) and add it to the 확정 인터페이스.

### C-r1-07 gatlingTest mutation target and scope versus the intent are unclear

- **Defect:** The intent (포함 범위) says Gatling scenarios are analyzed "프로세스 수준" only, while executable Kotlin/Java tests get individual measurement. The spec runs PIT and Kover on `gatlingTest` (P4: 10 Java JUnit5 files) with the target `com.dogGetDrunk.meetjyou.*`, which is production code. The spec doesn't say what those tests exercise. If they test load-scenario helper code outside that package, every gatlingTest leaf lands in "커버 0" and the measurement means nothing. If they test production code, the reading is fine.
- **Impact:** This risks an empty or misleading gatlingTest section, or individual measurement of what the intent placed at process level.
- **Suggested fix:** The main designer should state what the gatlingTest tests cover and set the target classes for that run to match. If they cover only scenario helpers, move them to process-level analysis per the intent and say so in the 한계 절.

### C-r1-08 The CI pipeline-policy check step is in intent scope but missing from REQ-006

- **Defect:** The intent 포함 범위 lists "CI 워크플로(`ci.yml`, `deploy.yml`)와 그 안의 파이프라인 정책 검사 단계". It also says the pipeline policy checks (Python, shell tests) are analyzed "프로세스 수준(무엇을 언제 어떤 기준으로 검사하는가)". REQ-006's minimum item list has no row for that step. "컨벤션 강제" is about detekt and Konsist, and "배포 전후 검증" is about deployment.
- **Impact:** An in-scope part of SC2 has no acceptance criterion and can be left out.
- **Suggested fix:** Add a REQ-006 row for the pipeline-policy check step (what it checks, when it runs, how it blocks a merge), with the same 현황/실무 기준/출처/격차/문제점 columns.

### C-r1-09 md and HTML number consistency is guaranteed for only one side

- **Defect:** REQ-007 accepts "md와 HTML 수치 일치" and guarantees it by "HTML을 md 요약 데이터에서 생성하는 스크립트". Nothing says the md numbers come from the same data. If the md is written by hand, the two files can differ and no check catches it.
- **Impact:** The SC1/AT-007 criterion is unverifiable as written.
- **Suggested fix:** Pick one and state it:
  - Generate both files' numeric sections from `analysis/data/`.
  - Add a script check that pulls the numbers from the md and compares them with the data.

### C-r1-10 Scoring of TIMED_OUT, MEMORY_ERROR and RUN_ERROR mutants, and the cutoff for the dockerTest run, are undefined

- **Defect (statuses):** P2 shows PIT counts `TIMED_OUT` as killed, and even with calibration some genuine timeouts will stay (for example infinite-loop mutants). The spec doesn't say how these, `MEMORY_ERROR` or `RUN_ERROR` count in package scores or in the per-test matrix. For these statuses PIT may not credit a killing test at all.
- **Defect (cutoff):** REQ-001 falls back only when a source-set run is "기술적으로 불가", with no criterion. That leaves open whether a full-matrix dockerTest run over 55 Testcontainers files that does not finish in practical time counts as 불가.
- **Impact:** Unclear handling shifts package scores and per-test unique-kill counts (REQ-003). An undefined cutoff makes the "실행 못 한 대상" part of SC5 a judgement call made during implementation.
- **Suggested fix:**
  - State how each non-KILLED/SURVIVED status is scored, both at package level and per test, and report their counts.
  - Define the cutoff that moves the dockerTest run to the coverage-only fallback and record it in the 한계 절.

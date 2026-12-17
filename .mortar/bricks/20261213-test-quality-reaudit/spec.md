# Spec

> 이전 브릭 `20261210-test-quality-audit` 의 spec(옛 비평 C-r1-01~10 수용분 포함, 브랜치 `origin/brick/20261210-test-quality-audit`)을 이 브릭의 승인된 intent에 맞춰 다시 씀. 이전 spec에서 그대로 가져온 규칙은 `(이전 REQ-NNN)` 으로 표시.

## 사전 확인

- intent 확인한 전제 P1(대조군 리허설: `VOID_METHOD_CALLS` 만으로 `version` 29변이 178초, 대조군 13개), P2(템플릿 복제 약 0.7초 대 Flyway 약 3.6초, 테이블 31개, 외래 키 40개 동일)
- 이전 브릭 최종 측정 정의의 코드: `build.gradle.kts` 의 PIT, Descartes, Kover 블록과 `measurementSystemProperties`, `src/test` 의 `MeasurementContextRegistry`, `MeasurementH2ResetListener`, 등록 파일 2개(`META-INF/services/org.junit.platform.launcher.TestExecutionListener`, `META-INF/spring.factories`). main과의 차이는 이 파일들과 `LineReferenceConventionTest`, `CLAUDE.md` 뿐(2026-12-14 `git diff origin/main...origin/brick/20261210-test-quality-audit --stat`)
- dockerTest DB 준비 현황(2026-12-14 코드 조사)
  - `SharedMySql`(`src/dockerTest/.../support/SharedMySql.kt`): JVM마다 Testcontainers MySQL 컨테이너 하나, 스펙마다 `newDatabase()` 로 빈 DB. 지우지 않음
  - `PlaceDb`: 빈 DB에 Flyway 전체(또는 `target` 버전까지) 적용
  - Spring 스펙 7개는 `@DynamicPropertySource` 로 스펙 전용 DB를 넘기고 `spring.flyway.enabled=true` 로 컨텍스트 기동 때 Flyway 적용, 스펙 DB가 다르므로 스펙마다 컨텍스트가 따로 캐시됨
  - 자기 컨테이너를 직접 띄우는 스펙 3개: `BroadcastConcurrencyDockerTest`, `NotificationOutboxDedupIndexDockerTest`(notification 패키지), `LoadtestSeedDockerTest`(loadtestdata). notification 측정이 Ryuk 오류로 실패한 패키지
  - `ChatPushOutboxDockerTest`: 컴패니언의 DB를 JVM 수명 동안 쓰고 전체 행 수를 단언해서 같은 스펙을 반복 실행하면 두 번째부터 실패
- 이전 측정 실행: 패키지마다 `./gradlew pitest --no-daemon` 한 번(`run_pitest.sh`), PIT 상세 로그를 패키지 로그 파일로 저장(건너뛴 테스트 이름이 상세 로그에만 나옴), 완료 판정은 `mutations.xml` 의 닫는 태그
- 측정 실행은 샌드박스 밖(PIT 작업 JVM 로컬 소켓, Docker 소켓)

## 용어

- 변이, 검출, leaf 테스트, 테스트 식별자, 변이 식별자, 측정 범위 밖 테스트: 이전 spec과 같음(이전 용어 절)
- 대조군 변이: `Intrinsics::checkNotNull*` 호출 제거 변이(컴파일러가 넣은 null 검사라 지워도 동작이 같음). 검출되면 측정 오염의 신호
- 측정 정의: 측정용 빌드 설정, 측정용 지원 코드, 테스트 공용 지원 코드, 시간 한도, 작업 JVM 수, 힙, 변이 연산자(intent SC13). 이 브릭에서 이 값들을 담은 파일은 `build.gradle.kts` 의 측정 블록, `src/measurement` 전체, `src/test/.../support/Measurement*`, `src/dockerTest/.../support/` 와 dockerTest 측정 지원 코드, `analysis/measurement.env`(실행 스크립트가 읽는 값)
- 측정 정의 지문: `build.gradle.kts` 전체, `src/measurement` 전체, `src/test` 의 지원 코드(`support/`)와 리소스 전체, `src/dockerTest` 전체, `analysis/` 의 측정 스크립트(`*.sh`, `stream_filter.py`, `pit_summary.py`, `gate_rules.py`), `analysis/measurement.env`, `analysis/gate-thresholds.md` 의 내용 해시(`analysis/fingerprint.sh`). 실행 스크립트는 `-P`, `-D` 값을 `measurement.env` 에서만 만들고 실제 넘긴 값을 실행 기록에 남김. 관문 통과 뒤 추가 인자는 거부(C-r1-05)
- 진단 실행: 기준 위반이 예상되는 측정 실행(`auth` 되돌림 끔, 캐시 상한 8, 측정 설정 없는 기준 실행). 조기 중단, 관문 판정, 허용 목록 중단에서 빠지고 실패와 건너뜀은 자료로 기록(C-r1-04)
- 파일럿: 관문의 마지막 단계. 본 측정 정의로 패키지 2개(`test` 의 `auth`, `dockerTest` 의 `place`)를 끝까지 돌려 "일어나면 안 되는 일"이 없는지 확인(decisions.md 사람 결정)
- 측정 관련 디스크 사용량: `build/` 아래 측정 산출물(`reports/pitest`, `reports/measure`, `kover`, `test-results`, PIT 임시 파일), 이 브릭 실행이 만든 Gradle 데몬 로그, Docker 디스크 사용 중 측정 시작 시점 대비 증가분(`docker system df` 의 합)

## 요구사항

### REQ-001 줄 번호 참조 검사의 브릭 폴더 예외 (SC9)

- 요구사항: 이전 REQ-001과 같음. `LineReferenceConventionTest` 의 `EXCLUDED_PREFIXES` 에 `.mortar/bricks/`, 자기 점검 예시 `EXCLUDED_EXAMPLES` 에 `.mortar/bricks/x/spec.md`(두 줄), 루트 `CLAUDE.md` 의 같은 규칙 설명에 브릭 폴더를 더함. `docs/testing/` 은 예외 아님
- 수용 기준: 브릭 폴더에 `파일:줄` 이 있어도 `./gradlew test --tests "*LineReferenceConventionTest"` 통과
- 수용 테스트 ID: AT-001
- 테스트: 기존 `LineReferenceConventionTest` 를 고침(예외 예시 한 줄). 이 테스트가 예외 목록을 자기 점검함

### REQ-002 이전 실험 문제점 분석 (SC12)

- 요구사항: 브릭 폴더 `analysis/previous-experiment-review.md`. 이전 브릭 `spec-changelog.md`, `handoff.md`, 보관본 로그와 `timings.tsv` 로 재측정 사건마다 한 행: 날짜, 바꾼 측정 정의, 발견 신호(무엇을 보고 알았나), 다시 잰 범위, 잃은 벽시계 시간(보관본 `*-timings.tsv` 와 로그 시각에서 계산, 계산 못 하면 "미상"), 원인 분류(상태 오염, 환경 충돌, 시간 한도, 성능 설정, 디스크), 그 사건을 미리 막는 이 브릭의 관문 항목(REQ-006, REQ-007 중 어느 것)
- 디스크 절: 보관본의 크기 분해(`du`)와 원인
- 끝나면 보관본(33GB) 삭제 여부를 사람에게 물음(intent 포함 범위). 측정 시작 전에 물음: 지우면 여유 공간이 늘어 관문의 디스크 기준이 달라짐
- 수용 기준: 이전 spec-changelog의 측정 정의 변경 7건과 dockerTest 시간 초과, 컨테이너 반복 기동, Ryuk 실패, 디스크 누적이 모두 행으로 있음
- 수용 테스트 ID: AT-002
- 테스트: 문서라 실행 테스트 없음, 구현 후 검증에서 이전 기록과 대조

### REQ-003 측정 도구와 `test` 측정 정의 (SC9, SC5a)

- 요구사항: 이전 브릭 브랜치의 `build.gradle.kts` 측정 블록과 `src/test` 측정용 지원 코드를 최종 정의 그대로 가져옴(intent 포함 범위의 측정 정의 항목: 메모리 H2 DB 전부 비움(`REGION` 유지), 앱 빈 캐시와 맵, `CacheManager`, `TourQuotaPause`, 장소 적재 가드 되돌림, `server.address=127.0.0.1`, 캐시 상한 없음, 작업 JVM 힙 3g, 실패 테스트 이유 출력 `MEASUREMENT_TEST_FAILED`). 바꾸는 점
  - 변이 연산자를 Gradle 속성 `-PpitestMutators`(기본 `DEFAULTS`)로. 리허설은 `VOID_METHOD_CALLS`
  - 작업 단위 크기를 Gradle 속성 `-PpitestUnitSize`(PIT `--mutationUnitSize`, 기본은 PIT 기본값). Gradle 플러그인 1.19.0에 설정 칸이 없고 실행 때 인자를 통째로 바꾸므로 `JavaExec` 의 인자 제공자로 덧붙임. 시간 한도 보정에 씀(intent 반박 2)
  - 상세 로그(`-PpitestVerbose`)는 유지하되 파일로 저장하지 않음(REQ-008)
  - `-Pkover` 테스트 태스크는 `ignoreFailures=true`(측정 실행에서만), 실패 테스트를 결과 XML에서 뽑아 허용 목록과 대조(REQ-005)
  - `build`, `check`, `test` 의존 경로에 넣지 않음. 평소 테스트 태스크 설정은 바꾸지 않음
- 수용 기준
  - `./gradlew build` 와 `./gradlew dockerTest` 통과, `./gradlew build --dry-run` 에 pitest와 kover 태스크 없음
  - 커밋하지 않는 `--init-script` 로 `test`, `dockerTest`, `gatlingTest` 의 `systemProperties`, `allJvmArgs`, `maxHeapSize`, `ignoreFailures` 를 `-Pkover` 없이 base와 브릭에서 출력한 결과가 같음(이전 C-r1-06)
  - PIT 작업 JVM 인자에 쉼표가 없음(관문 환경 점검이 확인, REQ-006)
- 수용 테스트 ID: AT-003
- 테스트: 기존 테스트 그대로(gate의 `./gradlew build`, `./gradlew dockerTest`). 빌드 설정이라 새 Kotlin 테스트 없음. init-script 비교는 실행 기록

### REQ-004 dockerTest 공용 지원 코드 (SC9, SC13a, SC14)

- 템플릿 DB: `SharedMySql` 에 `newMigratedDatabase()` 추가. JVM에서 처음 부를 때 템플릿 DB 하나에 Flyway 전체를 적용하고, 이후 부를 때마다 템플릿을 복제(테이블마다 `SHOW CREATE TABLE`, 외래 키 검사 끔, 생성 칼럼을 뺀 `INSERT ... SELECT`, Flyway 이력 포함). 템플릿 이름은 스키마 내용으로 정함(마이그레이션 파일 이름과 내용의 해시): 공유 서버에서 다른 JVM이 같은 템플릿을 재사용할 수 있고, 마이그레이션이 바뀌면 새 템플릿이 됨. 템플릿 생성은 `GET_LOCK` 으로 JVM 사이 직렬화
  - 쓰는 곳: Flyway 전체를 적용하던 `PlaceDb()`(target 없음), `@DynamicPropertySource` 로 Flyway를 켜던 Spring 스펙(복제본에는 이력이 있어 Flyway가 검증만 함). `PlaceDb(target)` 과 마이그레이션 자체를 검증하는 스펙은 지금처럼 빈 DB
  - 스펙 파일에서 바뀌는 것은 DB를 얻는 호출 한 줄(`newDatabase()` → `newMigratedDatabase()`)과 그에 딸린 Flyway 호출 제거뿐, 단언과 케이스는 그대로
  - 완료 표시(C-r1-03): Flyway가 성공한 뒤에만 템플릿 안 표시 테이블에 한 행을 씀. 재사용은 표시가 있을 때만, 없으면 잠금 안에서 그 템플릿을 지우고 다시 만듦(작업 JVM이 생성 도중 죽어도 반쯤 만든 템플릿을 복제하지 않음). 표시 테이블은 복제하지 않음
- 서버 전역 상태(C-r1-01): 공유 서버에서는 다른 작업 JVM의 스펙이 같은 서버를 동시에 씀. `performance_schema`, `information_schema`, `SHOW ENGINE` 등 서버 전역 상태를 읽는 dockerTest를 전수 목록화하고, 스키마나 자기 연결로 한정됐는지 확인(`MySqlDatabase.countLockWaits` 는 DB 이름으로 조인해 한정됨). 한정 안 된 것은 지원 코드에서 한정. 목록은 보고서 한계 절(SC6)
- 측정 실행의 공유 컨테이너: 시스템 프로퍼티 `meetjyou.measurement.mysql.url`, `.user`, `.password` 가 있으면 `SharedMySql` 은 컨테이너를 띄우지 않고 그 서버를 씀(측정 실행 스크립트가 `docker run` 으로 MySQL 하나를 띄우고 끝나면 지움, 설정은 `SharedMySql` 의 명령 인자와 같게). 측정 실행에서는 Ryuk를 끔(`TESTCONTAINERS_RYUK_DISABLED=true`, 컨테이너 정리는 스크립트가 함). 평소 `dockerTest` 는 지금과 같음
- SC9 검증 규칙(C-r1-09, 사람 결정): 바뀌는 개별 스펙 파일 목록을 구현 첫 커밋에서 이 절에 고정(`PlaceDb()` 나 Spring Flyway를 쓰는 스펙, 자기 컨테이너 스펙 3개). 그 파일들의 diff는 DB와 컨테이너 준비 줄과 그에 딸린 import만. 단언과 케이스 줄은 0
- 자기 컨테이너를 띄우는 스펙 3개 중 `BroadcastConcurrencyDockerTest`, `NotificationOutboxDedupIndexDockerTest` 는 `SharedMySql` 로 옮김. `LoadtestSeedDockerTest` 의 첫 Given은 버퍼 풀 8M 서버에서 "데이터가 버퍼 풀보다 크다"를 단언하므로 공유 서버(버퍼 풀은 서버 전역 설정)로 옮기면 단언의 전제가 바뀜 → 자기 컨테이너 유지(파일 변경 없음, 두 번째 Given은 이미 `LoadtestDb.migrated()`). 측정 실행에서는 Ryuk가 꺼지므로 실행 스크립트가 끝날 때 `org.testcontainers` 라벨 컨테이너를 지움(REQ-008)
- 바뀌는 개별 스펙 파일 목록(SC9 고정): `chat/ChatMessageOrderDockerTest`, `chat/ChatPushOutboxDockerTest`, `chat/ReadCursorMonotonicDockerTest`, `schema/EntityColumnWidthDockerTest`, `terms/TermsPublishConcurrencyDockerTest`, `user/LoadTestTokenBatchDockerTest`(Spring Flyway 스펙, `newDatabase()` → `newMigratedDatabase()` 한 줄), `notification/BroadcastConcurrencyDockerTest`(컨테이너 줄과 import), `notification/NotificationOutboxDedupIndexDockerTest`(컨테이너, `beforeSpec`/`afterSpec`, 이미지 상수, import). 지원 파일(`support/PlaceDb`, `loadtestdata/LoadtestFixture`)은 SC9 diff 규칙 밖. `@DataJpaTest` 로 Flyway가 자동 적용되는 컴패니언 DB 스펙 18개와 자기 Flyway를 부르는 스펙은 바꾸지 않음(컨텍스트 캐시로 JVM당 한 번, 측정 되돌림은 Flyway 상태로 판단)
- 서버 전역 상태 조사 결과(C-r1-01): 잠금 대기(`countLockWaits`, `BroadcastConcurrencyDockerTest`)와 `information_schema` 조회는 모두 `DATABASE()` 나 DB 이름으로 한정, `PlaceSearchCostDockerTest` 는 자기 스레드로 한정, `PartyAggregateDeadlockDockerTest` 의 `SHOW ENGINE INNODB STATUS` 는 로그 출력만(단언 없음). 한정 안 되는 것은 `events_statements_summary_by_digest` 를 서버 전체로 비우는 `PostListRowsExaminedDockerTest` 와 `JdbcSessionStateRoundTripDockerTest`(읽기는 자기 스키마로 한정하나 다른 작업 JVM의 비우기가 읽기 전에 끼면 값이 사라짐) → 측정 실행에서 두 클래스는 리스너가 서버 잠금(`GET_LOCK`)을 클래스 동안 쥐어 서로 직렬화
- DB 삭제(C-r1-02): `SharedMySql` 이 내준 DB 핸들을 약한 참조로 기억하고, 측정 실행에서 테스트 클래스가 끝날 때 도달할 수 없게 된 핸들의 DB만 지움(컴패니언이 쥔 DB는 남음, 스펙 인스턴스가 만든 DB는 그 인스턴스가 버려진 뒤 지워짐). 평소 `dockerTest` 는 JVM이 끝나면 컨테이너째 사라지므로 그대로
- 수용 기준: `./gradlew dockerTest` 통과, 템플릿 복제본과 Flyway로 만든 DB의 스키마가 같음, 측정 실행에서 컨테이너 생성이 소스 세트 실행당 1회(측정 로그의 `Creating container` 0회와 스크립트의 `docker run` 1회), 서버 전역 상태를 읽는 스펙 목록과 각 한정 여부
- 수용 테스트 ID: AT-004
- 테스트
  - 기존 dockerTest 전부 그대로(템플릿을 쓰는 스펙이 실제로 그 DB로 통과하는 것이 복제 정확성의 1차 증거)
  - 새 dockerTest `SharedMySqlTemplateDockerTest`(support): 복제본과 Flyway 전체 적용 DB의 테이블 목록, 테이블마다 `AUTO_INCREMENT` 를 뺀 `SHOW CREATE TABLE` 정규화 문자열(칼럼, 생성 칼럼 식, 인덱스와 ngram 파서, 외래 키, CHECK, 테이블 옵션), 행 수가 같음(C-r1-10). 완료 표시 없는 템플릿이 있으면 다시 만들어짐(C-r1-03). 기존 테스트는 스키마 동일성을 비교하지 않아 새로 만듦(템플릿이 조용히 다른 스키마를 내도 다른 테스트가 우연히 통과할 수 있음)
  - 공유 컨테이너 경로는 평소 `dockerTest` 에서 돌지 않으므로 리허설 기록(REQ-006)으로 확인

### REQ-005 측정 전용 상태 되돌림과 실패 대조 (SC5, SC5a, SC13)

- `test`: REQ-003으로 가져온 리스너 그대로
- dockerTest: 측정 실행(시스템 프로퍼티 `meetjyou.measurement=reset`)에서만 동작하는 dockerTest 지원 코드를 추가. `MeasurementContextRegistry` 는 새 소스 세트 `measurement`(`src/measurement/kotlin`)로 옮겨 `test` 와 dockerTest 가 함께 참조(복사 대신). 평소 실행의 클래스패스에는 프로퍼티가 없으면 첫 문장에서 반환하는 초기화 클래스 하나가 더해질 뿐이고, 동작이 같은지는 평소 `dockerTest` 전체 통과와 측정 표시 줄 0개로 확인
  - 테스트 클래스가 시작할 때: 살아 있는 컨텍스트의 캐시, 맵, `CacheManager`, `TourQuotaPause`, 장소 적재 가드 되돌림, 그 클래스의 정적 필드(컴패니언)가 쥔 DB를 처음 상태로 되돌림. Flyway 최신 버전까지 간 DB(템플릿 복제본, Spring Flyway가 적용한 DB)는 템플릿 상태로(행 비우고 템플릿 행 다시 복사), 스펙이 특정 버전까지만 올린 DB는 같은 이름으로 지우고 다시 만듦(비우기만 하면 Flyway 이력과 스키마가 남아 두 번째 실행이 첫 실행과 달라짐, C-r1-02), Flyway 이력이 없는 DB(Hibernate가 만든 스키마)는 행만 비움. DB의 주인은 `SharedMySql` 이 DB를 만들 때 호출 스택에서 스펙 클래스의 정적 초기화(`<clinit>`)를 찾아 정함. 스펙 인스턴스가 만든 DB는 실행마다 새로 생기므로 되돌리지 않고 삭제 대상
  - 테스트 클래스가 끝날 때: 도달할 수 없게 된 DB 삭제(REQ-004)
  - 요구 성질: 같은 JVM에서 같은 dockerTest 클래스를 두 번 실행한 결과가 첫 실행과 같음. 위 메커니즘이 이것을 못 지키는 스펙이 나오면 그 스펙에 맞춰 되돌림을 고침(관문 REQ-006 단계 2a로 확인)
- 실패 대조: PIT 기준 실행의 건너뛴 테스트(`check_skipped.py`)와 `-Pkover` 실행의 실패 테스트(Gradle 결과 XML)를 허용 목록(`AppleInvalidClaimsLoginIntegrationTest`, `PostIdempotencyIntegrationTest`)과 대조, 밖이면 실행 스크립트가 실패로 끝남
- 수용 기준: 측정 프로퍼티가 없으면 리스너가 첫 문장에서 반환해 DB와 빈에 접근하지 않음(코드), 평소 `dockerTest` 결과가 같고 측정 로그 줄이 없음(C-r1-13). 측정 실행에서 되돌림 실패 0, 허용 목록 밖 실패 시 스크립트 종료 코드가 0이 아님(진단 실행 제외). `-PmeasurementReset=off` 면 `test` 와 dockerTest 되돌림이 모두 꺼짐
- 수용 테스트 ID: AT-005
- 테스트: 기존 dockerTest 그대로(프로퍼티 없을 때 무동작 확인). 되돌림 동작은 리허설 기록(REQ-006의 `auth` 끔/켬 비교, dockerTest 대조군 검출 수). 대조 함수는 REQ-009 `unittest` 에 케이스(허용 안 1, 밖 1, Gradle 결과 XML 고정 입력 1)

### REQ-006 리허설 관문과 파일럿 (SC13, SC5)

- 관문 기준값 파일 `analysis/gate-thresholds.md` 를 리허설 실행 전에 커밋(SC13). 초기값
  - 대조군: 패키지마다 대조군 KILLED ≤ max(1, 대조군 수의 1%). 이전 최종 정의의 잔여 잡음 2/1,092(0.2%) 근거
  - 시간 초과: 리허설과 시간 한도 보정은 패키지마다 TIMED_OUT ≤ 변이의 2.5%, 파일럿과 본 측정은 5%(SC13a). 리허설은 변이 수가 본 측정의 약 40%라 부하가 가벼워 SC13a 상한의 절반으로 여유를 둠(C-r1-12)
  - 메모리 오류: 패키지마다 MEMORY_ERROR ≤ max(2, 변이의 1%)(이전 최종 정의 2/2,811, 작은 패키지에서 한 건으로 중단되지 않게, C-r1-06)
  - 디스크: 측정 관련 사용량 ≤ 5GB(SC14), 데이터 볼륨 여유 ≥ 10GB
- 순서(모두 `analysis/rehearse.sh` 로)
  1. 환경 점검: Docker 응답과 메모리, 디스크 여유, 작업 JVM 인자에 쉼표 없음, `server.address` 설정 확인, 다른 측정 프로세스 없음, 측정 정의 지문 기록
  2. 대조군 리허설: 모든 소스 세트(`test`, `dockerTest`)의 모든 패키지를 `-PpitestMutators=VOID_METHOD_CALLS` 로. 패키지마다 대조군 수와 KILLED 수, TIMED_OUT, MEMORY_ERROR, 시간. `gatlingTest` 는 대조군이 없으므로 `DEFAULTS` 로 기준 실행 통과와 시간만(intent 반박 6)
  2a. 반복 실행 동일성(C-r1-02): 측정 설정을 켠 dockerTest 태스크에서 모든 dockerTest 클래스를 한 JVM 안에서 두 번 실행(측정 전용 반복 실행 설정), 두 번째 결과가 첫 번째와 같음
  3. 되돌림 비교(SC5, 진단 실행): `auth` 를 `-PmeasurementReset=off` 로 대조군 리허설 1회 더, 켠 결과와 대조군 KILLED 비교
  4. dockerTest 시간 한도 보정: `-PpitestUnitSize=1` 로 작업 JVM 4개가 동시에 뜨는지 로그로 확인한 상태에서, 가장 느린 패키지(`place`)와 `PlaceDb(target)` 나 빈 DB 마이그레이션 검증 스펙이 있는 모든 패키지(코드 조사로 목록화, `partyapplication`, `user` 포함)를 `DEFAULTS` 로 일부 실행. 표본 대상 클래스는 그 스펙들이 덮는 클래스로 고르고 실제로 돈 스펙을 기록(C-r1-08). TIMED_OUT 비율과 테스트 시간 분포. 넘으면 원인(경합, 준비 비용)을 분석해 측정 정의를 고침
  5. 파일럿: 본 측정 정의로 `test` 의 `auth` 와 `dockerTest` 의 `place` 를 끝까지. "일어나면 안 되는 일"(관문 기준 위반, 측정 정의 문제로 인한 재실행, 디스크 기준 위반)이 없으면 통과. 생기면 원인을 분석하고 측정 정의를 고친 뒤 2~5를 영향받는 범위에서 다시(사람 결정)
- 2~5에서 기준을 넘으면 원인 분석 → 측정 정의 수정 → 다시. 이 단계의 재실행은 SC13 집계 밖(관문 통과 전). 사건마다 `analysis/gate-log.md` 에 한 행(무엇이 넘었나, 원인, 고친 것)
- 관문 통과 = 2, 2a, 4, 5 모두 기준 안(3은 진단 실행). 통과 시점의 측정 정의 지문을 `analysis/gate-log.md` 에 고정
- 수용 기준: 기준값 파일의 커밋 시각이 `gate-log.md` 의 첫 리허설 실행 시각보다 앞섬, 통과 기록과 고정 지문
- 수용 테스트 ID: AT-006
- 테스트: 실행 기록. 기준 판정 함수는 REQ-009 `unittest` 에 경계값 케이스(기준 바로 아래, 같음, 바로 위)

### REQ-007 본 측정과 조기 중단 (SC4, SC13, SC13a)

- 순서: `test` gregor → `dockerTest` gregor → `gatlingTest` gregor → Descartes 셋 → Kover 셋. 파일럿 두 패키지는 본 측정 결과로 그대로 씀(지문이 같을 때)
- 패키지마다(`analysis/run_pitest.sh`, 이전 스크립트를 고침)
  - 시작 전: 측정 정의 지문이 관문 고정값과 같지 않으면 시작하지 않음(SC13을 기계적으로 지킴), 디스크 기준 확인
  - 실행 중: PIT 상세 출력을 흘려보내며 결과 줄로 TIMED_OUT, MEMORY_ERROR 수와 대조군 KILLED 수를 셈(`analysis/stream_filter.py`). 분모는 그때까지 처리된 변이 결과 수. 100개 이상 처리된 뒤 비율이 기준의 2배를 넘으면 그 패키지의 Gradle 프로세스를 멈추고 스크립트 종료(조기 중단). 최종 판정은 패키지 끝에 전체 변이 수로 정확한 기준(C-r1-06). 진단 실행은 조기 중단 없음
  - 끝난 뒤: 결과 요약(REQ-008), 완료 표시 파일 `<패키지>.done`(지문, 종료 코드, 시간, 상태별 수 포함). 다음 실행은 `.done` 이 있고 지문이 같으면 건너뜀(intent 반박 11)
- 재실행 집계: `analysis/data/runs.tsv` 에 실행마다 소스 세트, 엔진, 패키지, 지문, 시작과 끝, 종료 코드, 이유. 관문 통과 뒤 지문이 다른 실행 수 = SC13의 "정의를 바꿔 다시 잰 패키지 수", 같은 지문의 같은 패키지 반복 = 환경 재실행(최대 1회)
- 관문 통과 뒤 조기 중단이 나면: 측정을 멈추고 원인 분석. 측정 정의를 고쳐야 하면 SC13 위반이므로 사람에게 알림(intent 성공 기준 판정 문제)
- 수용 기준: 모든 소스 세트, 모든 패키지의 `.done`(SC13a), `runs.tsv` 로 SC13 수치 산출
- 수용 테스트 ID: AT-007
- 테스트: 실행 기록. 결과 줄 파서와 조기 중단 판정은 REQ-009 `unittest` 에 케이스(PIT 결과 줄 고정 입력, 기준 경계)

### REQ-008 디스크 규칙 (SC14)

- 패키지가 끝나면: `mutations.xml` 에서 분석에 쓰는 행렬을 `analysis/data/matrix/<소스 세트>-<엔진>-<패키지>.json.gz`(변이 식별자, 상태, 검출 테스트, 덮은 테스트)로 뽑고, `linecoverage.xml` 요약을 같이 저장한 뒤 그 패키지의 PIT 보고서 폴더(HTML, XML)를 지움
- 상세 로그: 파일로 저장하지 않음. `stream_filter.py` 가 건너뜀 줄, 실패 이유 줄(`MEASUREMENT_TEST_FAILED`), 결과 줄, 오류 줄, Testcontainers 컨테이너 생성 줄, PIT 작업 JVM 시작과 종료 줄, Spring 컨텍스트 캐시 통계 줄(캐시 크기가 새 최댓값일 때만, 최댓값은 상태 파일에)만 `build/reports/measure/<...>.log` 에 남김(패키지당 수 MB 이하 목표, C-r1-07)
- Gradle 데몬 로그: PIT 출력은 Gradle을 거치지 않고 측정 스크립트의 파이프로 직접 감(`-PpitestOutput`), 그래서 일회용 데몬의 로그에 쌓이지 않음. 대비책으로 실행마다 이 체크아웃 경로가 든 데몬 로그 삭제
- Docker: 측정 MySQL은 `docker run --rm`(익명 볼륨까지 지움), 실행 스크립트에 종료와 신호 trap으로 컨테이너 삭제(조기 중단, 디스크 중단에도), 도달 불가 DB 삭제(REQ-004, REQ-005, C-r1-11)
- 감시: `analysis/disk_watch.sh` 가 측정 동안 60초마다 측정 관련 디스크 사용량과 볼륨 여유를 `analysis/data/disk.tsv` 에 기록, 기준을 넘으면 측정 프로세스를 멈춤
- 버린 정의의 결과: 관문 단계에서 지문이 바뀌면 이전 지문의 요약 파일만 `analysis/data/attempts/` 에 남기고 나머지 산출물은 지움
- 수용 기준: `disk.tsv` 최댓값 ≤ 5GB(SC14), 측정 뒤 PIT 보고서 폴더와 원본 상세 로그 0, 데몬 로그 0, `docker ps -a` 와 `docker volume ls` 에 측정 컨테이너와 볼륨 0
- 수용 테스트 ID: AT-008
- 테스트: 실행 기록. 행렬 추출은 REQ-009 `unittest` 에 고정 XML 케이스

### REQ-009 분석 스크립트와 원자료 (SC3, SC4, SC7)

- 이전 브랜치의 `analysis/` 스크립트(`pit_matrix.py`, `smells.py`, `layers.py`, `kover_summary.py`, `ci_history.py`, `build_report.py`, `check_skipped.py`, `test_analysis.py`, 템플릿)를 가져와 행렬 요약 파일(REQ-008)을 입력으로 받게 고침. Python 표준 라이브러리만, `python3 -I`
- 점수 규칙, Kotlin 잡음 분류: 이전 REQ-003과 같음
- 원자료: 커밋하는 것은 작은 요약(행렬 `.json.gz` 를 포함해 브릭 폴더 `analysis/data/` 전체가 100MB를 넘으면 행렬은 커밋하지 않고 재생성 명령만 남김). CI 이력은 다시 받음
- 수용 테스트 ID: AT-009
- 테스트: `analysis/test_analysis.py`(이전 브랜치에서 가져와 고침, 새 Python 코드라 기존 Kotlin 테스트로 확인할 수 없음). 케이스: 상태 집계, 잡음 분류, 행렬 추출, 결과 줄 파서, 로그 보존 목록(C-r1-07), 조기 중단 판정 경계(처리 99개와 100개, 2배 경계), 관문 기준 판정 경계(메모리 오류 하한 포함), 진단 실행의 판정 제외, 허용 목록 대조, 보정 점수, 무의미 판정(REQ-010), 생존 변이 분류, 냄새 규칙. 브릭 폴더 안이라 gate 대상이 아니므로 구현 중 직접 실행하고 결과를 `result.md` 에

### REQ-010 무의미한 테스트, 엣지 케이스, 가짜 테스트, 냄새 (SC3, SC4)

- 이전 REQ-004, REQ-005와 같음(행렬별 정의, 통합 행렬, 표본 규칙과 정밀도, 생존 변이 분류 규칙, Descartes 합산 규칙, 냄새 카탈로그와 정밀도)
- 수용 테스트 ID: AT-010
- 테스트: REQ-009 `unittest`

### REQ-011 테스트 실행 건강 진단 (SC5, SC5a)

- 이전 REQ-007에서 간헐 실패 재현(반복 실행, 와이어 로그)을 뺌(intent 결정)
- 컨텍스트 수: 상한 없는 전체 `test` 기준 실행의 캐시 통계(`size`, `missCount`)와 컨텍스트를 가르는 설정 묶음
- 상한만 걸었을 때 깨지는 테스트(진단 실행): `-PtestContextCacheMax=8` 이고 `ddl-auto` 덮어쓰기와 되돌림이 없는 기준 실행 1회의 실패 목록과 원인
- 공유 상태 목록(SC5): `MeasurementContextRegistry` 와 dockerTest 쪽 되돌림이 다루는 상태를 코드 근거(클래스와 필드)로 나열하고 REQ-006의 `auth` 끔/켬 비교를 붙임
- 동등성(SC5a): 소스 세트마다 측정용 설정 유무로 기준 실행 2회(설정 없는 쪽은 진단 실행, 간헐 실패는 PIT `skipFailingTests` 로 견딤), 통과 테스트 수와 줄 커버리지 표
- 보정 점수: 이전 REQ-007과 같음(보정 집합 = `AppleInvalidClaimsLoginIntegrationTest`)
- `PostIdempotencyIntegrationTest`: 허용 건너뜀 목록, 실행 순서 실패 이유와 시도한 해결 기록(이전 브릭 spec-changelog 2026-12-11 기록 인용, 이 브릭에서 같은지 기준 실행으로 확인)
- 진단 실행도 측정 실행이므로 REQ-005 실패 대조와 REQ-008 디스크 규칙을 따름
- 수용 테스트 ID: AT-011
- 테스트: 보정 점수와 캐시 통계 파싱은 REQ-009 `unittest`. 나머지는 실행 기록

### REQ-012 과거 실제 결함 재현 (SC10)

- 이전 REQ-008과 같음. 이전 브랜치 `analysis/data/past-defects/` 의 diff(`defect-a1-plan-json-key-leak.diff`, `defect-a2-party-time-dependent-hash.diff`, `defect-b-uuid-binary.diff`)를 출발점으로 지금 코드에 다시 적용해 이 브릭에서 다시 실행(결과는 다시 냄)
- 임시 워크트리는 끝나면 제거
- 수용 테스트 ID: AT-012
- 테스트: 실행 기록

### REQ-013 테스트 프로세스 실무 대비 (SC2)

- 이전 REQ-006과 같음. 항목에 "측정 가능성(측정 도구를 돌릴 때 드러난 테스트 격리 문제)"을 더하고, 실무 기준 출처는 2026년 자료 우선
- 수용 테스트 ID: AT-013
- 테스트: 문서라 실행 테스트 없음

### REQ-014 결과물 (SC1, SC6, SC7, SC8, SC11)

- 이전 REQ-009와 같음(`docs/testing/test-quality-audit.md` 와 `.html`, 구성, 개선 방안 금지 검색, 수치는 같은 생성기, `artifact-check`, 외부 게시 안 함)
- 한계 절 추가 항목: 대조군이 없는 측정(`gatlingTest`, Descartes), 측정을 위해 바꾼 테스트 공용 지원 코드(REQ-004)와 그 영향, 남은 대조군 잡음 수
- 수용 테스트 ID: AT-014
- 테스트: 기존 `LineReferenceConventionTest` 그대로, REQ-009 `unittest` 의 md 수치 대조

## 확정 인터페이스

### API 시그니처·DTO

- 없음(제품 코드 변경 없음)

### 테스트 지원 코드

- `SharedMySql.newDatabase(): MySqlDatabase`(그대로), `SharedMySql.newMigratedDatabase(): MySqlDatabase`(새로)
- 시스템 프로퍼티(측정 실행에서만): `meetjyou.measurement`(`reset` 또는 `noreset`, 측정 실행 표시와 되돌림 여부), `meetjyou.measurement.h2ResetUrl`(이전과 같음, 되돌림 켬일 때만), `meetjyou.measurement.mysql.url`, `meetjyou.measurement.mysql.user`, `meetjyou.measurement.mysql.password`
- 반복 실행(관문 2a): Gradle 태스크 `measurementRepeat`(JavaExec, `MeasurementRepeatRun`)가 모든 dockerTest 스펙을 한 JVM에서 두 번 실행하고 실패 목록이 다르면 종료 코드 1

### Gradle 태스크와 속성

- 이전 spec의 속성 전부 + `-PpitestMutators=<연산자>`, `-PpitestUnitSize=<n>`, `-PmeasurementReset=off`(진단 실행, `test` 와 dockerTest 되돌림 끔)
- `./gradlew <테스트 태스크> koverXmlReport -Pkover -x <나머지 테스트 태스크>`(측정 실행에서 `ignoreFailures`)

### 측정 스크립트

- `analysis/rehearse.sh <env|control|repeat|resetoff|calibrate|pilot>`(관문 단계별, `resetoff` 가 진단 실행), `analysis/run_pitest.sh <소스 세트> [gregor|descartes]`(본 측정), `analysis/run_kover.sh <테스트 태스크>`, 공통 함수 `analysis/measure_lib.sh`, `analysis/disk_watch.sh`, `analysis/fingerprint.sh`, `analysis/stream_filter.py`(실행 중 집계와 조기 중단), `analysis/pit_summary.py`(패키지 요약과 판정), `analysis/gate_rules.py`(기준 계산, `measurement.env` 를 읽음), `analysis/measurement.env`. 캐시 상한 8과 측정 설정 없는 기준 실행 진단은 이전 `analysis/diag_runs.sh`

### DB 스키마

- 없음

## 마일스톤

1. REQ-001, REQ-003, REQ-004, REQ-005 코드와 테스트, gate의 테스트 통과
2. REQ-002 이전 실험 분석 → 보관본 삭제 여부 질문
3. REQ-008, REQ-009 스크립트(측정 실행 전에 완성, `unittest` 통과)
4. REQ-006 기준값 커밋 → 관문(환경 점검, 대조군 리허설, `auth` 비교, 시간 한도 보정, 파일럿)
5. REQ-007 본 측정, REQ-011 진단 실행
6. REQ-010, REQ-012, REQ-013 분석
7. REQ-014 보고서와 HTML

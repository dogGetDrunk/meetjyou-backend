# Spec

> 옛 태스크 `20261209-test-quality-audit` 의 spec(비평 1회차 10건 수용분 포함)을 이 브릭의 승인된 intent에 맞춰 다시 씀. 옛 비평 결정에서 온 규칙은 `(옛 C-r1-NN)` 으로 표시(옛 태스크 폴더의 `decisions.md`, 브랜치 `task/20261209-test-quality-audit`).

## 사전 확인

- 옛 태스크 실측(2026-12-10): PIT 1.30.2 + `io.kotest:kotest-extensions-pitest:6.0.3` 이 Kotest leaf 테스트 단위로 `killingTests`/`succeedingTests` 를 기록. 기본 timeout(factor 1.25, const 4000ms)은 Spring 컨텍스트 기동을 검출로 잘못 셈 → `timeoutConstInMillis=30000`, `timeoutFactor=2.0`. `Intrinsics::checkNotNull*` 제거 변이 생성(Kotlin 잡음). 테스트 스타일: Kotest `BehaviorSpec` 244, `FunSpec` 4, `StringSpec` 1, JUnit5 5개 파일, `@SpringBootTest` 61개 파일, `gatlingTest` Java JUnit5 10개 파일
- 이 브릭 intent의 확인한 전제 P1~P3(PIT 동작, 측정용 캐시 상한과 `ddl-auto=create`, Docker)
- dockerTest의 DB: 스펙마다 Testcontainers MySQL에 `DynamicPropertySource` 로 접속, `ddl-auto=none` + Flyway. 컨텍스트가 닫혀도 테이블을 지우지 않으므로 캐시 상한만으로 충분할 것으로 봄(REQ-008의 동등성 비교로 확인)
- PIT 작업 JVM은 로컬 소켓을 써서 샌드박스 안에서 `Operation not permitted` 로 실패 → 측정 실행은 샌드박스 밖

## 용어

- 변이(mutant): PIT이 바이트코드에 심는 작은 결함 하나
- 검출(killed): 변이를 심은 상태에서 그 변이를 실행하는 테스트 중 하나 이상 실패
- leaf 테스트: Kotest의 가장 안쪽 테스트 케이스 또는 JUnit `@Test` 메서드 하나. 이 브릭의 "테스트 하나" 단위
- 테스트 식별자: 스펙 클래스 전체 이름 + Kotest 전체 경로 또는 JUnit 메서드 이름(옛 C-r1-02)
- 변이 식별자: 클래스, 메서드, 시그니처, 줄, 변이 연산자, 바이트코드 인덱스의 조합(옛 C-r1-03)
- 측정 범위 밖 테스트: `com.dogGetDrunk.meetjyou.convention` 패키지 전부 + 파일을 읽어 검사하는 명시 클래스 목록(스크립트 상수, 보고서에 인쇄). 이 규칙에 걸리지 않고 커버 변이 0이면 "커버 0"(옛 C-r1-04)
- 허용 건너뜀 목록: `AppleInvalidClaimsLoginIntegrationTest`, `PostIdempotencyIntegrationTest`(intent 반박 3). 이 밖의 테스트가 PIT 기준 실행에서 건너뛰어지면 측정 실패
- 측정용 설정: 측정 실행에만 시스템 프로퍼티로 넘기는 `spring.test.context.cache.maxSize`, `spring.jpa.hibernate.ddl-auto=create`, 캐시 통계 로그 수준. 평소 `test`, `dockerTest`, `gatlingTest` 태스크와 테스트 코드는 건드리지 않음

## 요구사항

### REQ-001 줄 번호 참조 검사의 브릭 폴더 예외 (SC9, intent 반박 1)

- 요구사항: `LineReferenceConventionTest` 의 예외 접두사에 `.mortar/bricks/` 를 추가하고, 자기 점검 예시(`EXCLUDED_EXAMPLES`)에 `.mortar/bricks/x/spec.md` 를 넣음(두 줄, SC9 예외로 읽음, C-r1-09 사람 결정). `.pipeline/tasks/` 예외는 코드와 문서 둘 다 유지. 루트 `CLAUDE.md` 의 같은 규칙 설명에 브릭 폴더를 더함. `docs/testing/` 은 예외로 두지 않음
- 수용 기준: 브릭 폴더에 `파일:줄` 이 든 파일이 있어도 `./gradlew test --tests "*LineReferenceConventionTest"` 통과, `docs/testing/` 에 넣으면 실패
- 수용 테스트 ID: AT-001
- 테스트: 기존 `LineReferenceConventionTest` 를 고침(예외 예시 목록에 한 줄). 이 테스트가 이미 예외와 포함 예시를 자기 점검하므로 새 테스트 불필요

### REQ-002 측정 도구와 측정용 설정 (SC9, SC5a, 위험 처리)

- 요구사항: 옛 브랜치의 `build.gradle.kts` 수정(PIT 플러그인 `info.solidsoft.pitest` 1.19.0, PIT 1.30.2, Kotest PIT 확장, Descartes, Kover 0.9.11 요청 시 적용)을 가져오고 다음을 바꿈
  - `excludedTestClasses` 의 `PostIdempotencyIntegrationTest` 고정 제외를 없앰(REQ-008에서 원인 추적)
  - `skipFailingTests=true`. 기준 실행에서 건너뛴 테스트를 허용 건너뜀 목록과 대조하는 검사 스크립트(`analysis/check_skipped.py`)로 확인하고, 목록 밖이면 실행 스크립트가 실패로 끝남. 마일스톤 1에서 일부러 실패하는 leaf 하나를 넣은 커밋 없는 기준 실행으로 PIT의 실제 로그 줄을 확인해 `unittest` 고정 입력으로 저장. 로그에 테스트별 이름이 없으면 건너뛴 집합 = Gradle leaf 식별자 - PIT 기준 실행 식별자로 산출하고 어느 방식인지 보고서에 기록(C-r1-02)
  - PIT 작업 JVM `jvmArgs` 에 측정용 설정. 캐시 상한은 Gradle 속성 `-PtestContextCacheMax=<n>`(기본 8, `0` 이면 상한을 넘기지 않음), 캐시 통계 로그는 항상. `spring.jpa.hibernate.ddl-auto=create` 는 H2를 쓰는 `test` 소스 세트에만, `0` 이면 넘기지 않음. dockerTest(Testcontainers MySQL + Flyway, `ddl-auto=none`)와 gatlingTest에는 캐시 상한과 통계 로그만(C-r1-01). 작업 JVM 힙 `-Xmx` 와 스레드 수도 Gradle 속성(`pitestHeap`, `pitestThreads`, 기본 3g와 4)으로 두고 dockerTest는 Docker 몫(약 4GB)을 빼고 맞춤
  - Kover(`-Pkover`)를 준 실행에서만 대상 테스트 태스크에 같은 소스 세트별 측정용 설정을 `systemProperty` 로 넘기고 힙을 `pitestHeap` 값으로 올림(C-r1-05). `-Pkover` 가 없으면 테스트 태스크 설정은 지금과 똑같음
  - 변이 연산자 `DEFAULTS` 고정(옛 C-r1-05), `fullMutationMatrix` 는 Descartes가 아닐 때, timeout 보정 유지, `avoidCallsTo` 는 기본값(옛 spec-changelog: `kotlin.jvm.internal` 을 넣으면 Kotlin 객체 비교 줄이 변이에서 빠짐)
  - `build`/`check`/`test` 의존 경로에 넣지 않음
- 실행 방식: 최상위 패키지 하나씩(`analysis/run_pitest.sh`), 끝난 패키지는 다시 돌리지 않음. 측정 중 다른 무거운 작업 금지. 중단 기준: 소스 세트 하나가 벽시계 12시간(`test`) 또는 6시간(나머지)을 넘거나 같은 패키지가 같은 설정으로 2회 연속 비정상 종료(옛 C-r1-10). 중단 시 원인을 추적해 측정용 설정으로 피할 수 있는지 먼저 시도하고, 그래도 안 될 때만 커버리지만 재고 시도와 이유를 한계에 기록
- 수용 기준:
  - `./gradlew build` 와 `./gradlew dockerTest` 통과, `./gradlew build --dry-run` 에 pitest와 kover 리포트 태스크 없음
  - 커밋하지 않는 `--init-script` 로 `test`, `dockerTest`, `gatlingTest` 의 `systemProperties`, `allJvmArgs`, `maxHeapSize` 를 `-Pkover` 없이 base와 브릭에서 출력한 결과가 같음(C-r1-06). dockerTest PIT 작업 JVM 인자와 `-Pkover` dockerTest 인자에 `ddl-auto` 없음(C-r1-01)
  - 소스 세트별 식별 확인(C-r1-03): 행렬 식별자(패키지 실행 합집합) ⊆ Gradle 테스트 보고서 leaf 식별자(매핑 안 된 식별자 0), 두 엔진 이름 형식 중복 없음, Gradle leaf - 행렬 = 커버 0 ∪ 범위 밖 ∪ 건너뜀(각각 셈). leaf 식별자와 모든 분모는 Gradle 테스트 보고서(`build/test-results`)에서
- 수용 테스트 ID: AT-002
- 테스트: 기존 테스트 그대로(gate의 `./gradlew build`, `./gradlew dockerTest`). 빌드 설정이라 새 Kotlin 테스트 없음. 건너뜀 검사 함수와 식별 확인 함수는 REQ-003의 `unittest` 에 케이스 추가(허용 목록 안 1, 밖 1, 실제 PIT 로그 줄 고정 입력 1, 행렬에 없는 leaf의 세 범주 분해 1)

### REQ-003 측정 실행과 원자료 (SC4, SC7)

- 요구사항: Kover 줄, 분기 커버리지와 PIT 변이 결과를 `test`, `dockerTest`, `gatlingTest` 별로 산출. Kover는 한 번에 테스트 태스크 하나만 돌리고 나머지는 `-x` 로 뺌(옛 C-r1-06). `gatlingTest` 의 PIT 대상 클래스는 Gatling 소스 세트 출력, `dockerTest` 는 main + `loadtestData`
- 점수 규칙: 엄격 검출률(`KILLED`/변이 수)과 PIT 검출률(`KILLED`+`TIMED_OUT`+`MEMORY_ERROR`+`RUN_ERROR`)을 함께, 상태별 건수 표시. 테스트 귀속은 `killingTests` 에 이름이 있는 검출만(옛 C-r1-10)
- Kotlin 잡음: 컴파일러 생성 메서드와 `Intrinsics` 변이를 스크립트 상수 규칙으로 분류해 제외값과 포함값 병기
- 분석 스크립트: 브릭 폴더 `analysis/` 에 Python 표준 라이브러리만, `python3 -I` 로 실행. 원본 XML은 커밋하지 않고 요약(CSV/JSON)만 `analysis/data/` 에 커밋. 옛 브랜치 스크립트(`ci_history.py`, `kover_summary.py`, `layers.py`, `pit_matrix.py`, `smells.py`, `build_report.py`, `run_pitest.sh`, `test_analysis.py`, 템플릿)를 가져와 고침. 옛 원자료는 다시 측정하므로 CI 이력(`ci-runs-*.json` 등, 다시 받을 수 없는 시점 자료)만 갱신 후 사용
- 수용 기준: 소스 세트와 최상위 패키지별 줄, 분기 커버리지, 변이 수, 엄격과 PIT 검출률(잡음 제외와 포함)이 표로 나오고 각 수치에 재실행 명령이 붙음
- 수용 테스트 ID: AT-003
- 테스트: 새 `unittest`(`analysis/test_analysis.py`, 옛 브랜치에서 가져와 고침): 고정 XML 조각으로 상태 집계, 잡음 분류 확인. 분석 스크립트는 새 Python 코드라 기존 Kotlin 테스트로 확인할 수 없음. 브릭 폴더 안이라 gate 대상이 아니므로 구현 중 직접 실행하고 결과를 `result.md` 에 남김

### REQ-004 무의미한 테스트 (SC3)

- 요구사항: leaf 테스트마다 커버 변이 수, 검출 수, 고유 검출 수(그 테스트만 검출한 변이 수)
- 행렬: 소스 세트별 행렬, 그리고 같은 대상 코드(main)를 공유하는 `test`+`dockerTest` 를 변이 식별자로 합친 통합 행렬. `gatlingTest` 는 대상 코드가 달라 따로. 분모는 각 행렬의 leaf 수(옛 C-r1-03)
- 정의: 무검출(커버 1 이상, 검출 0), 중복(검출 집합이 다른 한 테스트의 진부분집합), 동일 집합 그룹(검출 집합이 같은 둘 이상, 사전순 첫째를 대표로 두고 나머지를 중복, 그룹 수와 크기 별도, 옛 C-r1-01). 무의미 = 무검출 ∪ 중복. 커버 0과 측정 범위 밖은 따로 셈
- 표본 규칙(이 REQ와 REQ-005 공통, C-r1-07): 스크립트의 시드 고정 무작위 추출(시드는 스크립트 상수, 보고서에 인쇄). 판정과 근거 한 줄은 `analysis/data/` 의 표본 판정 파일에 저장하고 정밀도는 보고서 생성기가 그 파일에서 계산
- 오판 확인: 무검출과 중복 각각 최대 20개 표본을 읽어 "실제로 쓸모없음 / 변이로는 못 재는 가치(예외 메시지, 로그, DB 제약, 동시성)"로 분류해 정밀도 보고, 표본마다 근거 한 줄
- 수용 기준: 행렬마다 전체 leaf 수, 범주별 수와 비율, 범주별 테스트 목록(파일과 테스트 이름), 표본 정밀도
- 수용 테스트 ID: AT-004
- 테스트: REQ-003 `unittest` 에 손으로 만든 작은 행렬 케이스(무검출 1, 진부분집합 1, 크기 3 동일 그룹 1, 고유 1, 커버 0 1, 범위 밖 1, 통합 시 고유가 중복으로 바뀌는 경우 1)

### REQ-005 엣지 케이스 누락, 가짜 테스트, 냄새 (SC4)

- 생존 변이 분류(도구 규칙, 스크립트 상수): 덮인 줄에서 살아남은 `ConditionalsBoundary`, `NegateConditionals`, `RemoveConditional` → 엣지 케이스 누락 후보, 반환값 변이와 `VoidMethodCall` → 검증 누락 후보, `NO_COVERAGE` → 미실행. 분류 규칙을 보고서에 그대로 인쇄. 엣지 케이스 후보 최대 20건을 읽어 실제 누락 여부(동작 동일 변이 포함)로 정밀도를 내고, 확인된 사례는 파일, 함수, 검사되지 않는 입력으로 기술
- 가짜로 테스트된 메서드: Descartes 엔진을 `test`, `dockerTest`, `gatlingTest` 각각 실행. 같은 main을 공유하는 `test`+`dockerTest` 는 합쳐 판정(어느 쪽 테스트도 그 메서드의 극단 변이를 검출하지 못하면 가짜로 테스트됨), 소스 세트별 목록은 보조로 병기, `gatlingTest` 는 따로(C-r1-08). PIT 1.30.2와 맞지 않으면 원인을 먼저 추적(버전 조합 바꾸기 등)하고, 그래도 안 되면 "덮였는데 그 메서드의 변이가 하나도 검출되지 않은 메서드"로 대체 산출하고 시도와 함께 한계에 기록
- 냄새: 공개 카탈로그(testsmells.github.io 등)에서 Kotlin/Kotest에 맞는 것을 골라 정의와 검출 규칙을 명시(검증문 없음, 빈 테스트, 잠자는 테스트, 조건문 테스트, 예외 직접 잡기, 출력문, 중복 검증, 외부 자원 의존, 민감한 동등성, 문자열 부분 일치로 키 부재 검증 등). 냄새마다 최대 10건 표본 정밀도, 50% 미만은 건수 대신 "검출 규칙 신뢰 불가"
- 수용 기준: 분류별 건수와 패키지별 분포, 확인된 엣지 케이스 누락 사례, 가짜로 테스트된 메서드 목록과 수, 냄새 종류별 정의, 규칙, 건수, 정밀도, 목록
- 수용 테스트 ID: AT-005
- 테스트: REQ-003 `unittest` 에 생존 변이 분류 케이스와 냄새 규칙별 양성 1, 음성 1

### REQ-006 테스트 프로세스의 실무 대비 수준 (SC2)

- 요구사항: 항목별 비교표. 최소 항목: 테스트 계층 구성과 비율(단위, 통합, 실DB, 부하), 운영 DB 일치(H2 대 MySQL), 실행 시간과 병렬화, 테스트 격리(컨텍스트 캐시와 공유 DB 의존, REQ-008), 불안정 테스트 관리(REQ-008), 커버리지와 변이 지표 유무와 리뷰 연결, 건너뛴 테스트 차단, 컨벤션 강제, CI 트리거와 필수 체크와 merge queue, 문서 전용 변경 생략, CI 안의 파이프라인 정책 검사 단계(옛 C-r1-08), 배포 전후 검증, 부하 테스트의 위치(Gatling 시나리오), 보안과 의존성 검사, 테스트 결과 보고와 보관
- 현황은 파일과 실측(CI 워크플로, Gradle 설정, `gh run list` 기반 실패와 재실행 수, 테스트 시간), 실무 기준은 공개 출처(작성일 표기, 최신 우선)
- 수용 기준: 항목마다 현황, 실무 기준, 출처, 격차, 문제점 칸과 3단계 수준(실무 수준 이상 / 부분 / 미흡)과 판정 근거 한 줄
- 수용 테스트 ID: AT-006
- 테스트: 문서라 실행 테스트 없음, 구현 후 검증에서 대조

### REQ-007 테스트 실행 건강 진단 (SC5, SC5a)

- 실행기: 이 REQ의 기준 실행은 모두 PIT 기준 실행(작업 JVM 힙 `pitestHeap`, 속성 값은 기록에 남김). 커버리지 동등성은 Kover 실행(`-Pkover`, 같은 힙)으로도 확인(C-r1-05)
- 컨텍스트 수: 상한 없이(`-PtestContextCacheMax=0`) 캐시 통계 로그를 켠 전체 `test` 기준 실행에서 마지막 통계의 `size`(동시에 살아 있는 서로 다른 컨텍스트 수)와 `missCount`. 상한 8 실행의 `missCount` 와 실행 시간 병기. 컨텍스트를 가르는 원인(설정 조합: `@MockBean` 조합, 프로필, 속성)을 컨텍스트 키 로그나 정적 분석으로 묶어 상위 원인별 건수
- 상한만 걸었을 때 깨지는 테스트: `ddl-auto` 덮어쓰기 없이 상한 8로 기준 실행한 실패 목록과 원인(공유 H2 `testdb` + `create-drop`)
- 동등성(SC5a): 소스 세트마다 측정용 설정 유무로 기준 실행 2회, 통과 테스트 수와 줄 커버리지가 같음을 표로. 다르면 원인을 찾아 설정을 고친 뒤 다시 비교
- 간헐 실패 `AppleInvalidClaimsLoginIntegrationTest`: (a) 클래스 단독 20회, (b) 같은 컨텍스트를 쓰는 클래스들과 함께 10회, (c) 전체 `test` 3회 반복으로 재현율. 실패 때 nonce 응답의 상태 코드, 헤더, 본문을 남기기 위해 측정용 실행에만 HTTP 클라이언트 와이어 로그(`logging.level` 시스템 프로퍼티)를 켬. 원인이 측정용 설정으로 피할 수 있는 것이면 적용하고 재현율을 다시 잼
- `PostIdempotencyIntegrationTest`: PIT 공유 JVM 기준 실행에서 실패하는 이유를 같은 방식으로 추적(측정용 설정, 캐시 상한 포함), 피할 수 있으면 다시 측정 대상에 넣음
- 보정 점수: 보정 집합 = `AppleInvalidClaimsLoginIntegrationTest` + 반복 실행에서 간헐 실패로 확인된 테스트(허용 건너뜀 목록이 아님). 보정 집합 테스트만 검출한 변이를 미검출로 바꾼 점수를 점수를 내는 모든 곳(소스 세트, 패키지, 통합 행렬)에 원래 점수와 함께(C-r1-04)
- 수용 기준: 위 수치와 목록, 원인 추적 기록(시도한 것과 결과), 소스 세트별 동등성 표, 보정 점수, PIT 실행마다 건너뛴 테스트 목록
- 수용 테스트 ID: AT-007
- 테스트: 보정 점수 계산과 컨텍스트 통계 파싱을 REQ-003 `unittest` 에 케이스로 추가. 나머지는 실행 기록

### REQ-008 과거 실제 결함 재현 (SC10)

- 결함 A(PR #125/#126 유형): JSON 응답에 새면 안 되는 키가 새는 결함. 그 PR이 고친 직렬화 코드를 되돌려 키가 다시 새게 만듦
- 결함 B(H2 통과, MySQL 500인 `POST /posts`): 그 시기 원인 커밋을 git 이력에서 찾아 같은 결함을 지금 코드에 되살림
- 방법: 커밋하지 않는 임시 워크트리에서 결함을 넣고 `./gradlew test` 와 `./gradlew dockerTest` 를 돌려 실패한 테스트를 기록, 끝나면 버림. 되살린 diff는 보고서에 넣음
- 비교: 결함 위치의 변이가 PIT에서 검출됐는지, 결함을 잡은 테스트가 무의미 판정과 어떻게 겹치는지. 결함 위치에 변이가 없으면(스키마, 애너테이션 등) "변이로 표현 불가"로 적고 같은 메서드나 가장 가까운 덮인 변이와 그 검출 여부를 보고(C-r1-10). 임시 워크트리는 끝나면 제거
- 원인 커밋을 특정할 수 없거나 지금 코드 구조에서 같은 결함을 만들 수 없으면, 가장 가까운 동등 결함을 정의해 쓰고 그 이유를 기록
- 수용 기준: 결함마다 되살린 diff, 잡은 테스트와 못 잡은 소스 세트, 뮤테이션 결과와의 비교
- 수용 테스트 ID: AT-008
- 테스트: 실행 기록(임시 결함으로 기존 테스트 그대로 실행)

### REQ-009 결과물 (SC1, SC6, SC7, SC8, SC11)

- `docs/testing/test-quality-audit.md` 와 `docs/testing/test-quality-audit.html`(단일 파일, 인라인 CSS, 외부 스크립트 없음, 라이트와 다크, `word-break:keep-all`)
- md 구성: 종합 판정(SC11: 프로세스와 개별 품질 각각의 판정과 근거 수치) → 프로세스 실무 대비 → 테스트 실행 건강 → 무의미 테스트 → 개별 품질 → 과거 결함 재현 → 측정 한계 → 재실행 방법 → 용어
- 한계 절: Kotlin 잡음과 필터, 건너뛴 테스트와 이유와 시도한 해결, 실행 못 한 대상과 이유, 변이 점수와 실제 버그 검출력 상관 한계(출처), 표본 판정의 주관성과 정밀도, 측정 커밋
- 개선 방안 금지, `grep -nE "권장|제안|개선안|해야 한다|바꿔야" docs/testing/test-quality-audit.md` 0건(SC8)
- 줄 번호 없이 경로와 심볼로 가리킴(REQ-001로 `docs/testing/` 은 검사 대상 유지)
- md와 HTML 수치는 `analysis/data/` 요약에서 같은 스크립트가 생성, md 수치를 데이터와 대조하는 검사를 `unittest` 에(옛 C-r1-09)
- HTML은 `artifact-check` 로 렌더링 확인(가로 스크롤, 넘침, 겹침), 외부 게시 안 함
- 수용 기준: 두 파일 존재, 수치 일치, 절 구성, SC8 검색 0건
- 수용 테스트 ID: AT-009
- 테스트: 기존 `LineReferenceConventionTest` 그대로, REQ-003 `unittest` 의 대조 검사

## 확정 인터페이스

### API 시그니처·DTO

- 없음(제품 코드 변경 없음)

### Gradle 태스크와 속성

- `./gradlew pitest`(기본 `test`), `-PpitestSourceSet=dockerTest|gatlingTest`, `-PpitestEngine=descartes`, `-PpitestTargets=<패턴>`, `-PpitestReportSuffix=<접미사>`, `-PpitestHeap=<크기>`, `-PpitestThreads=<n>`, `-PtestContextCacheMax=<n>`(0이면 측정용 캐시 설정 끔)
- `./gradlew <테스트 태스크> koverXmlReport -Pkover -x <나머지 테스트 태스크>`

### DB 스키마

- 없음

## 마일스톤

1. REQ-001, REQ-002 도구와 설정, gate 통과
2. REQ-007 앞부분(동등성, 컨텍스트 수, 간헐 실패와 Post 테스트 원인 추적)
3. 전체 측정(test → dockerTest → gatlingTest → Descartes, Kover)
4. REQ-003~005, REQ-007 보정 점수 분석과 `unittest`, 표본 판정
5. REQ-008 과거 결함 재현, REQ-006 프로세스 비교
6. REQ-009 보고서와 HTML

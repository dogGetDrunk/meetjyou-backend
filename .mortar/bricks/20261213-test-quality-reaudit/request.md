다시 시작하자. 저번 실험은 너무 시행착오가 많았어. 브릭 새로 열고, 거기서 이전 실험의 문제점 분석 및 재실험 들어갈거야

## 실행 전 합의

- 2026-12-13 사람(damiannlee)이 멈춘 브릭 `20261210-test-quality-audit` 를 새 브릭으로 다시 시작하기로 함. 이 브릭은 그 브릭을 넘겨받음(takes_over)
- 순서: 먼저 이전 실험의 문제점(시행착오가 많았던 이유)을 분석하고, 그다음 재실험
- 이전 측정 결과 보관본(약 33GB): `/Users/serendipity/projects/meetjyou-backend-bricks/_archive/20261210-test-quality-audit`. 지우지 않고 남겨 둠. 분석에 쓸 수 있음. 다 쓰면 지울지 사람에게 물음
- 이전 브랜치 `brick/20261210-test-quality-audit`(측정 도구, 분석 스크립트, 기록)와 더 이전의 `task/20261209-test-quality-audit` 는 원격에 남아 있음

## Handoff from 20261210-test-quality-audit

# 인계

## 브릭

- 키: `20261210-test-quality-audit`
- 브랜치: `brick/20261210-test-quality-audit`
- 멈춘 커밋: `9eb79f30edd03a16524ffc672d614ce9cbaaa703`

## 멈춘 이유

- 민석이 측정 도중 브릭을 머지 없이 멈추기로 결정(2026-12-13, "이 세션 연 세션에 finish 보내" / "멈추되 측정 결과 보관 (추천)")
- 이유는 따로 밝히지 않음. 직전에 dockerTest 시간 초과 재현 실험이 2시간 50분 넘게 결과 없이 돌았고, 민석이 "실험 다 중단해"로 실험을 모두 멈춤
- 원인 분류: `판단 못 함`(멈춘 이유를 듣지 못함. 진행 상황은 아래 "어디까지 했나")

## 어디까지 했나

- 보고서(`docs/testing/test-quality-audit.md`, `.html`)는 쓰지 않음. 성공 기준 SC1~SC11 중 보고서로 확인할 항목은 모두 미충족
- 끝난 측정
  - CI 이력과 실행 건강 진단, 과거 결함 재현(`analysis/data/`, 커밋됨)
  - `test` 소스 세트 PIT gregor 전체(20개 패키지). 측정 정의는 테스트 클래스마다 공용 H2와 모든 메모리 H2 DB 비움, 캐시와 맵, CacheManager, TourQuotaPause, PlaceImportService 실행 중 표시 되돌림(spec-changelog REQ-002)
  - 합계 약 KILLED 1,577, SURVIVED 914, NO_COVERAGE 275, TIMED_OUT 43, MEMORY_ERROR 2
  - 대조군(`Intrinsics::checkNotNull` 제거, 지워도 동작이 같은 변이)에서 남은 검출은 2개(ImagePar 401, 대조군 1,092회 중 2회로 무작위 잡음으로 봄)
- 끝나지 않은 측정
  - `dockerTest` gregor: 18개 패키지 완료(30초 한도), notice와 notification은 Docker 오류로 실패, loadtestdata는 도중에 멈춤
  - `gatlingTest` gregor, Descartes(소스 세트 셋), Kover 전체 미측정

## 발견했지만 해결하지 못한 것

- dockerTest 시간 초과: place 패키지 변이 382개 중 220개가 시간 초과. 근거는 Flyway 55개 마이그레이션이 커버리지 단계 중앙값 2.67초, 변이 단계 중앙값 10.58초(최대 22초)
  - 확인한 원인: 리프 테스트마다 새 DB와 Flyway 준비 비용이 드는데 PIT 기준 시간에서 빠짐. 작업 JVM 4개가 MySQL 하나를 함께 써서 느려짐
  - 시도: dockerTest만 테스트별 한도 상수를 120초로 늘림(커밋 `9eb79f3`, 효과 미확인). 재현 실험은 변이 24개가 한 작업 단위라 JVM이 하나만 떠서 경합 조건을 재현하지 못했고, 한도가 늘어 시간이 크게 늘어남
  - 기각: Flyway 템플릿 DB 복제(감사 대상인 테스트 코드 변경이라 범위 밖), 기준 시간에 준비 시간 넣기(PIT 설정으로 불가). 작업 JVM 수 줄이기는 시험 전
- dockerTest 상태 누적 잡음: `ChatPushOutboxDockerTest` 는 클래스마다 DB 하나를 JVM 수명 동안 쓰고 전체 행 수를 단언해서, 두 번째 실행부터 변이와 무관하게 실패함. `RefreshTokenRotationConcurrencyDockerTest` 도 대조군을 잡음(원인 미확인)
- 측정 정의 변경(위 두 가지)은 사람 승인이 필요한 결정으로 남김

## 다시 쓸 것

- 코드(브랜치에 커밋됨)
  - `build.gradle.kts` 의 PIT, Descartes, Kover 설정과 측정용 실행 속성
  - `src/test/java/com/dogGetDrunk/meetjyou/support/MeasurementContextRegistry.kt`, `MeasurementH2ResetListener.kt`(측정 실행에서만 테스트 클래스마다 상태 되돌림)
  - `.mortar/bricks/20261210-test-quality-audit/analysis/` 스크립트: `run_pitest.sh`(끝난 패키지 건너뜀, 데몬 로그 정리), `pit_matrix.py`, `check_skipped.py`, `build_report.py`, `smells.py`, `layers.py`, `kover_summary.py`, `ci_history.py`, `run_past_defects.sh`
- 측정 결과(커밋 안 됨, 워크트리 밖 보관, 33GB): `/Users/serendipity/projects/meetjyou-backend-bricks/_archive/20261210-test-quality-audit`
  - `build/reports/pitest/`: 현재 결과(`test-gregor-*` 는 최종 측정 정의, `dockerTest-gregor-*` 는 30초 한도 부분 결과)와 `attempts/` 의 이전 정의 결과
  - `build/reports/diag`, `past-defects`, `tests`, `build/kover`, `build/test-results`, Kover 로그
  - `tmp-scripts/`: 대조군 비교 스크립트와 피클(`ctl_alldb.py`, `ctrlk-alldb.pkl` 등)
- 이어받는 브릭은 보관본을 새 워크트리의 `build/` 로 옮기면 `run_pitest.sh` 가 끝난 패키지를 건너뜀

## 승인된 intent(원문 그대로)

# Intent

> 승인 기록은 `approval.json`(`mortar approve-intent`), 승인 후 이 파일 수정 금지.

## 해결할 문제

- 만나쥬 백엔드 테스트(일반 테스트 소스 221개 파일, Testcontainers MySQL로 도는 dockerTest 55개 파일, Gatling 부하 시나리오 46개 파일)는 대부분 에이전트가 기능과 함께 작성했고, CI는 "전부 통과했는가"와 컨벤션(detekt, Konsist, 건너뛴 테스트 금지)만 검사함
- 테스트가 결함을 실제로 잡는 힘을 재는 신호가 없음: 빌드에 커버리지 도구(JaCoCo, Kover)와 뮤테이션 테스트 도구(PIT)가 없음(`build.gradle.kts`), CI는 `./gradlew build dockerTest` 만 실행(`.github/workflows/ci.yml`)
- 확인된 피해 사례: PR #125와 #126에서 "JSON에 특정 키가 새면 안 된다"는 검증이 실제 키와 대소문자가 달라 버그 유무와 무관하게 항상 통과했음(머지 전 사람의 재확인 요청으로 발견). 같은 시기 H2 테스트 306개가 모두 통과했지만 실제 MySQL에서 첫 `POST /posts` 가 500으로 실패함
- 테스트 실행 자체의 문제도 열려 있음: 전체 실행에서 Spring 컨텍스트가 약 30개 캐시되어 테스트 JVM 힙이 바닥남(#376), 로그인 통합 테스트 하나가 간헐 실패함(#375)
- 확인되지 않은 것: 이런 "항상 통과하는 테스트", 중복 테스트, 엣지 케이스 누락이 지금 얼마나 있는지는 측정된 적 없음

## 근본 원인과 구조적 선택지

- 근본 원인: 테스트를 "통과했다"로만 받아들이고, 결함 검출력을 재는 장치가 개발 과정 어디에도 없는 구조. 그래서 무의미하거나 중복된 테스트가 쌓여도 보이지 않음
- 판정 기준(옛 태스크의 조사, 2026-12-10): 뮤테이션 테스트가 결함 검출력의 표준 지표(Google은 코드 리뷰에 변경 줄 단위로 적용), 커버리지는 실행 여부만 보는 관문, 메서드 본문 삭제에도 실패하는 테스트가 없는 "가짜로 테스트된 메서드"(Descartes), 테스트 냄새 카탈로그(18~21종, Kotlin 전용 검출 도구 없음). 2026 재현 연구에서 LLM 작성 테스트의 뮤테이션 점수와 실제 버그 검출력 상관은 중간 이하라 단일 지표 판정은 피함
- 선택지:
  - A. 뮤테이션 중심 다층 측정: Kover 커버리지(관문) → PIT 전체 실행(패키지별 점수, 살아남은 결함, 테스트별 고유 검출 수) → 가짜로 테스트된 메서드 탐지 → 냄새 카탈로그를 스크립트로 적용 → CI 프로세스는 공개 실무 사례와 항목별 비교. 리뷰는 도구 결과 해석에만 사용
  - B. 커버리지 + 냄새 + 에이전트 리뷰: 빠르고 이름, 구조 같은 가독성까지 보지만 "무의미" 판정을 에이전트가 내려 자기 평가 편향이 그대로 남음
  - C. 극단 뮤테이션(메서드 삭제)만: 빠르지만 메서드 안 분기 누락을 놓침(2024 연구에서 가짜로 테스트된 문장의 48% 누락)
- 선택한 방향: A(민석, 옛 태스크 2026-12-10 "A", 이 브릭에서 2026-12-10 "ㅇㅇ"로 재확인). C는 A 안의 보조 지표로만 사용

## 목표

### 목표 문장

- 테스트가 실제로 결함을 잡는 힘을 측정 근거와 함께 진단하고 문제점을 드러낸다. 결과는 다음 개선 브릭의 근거와, 에이전틱 코딩 결과를 검증하는 포트폴리오 사례로 쓴다(옛 태스크의 민석 답, 2026-12-10 이 브릭에서 "그대로 이어 가")

### 성공 장면

- 다음 개선 브릭이 읽을 md 보고서 1개와 민석이 읽을 아티팩트 1개가 만나쥬 main 브랜치에 존재
- 보고서에 CI 포함 테스트 프로세스의 실무 대비 수준과 문제점, 무의미한 테스트의 비율, 개별 테스트 품질(유의미한 케이스를 충분히 검사하는지, 엣지 케이스를 놓치지 않는지, 쓸데없는 테스트 없이 효율적인지)이 중점적으로 들어 있음

### 위험과 처리 방식

- 측정 도구(PIT, Kover) 도입이 빌드 변경이 됨: 분석에 필요한 수정으로 보고 도입
- 전체 뮤테이션 실행이 수 시간 걸릴 수 있음: 감수
- dockerTest는 Docker가 필요함: Docker Desktop을 띄워서 실행(확인한 전제 P3). Gatling 부하 시나리오는 앱 서버와 시크릿이 있어야 돌아 실행하지 않고 프로세스 수준으로 분석, Gatling 도구 코드의 단위 테스트(`gatlingTest`)는 실제 측정(민석, 2026-12-10 반박 처리 질문에 "시나리오는 분석만")
- dockerTest 측정은 MySQL 컨테이너와 PIT 작업 JVM이 같은 맥 메모리(16GB, Docker 몫 약 4GB)를 나눠 씀: 측정용 실행의 병렬 수와 힙을 메모리 안에 맞추고, 컨텍스트 캐시와 DB 초기화 방식은 dockerTest 설정에 맞춰 위와 같은 원칙(테스트 코드와 평소 태스크는 그대로, 측정용 실행에만 시스템 프로퍼티)으로 정함
- 테스트를 쓴 에이전트 계열이 무의미 여부를 판정하는 자기 평가 편향: 업계 SOTA 판정 기준(뮤테이션 중심 다층 측정)을 적용
- 전체 테스트 실행에서 Spring 컨텍스트가 약 30개 캐시되어 테스트 JVM 힙(`1g`)이 바닥남(#376), PIT와 Kover는 전체 테스트를 여러 번 돌려 측정이 중간에 죽을 수 있음. 컨텍스트 캐시 상한(`spring.test.context.cache.maxSize`)만 걸면 밀려난 컨텍스트가 닫히며 `ddl-auto: create-drop` 으로 공유 H2 `testdb` 의 테이블을 지워 다른 테스트 82개가 깨짐(확인한 전제 2): 측정용 실행(PIT 작업 JVM, `-Pkover` 를 준 테스트 태스크)에만 시스템 프로퍼티로 캐시 상한과 `spring.jpa.hibernate.ddl-auto=create`(생성 때 다시 만들고 닫을 때 지우지 않음)를 넘김. 테스트 코드와 평소 `test` 태스크는 그대로. 만들어진 컨텍스트 수는 캐시 통계 로그로 세고, 테스트가 공유 DB와 닫히지 않는 캐시에 암묵적으로 기대는 점과 상한만 걸었을 때 깨지는 테스트 목록은 보고서의 문제점으로 넣음(민석, 2026-12-10 "한계점을 인정하고 기록만 하면 장땡이라는 생각은 버려. 해결 방법을 최대한 찾아봐" 뒤 "그래")
- `AppleInvalidClaimsLoginIntegrationTest` 가 간헐 실패함(#375, 전체 실행 2회 중 1회 6개 케이스 실패, 원인 미상). PIT는 변이 전 기준 실행에서 실패하면 측정 전체를 멈추고, 변이 실행 중 우연한 실패는 잡은 변이로 잘못 세어 점수를 부풀림: 세 겹으로 처리(민석, 2026-12-10 "그래")
  - 측정 전에 반복 실행으로 재현하고 실패 순간의 상태 코드와 본문을 남겨 원인을 추적. 원인이 실행 순서나 공유 상태처럼 측정용 설정으로 피할 수 있는 것이면 그렇게 함(테스트 코드 수정과 원인 수정은 이 브릭 밖)
  - 클래스를 통째로 빼지 않고 PIT `skipFailingTests` 로 기준 실행에서 실패한 테스트만 건너뜀. 알려진 간헐 실패 테스트 밖의 테스트가 건너뛰어지면 측정 실행을 실패로 끝내는 검사를 붙임
  - 전체 변이 행렬에서 간헐 실패 테스트만 잡은 변이를 뺀 보정 점수를 원래 점수와 함께 냄
- 옛 브랜치의 PIT 설정이 `PostIdempotencyIntegrationTest` 를 측정 대상에서 뺌(Gradle에서는 통과하지만 PIT의 공유 JVM 기준 실행에서 실패): 위 간헐 실패와 같은 방식으로 처리. 원인을 추적해 측정용 설정으로 피할 수 있으면 다시 넣고, 피할 수 없을 때만 건너뛴 테스트 목록에 올려 이유와 시도한 해결을 기록

### 미정

없음

## 확인한 전제

- P1. 무료 PIT와 Kotest 연동이 지금 main 코드에서 돈다: 옛 브랜치의 빌드 수정을 임시로 얹고 `./gradlew pitest -PpitestTargets='com.dogGetDrunk.meetjyou.version.*' -PpitestReportSuffix=-premise --no-daemon`(샌드박스 밖, PIT 작업 JVM이 로컬 소켓을 씀) → `BUILD` 성공, 테스트 3,997개 기준 실행 117초, `Generated 73 mutations Killed 46 (63%)`, `Test strength 90%`. PIT 1.30.2 jar에 `skipFailingTests` 옵션이 있음(`pitest-entry-1.30.2.jar`, `gradle-pitest-plugin-1.19.0.jar` 문자열 확인)
- P2. 측정용 실행에서 컨텍스트 캐시 상한을 걸 수 있다: 같은 명령에 PIT `jvmArgs` 로 `-Dspring.test.context.cache.maxSize=2` 만 넘기면 `82 tests did not pass without mutation` 으로 중단(`Table "NOTIFICATION_OUTBOX" not found (this database is empty)`). `-Dspring.jpa.hibernate.ddl-auto=create` 를 함께 넘기면 `BUILD SUCCESSFUL`, 기준 실행 143초, 캐시 통계 `size = 2, maxSize = 2`, 컨텍스트 생성 `missCount` 최대 48, 결과 `Generated 73 mutations Killed 46 (63%)`(상한 없는 실행과 동일). 확인 뒤 빌드 수정은 되돌림
- P3. dockerTest를 돌릴 Docker가 있다: Docker Desktop을 띄운 뒤 `docker info` → 서버 29.9.2, CPU 8, 메모리 약 4GB

## 반박 결과

대화를 모르는 읽기 전용 에이전트 1회(2026-12-10), 지적 10건:

- 1(규칙 충돌): 줄 번호 참조 금지 검사(`LineReferenceConventionTest` 의 `EXCLUDED_PREFIXES`)가 옛 `.pipeline/tasks/` 만 예외로 두고 새 브릭 폴더 `.mortar/bricks/` 와 `docs/testing/` 은 예외가 아님. 엔진이 쓰는 비평, 검증 보고서와 PIT 출력의 `파일:줄` 이 커밋되면 `./gradlew build` 가 깨짐 → 수용. 예외 목록에 `.mortar/bricks/` 를 넣고 CLAUDE.md 문구를 맞춤(민석, 2026-12-10 "이 브릭에 포함"). 보고서와 HTML(`docs/testing/`)은 예외로 두지 않고 `path` 와 심볼로 가리키며, 줄 번호가 든 원자료와 분석 스크립트는 브릭 폴더 아래에 둠
- 2(모순): 위험 처리의 "Gatling은 띄운 서버로 실행"과 포함 범위의 "Gatling은 프로세스 수준 분석"이 어긋남 → 수용. 시나리오는 분석만, `gatlingTest` 는 측정(민석, "시나리오는 분석만")
- 3(모순): 건너뛴 테스트 허용 목록이 Apple 테스트뿐이라 `PostIdempotencyIntegrationTest` 를 못 고쳐 건너뛰면 검사가 실행을 실패시킴 → 수용. 허용 목록을 이 intent에 이름이 적힌 두 클래스로 정의
- 4(빠진 경우): `gatlingTest`(Gatling 도구 코드의 단위 테스트, `build` 에 포함)와 `loadtestData`(dockerTest에 묶여 컴파일되는 부하 데이터 코드)가 범위에 없음 → 수용. `gatlingTest` 를 측정 대상에 넣고 `loadtestData` 는 dockerTest의 변이 대상 코드로 포함
- 5(빠진 경우): dockerTest 측정 방식과 메모리, 소스 세트를 넘는 고유 검출 계산이 없음 → 수용. 위험 처리에 dockerTest 메모리와 설정 원칙을 넣고, 고유 검출은 소스 세트별로 센 뒤 같은 대상 코드를 공유하는 `test` 와 `dockerTest` 는 합친 행렬로도 셈(SC3)
- 6(목표 없이 충족 가능): 상한을 건 실행의 컨텍스트 생성 수는 재생성이 섞여 #376의 "동시에 살아 있는 약 30개"를 재현하지 못함 → 수용. SC5에 상한 없는 실행의 서로 다른 컨텍스트 수를 요구
- 7(목표 없이 충족 가능): 도구 출력을 붙여 넣기만 해도 SC3, SC4가 충족되고, 지표가 실제 결함을 잡는지 확인하는 기준과 엣지 케이스 분류 규칙, 종합 판정이 없음 → 수용. 과거 실제 결함 재현 기준(SC10, 민석 "추가"), 엣지 케이스 분류를 도구 규칙(살아남은 변이의 변이 연산자 종류)으로 정의, 종합 판정 절을 요구(SC4, SC11)
- 8(확인 불가): SC8 "개선 방안 없음"을 검사할 방법이 없음 → 수용. 제안 표현(권장, 제안, 개선안, ~해야)을 찾는 검색 명령이 0건일 것으로 바꿈
- 9(전제의 범위): P2는 `version` 패키지 하나로만 확인함 → 수용. 미확인 가정으로 두고, 전체 실행 첫 단계에서 상한과 `create` 를 건 기준 실행과 건지 않은 기준 실행의 테스트 통과 수와 줄 커버리지가 같은지 확인(SC5a)
- 10(빠진 경우, 사소): 브릭 폴더가 CI의 문서 전용 빠른 경로에 없음 → 처리 불요. 이 브릭은 빌드 수정이 있어 전체 CI가 도는 것이 맞음

미확인 가정: 측정용 캐시 상한과 `ddl-auto=create` 가 `version` 밖의 패키지와 dockerTest에서도 테스트 결과를 바꾸지 않음(반박 9, SC5a로 확인)

## 포함 범위

- 프론트를 제외한 모든 테스트: 일반 테스트(`src/test`), dockerTest(`src/dockerTest`, 대상 코드에 `loadtestData` 포함), Gatling 도구 단위 테스트(`src/gatlingTest`), Gatling 부하 시나리오(`src/gatling`), CI 워크플로(`.github/workflows/ci.yml`, `deploy.yml`)와 그 안의 파이프라인 정책 검사 단계
- 개별 테스트 품질 측정(뮤테이션, 커버리지, 가짜로 테스트된 메서드, 냄새)은 실행 가능한 Kotlin/Java 테스트(`test`, `dockerTest`, `gatlingTest`) 대상. Gatling 부하 시나리오와 파이프라인 정책 검사(Python, 셸 테스트)는 프로세스 수준(무엇을 언제 어떤 기준으로 검사하는가)으로 분석
- 분석에 필요한 빌드 수정: PIT(Kotest 연동 포함)와 Kover를 Gradle에 추가하고, 측정용 실행에만 Spring 컨텍스트 캐시 상한, `ddl-auto=create`, `skipFailingTests` 와 건너뛴 테스트 검사를 둠. CI의 `build` 경로와 평소 `test` 태스크에는 넣지 않음
- 옛 태스크 브랜치(`task/20261209-test-quality-audit`)의 빌드 수정과 분석 스크립트 중 이 intent에 맞는 것을 가져옴. 옛 `.pipeline/tasks/` 폴더는 가져오지 않음
- 결과물: md 보고서 1개, 같은 내용을 사람이 읽도록 만든 HTML 아티팩트 1개, 둘 다 `docs/testing/` 아래에 커밋. 분석 스크립트와 원자료는 브릭 폴더 아래에 커밋
- 과거 실제 결함 2건(PR #125/#126의 JSON 키 누출, H2는 통과하고 MySQL에선 500이 난 `POST /posts`)을 커밋하지 않는 임시 작업에서 지금 코드에 되살려 현재 테스트가 잡는지 확인
- 줄 번호 참조 금지 검사의 예외 목록에 `.mortar/bricks/` 를 넣고 CLAUDE.md 문구를 맞춤(엔진 이름 변경의 뒷정리)

## 제외 범위

- 프론트 테스트
- 개선 방안 제시와 개선 구현(테스트 수정, 삭제, 추가 포함)
- 테스트 품질 시스템을 검증 단계(CI, 파이프라인)에 적용하는 일
- 유료 도구(ArcMutate 등) 구매
- claude.ai 등 외부에 아티팩트 게시

## 성공 기준

- SC1: `docs/testing/` 아래 md 보고서 1개와 HTML 아티팩트 1개가 브릭 PR로 main에 머지됨
- SC2: 보고서에 CI 포함 테스트 프로세스를 항목별(무엇을 검사하는가, 언제 도는가, 실패를 어떻게 막는가, 측정 지표 유무 등)로 실무 기준과 비교한 표가 있고, 각 실무 기준에 출처가 붙어 있으며, 격차마다 문제점이 적혀 있음
- SC3: 보고서에 "무의미한 테스트"의 정의가 측정 가능한 형태(예: 뮤테이션 고유 검출 0개, 검출 0개)로 적혀 있고, 그 정의로 센 비율과 해당 테스트 목록이 실제 도구 실행 결과로 들어 있음. 고유 검출은 소스 세트별로 세고, 같은 대상 코드를 공유하는 `test` 와 `dockerTest` 는 합친 행렬로도 셈
- SC4: 보고서에 소스 세트(`test`, `dockerTest`, `gatlingTest`)와 패키지별 커버리지와 뮤테이션 점수, 살아남은 결함 중 엣지 케이스 누락으로 분류된 사례(분류 규칙은 변이 연산자 종류로 보고서에 명시, 예: 경계 조건과 조건 부정 변이가 덮인 줄에서 살아남음), 가짜로 테스트된 메서드 목록, 테스트 냄새 종류별 건수가 실제 실행 결과로 들어 있음
- SC5: 보고서의 프로세스 문제점에 다음이 실제 실행 결과로 들어 있음: 상한 없는 전체 실행에서 만들어진 서로 다른 Spring 컨텍스트 수(캐시 통계 로그 기준), 캐시 상한만 걸었을 때 깨지는 테스트 목록과 그 원인(공유 H2 DB와 `create-drop`), `AppleInvalidClaimsLoginIntegrationTest` 의 반복 실행 재현율과 추적한 실패 응답(상태 코드와 본문)
- SC5a: 뮤테이션 점수는 원래 점수와 간헐 실패 테스트만 잡은 변이를 뺀 보정 점수가 함께 있고, PIT 실행마다 건너뛴 테스트 목록이 있으며 그 목록이 허용 목록(`AppleInvalidClaimsLoginIntegrationTest`, `PostIdempotencyIntegrationTest`) 밖으로 나가지 않음. 측정용 설정(캐시 상한, `ddl-auto=create`)을 건 기준 실행과 건지 않은 기준 실행의 테스트 통과 수와 줄 커버리지가 같다는 비교가 소스 세트마다 있음
- SC6: 측정의 한계(무료 PIT의 Kotlin 바이트코드 잡음과 그 필터링 방법, PIT 대상에서 빼거나 건너뛴 테스트와 이유 및 그 전에 시도한 해결, 실행하지 못한 대상과 이유, 지표와 실제 버그 검출력 사이 상관의 한계)가 보고서에 명시됨
- SC7: 보고서의 모든 수치는 재실행 가능한 명령과 함께 적혀 있음
- SC8: 개선 방안은 보고서에 없음(문제점과 근거까지). 보고서에서 제안 표현(권장, 제안, 개선안, 해야 한다, 바꿔야)을 찾는 검색 명령의 결과가 0건
- SC9: `./gradlew build` 와 `./gradlew dockerTest` 가 도구 도입과 브릭 문서 커밋 후에도 통과하고, 평소 `test` 태스크의 설정(컨텍스트 캐시 상한, `ddl-auto`, 힙 포함)과 테스트 코드는 바뀌지 않음(줄 번호 참조 금지 검사의 예외 목록 한 줄은 예외)
- SC10: 과거 실제 결함 2건을 지금 코드에 되살렸을 때 `test`, `dockerTest` 의 어느 테스트가 잡거나 못 잡는지와 되살린 방법(diff)이 보고서에 있고, 그 결과가 같은 코드의 뮤테이션 측정 결과와 비교되어 있음
- SC11: 보고서 첫머리에 종합 판정 절이 있고, 프로세스와 개별 테스트 품질 각각의 판정이 위 기준의 수치를 근거로 적혀 있음

## 요청 원문과 다른 점

- 요청은 "개선점을 도출해줘"였으나 개선 방안은 제시하지 않고 문제점 진단까지만 함(민석, 옛 태스크 2026-12-10 "여기선 개선 방안을 제시하지 않을 거야. 분석만 철저히 진행해", 이 브릭에서 "그대로 이어 가")
- 요청은 "만나쥬의 전반적인 테스트"였으나 프론트 테스트를 뺌(민석, 옛 태스크 같은 날 "프론트를 제외한 모든 테스트에 대해 분석해줘")
- 요청에 없던 빌드 수정(PIT, Kover 추가, 측정용 실행의 컨텍스트 캐시 상한과 `ddl-auto=create`, `skipFailingTests`)을 포함함(민석, 옛 태스크 "분석에 필요한 수정이야. 도입해", 이 브릭 "그래")
- 요청에 없던 측정을 추가함: Spring 컨텍스트 수, 캐시 상한에서 깨지는 테스트, 간헐 실패 재현율과 원인 추적, 보정 뮤테이션 점수(민석, 이 브릭 2026-12-10 위험 처리 답)
- 결과물 형태를 md 보고서 1개와 HTML 아티팩트 1개, main 브랜치 존재로 정함(민석의 성공 장면 답)
- 옛 intent의 "Gatling은 서버를 띄워서 실행"을 "시나리오는 분석만, `gatlingTest` 는 측정"으로 바꿈(민석, 2026-12-10 "시나리오는 분석만")
- 요청에 없던 과거 결함 재현 확인을 추가함(민석, 2026-12-10 "추가")
- 요청과 무관한 줄 번호 참조 금지 검사의 예외 경로 수정을 포함함(민석, 2026-12-10 "이 브릭에 포함")

## 작업 크기

M — 기능 하나 규모의 분석, 빌드 도구 추가가 있으나 제품 코드 변경 없음(시작 전 합의)

## 출처

- 노션 브릭: 없음
- GitHub 이슈: 없음(관련: #375, #376)
- 넘겨받은 태스크: `20261209-test-quality-audit`(브랜치 `task/20261209-test-quality-audit`, 커밋 `cd094d7`)

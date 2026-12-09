# 만나쥬 백엔드 테스트 품질 진단

> 측정 시점 커밋 {{pit_commit}} 기준, 2026-12-10 측정. 이 문서는 진단만 담고 개선 방안은 담지 않음. 수치는 전부 태스크 폴더 `.pipeline/tasks/20261209-test-quality-audit/analysis/` 의 스크립트가 측정 데이터에서 생성함.

## 1. 요약

- 테스트 {{layers.total}}개(일반 {{layers.perTask.test}}, dockerTest {{layers.perTask.dockerTest}}, gatlingTest {{layers.perTask.gatlingTest}}) 중 {{pit.merged.categories.meaningless}}개({{pct:pit.merged.categories.meaninglessRatioOfAll}})가 변이 행렬 기준 무의미 테스트(무검출 또는 다른 테스트에 포함되는 중복). 변이로 잴 수 있는 테스트만 분모로 하면 {{pct:pit.merged.categories.meaninglessRatioOfMeasurable}}
- 운영 코드에 심은 변이 {{pit.merged.mutants}}개에서 Kotlin 컴파일러 생성 코드 잡음 {{pit.merged.noise}}개를 뺀 {{summary.total}}개 중 테스트가 잡은 비율(엄격 검출률) {{pct:summary.strict}}, 살아남은 변이 중 경계와 분기 누락 {{summary.edge}}개, 결과 검증 누락 {{summary.assert}}개
- CI 최근 {{ci.runs}}회 중 {{ci.flakyRuns}}회({{pct:ci.flakyRatio}})가 같은 코드에서 통과한 적 있는 테스트의 실패(불안정 테스트)로 막힘, 그중 {{ci.flakyByTest.ChatStompFrameGuardIntegrationTest}}회가 채팅 STOMP 프레임 검사 통합 테스트 하나

<!--SUMMARY-->

## 2. 측정 방법과 판정 기준

### 2.1 왜 이 기준인가

- 테스트 통과는 검증의 증거가 아님. 만나쥬에서 실제로 PR #125와 #126의 "JSON에 키가 새지 않는다" 검증이 키 이름 대소문자 불일치로 버그 유무와 무관하게 항상 통과했고, H2 테스트 306개가 모두 통과한 상태에서 실제 MySQL 첫 요청이 500으로 실패함
- 그래서 "테스트가 결함을 잡는가"를 직접 잼: 운영 코드에 작은 결함(변이)을 심고 테스트가 실패하는지 봄(뮤테이션 테스트). Google은 이를 코드 리뷰 단계에 붙여 운영함([Petrović 외, TSE 2021](https://research.google/pubs/practical-mutation-testing-at-scale-a-view-from-google/), [ICSE-SEIP 2018](https://research.google/pubs/state-of-mutation-testing-at-google/))
- 커버리지는 실행 여부만 알려 주는 관문으로만 씀([Google Testing Blog, 2020-08](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html))
- 단일 지표로 판정하지 않음: 2026 재현 연구에서 LLM이 작성한 테스트의 커버리지와 변이 점수는 실제 버그 검출력과 중간 이하의 상관만 보임([arXiv 2607.22880](https://arxiv.org/pdf/2607.22880)). 이 레포 테스트 대부분을 에이전트가 썼으므로 변이 행렬, 커버리지, 테스트 냄새, CI 실패 이력을 겹쳐 봄([arXiv 2609.24341](https://arxiv.org/html/2609.24341), [AgoneTest](https://arxiv.org/html/2511.20403v1))
- 판정은 도구 수치로 하고, 사람이나 에이전트가 읽는 표본은 오판률(정밀도)을 재는 데만 씀

### 2.2 도구와 설정

- PIT {{tools.pit}}(Gradle 플러그인 `info.solidsoft.pitest` 1.19.0, Kotest 연동 `kotest-extensions-pitest` 6.0.3, JUnit 5 연동 1.2.3), 변이 연산자 `DEFAULTS` 그룹(실제 생성된 연산자와 변이 수: {{tools.mutators}})
- 전체 변이 행렬(full mutation matrix): 변이마다 그 코드를 실행하는 모든 테스트를 돌려 어떤 테스트가 어떤 변이를 잡는지 기록. 테스트별 고유 검출과 중복 판정의 근거
- 시간 초과 보정: PIT 기본값(배수 1.25, 상수 4초)에서는 Spring 컨텍스트 기동 시간 때문에 버전 패키지 변이 98개 중 55개가 "시간 초과"로 나왔고 PIT는 이를 검출로 셈. 배수 2.0, 상수 30초로 바꾸자 0개. 이 보정 없이 낸 점수는 부풀려짐
- Kotlin 잡음: 컴파일러가 만든 `componentN`, `copy`, data class의 `equals`/`hashCode`/`toString` 변이와 `Intrinsics` null 검사 호출 제거 변이는 점수 계산에서 뺌(규칙: {{pit.rules.noiseMethods}}). PIT의 `avoidCallsTo` 로 미리 빼지 않은 이유: 이 옵션은 해당 호출이 있는 줄 전체를 빼는데, Kotlin은 객체 비교(`==`, `!=`)도 같은 내부 호출로 컴파일하므로 조건문이 측정에서 사라짐. 첫 측정에서 이 설정 때문에 계획 패키지 변이가 73개에서 92개로 늘어나는 차이를 확인하고 전부 다시 측정함
- 커버리지: Kover 0.9.11, 테스트 태스크 하나씩 따로 실행
- 테스트 냄새: 공개 카탈로그([testsmells.github.io](https://testsmells.github.io/pages/testsmells.html), [검출 도구 매핑 연구](https://arxiv.org/abs/2104.14640))에서 Kotlin/Kotest에 적용 가능한 것을 골라 정규식 규칙으로 검출하고, 냄새마다 표본을 읽어 정밀도를 잼. Kotlin 전용 검출 도구는 찾지 못함

### 2.3 무의미한 테스트의 정의

- 단위: leaf 테스트 하나(Kotest 가장 안쪽 테스트, JUnit `@Test` 메서드)
- 무검출: 변이를 하나 이상 실행하지만 하나도 잡지 못함
- 중복(진부분집합): 잡는 변이 집합이 다른 한 테스트가 잡는 집합에 완전히 포함되고 더 작음
- 중복(동일 집합): 잡는 변이 집합이 똑같은 테스트 묶음에서 이름순 첫 테스트를 대표로 남기고 나머지
- 무의미 = 무검출 + 중복. 세 소스셋(일반, dockerTest, gatlingTest) 결과를 변이 단위로 합친 행렬 기준
- 따로 세는 것: 측정 범위 밖(컨벤션 패키지, 설정과 배포 파일과 마이그레이션 검사처럼 운영 코드 변이로 검출력을 잴 수 없는 테스트, 규칙: {{pit.rules.outOfScopePackages}}, {{pit.rules.outOfScopeClasses}}, 클래스 이름 패턴 `{{pit.rules.outOfScopeClassPattern}}`), 커버 0(변이를 하나도 실행하지 않음)
- 이 정의의 한계: 변이 연산자가 표현하지 못하는 결함(예외 메시지 문구, 로그, DB 제약, 동시성 경합, 응답 필드 이름)만 지키는 테스트도 무검출이나 중복으로 셀 수 있음. 그래서 4.2절에서 표본을 읽어 오판률을 잼

## 3. 테스트 프로세스의 실무 대비 수준

### 3.1 테스트 구성

{{table:layers}}

- 테스트 시간은 Gradle 보고서 기준 leaf 실행 시간 합이며 Spring 컨텍스트 기동 시간은 포함되지 않음
- H2 기반 Spring 통합 테스트는 `application-test.yml` 에서 스키마를 JPA 애너테이션으로 만듦(`ddl-auto: create-drop`, Flyway 꺼짐). 운영 스키마를 만드는 Flyway 마이그레이션은 dockerTest에서만 실제 MySQL에 적용됨

### 3.2 항목별 비교

| 항목 | 만나쥬 현황 | 실무 기준(출처) | 수준 | 격차와 문제점 |
|---|---|---|---|---|
| 테스트 계층 비율 | 단위 {{pct:layer_ratio.unit}}, H2 통합 {{pct:layer_ratio.spring_h2}}, 실제 MySQL {{pct:layer_ratio.docker_mysql}} | 빠르고 고립된 단위 테스트가 다수, 위로 갈수록 적게([Vocke, 2018](https://martinfowler.com/articles/practical-test-pyramid.html)) | 실무 수준 이상 | 피라미드 모양은 갖춤. API 응답 형식을 소비자(앱)와 맞추는 계약 테스트는 없어 응답 필드 변경은 앱 쪽에서만 드러남 |
| 운영 DB와의 일치 | 통합 테스트 대부분이 H2(MySQL 모드, 스키마는 애너테이션에서 생성), 실제 MySQL 검사는 dockerTest {{layers.perTask.dockerTest}}개 | 운영과 같은 DB 엔진과 버전으로 검사([Testcontainers 가이드](https://testcontainers.com/guides/replace-h2-with-real-database-for-testing), [Docker 문서](https://docs.docker.com/guides/testcontainers-java-replace-h2/problem-with-h2/)) | 부분 | H2 통과가 MySQL 동작을 보장하지 않는 사례가 이미 있었음(UUID 칼럼 타입 누락, 칼럼 폭). H2와 MySQL 칼럼 폭 차이를 잡는 dockerTest가 뒤늦게 추가된 상태 |
| 실행 시간 | PR 검사 중앙값 {{ci.durations.pull_request.median}}분(p90 {{ci.durations.pull_request.p90}}분), merge queue 중앙값 {{ci.durations.merge_group.median}}분, 한 잡에서 `build dockerTest` 순차 실행 | 10분 빌드, 넘으면 단계를 나눈 빌드([Fowler, Continuous Integration](https://martinfowler.com/articles/continuousIntegration.html)) | 실무 수준 | 중앙값은 기준 안, p90은 기준을 넘음. 빠른 검사와 느린 검사를 나누지 않아 dockerTest 실패도 전체 재실행이 필요 |
| 불안정 테스트 관리 | 최근 {{ci.runs}}회 중 {{ci.flakyRuns}}회({{pct:ci.flakyRatio}}) 불안정 실패, 재시도와 격리와 추적 장치 없음 | Google 전체 테스트 실행의 약 1.5%가 불안정 결과(2016), 큰 테스트일수록 높음(대형 14%, [Google Testing Blog 2017](https://testing.googleblog.com/2017/04/where-do-our-flaky-tests-come-from.html)). 재시도보다 격리와 소유자 지정(실무 블로그, [2026](https://contextqa.com/blog/flaky-tests-in-ci-cd-without-retries/)) | 미흡 | 비율 단위가 다름(만나쥬는 CI 실행 단위, Google은 테스트 실행 단위)이라 직접 비교는 못 함. 다만 같은 테스트(채팅 STOMP 프레임 검사)가 3주 동안 {{ci.flakyByTest.ChatStompFrameGuardIntegrationTest}}회 머지를 막았고 이를 기록하는 곳이 없음 |
| 커버리지와 변이 지표 | 이번 태스크 전까지 측정 도구 없음, 리뷰와 연결 없음 | 커버리지는 변경 단위로 리뷰에 보이게(60/75/90% 지침, [Google 2020](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html)), 변이 결과를 리뷰에 표시([Google TSE 2021](https://research.google/pubs/practical-mutation-testing-at-scale-a-view-from-google/)) | 미흡 | 테스트가 결함을 잡는지 확인하는 신호가 "통과 여부"뿐. 이 보고서의 측정이 첫 기준선 |
| 건너뛴 테스트 차단 | 건너뛴 테스트가 하나라도 있으면 빌드 실패(`build.gradle.kts` 의 테스트 리스너) | 격리된 테스트는 보이지 않는 커버리지가 되므로 보이게 관리(실무 블로그, [2026](https://qajobfit.com/resources/flaky-test-quarantine-in-ci)) | 실무 수준 이상 | 조용히 꺼지는 테스트가 생길 수 없음. 대신 불안정 테스트를 잠시 빼 둘 공식 경로도 없음 |
| 컨벤션 강제 | detekt(기준선 고정), Konsist 컨벤션 테스트, 줄 번호 참조 검사가 `build` 에서 실행 | 정적 분석과 규칙 검사를 CI에서 자동 실행 | 실무 수준 이상 | 테스트 코드 자체의 품질 규칙(검증문 없음, 잠자는 테스트 등)은 검사 대상이 아님 |
| CI 트리거와 머지 경로 | PR, merge queue, main push(캐시 저장용) 실행, 필수 체크 `build-and-test`, main은 merge queue 필수 | merge queue는 대기 중인 PR을 합친 상태로 검사([GitHub 문서](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-a-merge-queue)) | 실무 수준 이상 | merge queue에서만 드러난 불안정 실패 3회가 머지를 늦춤 |
| 문서 전용 변경 생략 | 문서 전용 PR은 Gradle 단계만 생략, 필수 체크는 유지 | 변경 영향 범위에 맞춘 검사 | 실무 수준 | 분류 스크립트 자체에 셸 테스트가 있음 |
| 파이프라인 정책 검사 | 모든 CI 실행에서 에이전트 파이프라인 도구의 Python `unittest`, 셸 문법 검사, 문서 전용 분류 셸 테스트를 Gradle보다 먼저 실행, 실패 시 머지 차단 | CI 스크립트와 개발 도구도 코드처럼 검사 | 실무 수준 이상 | 앱 변경과 무관한 PR에서도 매번 돎(비용은 작음). 이 단계 실패와 앱 테스트 실패가 같은 필수 체크 하나로 묶여 구분되지 않음 |
| 배포 전후 검증 | main 머지 후 테스트 없이 이미지 빌드(`bootJar`), 배포 후 `/actuator/health` UP 확인, 실패 시 자동 롤백 | 일부 트래픽에 먼저 내보내 지표를 평가하는 카나리([Google SRE Workbook 16장](https://sre.google/workbook/canarying-releases/)) | 부분 | 헬스체크는 기동 여부만 봄. 배포 후 실제 API를 호출하는 검사나 단계적 배포 없음. 배포 이미지는 merge queue에서 검사한 커밋과 같은 코드라 재검사 생략 자체는 근거 있음 |
| 부하 테스트 | Gatling 시나리오는 수동 실행, 시나리오 도구의 단위 테스트(gatlingTest {{layers.perTask.gatlingTest}}개)는 `check` 에서 실행 | 큰 테스트(성능 포함)는 별도 주기로 실행([SWE at Google 14장](https://abseil.io/resources/swe-book/html/ch14.html)) | 부분 | 성능 회귀는 사람이 측정을 돌릴 때만 드러남 |
| 보안과 의존성 검사 | 의존성 취약점 검사(SCA), 정적 보안 분석 없음 | 소프트웨어 공급망 실패가 OWASP Top 10 2025 3위([A03:2025](https://owasp.org/Top10/2025/A03_2025-Software_Supply_Chain_Failures/)) | 미흡 | 알려진 취약 의존성이 들어와도 CI가 알려 주지 않음 |
| 테스트 결과 보관 | 실패 시 `build/reports/tests/test` 만 아티팩트로 올림 | 실패 분석에 필요한 보고서를 남김 | 부분 | dockerTest 보고서는 올리지 않음. 불안정 실패 9회 중 dockerTest 실패도 있었음 |

### 3.3 프로세스에서 확인된 문제

- 불안정 테스트가 같은 곳에서 반복됨: {{ci_flaky_list}}. 실패 실행과 근거는 태스크 폴더 `analysis/data/ci-history.md`
- PIT의 단일 JVM 커버리지 실행에서만 실패하는 테스트: 모집글 멱등 생성의 동시 요청 케이스 2개(`PostIdempotencyIntegrationTest`). 두 스레드를 래치로 동시에 출발시키고 10초 안에 응답을 기다리는 구조라 실행 순서나 계측 부하에 민감함. 원인 미확인, 이 측정에서는 제외함
- 테스트 로그 잡음: 테스트 컨텍스트가 닫힌 뒤에도 알림 발송 스케줄 작업이 사라진 H2 DB를 조회해 ERROR 로그가 반복됨. CI 실패 로그에서 진짜 원인을 찾기 어렵게 함
- 측정 도구 도입 중 확인된 빌드 함정: PIT Gradle 플러그인은 기본으로 JUnit Platform launcher를 테스트 클래스패스에 추가하는데, 그 버전(1.13)이 Spring Boot가 고정한 엔진(1.11)과 달라 일반 `test` 태스크까지 실행 불능이 됨. 이 측정에서는 자동 추가를 꺼서 해결함(`addJUnitPlatformLauncher`)

## 4. 무의미한 테스트

### 4.1 분류 결과

{{table:categories}}

<!--MEANINGLESS-->

소스셋별로 따로 계산한 값(다른 소스셋 테스트와의 중복은 보지 않음):

{{table:categories_per_set}}

### 4.2 표본 판정(오판률)

<!--MEANINGLESS_SAMPLES-->

### 4.3 목록

무검출(커버만 하고 아무 변이도 잡지 못함):

{{list:no_kill:80}}

중복(진부분집합):

{{list:redundant_subset:80}}

중복(동일 집합, 대표 아님):

{{list:redundant_equal:80}}

## 5. 개별 테스트 품질

### 5.1 패키지별 커버리지와 변이 검출

{{table:packages}}

- 엄격 검출률 = 검출 / (잡음 뺀 변이). 시간 초과, 메모리 오류, 실행 오류는 검출에 넣지 않음. PIT 기본 점수는 이들을 검출로 세므로 "시간 초과 등 포함" 칸이 PIT 보고서 숫자와 같은 기준
- 잡음 포함 칸은 Kotlin 컴파일러 생성 코드 변이까지 분모와 분자에 넣은 값(비교용)

<!--PACKAGES-->

### 5.2 살아남은 변이: 엣지 케이스와 검증 누락

{{table:survivors}}

<!--SURVIVORS-->

### 5.3 가짜로 테스트된 메서드

<!--PSEUDO-->

### 5.4 테스트 냄새

{{table:smells}}

<!--SMELLS-->

## 6. 측정의 한계

- 변이 연산자가 표현하는 결함만 잼: `DEFAULTS` 그룹은 조건, 경계, 산술, 반환값, void 호출 제거를 바꿈. SQL 문자열, JPA 매핑과 칼럼 제약, 트랜잭션 경계, 락 순서, 설정 파일, 메시지 문구는 변이 대상이 아니므로 이를 지키는 테스트의 가치는 이 측정에 잡히지 않음. 그런 테스트가 무검출이나 중복으로 분류될 수 있고, 4.2절 표본의 오판률이 그 크기를 보여 줌
- 동등 변이(equivalent mutant): 바꿔도 동작이 같아 어떤 테스트도 잡을 수 없는 변이가 생존 수에 섞여 있음. 5.2절 경계 표본에서 비율을 잼
- 중복 판정은 "지금 심은 변이 기준"의 중복: 두 테스트가 같은 변이를 잡아도 다른 입력 영역을 문서화하거나, 변이 연산자에 없는 결함을 하나만 잡을 수 있음. 그래서 중복 목록은 삭제 후보 목록이 아님
- 커버리지 실행 1회 기준: PIT는 변이 전 테스트 실행에서 어떤 테스트가 어떤 코드를 지나는지 기록하고 그 테스트만 다시 돌림. 실행마다 경로가 달라지는 테스트(시간, 동시성 의존)는 결과가 흔들릴 수 있음
- 제외한 테스트: 모집글 멱등 생성 통합 테스트(`PostIdempotencyIntegrationTest`)는 PIT 단일 JVM 실행에서 변이 없이도 실패해 변이 측정에서 뺌. 이 테스트의 검출력은 측정되지 않음
- 시간 초과 보정값(배수 2.0, 상수 30초)은 버전 패키지 측정으로 정함. 더 느린 테스트가 있는 패키지에서는 일부 "시간 초과"가 실제 무한 루프가 아니라 느린 실행일 수 있어 엄격 검출률에서는 빼고 따로 셈
- 테스트 냄새는 정규식 규칙: 표본 정밀도 50% 미만 규칙은 "신뢰 낮음"으로 표시하고 결론에 쓰지 않음. 재현율(놓친 냄새)은 재지 않음
- CI 이력은 최근 200회(2026-11-07~12-09): 그 전의 실패와 로컬 실행 실패는 포함되지 않음. 불안정 판정은 실패 로그를 읽고 같은 코드가 다른 실행에서 통과했는지로 함
- 실무 비교의 출처 일부는 대기업 사례(Google)와 실무 블로그: 1인 개발 규모와 직접 비교되는 수치 기준이 아니라 방향의 기준으로 씀. 등급(실무 수준 이상, 실무 수준, 부분, 미흡)은 판정자 1명의 판단
- gatlingTest는 부하 시나리오 자체가 아니라 시나리오 도구 코드의 단위 테스트만 측정함. 부하 시나리오는 프로세스 항목으로만 봄
- 테스트 대부분을 AI 에이전트가 작성했고 이 측정도 AI 에이전트가 수행함: 판정 기준과 규칙을 먼저 정하고 도구 수치로 판정해 판단 개입을 줄였지만, 표본 판정은 같은 에이전트의 판단임

## 7. 재실행 방법

- 테스트 결과(Gradle JUnit XML): `./gradlew build dockerTest`
- 변이 측정(패키지별, 재실행 시 끝난 패키지는 건너뜀): `bash .pipeline/tasks/20261209-test-quality-audit/analysis/run_pitest.sh test`, 같은 명령에 `dockerTest`, `gatlingTest`, 가짜로 테스트된 메서드는 두 번째 인자 `descartes`
- 커버리지: `./gradlew test koverXmlReport -Pkover -x dockerTest -x gatlingTest` 처럼 테스트 태스크 하나씩, 전체는 `./gradlew test dockerTest gatlingTest koverXmlReport -Pkover`
- 요약 데이터: 태스크 폴더 `analysis/` 에서 `pit_matrix.py`, `kover_summary.py`, `smells.py`, `layers.py`, `ci_history.py`, 보고서는 `build_report.py`(각 파일 첫 주석에 인자)
- 분석 규칙 단위 테스트: 태스크 폴더 `analysis/` 에서 `python3 -m unittest test_analysis`

## 8. 용어

- 변이(mutant): 운영 코드에 일부러 심은 작은 결함 하나(조건 뒤집기, 반환값 바꾸기, 호출 지우기 등)
- 검출(killed): 변이를 심은 상태에서 테스트가 실패함
- 생존(survived): 변이를 실행하는 테스트가 있는데 모두 통과함. 그 동작을 아무 테스트도 확인하지 않는다는 뜻
- 미실행(no coverage): 변이가 든 코드를 실행하는 테스트가 없음
- leaf 테스트: 더 쪼갤 수 없는 테스트 케이스 하나
- 가짜로 테스트된 메서드(pseudo-tested): 테스트가 실행은 하지만 메서드 본문을 통째로 바꿔도 아무 테스트도 실패하지 않는 메서드

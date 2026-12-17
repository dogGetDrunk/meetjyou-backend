# 만나쥬 백엔드 테스트 품질 진단

> 측정 대상 커밋 `{{pit_commit}}`(운영 코드는 2026-12-08 `7c8fc9c` 이후 그대로), 측정 2026-12-15~12-17. 이 문서는 진단만 담고 고치는 방법은 담지 않음. 모든 수치는 브릭 폴더 `.mortar/bricks/20261213-test-quality-reaudit/analysis/` 의 스크립트가 측정 원자료에서 생성함(7절에 명령).

## 1. 종합 판정

- **프로세스: 실무 기준의 뼈대는 갖췄지만 결함 검출력을 보는 신호가 없음.** merge queue, 건너뛴 테스트 차단, 컨벤션 검사, 실제 MySQL 검사는 실무 수준 이상. 반면 CI 최근 {{ci.runs}}회 중 {{ci.flakyRuns}}회({{pct:ci.flakyRatio}})가 불안정 테스트로 막혔고 이를 기록하거나 격리하는 장치가 없으며, 커버리지와 변이 같은 검출력 지표, 의존성 취약점 검사, 앱과의 API 계약 검사가 없음(3절)
- **측정 가능성: 테스트끼리 상태를 공유해 도구를 그대로 붙일 수 없음.** 평소 전체 실행이 Spring 컨텍스트 {{dx.contexts}}개를 만들고, 컨텍스트 캐시 상한만 {{dx.capMax}}로 걸면 {{dx.capTests}}개 중 {{dx.capFailures}}개({{dx.capClasses}}개 클래스)가 실패함. 공유 H2 DB를 `create-drop` 으로 쓰는 탓에 캐시에서 밀려난 컨텍스트가 닫히며 다른 컨텍스트의 테이블까지 지움. 측정 전용 되돌림을 끄면 `auth` 패키지 대조군 47개 중 26개가 거짓 검출됨(3.3절)
- **개별 테스트: 실행하는 코드의 결과는 대체로 확인하지만, 실행만 하고 확인하지 않는 메서드와 분기가 남아 있음.** test와 dockerTest를 합친 엄격 검출률 {{pct:summary.strict}}(잡음 뺀 변이 {{summary.total}}개 중 {{summary.killed}}개). 극단 변이로 본 가짜로 테스트된 메서드 {{dx.pseudoMethods}}개({{dx.pseudoClasses}}개 클래스). 살아남은 경계와 분기 변이 {{summary.edge}}개 중 표본 정밀도는 {{pct:dx.precision.edge}}로, 나머지는 동작이 같거나 도달할 수 없는 방어 코드임(5절)
- **"무의미한 테스트" 수치는 이 레포에서 쓸 수 없음.** 도구 판정으로는 {{pct:pit.merged.categories.meaninglessRatioOfAll}}가 무의미로 나오지만, 표본을 읽은 정밀도가 무검출 {{pct:dx.precision.no_kill}}, 중복 {{pct:dx.precision.redundant}}임. 무검출 표본 20개 모두 PIT `DEFAULTS` 연산자가 깰 수 없는 동작(오류 분기, 상태 코드 상수, Kotlin non-null 반환)이나 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사하는 테스트였음(4절)
- **과거 실제 결함 3개 중 2개는 지금도 어떤 테스트에도 걸리지 않음.** 계획서 요청의 `@JsonIgnore` 제거와 멱등 키 UUID 칼럼 타입 지정 제거. 둘 다 애너테이션 결함이라 변이 측정이 원리상 보지 못하는 종류이고, 같은 종류의 파티 쪽 결함만 회귀 테스트 2개가 잡음(5.6절)

## 2. 측정 방법과 판정 기준

### 2.1 왜 이 기준인가

- 테스트 통과는 검증의 증거가 아님. 만나쥬에서 실제로 PR #125와 #126의 "JSON에 키가 새지 않는다" 검증이 키 이름 대소문자 불일치로 버그 유무와 무관하게 항상 통과했고, H2 테스트 306개가 모두 통과한 상태에서 실제 MySQL 첫 요청이 500으로 실패함
- 그래서 "테스트가 결함을 잡는가"를 직접 잼: 운영 코드에 작은 결함(변이)을 심고 테스트가 실패하는지 봄(뮤테이션 테스트). Google은 이를 코드 리뷰 단계에 붙여 운영함([Petrović 외, TSE 2021](https://research.google/pubs/practical-mutation-testing-at-scale-a-view-from-google/))
- 커버리지는 실행 여부만 알려 주는 관문으로만 씀([Google Testing Blog, 2020-08](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html))
- 단일 지표로 판정하지 않음: LLM이 작성한 테스트에서 검사 대상 코드에 이미 버그가 있을 수 있는 상황이면 커버리지와 변이 점수가 믿을 만한 지표가 되지 못한다는 2026년 연구가 있음([arXiv 2607.22880](https://arxiv.org/abs/2607.22880), ISSTA 2026). 이 레포 테스트 대부분을 에이전트가 썼으므로 변이 행렬, 극단 변이, 커버리지, 테스트 냄새, CI 실패 이력, 과거 실제 결함 재현을 겹쳐 봄
- 판정은 도구 수치로 하고, 사람이 읽는 표본(시드 고정 무작위 추출, 시드 {{samples.seed}})은 각 도구 규칙의 오판률(정밀도)을 재는 데만 씀

### 2.2 도구와 설정

- PIT {{tools.pit}}(Gradle 플러그인 `info.solidsoft.pitest` 1.19.0, Kotest 연동 `kotest-extensions-pitest` 6.0.3), 변이 연산자 `DEFAULTS` 그룹. 실제로 생성된 연산자와 변이 수: {{tools.mutators}}
- 극단 변이(Descartes 1.3.4): 메서드 본문을 통째로 기본값 반환으로 바꿈. 바꿔도 아무 테스트도 실패하지 않으면 "가짜로 테스트된 메서드"
- 전체 변이 행렬(full mutation matrix): 변이마다 그 코드를 실행하는 모든 테스트를 돌려 어떤 테스트가 어떤 변이를 잡는지 기록. 테스트별 고유 검출과 중복 판정의 근거. Descartes는 행렬 없이 돌림
- 패키지 하나를 작업 JVM 4개(힙 3g)로 돌리고, 시간 한도는 상수 120초에 배수 2.0(image 패키지만 300초). dockerTest는 MySQL 8.0.41 서버 하나를 작업 JVM들이 공유하고, 서버 전체 카운터를 읽는 비용 스펙(`PlaceSearchCostDockerTest`)만 작업 JVM 1개로 따로 돌린 뒤 변이별로 합침
- 대조군: 결과에 영향이 없는 Kotlin null 검사 호출(`Intrinsics.checkNotNull*`) 제거 변이. 이것이 "검출"되면 측정 잡음(앞 테스트가 남긴 상태 등)이라는 뜻이라, 대조군 검출 수를 측정 오염의 지표로 씀(5.1절 대조군 표)
- Kotlin 잡음: 컴파일러가 만든 `componentN`, `copy`, data class의 `equals`/`hashCode`/`toString` 변이와 대조군 변이는 점수 계산에서 뺌(메서드 이름 규칙은 브릭 폴더 `analysis/data/pit-summary.json` 의 `rules.noiseMethods`)
- 커버리지: Kover 0.9.11, 테스트 태스크 하나씩 따로(소스셋별 값), 세 태스크를 한 번에(패키지별 값)
- 테스트 냄새: 공개 카탈로그([testsmells.github.io](https://testsmells.github.io/pages/testsmells.html))에서 Kotlin/Kotest에 적용 가능한 것을 골라 정규식 규칙으로 검출하고, 냄새마다 표본을 읽어 정밀도를 잼

### 2.3 무의미한 테스트의 정의

- 단위: leaf 테스트 하나(Kotest 가장 안쪽 테스트, JUnit `@Test` 메서드)
- 무검출: 변이를 하나 이상 실행하지만 하나도 잡지 못함
- 중복(진부분집합): 잡는 변이 집합이 다른 한 테스트가 잡는 집합에 완전히 포함되고 더 작음
- 중복(동일 집합): 잡는 변이 집합이 똑같은 테스트 묶음에서 이름순 첫 테스트를 대표로 남기고 나머지
- 무의미 = 무검출 + 중복. `test` 와 `dockerTest` 는 같은 운영 코드를 공유하므로 변이 단위로 합친 행렬로 판정하고, 소스셋별 단독 값도 함께 냄. `gatlingTest` 는 운영 코드가 달라 따로 셈
- 따로 세는 것: 측정 범위 밖(컨벤션 패키지 {{pit.rules.outOfScopePackages}}, 설정과 배포 파일과 마이그레이션 검사처럼 운영 코드 변이로 잴 수 없는 테스트, 클래스 이름 패턴 `{{pit.rules.outOfScopeClassPattern}}`), 커버 0(변이를 하나도 실행하지 않음)
- 이 정의가 실제로 얼마나 맞는지는 4.2절 표본 정밀도가 보여 줌. 결론부터: 무검출과 중복 판정은 이 레포에서 대부분 오판임

## 3. 테스트 프로세스의 실무 대비 수준

### 3.1 테스트 구성

{{table:layers}}

- 테스트 시간은 Gradle 보고서 기준 leaf 실행 시간 합이며 Spring 컨텍스트 기동 시간은 포함되지 않음
- H2 기반 Spring 통합 테스트는 `application-test.yml` 에서 스키마를 JPA 애너테이션으로 만듦(`ddl-auto: create-drop`, Flyway 꺼짐). 운영 스키마를 만드는 Flyway 마이그레이션은 dockerTest에서만 실제 MySQL에 적용됨

### 3.2 항목별 비교

| 항목 | 만나쥬 현황 | 실무 기준(출처) | 수준 | 격차와 문제점 |
|---|---|---|---|---|
| 테스트 계층 비율 | 단위 {{pct:layer_ratio.unit}}, H2 통합 {{pct:layer_ratio.spring_h2}}, 실제 MySQL {{pct:layer_ratio.docker_mysql}} | 빠르고 고립된 단위 테스트가 다수, 위로 갈수록 적게([Vocke, 2018](https://martinfowler.com/articles/practical-test-pyramid.html)) | 실무 수준 이상 | 피라미드 모양은 갖춤. API 응답 형식을 소비자(앱)와 맞추는 계약 테스트는 없어 응답 필드 변경은 앱 쪽에서만 드러남 |
| 운영 DB와의 일치 | 통합 테스트 대부분이 H2(MySQL 모드, 스키마는 애너테이션에서 생성), 실제 MySQL 검사는 dockerTest {{layers.perTask.dockerTest}}개 | 운영과 같은 DB 엔진과 버전으로 검사([Testcontainers 가이드](https://testcontainers.com/guides/replace-h2-with-real-database-for-testing), [Docker 문서](https://docs.docker.com/guides/testcontainers-java-replace-h2/problem-with-h2)) | 부분 | H2 통과가 MySQL 동작을 보장하지 않는 사례가 이미 있었음(UUID 칼럼 타입 누락, 칼럼 폭). H2와 MySQL 칼럼 폭 차이를 잡는 dockerTest가 뒤늦게 추가된 상태 |
| 테스트 격리와 측정 가능성 | 평소 실행이 Spring 테스트 컨텍스트 {{dx.contexts}}개를 만들고(기본 캐시 상한 32 안), 대부분의 H2 컨텍스트가 DB 하나를 `create-drop` 으로 공유. 캐시 상한만 {{dx.capMax}}로 낮추면 {{dx.capFailures}}개 실패 | 컨텍스트는 설정 조합마다 따로 만들어지고, 상한(기본 32)을 넘으면 오래된 것부터 닫힘. 컨텍스트가 많으면 테스트 시간이 불필요하게 늘어남([Spring Framework 문서](https://docs.spring.io/spring-framework/reference/testing/testcontext-framework/ctx-management/caching.html)). 테스트 사이 공유 상태(파일, 목 상태)가 실행 순서 의존 실패의 원인([JavaScript 순서 의존 테스트 연구, 2025](https://arxiv.org/abs/2501.12680)) | 부분 | 평소 실행 순서에서는 모두 통과하지만, 컨텍스트가 닫히는 순서나 같은 테스트를 반복 실행하는 측정 도구가 들어오면 앞 테스트의 흔적으로 실패함. 측정 전용 되돌림 없이는 변이 측정 결과를 믿을 수 없음(3.3절) |
| 실행 시간 | PR 검사 중앙값 {{ci.durations.pull_request.median}}분(p90 {{ci.durations.pull_request.p90}}분), merge queue 중앙값 {{ci.durations.merge_group.median}}분, 한 잡에서 `build dockerTest` 순차 실행 | 10분 빌드, 넘으면 단계를 나눈 빌드([Fowler, Continuous Integration](https://martinfowler.com/articles/continuousIntegration.html)) | 실무 수준 | 중앙값은 기준 안, p90은 기준을 넘음. 빠른 검사와 느린 검사를 나누지 않아 dockerTest 실패도 전체 재실행이 필요 |
| 불안정 테스트 관리 | 최근 {{ci.runs}}회 중 {{ci.flakyRuns}}회({{pct:ci.flakyRatio}}) 불안정 실패, 재시도와 격리와 추적 장치 없음 | Google 전체 테스트 실행의 약 1.5%가 불안정 결과([Google Testing Blog 2016](https://testing.googleblog.com/2016/05/flaky-tests-at-google-and-how-we.html)), 큰 테스트일수록 불안정할 가능성이 높음([Google Testing Blog 2017](https://testing.googleblog.com/2017/04/where-do-our-flaky-tests-come-from.html)). 재시도보다 격리와 소유자 지정(실무 블로그, [2026](https://contextqa.com/blog/flaky-tests-in-ci-cd-without-retries/)) | 미흡 | 비율 단위가 다름(만나쥬는 CI 실행 단위, Google은 테스트 실행 단위)이라 직접 비교는 못 함. 다만 같은 테스트(채팅 STOMP 프레임 검사)가 {{ci.from}}~{{ci.to}} 동안 {{ci.flakyByTest.ChatStompFrameGuardIntegrationTest}}회 머지를 막았고 이를 기록하는 곳이 없음 |
| 커버리지와 변이 지표 | 이 진단 전까지 측정 도구 없음, 리뷰와 연결 없음 | 커버리지는 변경 단위로 리뷰에 보이게(60/75/90% 지침, [Google 2020](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html)), 변이 결과를 리뷰에 표시([Google TSE 2021](https://research.google/pubs/practical-mutation-testing-at-scale-a-view-from-google/)) | 미흡 | 테스트가 결함을 잡는지 확인하는 신호가 "통과 여부"뿐. 이 보고서의 측정이 첫 기준선 |
| 건너뛴 테스트 차단 | 건너뛴 테스트가 하나라도 있으면 빌드 실패(`build.gradle.kts` 의 테스트 리스너) | 격리된 테스트는 보이지 않는 커버리지가 되므로 보이게 관리(실무 블로그, [2026](https://qajobfit.com/resources/flaky-test-quarantine-in-ci)) | 실무 수준 이상 | 조용히 꺼지는 테스트가 생길 수 없음. 대신 불안정 테스트를 잠시 빼 둘 공식 경로도 없음 |
| 컨벤션 강제 | detekt(기준선 고정), Konsist 컨벤션 테스트, 줄 번호 참조 검사가 `build` 에서 실행 | 정적 분석과 규칙 검사를 CI에서 자동 실행 | 실무 수준 이상 | 테스트 코드 자체의 품질 규칙(검증문 없음, 잠자는 테스트 등)은 검사 대상이 아님 |
| CI 트리거와 머지 경로 | PR, merge queue, main push(캐시 저장용) 실행, 필수 체크 `build-and-test`, main은 merge queue 필수 | merge queue는 대기 중인 PR을 합친 상태로 검사([GitHub 문서](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-a-merge-queue)) | 실무 수준 이상 | merge queue에서만 드러난 불안정 실패 3회가 머지를 늦춤 |
| 문서 전용 변경 생략 | 문서 전용 PR은 Gradle 단계만 생략, 필수 체크는 유지 | 변경 영향 범위에 맞춘 검사 | 실무 수준 | 분류 스크립트 자체에 셸 테스트가 있음 |
| 파이프라인 정책 검사 | 모든 CI 실행에서 에이전트 파이프라인 도구의 Python `unittest`, 셸 문법 검사, 문서 전용 분류 셸 테스트를 Gradle보다 먼저 실행, 실패 시 머지 차단 | CI 스크립트와 개발 도구도 코드처럼 검사 | 실무 수준 이상 | 앱 변경과 무관한 PR에서도 매번 돎(비용은 작음). 이 단계 실패와 앱 테스트 실패가 같은 필수 체크 하나로 묶여 구분되지 않음 |
| 배포 전후 검증 | main 머지 후 테스트 없이 이미지 빌드(`bootJar`), 배포 후 `/actuator/health` UP 확인, 실패 시 자동 롤백 | 일부 트래픽에 먼저 내보내 지표를 평가하는 카나리([Google SRE Workbook 16장](https://sre.google/workbook/canarying-releases/)) | 부분 | 헬스체크는 기동 여부만 봄. 배포 후 실제 API를 호출하는 검사나 단계적 배포 없음. 배포 이미지는 merge queue에서 검사한 커밋과 같은 코드라 재검사 생략 자체는 근거 있음 |
| 부하 테스트 | Gatling 시나리오는 수동 실행, 시나리오 도구의 단위 테스트(gatlingTest {{layers.perTask.gatlingTest}}개)는 `check` 에서 실행 | 큰 테스트(성능 포함)는 별도 주기로 실행([SWE at Google 14장](https://abseil.io/resources/swe-book/html/ch14.html)) | 부분 | 성능 회귀는 사람이 측정을 돌릴 때만 드러남 |
| 보안과 의존성 검사 | 의존성 취약점 검사(SCA), 정적 보안 분석 없음 | 소프트웨어 공급망 실패가 OWASP Top 10 2025 3위([A03:2025](https://owasp.org/Top10/2025/A03_2025-Software_Supply_Chain_Failures/)) | 미흡 | 알려진 취약 의존성이 들어와도 CI가 알려 주지 않음 |
| 테스트 결과 보관 | 실패 시 `build/reports/tests/test` 만 아티팩트로 올림 | 실패 분석에 필요한 보고서를 남김 | 부분 | dockerTest 보고서는 올리지 않음. 불안정 실패 {{ci.flakyRuns}}회 중 dockerTest 실패도 1회 있었음 |

### 3.3 프로세스에서 확인된 문제

- 불안정 테스트가 같은 곳에서 반복됨: {{ci_flaky_list}}. 실패 실행과 근거는 브릭 폴더 `analysis/data/ci-history.md`. 두 채팅 테스트 모두 고정 시간 대기로 "메시지가 오지 않음"이나 "연결이 닫힘"을 확인하는 잠자는 테스트임(5.5절)
- 컨텍스트 캐시와 공유 H2가 얽혀 있음: 캐시 상한 {{dx.capMax}}로 돌린 진단 실행에서 {{dx.capFailures}}개 실패 중 {{dx.capTableMissing}}개가 `Table "USER" not found` 류(밀려난 컨텍스트가 닫히며 `create-drop` 으로 공유 DB의 테이블을 지움), 1개는 지워진 테이블 때문에 기대와 다른 예외 종류. 실패한 클래스별 수:

{{table:caponly}}

- 같은 진단에서 상한 없이 돌리면 실패 0, 컨텍스트 {{dx.contexts}}개. 지금은 기본 상한 32 아래라 드러나지 않지만, 설정이 다른 테스트 클래스가 늘어 32를 넘는 순간 같은 실패가 평소 실행에서 나타나는 구조
- 측정 도구가 반복 실행하면 앞 테스트의 상태가 남음: 측정 전용 되돌림을 끈 진단에서 `auth` 패키지의 대조군 47개 중 26개가 거짓 검출됨(켠 실행 0개). 되돌림이 다루는 공유 상태는 코드에서 확인한 범위로 다음과 같음
  - H2: 공유 DB와 컨텍스트별 DB의 행(초기 데이터 테이블 제외), 테스트 클래스가 바뀔 때마다(`MeasurementH2ResetListener`)
  - 캐시된 컨텍스트의 앱 빈: Caffeine 캐시, `ConcurrentMap` 필드(IP별 요청 제한 버킷 등), Spring `CacheManager` 캐시, 관광공사 호출 일시 정지 상태(`TourQuotaPause`), 장소 적재 실행 중 표시(`PlaceImportService`)(`MeasurementContextRegistry`)
  - dockerTest: 위 메모리 상태와 함께 스펙별 데이터베이스 재생성과 정리, 스펙이 띄운 컨테이너 정리, 서버 전체 카운터를 읽는 스펙의 배타 잠금, 스펙이 끝날 때 MockK 목 해제(`MeasurementMySqlResetListener`, `MeasurementDatabases`, `MeasurementServerGate`)
- 측정용 설정이 테스트 결과를 바꾸지 않는지 확인: 측정용 설정(되돌림, 측정 MySQL, 로그)을 켠 실행과 끈 실행의 통과 수와 덮인 줄 수

{{table:equivalence}}

- 통과 테스트 수는 세 태스크 모두 같음. 덮인 줄 전체가 켬 쪽에서 더 많은 것은 측정 전용 지원 코드(되돌림 리스너, 공유 MySQL 정리) 자체가 켬일 때만 실행되기 때문이라, 운영 코드(`measurement`, `support` 패키지와 테스트 파일을 뺀 줄)만 따로 비교함
- 운영 코드 기준 dockerTest와 gatlingTest는 덮인 줄이 한 줄도 다르지 않음. test는 끔 쪽에서만 덮인 줄 4개: 알림 발송 스케줄 작업이 부르는 푸시 대상 해석(`DefaultNotificationTargetResolver.resolveUserTargets`) 3줄과 컨텍스트가 닫힐 때 도는 장소 적재 실행기 종료(`PlaceImportService.shutdown`) 1줄. 둘 다 테스트가 직접 부르지 않고 스케줄 시점과 컨텍스트 종료 시점에 따라 실행 여부가 갈리는 줄임
- 이 비교의 측정은 진단 실행(브릭 폴더 `analysis/diag_runs.sh`, 결과 `analysis/data/diag.json`)이고, 본 측정 Kover와 같은 설정(켬)의 덮인 줄 전체 수는 test 4줄, dockerTest 1줄 차이로 거의 같음
- 테스트 로그 잡음: 테스트 컨텍스트가 닫힌 뒤에도 알림 발송 스케줄 작업이 사라진 H2 DB를 조회해 ERROR 로그가 반복됨. CI 실패 로그에서 진짜 원인을 찾기 어렵게 함
- 측정 도구 도입 중 확인된 빌드 함정: PIT Gradle 플러그인은 기본으로 JUnit Platform launcher를 테스트 클래스패스에 추가하는데, 그 버전(1.13)이 Spring Boot가 고정한 엔진(1.11)과 달라 일반 `test` 태스크까지 실행 불능이 됨. 이 측정에서는 자동 추가를 꺼서 해결함(`addJUnitPlatformLauncher`)

## 4. 무의미한 테스트

### 4.1 분류 결과(도구 판정)

{{table:categories}}

- 합친 행렬 기준 무의미(무검출 + 중복) {{pit.merged.categories.meaningless}}개, 전체 leaf 대비 {{pct:pit.merged.categories.meaninglessRatioOfAll}}, 변이로 잴 수 있는 테스트 대비 {{pct:pit.merged.categories.meaninglessRatioOfMeasurable}}
- 중복(진부분집합) {{pit.merged.subsetSummary.total}}개 중 같은 계층 테스트에 포함되는 것 {{pit.merged.subsetSummary.sameLayer}}개, 같은 스펙 안의 테스트에 포함되는 것 {{pit.merged.subsetSummary.sameSpec}}개

소스셋별로 따로 계산한 값(다른 소스셋 테스트와의 중복은 보지 않음):

{{table:categories_per_set}}

### 4.2 표본 판정(정밀도)

- 표본: 범주마다 시드 {{samples.seed}}로 최대 20개(냄새는 10개)를 뽑아 테스트 코드와 그 테스트가 덮는 변이를 읽고 판정함. 판정과 근거 한 줄은 브릭 폴더 `analysis/data/sample-judgments.json`, 정밀도는 보고서 생성기가 그 파일에서 계산
- 무검출의 정밀도가 0인 원인은 측정 정의 쪽에 있음: PIT 1.30의 `DEFAULTS` 는 조건문을 "else 쪽으로만" 비트는 변이(`RemoveConditional_EQUAL_ELSE`)를 만들고 반대 방향은 만들지 않음. 그래서 `?: throw` 의 정상 경로를 깨는 변이는 있어도 "없으면 예외" 경로를 깨는 변이는 없음. 또 Kotlin의 non-null 반환 메서드에는 null 반환 변이가 생기지 않고, 상수를 바꾸는 변이도 기본 묶음에 없어 상태 코드와 응답 필드를 검사하는 테스트가 잡을 변이가 없음
- 중복의 정밀도가 낮은 원인도 같음: 포함하는 쪽 테스트가 같은 변이를 잡더라도, 포함되는 쪽은 다른 오류 분기, 다른 입력, 쿼리 수, 자원 반납처럼 변이로 표현되지 않는 동작을 검사하는 경우가 많았음

{{table:precision}}

무검출 표본 20개의 판정과 근거:

{{judged:no_kill}}

중복 표본 20개의 판정과 근거:

{{judged:redundant}}

### 4.3 도구가 분류한 목록

정밀도가 낮으므로 아래 목록은 "쓸모없는 테스트 목록"이 아니라 "이 측정 정의가 가치를 보지 못한 테스트 목록"임. 전체 목록은 브릭 폴더 `analysis/data/pit-summary.json`.

무검출(커버만 하고 아무 변이도 잡지 못함):

{{list:no_kill:80}}

중복(진부분집합):

{{list:redundant_subset:80}}

중복(동일 집합, 대표 아님):

{{list:redundant_equal:80}}

## 5. 개별 테스트 품질

### 5.1 소스셋별 변이 검출과 커버리지

{{table:sets}}

- 검출률 = 검출 / 그 소스셋이 만든 변이 전체(잡음 포함). 보정 검출률은 간헐 실패 테스트(`AppleInvalidClaimsLoginIntegrationTest`)만 잡은 변이를 생존으로 돌린 값이며, 그런 변이가 없어 원래 값과 같음
- dockerTest의 미실행이 많은 것은 dockerTest가 MySQL 고유 동작(락, 스키마, 쿼리 계획)만 골라 검사하기 때문임. 같은 운영 코드를 공유하는 두 소스셋을 합친 값이 5.2절
- gatlingTest는 부하 시나리오 도구 자체의 단위 테스트이고, 운영 코드 줄 커버리지가 낮은 것은 그 때문임

측정 오염 지표(대조군)와 시간 초과:

{{table:controls}}

- 대조군 검출은 `test` gregor에서 대조군 {{process.controls.test gregor.control}}개 중 {{process.controls.test gregor.controlKilled}}개, dockerTest에서 0개. 이 3개는 측정 잡음으로 남아 있음
- 시간 초과는 패키지별 최대 gregor {{pct:process.controls.dockerTest gregor.maxTimedOutRatio}}, Descartes {{pct:process.controls.dockerTest descartes.maxTimedOutRatio}}로 모두 판정 기준 5% 안. 재실행 0회
- gatlingTest와 Descartes는 대조군을 두지 않았음: gatlingTest의 운영 코드에는 대조군 변이 대상이 없고, Descartes는 메서드 단위 변이라 같은 방식의 대조군을 만들 수 없음(6절 한계)

### 5.2 패키지별 커버리지와 변이 검출(test와 dockerTest 합침)

{{table:packages}}

- 엄격 검출률 = 검출 / (잡음 뺀 변이). 시간 초과, 메모리 오류, 실행 오류는 검출에 넣지 않음. PIT 기본 점수는 이들을 검출로 세므로 "시간 초과 등 포함" 칸이 PIT 보고서 숫자와 같은 기준
- 잡음 포함 칸은 Kotlin 컴파일러 생성 코드 변이까지 분모와 분자에 넣은 값(비교용)
- 커버리지 칸은 세 테스트 태스크를 한 번에 돌린 Kover 값(측정용 설정 없이 평소 설정)



### 5.3 살아남은 변이: 엣지 케이스와 검증 누락

분류 규칙(도구, 변이 연산자 종류 기준): 덮인 줄에서 살아남은 조건 변이(`{{pit.rules.edgeMutators}}`) → 경계와 분기 누락 후보, 반환값과 void 호출 변이(`{{pit.rules.assertMutators}}`) → 결과 검증 누락 후보, 산술 변이 → 계산 결과 검증 누락, 실행되지 않은 변이 → 미실행.

{{table:survivors}}

- 경계와 분기 누락 표본의 정밀도 {{pct:dx.precision.edge}}: 실제로 검사되지 않는 입력은 subject 없는 구글 토큰, 두 토큰 모두 빈 로그인 요청, 장소 없는 파티의 생성 응답, 계획서 없는 모집글의 수정 응답, 본문 없는 가입 신청, 정확히 일치하는 지역 이름의 정렬 순서, 채팅 세션 정리(아래 목록). 나머지는 앞선 검사 때문에 도달할 수 없는 방어 코드(`transactionTemplate.execute` 의 null, 인증된 사용자의 없음)이거나 운영 알림 문구만 바뀌는 변이

경계와 분기 누락 표본 20개의 판정과 근거:

{{judged:edge}}

### 5.4 가짜로 테스트된 메서드

{{table:descartes}}

- 판정 단위는 메서드: 그 메서드의 극단 변이가 하나 이상 실행되고 전부 살아남으면 가짜로 테스트된 메서드. `test` 와 `dockerTest` 는 합쳐서 판정(어느 쪽 테스트도 잡지 못해야 해당), `gatlingTest` 는 따로

- 가짜로 테스트된 메서드는 테스트가 실행은 하지만 결과를 확인하지 않는 메서드라, 이 측정에서 오판이 가장 적은 신호임(메서드 전체를 바꿔도 통과한다는 사실은 연산자 종류의 한계와 무관함). 다만 로그만 남기는 메서드나 결과가 외부 알림으로만 나가는 메서드도 여기에 들어가므로, 목록의 모든 항목이 결함 위험은 아님

test와 dockerTest를 합쳐 판정한 목록(패키지별):

{{pseudo:merged}}

gatlingTest:

{{pseudo:gatlingTest}}

### 5.5 테스트 냄새

{{table:smells}}

- 냄새별 정밀도는 4.2절 표의 아래쪽 행. 정밀도 50% 미만인 규칙은 "신뢰 낮음"이며 건수를 결론에 쓰지 않음

- 정밀도가 쓸 만한 규칙은 잠자는 테스트({{pct:dx.precision.smell:sleepy_test}}), 검증문 없음({{pct:dx.precision.smell:assertion_free}}), 같은 검증 반복({{pct:dx.precision.smell:duplicate_assert}})
- 잠자는 테스트 {{smells.counts.sleepy_test}}개는 고정 시간 대기(`delay`, `Thread.sleep`)로 비동기 결과를 기다리거나 "오지 않음"을 확인함. CI 불안정 실패가 가장 많은 채팅 STOMP 테스트와 채팅 접근 회수 테스트가 이 방식을 씀
- 같은 검증 반복의 냄새 맞음 사례는 대부분 여러 시나리오를 한 테스트에 묶은 경우였음
- 실제 시계 사용, 조건문, 문자열 부재 검사, 외부 파일 읽기, toString 비교 규칙은 정밀도 50% 미만이라 건수를 결론에 쓰지 않음. 문자열 부재 검사는 PR #125와 #126 이후 키 집합을 파싱해 정확한 이름으로 비교하는 방식으로 바뀌어 있어 헛돌 위험이 남은 표본은 1개였음

### 5.6 과거 실제 결함을 되살렸을 때

{{table:past_defects}}

- 되살린 방법: 결함을 고친 커밋의 반대 diff를 지금 코드에 적용(브릭 폴더 `analysis/data/past-defects/*.diff`, `git apply --check` 로 그대로 적용됨을 확인), 임시 워크트리에서 `test` 와 `dockerTest` 전체 실행
- A1(계획서 요청 `CreatePlanRequest.isItinFinishAfterItinStart` 의 `@JsonIgnore` 제거): 아무 테스트도 실패하지 않음. 같은 메서드의 변이 측정 결과는 `false` 반환 변이를 테스트 257개가 잡고 `true` 반환 변이는 생존. 메서드의 논리는 촘촘히 검사되지만 JSON 직렬화에서 빠지는지는 파티와 모집글 요청에만 검사가 있음
- A2(파티 요청 `CreatePartyRequest.isItinStartAfterNow` 의 `@JsonIgnore` 제거): `AssertTrueValidatorJsonIgnoreTest` 와 `IdempotencyKeyServiceTest` 의 회귀 테스트 2개가 잡음. 이 두 테스트는 변이 측정에서는 무검출이나 중복으로 분류됨(4.2절 무검출 표본의 `IdempotencyKeyServiceTest` 항목). 변이 측정이 가치를 0으로 본 테스트가 실제 결함을 잡은 사례
- B(멱등 키 `resource_uuid` 의 `@JdbcTypeCode(Types.VARCHAR)` 제거): 아무 테스트도 실패하지 않음. 멱등 키 테이블에 행을 쓰는 dockerTest가 하나도 없어(`src/dockerTest` 에 `IdempotencyKey` 참조 0건) 실제 MySQL 칼럼 타입(`CHAR(36)`)과의 불일치를 볼 기회가 없음. H2 테스트는 이 차이를 보지 못함. 변이 측정에서도 `IdempotencyKey` 생성자 변이는 test에서 생존, dockerTest에서 미실행
- 종합: 이 레포의 실제 결함 이력은 애너테이션과 스키마 매핑 쪽에 몰려 있고, 변이 측정은 이 종류를 원리상 보지 못함. 변이 점수가 높아도 이 종류의 결함을 막는다는 근거가 되지 않음

## 6. 측정의 한계

- 변이 연산자가 표현하는 결함만 잼: PIT 1.30 `DEFAULTS` 는 조건을 한 방향으로만 비틀고, Kotlin non-null 반환에는 null 반환 변이를 만들지 않으며, 상수, 애너테이션, SQL 문자열, JPA 매핑, 트랜잭션 경계, 설정 파일은 바꾸지 않음. 이 때문에 무검출과 중복 판정의 정밀도가 {{pct:dx.precision.no_kill}}와 {{pct:dx.precision.redundant}}로 낮고, 과거 실제 결함 3개 모두 이 측정이 표현하지 못하는 종류였음
- 지표와 실제 버그 검출력의 상관: 변이 점수와 커버리지가 실제 버그 검출력을 얼마나 대변하는지는 상황에 따라 다르고, 코드에 이미 버그가 있을 수 있는 상황에서는 믿을 만한 지표가 아니라는 연구가 있음([arXiv 2607.22880](https://arxiv.org/abs/2607.22880)). 이 보고서의 과거 결함 재현(5.6절)도 같은 방향의 근거
- Kotlin 바이트코드 잡음과 필터: 무료 PIT는 Kotlin 컴파일러 생성 코드를 거르지 못해, 잡음 메서드 규칙으로 변이 {{pit.merged.noise}}개를 점수에서 뺌. PIT의 `avoidCallsTo` 로 미리 빼지 않은 것은, 이 옵션이 해당 호출이 있는 줄 전체를 빼는데 Kotlin은 객체 비교도 같은 내부 호출로 컴파일해 조건문이 측정에서 사라지기 때문임
- 남은 대조군 잡음: `test` gregor에서 대조군 {{process.controls.test gregor.control}}개 중 {{process.controls.test gregor.controlKilled}}개가 검출됨(측정이 남긴 상태로 인한 거짓 검출 가능성). dockerTest는 0
- 대조군이 없어 오염을 검사하지 못한 측정: `gatlingTest`(운영 코드에 대조군 변이 대상 없음)와 Descartes(메서드 단위 변이라 같은 대조군을 만들 수 없음)
- 측정에서 뺀 테스트와 건너뛴 테스트: 이번 측정에서 PIT 기준 실행이 건너뛴 테스트는 0개. 이전 측정에서 공유 JVM 실행 순서로 실패해 뺐던 `PostIdempotencyIntegrationTest` 는 패키지별 작업 JVM과 측정 전용 되돌림을 넣은 뒤 통과해 측정에 들어감. 간헐 실패 테스트 `AppleInvalidClaimsLoginIntegrationTest` 는 허용 목록에 두었으나 이번에 실패하지 않았고 이것만 잡은 변이도 없음
- 측정을 위해 바꾼 테스트 공용 지원 코드: 평소 실행에서도 동작이 바뀐 것은 dockerTest의 마이그레이션 템플릿 복제(Flyway 전체 적용을 서버당 한 번만 하고 스펙마다 복제, 기존 스펙 8개의 DB 준비 줄을 이 공용 함수 호출로 바꿈)와 장소 검사용 DB 연결의 연결 풀 사용(스펙 클래스가 끝나면 닫음)이고, 나머지는 평소 실행에서는 첫 문장에서 반환하는 측정 전용 리스너(H2 행 비우기, 캐시된 컨텍스트의 메모리 상태 되돌리기, 작업 JVM들이 서버 하나를 같이 쓸 때의 스펙별 데이터베이스 정리, 서버 전체 상태를 읽는 스펙의 배타 잠금, 스펙이 끝날 때 MockK 목 해제)를 더함. 측정용 설정을 켠 실행과 끈 실행의 통과 테스트 수와 덮인 줄 수 비교는 3.3절 표. 개별 테스트의 단언과 케이스는 바꾸지 않음
- dockerTest는 측정에서 작업 JVM 4개가 MySQL 서버 하나를 같이 씀. 서버 전체에서 보이는 상태를 읽는 스펙과 그 값이 다른 작업 JVM의 영향을 받는지(코드 조사, 테스트 지원 코드 `SharedMySql` 과 각 스펙):
  - 잠금 대기 수(`performance_schema.data_lock_waits`, 지원 함수 `countLockWaits`): `AppVersionLostUpdateDockerTest`, `BroadcastConcurrencyDockerTest`, `ChatMessageOrderDockerTest`, `CompletionJoinRaceDockerTest`, `JoinRequestRaceDockerTest`, `MarkerReplaceLockDockerTest`, `PartyAggregateDeadlockDockerTest`, `PostLockFreshReadDockerTest`, `PostUpdatePartyCompleteDeadlockDockerTest`, `ReadCursorMonotonicDockerTest`, `RefreshTokenRotationConcurrencyDockerTest`, `SocialAccountConcurrencyDockerTest`, `UserUniqueRaceDockerTest`, `WithdrawalApproveRaceDockerTest`. 조회가 자기 DB 이름으로 한정되어 영향 없음
  - 스키마 정보(`information_schema` 의 칼럼, 인덱스, 테이블): `EntityColumnWidthDockerTest`, `NotificationOutboxDedupIndexDockerTest`, `PartyApplicationMigrationDockerTest`, `PlanSnapshotSizeDockerTest`, `RefreshTokenSessionIdMigrationDockerTest`, `RegionSchemaDockerTest`, `TourContentRefSchemaDockerTest`. 자기 DB 이름으로 한정되어 영향 없음
  - InnoDB 상태 출력(`SHOW ENGINE INNODB STATUS`): `PartyAggregateDeadlockDockerTest` 가 실패 진단용 로그로만 찍고 단언에는 쓰지 않음
  - 서버 전체 문장 통계(`performance_schema.events_statements_summary_by_digest`): `PostListRowsExaminedDockerTest`, `JdbcSessionStateRoundTripDockerTest`. 읽기는 자기 스키마로 한정하지만 표를 서버 전체로 비우므로, 다른 작업 JVM의 비우기가 끼면 값이 사라짐. 측정에서는 두 클래스가 실행되는 동안 서버 잠금(`GET_LOCK`)을 쥐어 서로 겹치지 않게 함
  - 서버 전체 읽기 카운터(`SHOW GLOBAL STATUS` 의 `Innodb_buffer_pool_read_requests`): `PlaceSearchCostDockerTest`. 다른 작업 JVM의 쿼리가 같은 카운터를 올리므로 측정에서는 이 스펙만 작업 JVM 1개로 따로 돌림(2.2절)
- 동등 변이(equivalent mutant): 바꿔도 동작이 같은 변이가 생존 수에 섞여 있음. 경계와 분기 표본에서 20개 중 12개가 이런 변이이거나 도달할 수 없는 방어 코드였음
- 커버리지 실행 1회 기준: PIT는 변이 전 테스트 실행에서 어떤 테스트가 어떤 코드를 지나는지 기록하고 그 테스트만 다시 돌림. 실행마다 경로가 달라지는 테스트(시간, 동시성 의존)는 결과가 흔들릴 수 있음
- 시간 한도: 상수 120초(image 패키지 300초), 배수 2.0. 시간 초과는 엄격 검출률에서 빼고 따로 셈
- 표본 판정은 측정을 수행한 같은 AI 에이전트 1명의 판단이고, 재현율(도구가 놓친 것)은 재지 않음. 테스트 대부분도 AI 에이전트가 작성함
- 실행하지 못한 대상: Gatling 부하 시나리오 자체(앱 서버와 시크릿 필요)는 측정하지 않았고, `gatlingTest` 는 시나리오 도구 코드의 단위 테스트만 봄
- CI 이력은 최근 200회({{ci.from}}~{{ci.to}}): 그 전의 실패와 로컬 실행 실패는 포함되지 않음. 불안정 판정은 실패 로그를 읽고 같은 코드가 다른 실행에서 통과했는지로 함
- 실무 비교의 출처 일부는 대기업 사례와 실무 블로그: 1인 개발 규모와 직접 비교되는 수치 기준이 아니라 방향의 기준으로 씀. 등급(실무 수준 이상, 실무 수준, 부분, 미흡)은 판정자 1명의 판단

## 7. 재실행 방법

모든 명령은 저장소 루트에서, 브릭 폴더를 `B=.mortar/bricks/20261213-test-quality-reaudit/analysis` 로 두고 실행함. Docker와 Gradle을 쓰는 명령은 샌드박스 밖에서 실행함.

- 본 측정(변이와 Kover)은 관문이 고정한 측정 정의 지문(`d3195ed7ed3c273e`)이 같아야 시작함. 그 정의는 커밋 `34bcbfa` 에 있으므로 본 측정 명령은 그 커밋의 체크아웃에서 실행(`git worktree add --detach <경로> 34bcbfa`). 이 브랜치의 최신 커밋은 측정 지원 코드와 base 병합으로 지문이 달라 본 측정 스크립트가 시작을 거부함
- 리허설 관문: `bash $B/rehearse.sh env|control|repeat|resetoff|calibrate|pilot`
- 변이 측정(패키지별, 끝난 패키지는 건너뜀): `bash $B/run_pitest.sh test gregor`, 같은 명령에 `dockerTest`, `gatlingTest`, 극단 변이는 두 번째 인자 `descartes`
- 커버리지: `bash $B/run_kover.sh test`(같은 명령에 `dockerTest`, `gatlingTest`), 패키지별 값은 `./gradlew test dockerTest gatlingTest --rerun koverXmlReport -Pkover -PmeasurementSettings=off`
- 진단 실행(컨텍스트 수, 캐시 상한만 건 실행, 측정용 설정 켬과 끔 비교): `bash $B/diag_runs.sh caponly uncapped plain-test plain-dockerTest plain-gatlingTest measured-test measured-dockerTest measured-gatlingTest`
- 과거 결함 재현: `bash $B/run_past_defects.sh`(결함 diff는 `$B/data/past-defects/`)
- CI 이력: `gh api "repos/dogGetDrunk/meetjyou-backend/actions/workflows/ci.yml/runs?per_page=100&page=1"`(2쪽까지), 분류는 `$B/data/ci-history.md`
- 요약 데이터(브릭 폴더 `analysis/` 에서): `python3 -I pit_matrix.py data/pit-summary.json ../../../../build/test-results "test=data/matrix/test-gregor-*.json.gz" "dockerTest=data/matrix/dockerTest-gregor-*.json.gz" "gatlingTest=data/matrix/gatlingTest-gregor-*.json.gz" "--skipped=data/summary/*-gregor-*skipped.json"`, 같은 명령의 `gregor` 를 `descartes` 로 바꿔 `data/pit-descartes.json`, 그다음 `kover_summary.py`, `smells.py`, `layers.py`, `ci_history.py`, `diag_summary.py`, `samples.py`, 마지막에 `build_report.py ../../../..`(각 파일 첫 주석에 인자)
- 분석 규칙 단위 테스트: 브릭 폴더 `analysis/` 에서 `python3 -m unittest test_analysis`

## 8. 용어

- 변이(mutant): 운영 코드에 일부러 심은 작은 결함 하나(조건 뒤집기, 반환값 바꾸기, 호출 지우기 등)
- 검출(killed): 변이를 심은 상태에서 테스트가 실패함
- 생존(survived): 변이를 실행하는 테스트가 있는데 모두 통과함
- 미실행(no coverage): 변이가 든 코드를 실행하는 테스트가 없음
- 대조군: 동작을 바꾸지 않는 변이. 검출되면 측정 잡음
- leaf 테스트: 더 쪼갤 수 없는 테스트 케이스 하나
- 가짜로 테스트된 메서드(pseudo-tested): 테스트가 실행은 하지만 메서드 본문을 통째로 바꿔도 아무 테스트도 실패하지 않는 메서드
- 정밀도: 도구가 "해당"이라고 한 것 중 표본을 읽어 실제로 해당인 비율

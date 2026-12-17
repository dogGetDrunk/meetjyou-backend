# 만나쥬 백엔드 테스트 품질 진단

> 측정 대상 커밋 `56bfd9e`(운영 코드는 2026-12-08 `7c8fc9c` 이후 그대로), 측정 2026-12-15~12-17. 이 문서는 진단만 담고 고치는 방법은 담지 않음. 모든 수치는 브릭 폴더 `.mortar/bricks/20261213-test-quality-reaudit/analysis/` 의 스크립트가 측정 원자료에서 생성함(부록 7절에 명령).
> 본문은 측정 결과가 말하는 구조적 문제를 높은 수준에서 서술하고, 테스트별, 메서드별 판정과 표는 부록(원래 2~8절, 번호 그대로)에 둠. 부록은 위 스크립트가 만든 내용 그대로이고 본문은 사람이 그 수치로 씀. 스크립트를 다시 돌리면 본문 없는 이전 구성으로 돌아가므로 본문을 함께 옮겨야 함.

## 한 줄 결론

- **머지를 막는 관문은 단단하지만, 테스트가 지키는 곳과 결함이 실제로 나는 곳이 어긋나 있고, 지금의 "전부 통과"는 일부 우연한 조건에 기대고 있음**

## 1. 테스트는 로직을 지키고, 결함은 경계에서 남

- 이 레포의 테스트는 분기와 계산 같은 비즈니스 로직을 촘촘히 검사함. 반면 코드가 바깥과 만나는 경계(JSON 직렬화, DB 스키마 매핑, 프레임워크 설정)는 검사가 비어 있음
- 실제 결함 이력이 이 경계에 몰려 있음. 과거 실제 결함 3개를 지금 코드에 되살리면 2개는 어떤 테스트에도 걸리지 않음(부록 5.6절)
- 통합 테스트 대부분은 운영과 다른 DB(H2)에서 돌고, 스키마도 운영 마이그레이션이 아니라 엔티티 애너테이션으로 만듦. 운영 DB와의 차이에서 나는 결함은 실제 MySQL로 도는 테스트(전체의 15.7%)에서만 드러날 수 있음(부록 3.1, 3.2절)
- **의미: 통과하는 테스트가 늘어도, 이 레포에서 결함이 자주 나는 종류를 막는다는 근거는 되지 않음**

## 2. 테스트끼리 상태를 공유해, 지금의 통과가 깨지기 쉬움

- 많은 통합 테스트가 DB 하나를 함께 쓰고, 테스트 환경(Spring 컨텍스트)이 닫힐 때 그 DB의 테이블을 지움
- 지금은 만들어지는 테스트 환경 수(31개)가 프레임워크의 보관 한도(32개) 아래라 문제가 드러나지 않을 뿐임. 한도를 8로 낮춘 진단 실행에서는 1,284개 중 96개가 한꺼번에 실패함(부록 3.3절)
- 같은 이유로 테스트를 반복 실행하는 측정 도구를 그대로 붙일 수 없었음. 측정 전용 되돌림 장치를 끄면 "결과에 영향이 없는 결함"의 절반 이상(47개 중 26개)이 거짓으로 검출됨(부록 3.3절)
- **의미: 테스트 설정이 조금만 늘어도 서로 무관한 테스트들이 대량으로 깨지는 구조이고, 그 원인은 실패 메시지만으로는 보이지 않음**

## 3. 실행은 하지만 결과를 확인하지 않는 영역이 남아 있음

- 운영 코드에 작은 결함을 심었을 때 테스트가 잡는 비율은 약 71%(잡음을 뺀 2,638개 중 1,867개, 부록 5.1절)
- 메서드 본문을 통째로 비워도 아무 테스트도 실패하지 않는 메서드가 88개. 보안과 웹소켓 같은 설정, 알림 문구 생성, 채팅 쪽에 몰려 있음(부록 5.4절). 측정 도구의 한계에 가장 덜 흔들리는 신호라 이 진단에서 가장 믿을 만함
- 살아남은 분기 결함의 표본을 읽어 보면 일부는 실제로 검사되지 않는 입력(빈 값, 선택 항목이 없는 요청 등)이고, 나머지는 도달할 수 없는 방어 코드였음(표본 정밀도 40%, 부록 5.3절)
- **의미: 로직 중심부는 잘 검사되지만, 설정과 부수 효과(알림, 세션 정리)처럼 결과가 반환값으로 드러나지 않는 코드에서는 "실행됨"이 곧 "검증됨"이 아님**

## 4. 프로세스는 막는 관문이 강하고, 되돌아보는 신호가 없음

- 머지 경로는 실무 수준 이상임: merge queue 필수, 건너뛴 테스트가 있으면 빌드 실패, 컨벤션 자동 검사, 실제 MySQL 검사(부록 3.2절)
- 반면 테스트 자체의 상태를 되돌아보는 신호가 없음. 테스트가 결함을 잡는지 보는 지표(커버리지, 변이)가 이 진단 전까지 없었고, 불안정 테스트가 CI 최근 200회 중 8회(4.0%) 머지를 막았지만 기록하거나 격리하는 곳이 없음. 8회 중 6회가 같은 채팅 테스트였고, 고정 시간 대기로 비동기 결과를 확인하는 방식임(부록 3.3, 5.5절)
- 의존성 취약점 검사와 앱과의 API 계약 검사도 없음(부록 3.2절)
- **의미: 지금 프로세스는 깨진 코드를 들이지 않는 데는 강하지만, 테스트가 약해지거나 흔들리는 것은 알아챌 수 없음**

## 5. 표준 측정 도구로는 "쓸모없는 테스트"를 가려낼 수 없었음

- 변이 측정 도구는 테스트의 55.6%를 무의미(아무 결함도 못 잡거나 다른 테스트와 중복)로 판정했지만, 표본을 직접 읽어 보니 "아무것도 못 잡음" 판정은 20개 중 0개, "중복" 판정은 30%만 맞았음(부록 4절)
- 원인은 도구가 표현하는 결함의 종류가 좁기 때문임. 기본 설정은 조건을 한 방향으로만 비틀고, Kotlin의 null 불가 반환에는 결함을 만들지 않으며, 애너테이션, 상수, DB 매핑은 건드리지 않음. 그래서 오류 경로와 응답 형식을 검사하는 테스트는 잡을 결함이 아예 없어 "무의미"로 보임(부록 6절)
- 실제로 도구가 무의미로 분류한 테스트 2개가 과거 실제 결함을 잡았음(부록 5.6절)
- **의미: 단일 지표로 테스트의 가치를 판정하면 쓸모 있는 테스트를 지우는 결론에 이를 수 있음. 이 레포에서는 여러 신호를 겹쳐 봐야 함**

## 측정 방법 한눈에

- 테스트가 결함을 잡는지 직접 재려고 운영 코드에 작은 결함을 심고 테스트가 실패하는지 봄(변이 테스트). 커버리지는 "실행되는가"만 보는 관문으로 씀
- 지표 하나를 믿지 않음. 이 레포 테스트 대부분을 에이전트가 썼고, 그런 상황에서 지표 하나는 믿기 어렵다는 연구가 있어 변이, 극단 변이(메서드 통째 비우기), 커버리지, 테스트 냄새, CI 실패 이력, 과거 결함 재현을 겹쳐 봄
- 판정은 도구 수치로 하고, 사람이 읽는 무작위 표본은 각 판정 규칙이 얼마나 맞는지(정밀도)를 재는 데만 씀
- 측정 잡음은 "결과에 영향이 없는 결함"을 대조군으로 함께 심어 숫자로 확인함. 본 측정에서 대조군의 거짓 검출은 일반 테스트(`test`) 쪽 438개 중 3개, 실제 MySQL 테스트(`dockerTest`) 쪽 0개(부록 6절)
- 도구, 설정, 판정 정의는 부록 2절, 재실행 방법은 부록 7절, 용어는 부록 8절

## 이 진단이 보지 못하는 것

- 변이 도구가 표현하지 못하는 결함(애너테이션, SQL, JPA 매핑, 트랜잭션 경계, 설정)은 과거 실제 결함 3개를 되살리는 방식으로만 봄
- Gatling 부하 시나리오 자체는 실행하지 않았고, 표본 판정과 실무 대비 등급은 판정자 1명(AI 에이전트)의 판단임
- 자세한 한계는 부록 6절

## 부록: 측정 상세

> 아래 부록은 원래 보고서의 2~8절을 절 번호 그대로 옮긴 것임. 테스트별, 메서드별 판정과 표, 근거가 여기 있음. 본문의 "부록 N절"은 이 번호를 가리킴.

### 2. 측정 방법과 판정 기준

#### 2.1 왜 이 기준인가

- 테스트 통과는 검증의 증거가 아님. 만나쥬에서 실제로 PR #125와 #126의 "JSON에 키가 새지 않는다" 검증이 키 이름 대소문자 불일치로 버그 유무와 무관하게 항상 통과했고, H2 테스트 306개가 모두 통과한 상태에서 실제 MySQL 첫 요청이 500으로 실패함
- 그래서 "테스트가 결함을 잡는가"를 직접 잼: 운영 코드에 작은 결함(변이)을 심고 테스트가 실패하는지 봄(뮤테이션 테스트). Google은 이를 코드 리뷰 단계에 붙여 운영함([Petrović 외, TSE 2021](https://research.google/pubs/practical-mutation-testing-at-scale-a-view-from-google/))
- 커버리지는 실행 여부만 알려 주는 관문으로만 씀([Google Testing Blog, 2020-08](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html))
- 단일 지표로 판정하지 않음: LLM이 작성한 테스트에서 검사 대상 코드에 이미 버그가 있을 수 있는 상황이면 커버리지와 변이 점수가 믿을 만한 지표가 되지 못한다는 2026년 연구가 있음([arXiv 2607.22880](https://arxiv.org/abs/2607.22880), ISSTA 2026). 이 레포 테스트 대부분을 에이전트가 썼으므로 변이 행렬, 극단 변이, 커버리지, 테스트 냄새, CI 실패 이력, 과거 실제 결함 재현을 겹쳐 봄
- 판정은 도구 수치로 하고, 사람이 읽는 표본(시드 고정 무작위 추출, 시드 20261217)은 각 도구 규칙의 오판률(정밀도)을 재는 데만 씀

#### 2.2 도구와 설정

- PIT 1.30.2(Gradle 플러그인 `info.solidsoft.pitest` 1.19.0, Kotest 연동 `kotest-extensions-pitest` 6.0.3), 변이 연산자 `DEFAULTS` 그룹. 실제로 생성된 연산자와 변이 수: RemoveConditional_EQUAL_ELSE 1272, VoidMethodCall 1019, NullReturnVals 237, EmptyObjectReturnVals 218, Math 88, PrimitiveReturns 70, BooleanTrueReturnVals 64, ConditionalsBoundary 51, RemoveConditional_ORDER_ELSE 51, BooleanFalseReturnVals 26, Increments 6
- 극단 변이(Descartes 1.3.4): 메서드 본문을 통째로 기본값 반환으로 바꿈. 바꿔도 아무 테스트도 실패하지 않으면 "가짜로 테스트된 메서드"
- 전체 변이 행렬(full mutation matrix): 변이마다 그 코드를 실행하는 모든 테스트를 돌려 어떤 테스트가 어떤 변이를 잡는지 기록. 테스트별 고유 검출과 중복 판정의 근거. Descartes는 행렬 없이 돌림
- 패키지 하나를 작업 JVM 4개(힙 3g)로 돌리고, 시간 한도는 상수 120초에 배수 2.0(image 패키지만 300초). dockerTest는 MySQL 8.0.41 서버 하나를 작업 JVM들이 공유하고, 서버 전체 카운터를 읽는 비용 스펙(`PlaceSearchCostDockerTest`)만 작업 JVM 1개로 따로 돌린 뒤 변이별로 합침
- 대조군: 결과에 영향이 없는 Kotlin null 검사 호출(`Intrinsics.checkNotNull*`) 제거 변이. 이것이 "검출"되면 측정 잡음(앞 테스트가 남긴 상태 등)이라는 뜻이라, 대조군 검출 수를 측정 오염의 지표로 씀(5.1절 대조군 표)
- Kotlin 잡음: 컴파일러가 만든 `componentN`, `copy`, data class의 `equals`/`hashCode`/`toString` 변이와 대조군 변이는 점수 계산에서 뺌(메서드 이름 규칙은 브릭 폴더 `analysis/data/pit-summary.json` 의 `rules.noiseMethods`)
- 커버리지: Kover 0.9.11, 테스트 태스크 하나씩 따로(소스셋별 값), 세 태스크를 한 번에(패키지별 값)
- 테스트 냄새: 공개 카탈로그([testsmells.github.io](https://testsmells.github.io/pages/testsmells.html))에서 Kotlin/Kotest에 적용 가능한 것을 골라 정규식 규칙으로 검출하고, 냄새마다 표본을 읽어 정밀도를 잼

#### 2.3 무의미한 테스트의 정의

- 단위: leaf 테스트 하나(Kotest 가장 안쪽 테스트, JUnit `@Test` 메서드)
- 무검출: 변이를 하나 이상 실행하지만 하나도 잡지 못함
- 중복(진부분집합): 잡는 변이 집합이 다른 한 테스트가 잡는 집합에 완전히 포함되고 더 작음
- 중복(동일 집합): 잡는 변이 집합이 똑같은 테스트 묶음에서 이름순 첫 테스트를 대표로 남기고 나머지
- 무의미 = 무검출 + 중복. `test` 와 `dockerTest` 는 같은 운영 코드를 공유하므로 변이 단위로 합친 행렬로 판정하고, 소스셋별 단독 값도 함께 냄. `gatlingTest` 는 운영 코드가 달라 따로 셈
- 따로 세는 것: 측정 범위 밖(컨벤션 패키지 com.dogGetDrunk.meetjyou.convention., 설정과 배포 파일과 마이그레이션 검사처럼 운영 코드 변이로 잴 수 없는 테스트, 클래스 이름 패턴 `Migration\w*DockerTest$`), 커버 0(변이를 하나도 실행하지 않음)
- 이 정의가 실제로 얼마나 맞는지는 4.2절 표본 정밀도가 보여 줌. 결론부터: 무검출과 중복 판정은 이 레포에서 대부분 오판임

### 3. 테스트 프로세스의 실무 대비 수준

#### 3.1 테스트 구성

| 계층 | 클래스 | 테스트 | 비율 |
|---|---|---|---|
| 단위(Spring 없음) | 140 | 933 | 59.1% |
| Spring 통합(H2) | 62 | 299 | 18.9% |
| dockerTest(실제 MySQL) | 48 | 248 | 15.7% |
| 컨벤션(Konsist, 파일 검사) | 5 | 52 | 3.3% |
| 부하 도구 단위(gatlingTest) | 10 | 47 | 3.0% |
| 합계 | 265 | 1579 | 100.0% |

- 테스트 시간은 Gradle 보고서 기준 leaf 실행 시간 합이며 Spring 컨텍스트 기동 시간은 포함되지 않음
- H2 기반 Spring 통합 테스트는 `application-test.yml` 에서 스키마를 JPA 애너테이션으로 만듦(`ddl-auto: create-drop`, Flyway 꺼짐). 운영 스키마를 만드는 Flyway 마이그레이션은 dockerTest에서만 실제 MySQL에 적용됨

#### 3.2 항목별 비교

| 항목 | 만나쥬 현황 | 실무 기준(출처) | 수준 | 격차와 문제점 |
|---|---|---|---|---|
| 테스트 계층 비율 | 단위 59.1%, H2 통합 18.9%, 실제 MySQL 15.7% | 빠르고 고립된 단위 테스트가 다수, 위로 갈수록 적게([Vocke, 2018](https://martinfowler.com/articles/practical-test-pyramid.html)) | 실무 수준 이상 | 피라미드 모양은 갖춤. API 응답 형식을 소비자(앱)와 맞추는 계약 테스트는 없어 응답 필드 변경은 앱 쪽에서만 드러남 |
| 운영 DB와의 일치 | 통합 테스트 대부분이 H2(MySQL 모드, 스키마는 애너테이션에서 생성), 실제 MySQL 검사는 dockerTest 248개 | 운영과 같은 DB 엔진과 버전으로 검사([Testcontainers 가이드](https://testcontainers.com/guides/replace-h2-with-real-database-for-testing), [Docker 문서](https://docs.docker.com/guides/testcontainers-java-replace-h2/problem-with-h2)) | 부분 | H2 통과가 MySQL 동작을 보장하지 않는 사례가 이미 있었음(UUID 칼럼 타입 누락, 칼럼 폭). H2와 MySQL 칼럼 폭 차이를 잡는 dockerTest가 뒤늦게 추가된 상태 |
| 테스트 격리와 측정 가능성 | 평소 실행이 Spring 테스트 컨텍스트 31개를 만들고(기본 캐시 상한 32 안), 대부분의 H2 컨텍스트가 DB 하나를 `create-drop` 으로 공유. 캐시 상한만 8로 낮추면 96개 실패 | 컨텍스트는 설정 조합마다 따로 만들어지고, 상한(기본 32)을 넘으면 오래된 것부터 닫힘. 컨텍스트가 많으면 테스트 시간이 불필요하게 늘어남([Spring Framework 문서](https://docs.spring.io/spring-framework/reference/testing/testcontext-framework/ctx-management/caching.html)). 테스트 사이 공유 상태(파일, 목 상태)가 실행 순서 의존 실패의 원인([JavaScript 순서 의존 테스트 연구, 2025](https://arxiv.org/abs/2501.12680)) | 부분 | 평소 실행 순서에서는 모두 통과하지만, 컨텍스트가 닫히는 순서나 같은 테스트를 반복 실행하는 측정 도구가 들어오면 앞 테스트의 흔적으로 실패함. 측정 전용 되돌림 없이는 변이 측정 결과를 믿을 수 없음(3.3절) |
| 실행 시간 | PR 검사 중앙값 8.6분(p90 10.3분), merge queue 중앙값 9.1분, 한 잡에서 `build dockerTest` 순차 실행 | 10분 빌드, 넘으면 단계를 나눈 빌드([Fowler, Continuous Integration](https://martinfowler.com/articles/continuousIntegration.html)) | 실무 수준 | 중앙값은 기준 안, p90은 기준을 넘음. 빠른 검사와 느린 검사를 나누지 않아 dockerTest 실패도 전체 재실행이 필요 |
| 불안정 테스트 관리 | 최근 200회 중 8회(4.0%) 불안정 실패, 재시도와 격리와 추적 장치 없음 | Google 전체 테스트 실행의 약 1.5%가 불안정 결과([Google Testing Blog 2016](https://testing.googleblog.com/2016/05/flaky-tests-at-google-and-how-we.html)), 큰 테스트일수록 불안정할 가능성이 높음([Google Testing Blog 2017](https://testing.googleblog.com/2017/04/where-do-our-flaky-tests-come-from.html)). 재시도보다 격리와 소유자 지정(실무 블로그, [2026](https://contextqa.com/blog/flaky-tests-in-ci-cd-without-retries/)) | 미흡 | 비율 단위가 다름(만나쥬는 CI 실행 단위, Google은 테스트 실행 단위)이라 직접 비교는 못 함. 다만 같은 테스트(채팅 STOMP 프레임 검사)가 2026-11-07~2026-12-14 동안 6회 머지를 막았고 이를 기록하는 곳이 없음 |
| 커버리지와 변이 지표 | 이 진단 전까지 측정 도구 없음, 리뷰와 연결 없음 | 커버리지는 변경 단위로 리뷰에 보이게(60/75/90% 지침, [Google 2020](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html)), 변이 결과를 리뷰에 표시([Google TSE 2021](https://research.google/pubs/practical-mutation-testing-at-scale-a-view-from-google/)) | 미흡 | 테스트가 결함을 잡는지 확인하는 신호가 "통과 여부"뿐. 이 보고서의 측정이 첫 기준선 |
| 건너뛴 테스트 차단 | 건너뛴 테스트가 하나라도 있으면 빌드 실패(`build.gradle.kts` 의 테스트 리스너) | 격리된 테스트는 보이지 않는 커버리지가 되므로 보이게 관리(실무 블로그, [2026](https://qajobfit.com/resources/flaky-test-quarantine-in-ci)) | 실무 수준 이상 | 조용히 꺼지는 테스트가 생길 수 없음. 대신 불안정 테스트를 잠시 빼 둘 공식 경로도 없음 |
| 컨벤션 강제 | detekt(기준선 고정), Konsist 컨벤션 테스트, 줄 번호 참조 검사가 `build` 에서 실행 | 정적 분석과 규칙 검사를 CI에서 자동 실행 | 실무 수준 이상 | 테스트 코드 자체의 품질 규칙(검증문 없음, 잠자는 테스트 등)은 검사 대상이 아님 |
| CI 트리거와 머지 경로 | PR, merge queue, main push(캐시 저장용) 실행, 필수 체크 `build-and-test`, main은 merge queue 필수 | merge queue는 대기 중인 PR을 합친 상태로 검사([GitHub 문서](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-a-merge-queue)) | 실무 수준 이상 | merge queue에서만 드러난 불안정 실패 3회가 머지를 늦춤 |
| 문서 전용 변경 생략 | 문서 전용 PR은 Gradle 단계만 생략, 필수 체크는 유지 | 변경 영향 범위에 맞춘 검사 | 실무 수준 | 분류 스크립트 자체에 셸 테스트가 있음 |
| 파이프라인 정책 검사 | 모든 CI 실행에서 에이전트 파이프라인 도구의 Python `unittest`, 셸 문법 검사, 문서 전용 분류 셸 테스트를 Gradle보다 먼저 실행, 실패 시 머지 차단 | CI 스크립트와 개발 도구도 코드처럼 검사 | 실무 수준 이상 | 앱 변경과 무관한 PR에서도 매번 돎(비용은 작음). 이 단계 실패와 앱 테스트 실패가 같은 필수 체크 하나로 묶여 구분되지 않음 |
| 배포 전후 검증 | main 머지 후 테스트 없이 이미지 빌드(`bootJar`), 배포 후 `/actuator/health` UP 확인, 실패 시 자동 롤백 | 일부 트래픽에 먼저 내보내 지표를 평가하는 카나리([Google SRE Workbook 16장](https://sre.google/workbook/canarying-releases/)) | 부분 | 헬스체크는 기동 여부만 봄. 배포 후 실제 API를 호출하는 검사나 단계적 배포 없음. 배포 이미지는 merge queue에서 검사한 커밋과 같은 코드라 재검사 생략 자체는 근거 있음 |
| 부하 테스트 | Gatling 시나리오는 수동 실행, 시나리오 도구의 단위 테스트(gatlingTest 47개)는 `check` 에서 실행 | 큰 테스트(성능 포함)는 별도 주기로 실행([SWE at Google 14장](https://abseil.io/resources/swe-book/html/ch14.html)) | 부분 | 성능 회귀는 사람이 측정을 돌릴 때만 드러남 |
| 보안과 의존성 검사 | 의존성 취약점 검사(SCA), 정적 보안 분석 없음 | 소프트웨어 공급망 실패가 OWASP Top 10 2025 3위([A03:2025](https://owasp.org/Top10/2025/A03_2025-Software_Supply_Chain_Failures/)) | 미흡 | 알려진 취약 의존성이 들어와도 CI가 알려 주지 않음 |
| 테스트 결과 보관 | 실패 시 `build/reports/tests/test` 만 아티팩트로 올림 | 실패 분석에 필요한 보고서를 남김 | 부분 | dockerTest 보고서는 올리지 않음. 불안정 실패 8회 중 dockerTest 실패도 1회 있었음 |

#### 3.3 프로세스에서 확인된 문제

- 불안정 테스트가 같은 곳에서 반복됨: `ChatStompFrameGuardIntegrationTest` 6회, `ChatAccessRevocationIntegrationTest` 1회, `dockerTest MySQL connection` 1회. 실패 실행과 근거는 브릭 폴더 `analysis/data/ci-history.md`. 두 채팅 테스트 모두 고정 시간 대기로 "메시지가 오지 않음"이나 "연결이 닫힘"을 확인하는 잠자는 테스트임(5.5절)
- 컨텍스트 캐시와 공유 H2가 얽혀 있음: 캐시 상한 8로 돌린 진단 실행에서 96개 실패 중 95개가 `Table "USER" not found` 류(밀려난 컨텍스트가 닫히며 `create-drop` 으로 공유 DB의 테이블을 지움), 1개는 지워진 테이블 때문에 기대와 다른 예외 종류. 실패한 클래스별 수:

| 테스트 클래스 | 실패한 테스트 |
|---|---|
| IdempotencyKeyLengthIntegrationTest | 9 |
| ChatStompFrameGuardIntegrationTest | 8 |
| PostPartySyncIntegrationTest | 8 |
| ReapplicationTimeIntegrationTest | 7 |
| SortParameterIntegrationTest | 7 |
| UserPartyLostUpdateIntegrationTest | 7 |
| SocialAccountIntegrationTest | 6 |
| MarkerInputValidationIntegrationTest | 5 |
| PostAuthorSummaryIntegrationTest | 5 |
| UpdatePartyNameIntegrationTest | 5 |
| ChatUnreadAggregationIntegrationTest | 4 |
| CreatePartyIntegrationTest | 4 |
| PartyPostLostUpdateIntegrationTest | 4 |
| PostDetailConnectionIntegrationTest | 3 |
| BroadcastPreferenceBatchIntegrationTest | 2 |
| ChatPushRecipientIntegrationTest | 2 |
| NonConflictIntegrityIntegrationTest | 2 |
| NotificationOutboxDedupKeyLengthTest | 2 |
| PostIdempotencyIntegrationTest | 2 |
| NoticeBroadcastFailureIntegrationTest | 1 |
| PostPerPartyUniqueIntegrationTest | 1 |
| TermsReconsentFailureIntegrationTest | 1 |
| UpdatePostCompPreferenceIntegrationTest | 1 |

- 같은 진단에서 상한 없이 돌리면 실패 0, 컨텍스트 31개. 지금은 기본 상한 32 아래라 드러나지 않지만, 설정이 다른 테스트 클래스가 늘어 32를 넘는 순간 같은 실패가 평소 실행에서 나타나는 구조
- 측정 도구가 반복 실행하면 앞 테스트의 상태가 남음: 측정 전용 되돌림을 끈 진단에서 `auth` 패키지의 대조군 47개 중 26개가 거짓 검출됨(켠 실행 0개). 되돌림이 다루는 공유 상태는 코드에서 확인한 범위로 다음과 같음
  - H2: 공유 DB와 컨텍스트별 DB의 행(초기 데이터 테이블 제외), 테스트 클래스가 바뀔 때마다(`MeasurementH2ResetListener`)
  - 캐시된 컨텍스트의 앱 빈: Caffeine 캐시, `ConcurrentMap` 필드(IP별 요청 제한 버킷 등), Spring `CacheManager` 캐시, 관광공사 호출 일시 정지 상태(`TourQuotaPause`), 장소 적재 실행 중 표시(`PlaceImportService`)(`MeasurementContextRegistry`)
  - dockerTest: 위 메모리 상태와 함께 스펙별 데이터베이스 재생성과 정리, 스펙이 띄운 컨테이너 정리, 서버 전체 카운터를 읽는 스펙의 배타 잠금, 스펙이 끝날 때 MockK 목 해제(`MeasurementMySqlResetListener`, `MeasurementDatabases`, `MeasurementServerGate`)
- 측정용 설정이 테스트 결과를 바꾸지 않는지 확인: 측정용 설정(되돌림, 측정 MySQL, 로그)을 켠 실행과 끈 실행의 통과 수와 덮인 줄 수

| 테스트 태스크 | 통과(측정용 설정 켬) | 통과(끔) | 덮인 줄 전체(켬) | 덮인 줄 전체(끔) | 운영 코드 덮인 줄(켬) | 운영 코드 덮인 줄(끔) | 켬과 끔이 다른 운영 코드 줄 |
|---|---|---|---|---|---|---|---|
| test | 1284 | 1284 | 6643/13879 | 6590/13879 | 6550/9529 | 6554/9529 | 4 (DefaultNotificationTargetResolver.kt, PlaceImportService.kt) |
| dockerTest | 248 | 248 | 7892/13879 | 7753/13879 | 3765/9529 | 3765/9529 | 0 |
| gatlingTest | 47 | 47 | 583/13879 | 583/13879 | 595/9529 | 595/9529 | 0 |

- 통과 테스트 수는 세 태스크 모두 같음. 덮인 줄 전체가 켬 쪽에서 더 많은 것은 측정 전용 지원 코드(되돌림 리스너, 공유 MySQL 정리) 자체가 켬일 때만 실행되기 때문이라, 운영 코드(`measurement`, `support` 패키지와 테스트 파일을 뺀 줄)만 따로 비교함
- 운영 코드 기준 dockerTest와 gatlingTest는 덮인 줄이 한 줄도 다르지 않음. test는 끔 쪽에서만 덮인 줄 4개: 알림 발송 스케줄 작업이 부르는 푸시 대상 해석(`DefaultNotificationTargetResolver.resolveUserTargets`) 3줄과 컨텍스트가 닫힐 때 도는 장소 적재 실행기 종료(`PlaceImportService.shutdown`) 1줄. 둘 다 테스트가 직접 부르지 않고 스케줄 시점과 컨텍스트 종료 시점에 따라 실행 여부가 갈리는 줄임
- 이 비교의 측정은 진단 실행(브릭 폴더 `analysis/diag_runs.sh`, 결과 `analysis/data/diag.json`)이고, 본 측정 Kover와 같은 설정(켬)의 덮인 줄 전체 수는 test 4줄, dockerTest 1줄 차이로 거의 같음
- 테스트 로그 잡음: 테스트 컨텍스트가 닫힌 뒤에도 알림 발송 스케줄 작업이 사라진 H2 DB를 조회해 ERROR 로그가 반복됨. CI 실패 로그에서 진짜 원인을 찾기 어렵게 함
- 측정 도구 도입 중 확인된 빌드 함정: PIT Gradle 플러그인은 기본으로 JUnit Platform launcher를 테스트 클래스패스에 추가하는데, 그 버전(1.13)이 Spring Boot가 고정한 엔진(1.11)과 달라 일반 `test` 태스크까지 실행 불능이 됨. 이 측정에서는 자동 추가를 꺼서 해결함(`addJUnitPlatformLauncher`)

### 4. 무의미한 테스트

#### 4.1 분류 결과(도구 판정)

| 분류 | 테스트 | 전체 대비 |
|---|---|---|
| 고유 검출 있음 | 291 | 19.0% |
| 동일 집합 그룹 대표 | 50 | 3.3% |
| 고유 0, 여러 테스트에 나뉘어 겹침 | 257 | 16.8% |
| 중복(진부분집합) | 604 | 39.4% |
| 중복(동일 집합, 대표 아님) | 65 | 4.2% |
| 무검출(커버만 함) | 184 | 12.0% |
| 커버 0 | 16 | 1.0% |
| 측정 범위 밖 | 67 | 4.4% |
| 합계 | 1534 | 100.0% |

- 합친 행렬 기준 무의미(무검출 + 중복) 853개, 전체 leaf 대비 55.6%, 변이로 잴 수 있는 테스트 대비 58.8%
- 중복(진부분집합) 604개 중 같은 계층 테스트에 포함되는 것 441개, 같은 스펙 안의 테스트에 포함되는 것 359개

소스셋별로 따로 계산한 값(다른 소스셋 테스트와의 중복은 보지 않음):

| 소스셋(단독 계산) | 테스트 | 무의미 | 전체 대비 | 측정 가능 대비 |
|---|---|---|---|---|
| test | 1284 | 673 | 52.4% | 55.4% |
| dockerTest | 250 | 151 | 60.4% | 64.3% |
| gatlingTest | 50 | 9 | 18.0% | 19.6% |

#### 4.2 표본 판정(정밀도)

- 표본: 범주마다 시드 20261217로 최대 20개(냄새는 10개)를 뽑아 테스트 코드와 그 테스트가 덮는 변이를 읽고 판정함. 판정과 근거 한 줄은 브릭 폴더 `analysis/data/sample-judgments.json`, 정밀도는 보고서 생성기가 그 파일에서 계산
- 무검출의 정밀도가 0인 원인은 측정 정의 쪽에 있음: PIT 1.30의 `DEFAULTS` 는 조건문을 "else 쪽으로만" 비트는 변이(`RemoveConditional_EQUAL_ELSE`)를 만들고 반대 방향은 만들지 않음. 그래서 `?: throw` 의 정상 경로를 깨는 변이는 있어도 "없으면 예외" 경로를 깨는 변이는 없음. 또 Kotlin의 non-null 반환 메서드에는 null 반환 변이가 생기지 않고, 상수를 바꾸는 변이도 기본 묶음에 없어 상태 코드와 응답 필드를 검사하는 테스트가 잡을 변이가 없음
- 중복의 정밀도가 낮은 원인도 같음: 포함하는 쪽 테스트가 같은 변이를 잡더라도, 포함되는 쪽은 다른 오류 분기, 다른 입력, 쿼리 수, 자원 반납처럼 변이로 표현되지 않는 동작을 검사하는 경우가 많았음

| 규칙 | 도구 검출 | 표본 | 규칙대로 맞음 | 정밀도 | 판정 | 표본 판정 내역 |
|---|---|---|---|---|---|---|
| 무검출 | 184 | 20 | 0 | 0.0% | 신뢰 낮음 | DEFAULTS 연산자로 깰 수 없는 동작을 검사 14, 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사 6 |
| 중복(진부분집합, 동일 집합) | 669 | 20 | 6 | 30.0% | 신뢰 낮음 | 다른 동작이나 입력을 검사 14, 같은 동작을 다른 테스트가 이미 검사 6 |
| 생존 변이: 경계와 분기 누락 | 347 | 20 | 8 | 40.0% | 신뢰 낮음 | 검사되지 않는 입력이 실제로 있음 8, 동작이 같거나 도달할 수 없는 방어 코드 12 |
| 검증문 없음 | 2 | 2 | 2 | 100.0% | 사용 | 냄새 맞음 2 |
| 조건문과 반복문 | 27 | 10 | 2 | 20.0% | 신뢰 낮음 | 냄새 아님 8, 냄새 맞음 2 |
| 같은 검증 반복 | 27 | 10 | 5 | 50.0% | 사용 | 냄새 아님 5, 냄새 맞음 5 |
| 외부 파일과 환경 읽기(파일 단위) | 7 | 7 | 0 | 0.0% | 신뢰 낮음 | 냄새 아님 7 |
| 실제 시계 사용 | 69 | 10 | 4 | 40.0% | 신뢰 낮음 | 냄새 아님 6, 냄새 맞음 4 |
| toString 비교 | 2 | 2 | 0 | 0.0% | 신뢰 낮음 | 냄새 아님 2 |
| 잠자는 테스트 | 15 | 10 | 10 | 100.0% | 사용 | 냄새 맞음 10 |
| 문자열 부분 일치로 부재 검사 | 16 | 10 | 1 | 10.0% | 신뢰 낮음 | 냄새 아님 9, 냄새 맞음 1 |

무검출 표본 20개의 판정과 근거:

- `NotificationOutboxDedupKeyLengthTest` 운영 MySQL처럼 저장이 거절된다: 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사. H2 칼럼 길이 제약(DB 제약)을 검사, 변이 대상 아님
- `ChatReadServiceQueryOptimizationTest` AT-001-1 ChatRoomAccessDeniedException을 던진다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 멤버십이 BANNED일 때 예외를 던지는 오류 분기: DEFAULTS는 조건을 한쪽(else)으로만 비틀어 이 분기를 깨는 변이가 없음
- `ChatBroadcastListenerTest` 예외를 전파하지 않는다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 전송 실패 예외를 삼키는 catch 블록: try/catch 제거 변이가 DEFAULTS에 없음
- `GlobalExceptionHandlerTest` 500이 아닌 403과 ACCESS_DENIED 에러코드를 반환한다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 403 상태 코드 상수 검사: 상수 변이와 Kotlin non-null 반환의 null 변이가 생성되지 않음
- `UserPartyTest` 수락 시각이 합류 시각과 상태 변경 시각인 JOINED MEMBER가 된다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 팩토리의 필드 대입 검사: 대입 제거 변이가 DEFAULTS에 없음
- `NonConflictIntegrityControllerTest` recovery was invoked with the same request and key: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 값을 돌려주는 복구 호출 여부 검사: 반환값 있는 호출 제거 변이가 DEFAULTS에 없음
- `AppleJwksCacheTest` 토큰 오류로 위장하지 않고 공급자 장애(503)로 실패한다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. JWKS 조회 실패 시 503 오류 분기
- `NoticeServiceTest` NoticeNotFoundException을 던진다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 없는 uuid면 예외를 던지는 오류 분기(같은 줄의 변이는 정상 경로만 깨거나 동작이 같음)
- `GetPartyMembersTest` PartyMemberAccessDeniedException을 던진다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 파티원이 아니면 예외를 던지는 오류 분기
- `NotificationCenterServiceTest` 모든 공지가 read 처리되어 unreadCount=0이 된다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 공지를 본 뒤면 unreadCount 0: 비교 조건의 반대 방향 변이가 없음
- `GlobalExceptionHandlerTest` 기반 클래스와 무관하게 ErrorCode의 상태·본문으로 응답한다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. ErrorCode에 따른 상태와 본문: non-null 반환이라 null 변이 없음, 상수 변이 없음
- `GlobalExceptionHandlerTest` 클라이언트 이탈 전용 핸들러가 선택된다: 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사. @ExceptionHandler 애너테이션으로 핸들러가 골라지는지 검사
- `MarkerRequestValidationTest` no violation: 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사. 마커 200개 경계의 Bean Validation 애너테이션 검사
- `TermsServiceTest` 생성기가 반환한 업로드 PAR를 그대로 반환한다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 생성기 결과를 그대로 반환: non-null 반환이라 null 변이 없음
- `PlaceSearchTourApiIntegrationTest` 검색 경로만 빠지고 다른 경로에는 그대로 걸린다: 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사. open-in-view 인터셉터 경로 설정 검사
- `IdempotencyKeyServiceTest` IdempotencyKeyRepository save가 1회 호출된다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. save 호출 1회 검사: save는 값을 돌려주는 호출이라 호출 제거 변이 없음
- `KakaoJwkSourceTest` 토큰 오류로 위장하지 않고 키 소스 오류로 실패한다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. JWKS 조회 실패 시 키 소스 오류 분기
- `IdempotencyKeyServiceTest` @AssertTrue 검증 메서드 유래 프로퍼티가 섞여있지 않다 (@JsonIgnore 회귀 방지): 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사. @JsonIgnore 애너테이션으로 JSON 키가 빠지는지 검사(과거 결함 A의 파티 쪽을 실제로 잡은 테스트)
- `MarkerRequestValidationTest` a violation is reported on markers[1] place: 변이 대상이 아닌 것(애너테이션, DB 제약, 설정)을 검사. 빈 place의 Bean Validation 위반 경로 검사
- `ChatReadServiceQueryOptimizationTest` 본인 멤버십을 한 번만 조회하고 unread count 계산에 그대로 재사용한다: DEFAULTS 연산자로 깰 수 없는 동작을 검사. 멤버십 조회 횟수 검사: 값을 돌려주는 저장소 호출의 제거 변이 없음

중복 표본 20개의 판정과 근거:

- `OrphanImageSweepSchedulerTest` 예외를 밖으로 던지지 않고 알림 1건을 보내며 그 페이지는 지우지 않는다: 다른 동작이나 입력을 검사. 목록 조회가 아니라 존재 확인 쿼리가 실패하는 다른 지점과 페이지를 지우지 않는 것을 검사
- `MarkerInputValidationIntegrationTest` every one is 400 INVALID_INPUT_VALUE and no plan or marker row is added: 다른 동작이나 입력을 검사. 마커 입력 8가지 위반이 각각 400인지(검증 애너테이션), 포함하는 쪽은 무관한 이미지 삭제 테스트
- `PlaceSearchPathDockerTest` 지역 11 '50%': 두 경로의 결과가 같고 기존 구문 검색과도 같다: 다른 동작이나 입력을 검사. 검색 경로 두 개의 결과가 같은지(경로 일치)
- `MarkerRequestValidationTest` no violation: 다른 동작이나 입력을 검사. memo null 허용 경계(검증 애너테이션), 포함하는 쪽은 무관한 멱등 키 테스트
- `PostApplicationStatusTest` 멤버십 상태를 그대로 보여준다: 같은 동작을 다른 테스트가 이미 검사. 멤버십이 있으면 그 상태를 보여 주는 규칙을 여러 경우를 묶은 테스트가 같은 함수로 이미 검사
- `BroadcastAlreadySentTest` deleted notice is skipped without writing outbox or alert(): 같은 동작을 다른 테스트가 이미 검사. 삭제된 공지 건너뛰기를 API 통합 테스트가 같은 경로로 검사
- `ImageParConnectionIntegrationTest` 파티장이 아니면 완료 여부보다 먼저 403이고 OCI를 부르지 않는다: 다른 동작이나 입력을 검사. 완료 여부보다 권한 검사가 먼저인 순서 검사
- `IdempotencyKeyServiceTest` IdempotencyKeyConflictException을 던진다: 같은 동작을 다른 테스트가 이미 검사. 해시가 다르면 충돌 예외를 실제 키 서비스를 쓰는 상위 테스트가 같은 경로로 검사
- `ChatStompInterceptorFrameGuardTest` 토큰과 DB 검사 없이 거절되고 세션의 방은 A 그대로다: 다른 동작이나 입력을 검사. 토큰과 DB 검사를 하지 않고 거절하는지(호출 순서) 검사
- `TravelDestinationApiIntegrationTest` 서로 다른 지역·장소를 가진 글이 2건이든 10건이든 SQL 문 수가 같다: 다른 동작이나 입력을 검사. 글 수와 무관하게 SQL 문 수가 같은지(N+1)
- `DeletedImageCleanupIntegrationTest` 나가기 API(혼자인 파티장)는 기다리지 않고 성공하며, 막힌 동안 커넥션 풀에 쥔 커넥션이 없다: 다른 동작이나 입력을 검사. OCI 삭제가 막혀도 커넥션을 쥐지 않는지(자원과 동시성)
- `TourPlaceSearchTest` TourApiException이면 FAILED와 빈 목록: 같은 동작을 다른 테스트가 이미 검사. 관광공사 실패 시 FAILED를 통합 테스트가 같은 동작으로 검사
- `UniqueConstraintConflictsTest` AT-2-1 AT-3-1 AT-4-2 409 CONCURRENT_REQUEST_CONFLICT로 매핑한다: 다른 동작이나 입력을 검사. 제약 이름별 매핑 표의 다른 항목(문자열 표는 변이 대상 아님)
- `SocialAccountIntegrationTest` 새 유저가 생겨 카카오는 새 유저로, 구글은 기존 유저로 로그인된다: 다른 동작이나 입력을 검사. 해제 후 같은 카카오 계정 재가입이라는 다른 시나리오
- `KakaoJwksIntegrationTest` unavailable initial JWKS is a provider error: 다른 동작이나 입력을 검사. 초기 JWKS 실패를 공급자 오류로 분류하는 오류 분기
- `PlanServiceTest` PlanReadAccessDeniedException을 던지고 마커를 읽지 않는다: 같은 동작을 다른 테스트가 이미 검사. 소유자가 아니면 거부를 통합 테스트가 같은 규칙으로 검사
- `UserServiceTest` 정상 저장된다: 다른 동작이나 입력을 검사. createUser가 아닌 saveUserPreference의 저장을 검사
- `TermsContentUrlGeneratorImplTest` null을 돌려주고 아무것도 저장하지 않는다: 다른 동작이나 입력을 검사. 스테이징 본문 없음과 다른 해시 불일치 분기
- `GoogleOidcPropertiesTest` 컨텍스트 기동이 실패한다: 같은 동작을 다른 테스트가 이미 검사. placeholder 미해석 예외를 Spring 바인딩으로 한 번 더 확인할 뿐 같은 검사
- `SortParameterIntegrationTest` 500이 아니라 400 INVALID_INPUT_VALUE를 받는다: 다른 동작이나 입력을 검사. 메서드 이름 쿼리 경로의 정렬 오류(JPQL 경로와 다른 처리)

#### 4.3 도구가 분류한 목록

정밀도가 낮으므로 아래 목록은 "쓸모없는 테스트 목록"이 아니라 "이 측정 정의가 가치를 보지 못한 테스트 목록"임. 전체 목록은 브릭 폴더 `analysis/data/pit-summary.json`.

무검출(커버만 하고 아무 변이도 잡지 못함):

- `AuthSecurityReproIntegrationTest` 탈퇴 시각 없이 status만 DELETED로 바꾼 유저를 › 저장하면 › 엔티티의 @Check가 H2 스키마에도 들어가 있어 거부된다
- `AuthenticatedUserCacheTest` 비활성이거나 없는 유저는 › DB에 없으면 › null을 돌려주고 캐시하지 않는다
- `JwtProviderUserUuidClaimTest` AT-002-1 JwtProvider 클래스 › 메서드를 리플렉션으로 조회하면 › getExpiration이라는 이름의 메서드가 없다
- `AppleJwksCacheTest` 키 셋을 한 번도 받지 못한 상태에서 › Apple JWKS 조회가 실패하면 › 토큰 오류로 위장하지 않고 공급자 장애(503)로 실패한다
- `KakaoJwkSourceTest` 키 셋을 한 번도 받지 못한 상태에서 › Kakao JWKS 조회가 실패하면 › 토큰 오류로 위장하지 않고 키 소스 오류로 실패한다
- `KakaoRestClientTimeoutTest` Kakao timeout 기본값 › connect 3s, read 5s
- `ChatBroadcastAfterCommitIntegrationTest` 방 이벤트 브로드캐스트 › 트랜잭션이 롤백되면 › 전송되지 않는다
- `ChatReadServiceQueryOptimizationTest` getChatRooms 호출 시 › 본인이 가입한 파티가 있으면 › 본인 멤버십을 한 번만 조회하고 unread count 계산에 그대로 재사용한다
- `ChatReadServiceQueryOptimizationTest` markLatestMessageAsReadOnEntry 호출 시 › 멤버십 행이 사라졌으면 › AT-001-1 ChatRoomAccessDeniedException을 던진다
- `ChatReadServiceQueryOptimizationTest` markLatestMessageAsReadOnEntry 호출 시 › 연결 확인 뒤 강퇴되었으면 › AT-001-1 ChatRoomAccessDeniedException을 던지고 커서를 옮기지 않는다
- `ChatReadServiceQueryOptimizationTest` markLatestMessageAsReadOnEntry 호출 시 › 연결 확인 뒤 파티를 나갔으면 › AT-001-1 ChatRoomAccessDeniedException을 던지고 커서를 옮기지 않는다
- `ChatUnreadAggregationIntegrationTest` AT-001-2 0 fresh joined rooms › the room list is loaded after flush and clear › the unread aggregation executes 0 select statements
- `ChatBroadcastListenerTest` 채팅 메시지 이벤트 › 전송이 실패하면 › 예외를 전파하지 않는다
- `ChatMessageResponseTest` 채팅 메시지 응답을 만들 때 › 발신자가 정상(NORMAL) 회원이면 › 원래 닉네임과 isWithdrawn=false를 담는다
- `OracleObjectStorageServiceTest` OCI가 PAR 발급에 실패하면 › createUploadPar를 호출하면 › 일반 500이 아닌 이미지 저장소 장애(ExternalServiceException, 503)로 던진다
- `OracleObjectStorageServiceTest` 같은 키에 이미 오브젝트가 있어 OCI가 412를 돌려주면 › putObjectIfAbsent를 호출하면 › 덮어쓰지 않고 저장소 장애(ExternalServiceException, 503)로 던진다
- `OracleObjectStorageServiceTest` 오브젝트 조회 중 404가 아닌 오류가 발생하면 › getObjectContent를 호출하면 › 일반 500이 아닌 저장소 장애(ExternalServiceException, 503)로 던진다
- `OracleObjectStorageServiceTest` 오브젝트를 조건부로 저장하면 › putObjectIfAbsent를 호출하면 › If-None-Match: * 와 길이, 콘텐츠 타입을 붙여 바이트를 그대로 보낸다
- `OracleObjectStorageServiceTest` 저장 중 OCI가 다른 오류를 돌려주면 › putObjectIfAbsent를 호출하면 › 저장소 장애(ExternalServiceException, 503)로 던진다
- `OracleObjectStorageServiceTest` 접두사로 오브젝트 목록을 요청하면 › listObjectNames를 호출하면 › prefix, start, 페이지 상한, name 필드만 요청하고 이름과 다음 시작점을 그대로 돌려준다
- `OracleObjectStorageServiceTest` 접두사로 오브젝트 목록을 요청하면 › 마지막 페이지면 › 다음 시작점이 null이다
- `UniqueConstraintConflictsDockerTest` Flyway로 만든 실제 MySQL 스키마 › V1에서 이름 없이 만든 push_token·chat_participant 인덱스를 조회하면 › AT-1-1 V42가 바꾼 뒤라 자동 생성 이름은 남아 있지 않다
- `UniqueConstraintConflictsDockerTest` Flyway로 만든 실제 MySQL 스키마 › 매핑 대상 제약 이름을 조회하면 › 모두 unique 인덱스로 존재한다
- `GlobalExceptionHandlerTest` @PreAuthorize에 의해 AuthorizationDeniedException이 발생하면 › handleSpringAuthorizationDeniedException을 호출하면 › 500이 아닌 403과 ACCESS_DENIED 에러코드를 반환한다
- `GlobalExceptionHandlerTest` 기반 클래스마다 다른 도메인 예외가 발생하면 › handleBusinessException을 호출하면 › 기반 클래스와 무관하게 ErrorCode의 상태·본문으로 응답한다
- `GlobalExceptionHandlerTest` 기반 클래스마다 다른 도메인 예외가 발생하면 › 예외 해석기가 핸들러를 고르면 › 모두 단일 BusinessException 핸들러로 라우팅된다
- `GlobalExceptionHandlerTest` 두 트랜잭션이 역순으로 행을 잠가 MySQL이 교착으로 한쪽을 롤백하면 › 예외 해석기가 핸들러를 고르면 › catch-all 500 핸들러가 아니라 교착 전용 핸들러로 라우팅된다
- `GlobalExceptionHandlerTest` 존재하지 않는 정적 리소스를 요청하면 › NoResourceFoundException이 발생하면 › 404를 반환하고 Discord 알림을 보내지 않는다
- `GlobalExceptionHandlerTest` 클라이언트가 응답을 다 받기 전에 연결을 끊으면 › ClientAbortException이 발생하면 › 500 알림을 Discord로 보내지 않는다
- `GlobalExceptionHandlerTest` 클라이언트가 응답을 다 받기 전에 연결을 끊으면 › 예외 핸들러를 조회하면 › 클라이언트 이탈 전용 핸들러가 선택된다
- `UniqueConstraintConflictsTest` V42 이전의 자동 생성 인덱스 이름이면 › chat_participant user_id 이면 › 범용 이름은 매핑하지 않는다
- `UniqueConstraintConflictsTest` V42 이전의 자동 생성 인덱스 이름이면 › push_token token 이면 › 범용 이름은 매핑하지 않는다
- `ConflictRecoveryServiceTest` AT-003-2 PlanService resolveAfterConflict에서 resolveExisting이 해시 불일치를 던지면 › 호출하면 › IDEMPOTENCY_KEY_REUSED 예외가 그대로 전파된다
- `IdempotencyKeyLengthServiceTest` AT-002-1 null Idempotency-Key › createPost and createPlan are called › idempotency handling is skipped and no key row is read or written
- `IdempotencyKeyServiceTest` hashRequest 호출 시 › 같은 요청 바디를 시간차를 두고 두 번 해싱하면 › 동일한 해시가 나온다 (isItinStartAfterNow의 Instant now() 의존성이 새어 들어가지 않음을 검증)
- `IdempotencyKeyServiceTest` hashRequest 호출 시 › 직렬화 결과를 들여다보면 › @AssertTrue 검증 메서드 유래 프로퍼티가 섞여있지 않다 (@JsonIgnore 회귀 방지)
- `IdempotencyKeyServiceTest` record 호출 시 › 정상적으로 호출되면 › IdempotencyKeyRepository save가 1회 호출된다
- `NonConflictIntegrityControllerTest` AT-003-1 PlanController with a service that throws DIVE and finds no key row › createPlan is called › recovery was invoked with the same request and key
- `NonConflictIntegrityControllerTest` AT-003-1 PlanController with a service that throws DIVE and finds no key row › createPlan is called › the same DIVE instance is rethrown, not PlanNotFoundException
- `NonConflictIntegrityControllerTest` AT-003-1 PostController with a service that throws DIVE and finds no key row › createPost is called › recovery was invoked with the same request and key
- `NonConflictIntegrityControllerTest` AT-003-1 PostController with a service that throws DIVE and finds no key row › createPost is called › the same DIVE instance is rethrown, not PostNotFoundException
- `ChatChannelExecutorIntegrationTest` 채팅 수신과 송신 채널의 실행기는 › 예약 작업 스케줄러와 비교하면 › 둘 다 scheduledTaskScheduler가 아니다
- `ChatChannelExecutorIntegrationTest` 채팅 수신과 송신 채널의 실행기는 › 채팅 전용 실행기 빈과 비교하면 › 수신 채널은 수신 전용, 송신 채널은 송신 전용 빈을 쓴다
- `ChatChannelExecutorIntegrationTest` 채팅 수신과 송신 채널의 실행기는 › 크기와 스레드 이름을 보면 › 수신은 고정 8개 chat-inbound-, 송신은 고정 4개 chat-outbound-
- `LoadTestTokenKillSwitchTest` load-test-token enabled=false › secret가 비어있어도 › 정상적으로 기동된다
- `OpenInViewExclusionTest` 모든 핸들러의 open-in-view 적용 여부 › OCI 이미지 핸들러 12개, 장소 검색, 약관 게시만 빠지고 나머지는 전부 유지된다
- `ScheduledTaskAlertIntegrationTest` AT-003-2: 컨텍스트의 @Scheduled 처리기가 › 작업 등록에 쓰는 스케줄러를 꺼내면 › scheduledTaskScheduler 빈(scheduled- 스레드 2개)과 같고 messageBrokerTaskScheduler와는 다르다
- `NoticeServiceTest` notify=false로 공지사항을 생성하면 › createNotice를 호출하면 › 이벤트를 발행하지 않는다
- `NoticeServiceTest` 존재하는 공지사항을 삭제하면 › deleteNotice를 호출하면 › 정상적으로 삭제된다
- `NoticeServiceTest` 존재하지 않는 공지사항 uuid로 조회하면 › getNoticeByUuid를 호출하면 › NoticeNotFoundException을 던진다
- `NotificationOutboxDedupIndexDockerTest` AT-004-1: an independent MySQL database migrated with Flyway › V43 is applied › the dedup key index exists and is non-unique
- `NotificationDispatcherTest` dispatchBatch 호출 시 › item이 없으면 › 아무 처리도 하지 않고 토큰도 조회하지 않는다
- `NotificationEventHandlerTest` on(NotificationEvent) 호출 시 › 유저가 존재하고 알림 설정이 켜져 있으면 › outbox가 저장된다
- `NotificationOutboxClaimDockerTest` V35 마이그레이션이 적용된 notification_outbox에 › delivered_token_ids에 JSON 배열 문자열을 저장하면 › JSON 배열로 읽힌다
- `NotificationOutboxClaimDockerTest` 대기 시각이 지난 PENDING 행이 있을 때 › claim 표시 쿼리를 실행하면 › SENDING으로 바뀌고 시도 횟수가 1 늘며 lease 동안 claim 쿼리에서 제외된다
- `NotificationOutboxClaimDockerTest` 상태와 available_at이 서로 다른 outbox 행들이 있을 때 › claim 쿼리를 실행하면 › 대기 시각이 지난 PENDING과 lease가 만료된 SENDING만 집는다
- `NotificationOutboxDedupKeyLengthTest` AT-002-1: H2 테스트 스키마의 notification_outbox › dedup_key가 100자를 넘으면 › 운영 MySQL처럼 저장이 거절된다
- `NotificationOutboxDedupKeyLengthTest` AT-002-1: H2 테스트 스키마의 notification_outbox › dedup_key가 정확히 100자면 › 저장된다
- `NotificationPreferenceServiceTest` getSettings 호출 시 › 유저가 존재하지 않는 경우 › UserNotFoundException을 던진다
- `NotificationPreferenceServiceTest` getSettings 호출 시 › 일부 카테고리가 false로 저장된 경우 › 저장된 값이 반영되고 나머지는 true로 반환된다
- `NotificationPreferenceServiceTest` getSettings 호출 시 › 카테고리 설정이 하나도 저장되지 않은 경우 › 모든 카테고리가 기본값 true로 반환된다
- `NotificationPreferenceServiceTest` updateSettings 호출 시 › 유저가 존재하지 않는 경우 › UserNotFoundException을 던진다
- `PushTokenServiceTest` register 요청의 platform 값이 › 허용 목록(android, ios, web) 밖이면 › 500이 아니라 INVALID_INPUT_VALUE(400)의 InvalidInputException을 던진다
- `FcmNotificationSenderTest` FCM 예외가 아닌 오류가 나면 › 재시도 가능한 실패로 분류한다
- `FcmNotificationSenderTest` FCM이 메시지를 수락하면 › ok와 messageId를 돌려준다
- `NotificationCenterServiceTest` getNotices 호출 시 › lastNoticesViewedAt가 현재 시각 이후로 설정된 경우 › 모든 공지가 read 처리되어 unreadCount=0이 된다
- `NotificationCenterServiceTest` getReceivedApplications 호출 시 › 신청이 없는 경우 › 빈 목록과 unreadCount=0을 반환한다
- `NotificationCenterServiceTest` getSentApplications 호출 시 › PENDING 신청이 있는 경우 › pendingCount=1, status=PENDING, read=true로 반환된다
- `NotificationCenterServiceTest` markNoticesRead 호출 시 › 정상 호출 › lastNoticesViewedAt이 현재 시각으로 갱신된다
- `CreatePartyRequestValidationTest` AT-001-4 정원과 일정 범위 › 정원이 0이거나 최대값을 넘으면 › 검증 실패
- `CreatePartyRequestValidationTest` AT-001-4 정원과 일정 범위 › 정원이 경계값 1과 최대값이면 › 검증 통과
- `CreatePartyRequestValidationTest` AT-001-4 파티 이름 › 이름이 공백이거나 최대 길이를 넘으면 › 검증 실패
- `CreatePartyRequestValidationTest` AT-001-4 파티 이름 › 이름이 최대 길이면 › 검증 통과
- `CreatePartyRequestValidationTest` AT-003-7 파티 정보 수정 요청의 정원과 일정 › 정원이 0이거나 최대값을 넘으면 › 검증 실패
- `GetPartyMembersTest` getPartyMembers 호출 시 › 요청자가 파티 멤버가 아닌 경우 › PartyMemberAccessDeniedException을 던진다
- `GetPartyNoticeTest` 공지 조회 › 멤버십이 없으면 › PartyMemberAccessDeniedException
- `HostSuccessionTest` 남은 파티원이 없으면 › 후임을 고르면 › 없다
- `PartyImageAndPlanTest` lockPartyOfPost 호출 시 › 게시글의 파티가 있으면 › 파티 uuid를 스칼라로 찾은 뒤 그 파티 행을 잠근다
- `PartyImageDownloadServiceTest` 트랜잭션 경계 › 클래스와 공개 메서드에 @Transactional이 없다 (OCI 호출 중 커넥션 점유 방지)
- `PartyNoticeColumnDockerTest` Flyway로 만든 스키마 › 최대 길이의 다국어 공지를 가진 파티를 저장하고 새 트랜잭션에서 읽으면 › 같은 공지가 나온다
- 외 104개(전체 목록: 브릭 폴더 `analysis/data/pit-summary.json`)

중복(진부분집합):

- `AuthSecurityReproIntegrationTest` Kakao JWK set을 가져오지 못하는 provider 장애 상황에서 › 가입을 요청하면 › 토큰 오류(401)로 위장되지 않고 공급자 장애(503)로 응답한다
- `AuthSecurityReproIntegrationTest` user 행에만 provider·external_id가 있고 소셜 계정 행은 없는 유저가 › 그 소셜 계정으로 로그인하면 › 식별은 소셜 계정 테이블로만 하므로 404를 받는다
- `AuthSecurityReproIntegrationTest` 만료된 Kakao id_token으로 › 가입을 요청하면 › 500이 아니라 401을 받는다
- `AuthSecurityReproIntegrationTest` 미가입 유저가 nonce를 받아 로그인을 시도하고 › 404를 받은 뒤 같은 세션·같은 id_token으로 가입하면 › 가입이 성공한다
- `AuthSecurityReproIntegrationTest` 소셜 가입이 처리되면 › 그 provider·subject로 유저를 찾으면 › 가입한 유저가 소셜 계정 테이블을 통해 조회된다
- `MalformedUserUuidClaimIntegrationTest` AT-002-2 대조군: 정상 access token(NORMAL 유저)으로 › 같은 비공개 API를 호출하면 › 200을 받는다(동작 유지)
- `PublicReadFailedTokenIntegrationTest` AT-001-2 공개 GET 경로에 토큰이 없을 때 › 시드가 있는 공개 GET을 호출하면 › 모두 200이다
- `AuthenticatedUserCacheTest` 비활성이거나 없는 유저는 › status가 DELETED이면 › null을 돌려주고 캐시하지 않는다
- `AuthenticatedUserCacheTest` 비활성이거나 없는 유저는 › status가 PURGED이면 › null을 돌려주고 캐시하지 않는다
- `AuthenticatedUserCacheTest` 캐시된 유저를 evictAfterCommit 하면 › 트랜잭션 안이면 › 트랜잭션이 끝날 때 지운다
- `AuthenticatedUserCacheTest` 활성 유저를 › TTL 내내 계속 조회해도 › 처음 적재 시점부터 TTL이 지나면 다시 조회한다 (접근이 만료를 늦추지 않는다)
- `AuthenticatedUserCacheTest` 활성 유저를 › TTL 안에 다시 조회하면 › DB를 한 번만 조회한다
- `AuthenticatedUserCacheTest` 활성 유저를 › 여러 요청이 동시에 처음 조회하면 › DB 조회는 한 번으로 합쳐진다
- `JwtAuthFilterPublicReadTest` AT-001-1 공개 GET 요청에 유효한 토큰이 붙었을 때 › /api/v1/ios/versions/check 의 유저가 NORMAL이면 › AT-001-1 인증 정보를 설정하고 체인을 통과시킨다
- `JwtAuthFilterPublicReadTest` AT-001-1 공개 GET 요청에 유효한 토큰이 붙었을 때 › /api/v1/notices 의 유저가 NORMAL이면 › AT-001-1 인증 정보를 설정하고 체인을 통과시킨다
- `JwtAuthFilterTest` 유효하지 않은 access token으로 요청이 들어올 때 › 토큰 검증에 실패하면 › 401을 반환하고 체인을 통과시키지 않는다
- `JwtAuthFilterTest` 유효한 access token으로 요청이 들어올 때 › DB의 role이 ADMIN이면 › 토큰 claim과 무관하게 ADMIN 권한으로 인증한다
- `JwtAuthFilterTest` 유효한 access token으로 요청이 들어올 때 › 계정 status가 NORMAL이면 › SecurityContext에 인증 정보를 설정하고 체인을 통과시킨다
- `JwtAuthFilterTest` 유효한 access token으로 요청이 들어올 때 › 토큰의 유저를 찾을 수 없으면 › 탈퇴로 간주해 403을 반환하고 체인을 통과시키지 않는다
- `JwtProviderTokenTypeTest` 새로 발급된 토큰 › subject를 읽으면 › email이 아니라 user uuid다(email 없는 계정도 토큰을 받는다)
- `JwtProviderUserUuidClaimTest` AT-002-1 generateAccessToken으로 발급한 정상 토큰 › getUserUuid를 호출하면 › 발급에 쓴 UUID가 그대로 나온다
- `JwtProviderUserUuidClaimTest` AT-002-1 userUuid 클레임이 UUID 형식이 아닌 서명된 토큰 › getUserUuid를 호출하면 › InvalidJwtException(INVALID_JWT)이 발생하고 IllegalArgumentException이 아니다
- `JwtProviderUserUuidClaimTest` AT-002-1 userUuid 클레임이 없는 서명된 토큰 › getUserUuid를 호출하면 › InvalidJwtException(INVALID_JWT)이 발생한다
- `AppleAuthClientTest` exchangeCode 호출 시 › 애플에 닿지 않으면 (timeout·연결 거부) › UNAVAILABLE 사유로 던진다
- `AppleAuthClientTest` exchangeCode 호출 시 › 애플이 5xx로 응답하면 › UNAVAILABLE 사유로 던진다
- `AppleAuthClientTest` exchangeCode 호출 시 › 응답에 refresh_token이 없으면 › refreshToken을 null로 둔다
- `AppleAuthorizationRevokerTest` 애플 계정이 연결된 회원의 연동을 해제할 때 › 교환은 됐는데 해제 호출이 실패하면 › 예외를 삼키고 failed로 기록한다
- `AppleClientSecretFactoryTest` client_secret 생성 시 ›  p8 파일 그대로(PEM 헤더·줄바꿈 포함) 설정하면 › 팀 키로 서명한 ES256 JWT를 애플 규격 claim으로 만든다
- `AppleClientSecretFactoryTest` client_secret 생성 시 › 배포  env처럼 base64 본문 한 줄만 설정하면 › 같은 키로 서명한다
- `AppleClientSecretFactoryTest` client_secret 생성 시 › 키가 깨져 있으면 › 첫 탈퇴가 아니라 생성(기동) 시점에 실패한다
- `AppleInvalidClaimsDecoderTest` AT-004-1 the JWKS key supply fails › a well-formed token is decoded › ExternalServiceException propagates as-is, not InvalidJwtException
- `AppleInvalidClaimsDecoderTest` AT-004-1 token signed by a key the JWKS does not trust under a trusted kid › the exp is missing › InvalidJwtException as a signature failure
- `AppleInvalidClaimsDecoderTest` AT-004-1 valid signature but a required claim is missing › exp is missing › InvalidJwtException (not NPE) with a WARN naming only the claim
- `AppleInvalidClaimsDecoderTest` a token whose header names an algorithm other than RS256 under a trusted kid › it is HS256-signed (algorithm confusion with the public kid) › InvalidJwtException, not the RSA verifier's JOSEException (500)
- `AppleInvalidClaimsDecoderTest` a token whose header names an algorithm other than RS256 under a trusted kid › it is RS384-signed with the trusted key itself › InvalidJwtException: Apple signs with RS256 only
- `AppleInvalidClaimsLoginIntegrationTest` AT-004-2: Apple ID token (valid signature, exp missing) › POST /auth/login 으로 로그인하면 › 500이 아니라 401을 받는다
- `AppleInvalidClaimsLoginIntegrationTest` AT-004-2: Apple ID token (wrong signature, expired exp) › POST /auth/login 으로 로그인하면 › 500이 아니라 401을 받는다
- `AppleJwksCacheTest` Apple이 키를 교체했을 때 › 새 kid로 서명된 토큰이 오면 › 재조회해서 새 키를 찾는다
- `AppleJwksCacheTest` 캐시에 없는 kid가 반복해서 오면 › 쿨다운 안에 여러 번 조회하면 › Apple 재조회 횟수가 제한되고 null을 반환한다
- `AppleJwksCacheTest` 키 셋을 한 번 받아 둔 뒤 TTL이 지났을 때 › Apple JWKS 갱신이 실패하면 › 이전에 받은 키로 계속 검증한다
- `AppleJwksCacheTest` 키 셋을 한 번 받아 둔 뒤 TTL이 지났을 때 › 장애가 허용 기간보다 길어지면 › 서버 오류로 실패한다
- `AppleOidcPropertiesTest` AppleOidcProperties의 연동 해제 자격 증명 › team-id·key-id·private-key가 모두 비어 있으면 (키 발급 전 배포) › 앱은 정상 기동하고 연동 해제만 꺼진다
- `AppleOidcPropertiesTest` AppleOidcProperties의 연동 해제 자격 증명 › 셋 다 채워져 있으면 › 연동 해제가 켜진다
- `AppleOidcPropertiesTest` AppleOidcProperties의 연동 해제 자격 증명 › 일부만 채워져 있으면 (설정 누락) › 기동 시점에 예외로 드러낸다
- `AppleVerifierTest` verifyAndExtract 호출 시 › email claim이 없으면 › email 없이 SocialPrincipal을 반환한다
- `AppleVerifierTest` verifyAndExtract 호출 시 › email_verified가 false이거나 없으면 › 미검증 email은 버리고 SocialPrincipal을 반환한다
- `AppleVerifierTest` verifyAndExtract 호출 시 › nonce를 전달하지 않으면 › InvalidJwtException을 던진다
- `GoogleOidcPropertiesTest` GoogleOidcProperties 생성 시 › 값이 비어 있으면 › 예외를 던진다
- `GoogleOidcPropertiesTest` Spring 바인딩으로 기동할 때 › ios 값의 env가 정의되지 않았으면 › 컨텍스트 기동이 실패한다
- `GoogleOidcPropertiesTest` Spring 바인딩으로 기동할 때 › ios 값이 채워져 있으면 › 정상 기동한다
- `GoogleVerifierTest` Google 공개키를 가져오지 못하면 › IOException이면 › 토큰 오류가 아닌 공급자 장애(ExternalServiceException, 503)로 던진다
- `GoogleVerifierTest` Google 공개키를 가져오지 못하면 › 인증서를 해석하지 못하면(GeneralSecurityException) › 공급자 장애(ExternalServiceException, 503)로 던진다
- `GoogleVerifierTest` Google 공개키를 가져오지 못하면 › 키 캐시가 검증 도중 만료돼 다시 가져오다 실패하면 › 토큰 오류로 위장하지 않고 공급자 장애(503)로 던진다
- `GoogleVerifierTest` Google이 서명한 유효한 ID token › email claim이 없으면 › email 없이 SocialPrincipal을 반환한다
- `GoogleVerifierTest` Google이 서명한 유효한 ID token › email_verified가 false이면 › 미검증 email은 버리고 SocialPrincipal을 반환한다
- `GoogleVerifierTest` Google이 서명한 유효한 ID token › nonce가 일치하면 › 검증된 subject와 email을 담은 SocialPrincipal을 반환한다
- `GoogleVerifierTest` 서명은 읽히지만 받아들일 수 없는 ID token › nonce를 전달하지 않으면 › InvalidJwtException을 던진다
- `GoogleVerifierTest` 형식이 깨진 ID token › 점( )이 없는 문자열이면 › 500이 아니라 InvalidJwtException(401)을 던진다
- `GoogleVerifierTest` 형식이 깨진 ID token › 헤더가 JSON이 아니면 › Google 장애(503)가 아니라 InvalidJwtException(401)을 던진다
- `KakaoJwkSourceTest` Kakao가 키를 교체했을 때 › 새 kid로 서명된 토큰이 오면 › 재조회해서 새 키를 찾는다
- `KakaoJwkSourceTest` 캐시에 없는 kid가 반복해서 오면 › 쿨다운 안에 여러 번 조회하면 › Kakao 재조회 횟수가 제한되고 null을 반환한다
- `KakaoJwkSourceTest` 키 셋을 한 번 받아 둔 뒤 TTL이 지났을 때 › Kakao JWKS 갱신이 실패하면 › 이전에 받은 키로 계속 검증한다
- `KakaoJwkSourceTest` 키 셋을 한 번 받아 둔 뒤 TTL이 지났을 때 › 장애가 허용 기간보다 길어지면 › 키 소스 오류로 실패한다
- `KakaoJwksIntegrationTest` key rotation fetches the new signing key
- `KakaoJwksIntegrationTest` unavailable initial JWKS is a provider error
- `KakaoJwksIntegrationTest` unknown kids cannot amplify JWKS calls and cached valid tokens still work
- `KakaoVerifierTest` verifyAndExtract 호출 시 (AccessToken) › Kakao가 429로 응답하면 › 공급자 장애(ExternalServiceException, 503)로 던진다
- `KakaoVerifierTest` verifyAndExtract 호출 시 (AccessToken) › Kakao가 500로 응답하면 › 공급자 장애(ExternalServiceException, 503)로 던진다
- `KakaoVerifierTest` verifyAndExtract 호출 시 (AccessToken) › Kakao에 연결하지 못하면 › 공급자 장애(ExternalServiceException, 503)로 던진다
- `KakaoVerifierTest` verifyAndExtract 호출 시 (IdToken) › Kakao JWK set을 가져오지 못하면 › 공급자 장애(ExternalServiceException, 503)로 던진다
- `KakaoVerifierTest` verifyAndExtract 호출 시 (IdToken) › email claim이 없으면(이메일 제공 미동의) › email 없이 SocialPrincipal을 반환한다
- `KakaoVerifierTest` verifyAndExtract 호출 시 (IdToken) › nonce를 전달하지 않으면 › InvalidJwtException을 던진다
- `KakaoVerifierTest` verifyAndExtract 호출 시 (IdToken) › 토큰 자체가 거절되면(BadJwtException) › 클라이언트 오류 그대로 전파한다
- `ChatAccessRevocationIntegrationTest` 방에 연결된 활성 멤버 › 멤버가 방에서 제거되면(강퇴·나가기) › 커밋 후 서버가 열린 세션을 닫는다
- `ChatAccessRevocationIntegrationTest` 방에 연결된 활성 멤버 › 연결된 방의 메시지·이벤트 destination을 구독하면 › 둘 다 허용되고 연결이 유지된다
- `ChatAccessRevocationIntegrationTest` 방에 연결된 활성 멤버 › 제거 트랜잭션이 롤백되면 › 세션은 닫히지 않는다
- `ChatBroadcastAfterCommitIntegrationTest` 채팅방 멤버의 메시지 전송 › 트랜잭션이 롤백되면 › 메시지도 방 이벤트도 전송되지 않는다
- `ChatBroadcastAfterCommitIntegrationTest` 채팅방 멤버의 메시지 전송 › 트랜잭션이 커밋되면 › 커밋 전에는 아무것도 전송되지 않고, 커밋 후 메시지 → 읽음 이벤트 순으로 전송된다
- `ChatControllerExceptionTest` STOMP 메시지 처리 중 유니크 제약 위반이 나면 › 같은 clientMessageId 재전송이 원본과 경합해 졌으면 › AT-5-1 에러 프레임 없이 무시한다
- `ChatParticipantEntryIntegrationTest` a BANNED member without a participant row › AT-001-5 enterRoom runs › it is refused and no row is written
- 외 524개(전체 목록: 브릭 폴더 `analysis/data/pit-summary.json`)

중복(동일 집합, 대표 아님):

- `PublicReadFailedTokenIntegrationTest` AT-001-2 대조: 비공개 GET에 실패한 토큰이 붙었을 때 › 만료 / 형식 오류 access로 내 프로필을 조회하면 › 401 EXPIRED_TOKEN / 401 INVALID_JWT 동작이 유지된다
- `JwtAuthFilterPublicReadTest` AT-001-1 공개 GET 요청에 실패하는 토큰이 붙었을 때 › /api/v1/ios/versions/check 에서 토큰이 만료되었으면 › AT-001-1 체인을 통과시키고 응답·인증 정보를 비워 둔다
- `JwtAuthFilterPublicReadTest` AT-001-1 공개 GET 요청에 실패하는 토큰이 붙었을 때 › /api/v1/notices 에서 refresh 토큰 등 access 토큰이 아니면 › AT-001-1 체인을 통과시키고 응답·인증 정보를 비워 둔다
- `JwtAuthFilterPublicReadTest` AT-001-1 공개 GET 요청에 실패하는 토큰이 붙었을 때 › /api/v1/notices 에서 토큰의 유저가 탈퇴했으면 › AT-001-1 체인을 통과시키고 응답·인증 정보를 비워 둔다
- `JwtAuthFilterPublicReadTest` AT-001-1 공개 GET 요청에 실패하는 토큰이 붙었을 때 › /api/v1/notices 에서 토큰이 만료되었으면 › AT-001-1 체인을 통과시키고 응답·인증 정보를 비워 둔다
- `JwtAuthFilterPublicReadTest` AT-001-1 비공개 GET 요청에 실패하는 토큰이 붙었을 때 › 토큰 형식이 잘못되었으면 › AT-001-1 체인 없이 401 INVALID_JWT를 반환한다
- `JwtAuthFilterPublicReadTest` AT-001-1 비공개 GET 요청에 실패하는 토큰이 붙었을 때 › 토큰이 만료되었으면 › AT-001-1 체인 없이 401 EXPIRED_TOKEN을 반환한다
- `JwtAuthFilterTest` 유효한 access token으로 요청이 들어올 때 › 계정 status가 PURGED이면 › 401이 아닌 403 USER_WITHDRAWN을 반환하고 체인을 통과시키지 않는다
- `AppleAuthClientTest` revoke 호출 시 › 애플이 거절하면 (예: client_secret 오류 400 invalid_client) › REJECTED 사유로 던진다
- `AppleInvalidClaimsDecoderTest` AT-004-1 valid signature but a required claim is missing › sub is blank › InvalidJwtException (not NPE) with a WARN naming only the claim
- `AppleInvalidClaimsDecoderTest` AT-004-1 valid signature but a required claim is missing › sub is missing › InvalidJwtException (not NPE) with a WARN naming only the claim
- `AppleInvalidClaimsLoginIntegrationTest` AT-004-2: Apple ID token (valid signature, sub blank) › POST /auth/login 으로 로그인하면 › 500이 아니라 401을 받는다
- `AppleInvalidClaimsLoginIntegrationTest` AT-004-2: Apple ID token (valid signature, sub missing) › POST /auth/login 으로 로그인하면 › 500이 아니라 401을 받는다
- `AppleJwksCacheTest` AppleJwtDecoder와 함께 쓸 때 › TTL이 지난 뒤 Apple 장애 중에 로그인하면 › 유효한 id_token은 그대로 검증된다
- `AppleVerifierTest` verifyAndExtract 호출 시 › 유효한 IdToken과 nonce가 일치하면 › SocialPrincipal을 반환한다
- `GoogleVerifierTest` 형식이 깨진 ID token › 서명 바이트 길이가 RSA 키와 맞지 않으면 › InvalidJwtException(401)을 던진다
- `ChatAccessRevocationIntegrationTest` 방에 연결된 활성 멤버 › MEMBER_LEFT 사유로 제거되면 › close code 1008, reason = MEMBER_LEFT으로 닫혀 앱이 강퇴와 나가기를 구분한다
- `ChatStompFrameGuardIntegrationTest` 강퇴된 방 주소를 아는 공격자가 자기 방에 정상 연결한 상태 › AT-003-2 다른 방 이벤트 목적지로 직접 SEND하면 › 공격자는 ERROR와 연결 종료, 이미 수신 중인 피해자는 그 프레임을 받지 않는다
- `ChatStompFrameGuardIntegrationTest` 방 A에 연결된 멤버가 방 B에도 속한 상태 › AT-005-3 CONNECT 뒤에 STOMP를 보내면 › ERROR(INVALID_INPUT_VALUE)와 연결 종료
- `ChatStompFrameGuardIntegrationTest` 방 A에 연결된 멤버가 방 B에도 속한 상태 › AT-005-3 STOMP 뒤에 CONNECT를 보내면 › ERROR(INVALID_INPUT_VALUE)와 연결 종료
- `SortParameterIntegrationTest` JPQL @Query 목록(GET /posts), 연관 엔티티의 없는 필드 로 정렬을 요청하면 › 목록을 조회할 때 › 500이 아니라 400 INVALID_INPUT_VALUE를 받는다
- `SortParameterIntegrationTest` 기본 정렬이나 있는 필드로 /posts?sort=createdAt,desc 를 조회하면 › 목록을 조회할 때 › 200을 받는다
- `AuthRateLimitFilterTest` 로그인 엔드포인트에 반복 요청이 들어올 때 › 허용 한도(5회)를 초과하면 › 6번째 요청부터 429를 반환하고 체인을 통과시키지 않는다
- `AuthRateLimitFilterTest` 부하 테스트 묶음 토큰 발급 엔드포인트에 반복 요청이 들어올 때 › 허용 한도(5회)를 초과하면 › 6번째 요청부터 429를 반환하고 체인을 통과시키지 않는다
- `ActuatorSecurityIntegrationTest` an unauthenticated request to the management port › it calls an exposed endpoint outside the allowlist › env is denied
- `ActuatorSecurityIntegrationTest` an unauthenticated request to the management port › it calls the health endpoint › it is allowed and hides component details
- `ActuatorSecurityIntegrationTest` an unauthenticated request to the management port › it calls the metrics endpoint › it is allowed
- `ActuatorSecurityIntegrationTest` an unauthenticated request to the management port › it calls the prometheus endpoint › it is allowed and returns scrape output
- `LoadtestSchemaGuardDockerTest` 정리 대상 표를 가리키는 외래키가 새로 생기면 › loadtest_probe room_id -> chat_room 이면 › plan과 cleanup이 그 외래키를 알리고 실패하며 아무것도 지우지 않는다
- `LoadtestSchemaGuardDockerTest` 정리 대상 표를 가리키는 외래키가 새로 생기면 › loadtest_probe user_id -> user 이면 › plan과 cleanup이 그 외래키를 알리고 실패하며 아무것도 지우지 않는다
- `LoadtestSchemaGuardDockerTest` 정리 대상 표를 가리키는 외래키가 새로 생기면 › notification party_id -> party 이면 › plan과 cleanup이 그 외래키를 알리고 실패하며 아무것도 지우지 않는다
- `NotificationDispatcherTest` 토큰이 여러 개인 유저의 item을 발송할 때 › 한 토큰은 성공하고 다른 토큰은 등록 해제(UNREGISTERED)됐으면 › item은 SENT로 처리하고 해제된 토큰만 비활성화한다
- `FcmNotificationSenderTest` 일시 장애(UNAVAILABLE)이면 › 재시도 가능한 실패로 분류한다
- `CreatePartyRequestValidationTest` itinStart가 허용 범위를 초과한 과거일 때 › itinStart가 분 기준으로 3분 전인 경우 › 검증 실패
- `PartyImageDownloadServiceTest` 원본 다운로드 › NONE이면 › null이고 OCI를 부르지 않는다
- `PartyPlanViewTest` 진행 중인 파티의 계획서 조회 › 파티가 없으면 › PartyNotFoundException
- `PartyPlanViewTest` 진행 중인 파티의 계획서 조회 › 파티원이 아니고 모집글이 비공개면 › PlanReadAccessDeniedException
- `UpdatePartyNameIntegrationTest` 여행이 이미 시작된 파티에서 › 이름이 최대 길이(20자)와 같으면 › 200이다
- `UpdatePartyNameTest` updatePartyName으로 파티 이름을 변경할 때 › 파티가 이미 종료(COMPLETED)되었으면 › HOST가 아니면 완료 여부보다 먼저 PartyUpdateAccessDeniedException(403)을 던진다
- `UserPartyLostUpdateIntegrationTest` AT-004-2 커서 저장소로 읽음 위치를 옮길 때 › 아직 값이 없으면 › 전달된 값으로 설정된다
- `PlaceSearchPathDockerTest` AT-002 후보가 size보다 많을 때 › 결과 수 = size, 모두 후보 자격, 중복 없음, 정확 일치 먼저 (경로 기준 9223372036854775807, 지역 null)
- `PlaceSearchPathDockerTest` AT-004 같은 검색어·지역 › 지역 11680 'PIZZA': 두 경로의 결과가 같고 기존 구문 검색과도 같다
- `PlaceSearchPathDockerTest` AT-004 같은 검색어·지역 › 지역 41110 '!표': 두 경로의 결과가 같고 기존 구문 검색과도 같다
- `PlaceSearchPathDockerTest` AT-004 같은 검색어·지역 › 지역 41110 '0%할': 두 경로의 결과가 같고 기존 구문 검색과도 같다
- `PlaceSearchPathDockerTest` AT-004 같은 검색어·지역 › 지역 41110 '50%': 두 경로의 결과가 같고 기존 구문 검색과도 같다
- `PlaceSearchPathDockerTest` AT-004 같은 검색어·지역 › 지역 41110 '카페': 두 경로의 결과가 같고 기존 구문 검색과도 같다
- `PlaceSearchPathDockerTest` AT-005 적재가 장소를 바꾼 뒤 › 이름 변경·신규·누락·재매칭이 검색에 반영된다 (경로 기준 9223372036854775807, 지역 null)
- `PlaceSearchQueryTest` 문자·숫자·밑줄이 아닌 문자 › 보조 평면 문자(이모지)도 구분자로 본다
- `TravelDestinationResolverTest` 관광공사 장소가 저장된 글을 수정할 때 › 지역만 바꾸면 새 지역 + 같은 id
- `TourPlaceSearchTest` 지역 필터가 있을 때 › 일반구도 자기 시·군·구 코드를 넘기고 결과는 그대로 다시 거른다
- `TourPlaceSearchTest` 한도 초과(QUOTA_EXCEEDED)를 받으면 › 자정이 한 시간보다 멀면 한 시간 뒤부터 다시 호출
- `MarkerInputValidationIntegrationTest` AT-001-2 valid boundary requests › 200 markers are created and replaced › creation succeeds and 200 markers are stored; replacement returns 200 with 200 markers
- `MarkerInputValidationIntegrationTest` AT-001-2 valid boundary requests › memo 500, place 100, lat ±90, lng ±180, dayNum 1, idx 0 and null memo are sent › create and replace both succeed and the boundary values are stored
- `MarkerServiceTest` replaceMarkers 호출 시 › plan이 존재하고 본인 소유이면 › 기존 마커를 삭제하고 새 마커를 저장한 뒤, 재조회 없이 저장한 목록을 그대로 반환한다
- `TermsContentUrlGeneratorImplTest` 업로드 PAR 발급 › 타입과 버전이 주어지면 › 스테이징 키로만 PAR을 발급하고 그 키를 돌려준다
- `LoadTestTokenServiceTest` 토큰 수명 설정이 다르면 › 묶음 발급하면 › 서명 수명과 만료 시각이 그 설정을 따른다
- `RefreshTokenRotationConcurrencyDockerTest` 세션 번호 없는 옛 토큰 A로 › refresh와 logout이 겹치면 › logout이 체인을 따라가 refresh가 만든 새 토큰까지 폐기하고 체인 연결은 유지된다
- `RefreshTokenRotationConcurrencyDockerTest` 유효한 refresh token A 하나로 › refresh를 동시에 두 번 요청하면 › 둘 다 성공하지만 살아있는 토큰은 하나만 남는다
- `SocialAccountServiceTest` 카카오만 연결된 유저가 › 아무에게도 연결되지 않은 구글 계정을 연결하면 › 새 계정을 추가하고 created=true를 돌려준다
- `SocialAuthConnectionIntegrationTest` GOOGLE 로그인 › 검증기 호출 중 트랜잭션도 커넥션도 없고 200으로 토큰을 발급한다
- `SocialAuthConnectionIntegrationTest` GOOGLE 소셜 연결 › 검증기 호출 중 트랜잭션도 커넥션도 없고 새 연결 201, 재시도 200
- `SocialAuthConnectionIntegrationTest` KAKAO 로그인 › 검증기 호출 중 트랜잭션도 커넥션도 없고 200으로 토큰을 발급한다
- `SocialAuthConnectionIntegrationTest` KAKAO 소셜 연결 › 검증기 호출 중 트랜잭션도 커넥션도 없고 새 연결 201, 재시도 200
- `UserAuthServiceTest` refreshToken 호출 시 › jti에 해당하는 DB 레코드가 없으면 › InvalidJwtException을 던진다
- `WithdrawnUserVisibilityIntegrationTest` 다른 유저의 공개 프로필을 조회할 때 › 대상이 탈퇴 요청 후 유예 기간 중(DELETED)이면 › basic-info와 advanced-info 모두 USER_NOT_FOUND 404로 숨긴다

### 5. 개별 테스트 품질

#### 5.1 소스셋별 변이 검출과 커버리지

| 소스셋 | 변이(잡음 포함) | 검출 | 생존 | 미실행 | 시간 초과 | 메모리 오류 | 실행 오류 | 검출률 | 보정 검출률 | 줄 커버리지 | 분기 커버리지 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| test | 2811 | 1623 | 908 | 278 | 0 | 2 | 0 | 57.7% | 57.7% | 47.9% | 48.8% |
| dockerTest | 3102 | 581 | 719 | 1791 | 9 | 1 | 1 | 18.7% | 18.7% | 56.9% | 31.8% |
| gatlingTest | 578 | 191 | 26 | 361 | 0 | 0 | 0 | 33.0% | 33.0% | 4.2% | 4.5% |

- 검출률 = 검출 / 그 소스셋이 만든 변이 전체(잡음 포함). 보정 검출률은 간헐 실패 테스트(`AppleInvalidClaimsLoginIntegrationTest`)만 잡은 변이를 생존으로 돌린 값이며, 그런 변이가 없어 원래 값과 같음
- dockerTest의 미실행이 많은 것은 dockerTest가 MySQL 고유 동작(락, 스키마, 쿼리 계획)만 골라 검사하기 때문임. 같은 운영 코드를 공유하는 두 소스셋을 합친 값이 5.2절
- gatlingTest는 부하 시나리오 도구 자체의 단위 테스트이고, 운영 코드 줄 커버리지가 낮은 것은 그 때문임

측정 오염 지표(대조군)와 시간 초과:

| 소스셋과 엔진 | 실행 | 변이 | 대조군 | 대조군 검출(잡음) | 시간 초과 | 패키지별 최대 시간 초과 비율 | 메모리 오류 | 재실행 |
|---|---|---|---|---|---|---|---|---|
| dockerTest descartes | 21 | 1080 | 0 | 0 | 3 | 2.2% | 0 | 0 |
| dockerTest descartes 단독 실행 | 21 | 1080 | 0 | 0 | 0 | 0.0% | 0 | 0 |
| dockerTest gregor | 21 | 3102 | 463 | 0 | 9 | 1.4% | 1 | 0 |
| dockerTest gregor 단독 실행 | 21 | 3102 | 463 | 0 | 0 | 0.0% | 0 | 0 |
| gatlingTest descartes | 1 | 381 | 0 | 0 | 0 | 0.0% | 0 | 0 |
| gatlingTest gregor | 1 | 578 | 0 | 0 | 0 | 0.0% | 0 | 0 |
| test descartes | 20 | 952 | 0 | 0 | 0 | 0.0% | 0 | 0 |
| test gregor | 20 | 2811 | 438 | 3 | 0 | 0.0% | 2 | 0 |

- 대조군 검출은 `test` gregor에서 대조군 438개 중 3개, dockerTest에서 0개. 이 3개는 측정 잡음으로 남아 있음
- 시간 초과는 패키지별 최대 gregor 1.4%, Descartes 2.2%로 모두 판정 기준 5% 안. 재실행 0회
- gatlingTest와 Descartes는 대조군을 두지 않았음: gatlingTest의 운영 코드에는 대조군 변이 대상이 없고, Descartes는 메서드 단위 변이라 같은 방식의 대조군을 만들 수 없음(6절 한계)

#### 5.2 패키지별 커버리지와 변이 검출(test와 dockerTest 합침)

| 패키지 | 변이 | 잡음(제외) | 검출 | 생존 | 미실행 | 시간 초과 등 | 엄격 검출률 | 검출률(시간 초과 등 포함) | 엄격 검출률(잡음 포함) | 줄 커버리지 | 분기 커버리지 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| (root) | 0 | 1 | 0 | 0 | 0 | 0 | - | - | 0.0% | - | - |
| auth | 246 | 47 | 189 | 39 | 17 | 1 | 76.8% | 77.2% | 64.8% | 93.0% | 84.6% |
| chat | 267 | 50 | 163 | 78 | 26 | 0 | 61.1% | 61.1% | 51.4% | 86.8% | 67.3% |
| cloud | 26 | 19 | 16 | 10 | 0 | 0 | 61.5% | 61.5% | 37.8% | 93.0% | 80.0% |
| common | 112 | 48 | 67 | 45 | 0 | 0 | 59.8% | 59.8% | 41.9% | 93.2% | 72.7% |
| config | 53 | 16 | 23 | 24 | 6 | 0 | 43.4% | 43.4% | 34.8% | 93.8% | 57.5% |
| image | 66 | 1 | 45 | 20 | 0 | 1 | 68.2% | 69.7% | 67.2% | 92.2% | 88.9% |
| loadtestdata | 266 | 25 | 161 | 94 | 7 | 4 | 60.5% | 62.0% | 55.3% | 92.0% | 79.5% |
| notice | 11 | 12 | 9 | 1 | 1 | 0 | 81.8% | 81.8% | 39.1% | 95.8% | 90.0% |
| notification | 154 | 25 | 100 | 40 | 14 | 0 | 64.9% | 64.9% | 55.9% | 94.2% | 78.2% |
| notificationcenter | 12 | 5 | 9 | 3 | 0 | 0 | 75.0% | 75.0% | 52.9% | 96.5% | 100.0% |
| party | 355 | 28 | 276 | 69 | 10 | 0 | 77.8% | 77.8% | 72.1% | 97.9% | 73.1% |
| partyapplication | 29 | 7 | 25 | 3 | 1 | 0 | 86.2% | 86.2% | 69.4% | 100.0% | 84.2% |
| place | 318 | 64 | 266 | 49 | 1 | 2 | 83.7% | 84.3% | 69.6% | 99.0% | 87.9% |
| plan | 81 | 11 | 55 | 17 | 9 | 0 | 67.9% | 67.9% | 59.8% | 98.1% | 74.3% |
| post | 164 | 26 | 108 | 35 | 20 | 1 | 65.8% | 66.5% | 56.8% | 96.3% | 73.5% |
| preference | 37 | 0 | 17 | 6 | 14 | 0 | 46.0% | 46.0% | 46.0% | 98.2% | 100.0% |
| terms | 61 | 16 | 48 | 13 | 0 | 0 | 78.7% | 78.7% | 62.3% | 94.6% | 87.0% |
| user | 304 | 48 | 234 | 51 | 19 | 0 | 77.0% | 77.0% | 66.5% | 96.2% | 76.8% |
| userparty | 16 | 2 | 12 | 4 | 0 | 0 | 75.0% | 75.0% | 66.7% | 95.1% | 100.0% |
| version | 60 | 13 | 44 | 2 | 14 | 0 | 73.3% | 73.3% | 60.3% | 86.5% | 82.8% |

- 엄격 검출률 = 검출 / (잡음 뺀 변이). 시간 초과, 메모리 오류, 실행 오류는 검출에 넣지 않음. PIT 기본 점수는 이들을 검출로 세므로 "시간 초과 등 포함" 칸이 PIT 보고서 숫자와 같은 기준
- 잡음 포함 칸은 Kotlin 컴파일러 생성 코드 변이까지 분모와 분자에 넣은 값(비교용)
- 커버리지 칸은 세 테스트 태스크를 한 번에 돌린 Kover 값(측정용 설정 없이 평소 설정)



#### 5.3 살아남은 변이: 엣지 케이스와 검증 누락

분류 규칙(도구, 변이 연산자 종류 기준): 덮인 줄에서 살아남은 조건 변이(`ConditionalsBoundaryMutator, NegateConditionalsMutator, RemoveConditionalMutator_EQUAL_ELSE, RemoveConditionalMutator_EQUAL_IF, RemoveConditionalMutator_ORDER_ELSE, RemoveConditionalMutator_ORDER_IF`) → 경계와 분기 누락 후보, 반환값과 void 호출 변이(`BooleanFalseReturnValsMutator, BooleanTrueReturnValsMutator, EmptyObjectReturnValsMutator, NullReturnValsMutator, PrimitiveReturnsMutator, VoidMethodCallMutator`) → 결과 검증 누락 후보, 산술 변이 → 계산 결과 검증 누락, 실행되지 않은 변이 → 미실행.

| 패키지 | 경계와 분기 누락 | 결과 검증 누락 | 계산 결과 검증 누락 | 기타 | 미실행 |
|---|---|---|---|---|---|
| auth | 21 | 6 | 12 | 0 | 17 |
| chat | 58 | 20 | 0 | 0 | 26 |
| cloud | 2 | 6 | 2 | 0 | 0 |
| common | 30 | 14 | 1 | 0 | 0 |
| config | 6 | 18 | 0 | 0 | 6 |
| image | 7 | 8 | 5 | 0 | 0 |
| loadtestdata | 27 | 38 | 29 | 0 | 7 |
| notice | 1 | 0 | 0 | 0 | 1 |
| notification | 20 | 18 | 2 | 0 | 14 |
| notificationcenter | 2 | 1 | 0 | 0 | 0 |
| party | 53 | 16 | 0 | 0 | 10 |
| partyapplication | 2 | 1 | 0 | 0 | 1 |
| place | 35 | 11 | 3 | 0 | 1 |
| plan | 6 | 11 | 0 | 0 | 9 |
| post | 29 | 5 | 1 | 0 | 20 |
| preference | 6 | 0 | 0 | 0 | 14 |
| terms | 7 | 6 | 0 | 0 | 0 |
| user | 34 | 17 | 0 | 0 | 19 |
| userparty | 1 | 3 | 0 | 0 | 0 |
| version | 0 | 2 | 0 | 0 | 14 |
| 합계 | 347 | 201 | 55 | 0 | 159 |

- 경계와 분기 누락 표본의 정밀도 40.0%: 실제로 검사되지 않는 입력은 subject 없는 구글 토큰, 두 토큰 모두 빈 로그인 요청, 장소 없는 파티의 생성 응답, 계획서 없는 모집글의 수정 응답, 본문 없는 가입 신청, 정확히 일치하는 지역 이름의 정렬 순서, 채팅 세션 정리(아래 목록). 나머지는 앞선 검사 때문에 도달할 수 없는 방어 코드(`transactionTemplate.execute` 의 null, 인증된 사용자의 없음)이거나 운영 알림 문구만 바뀌는 변이

경계와 분기 누락 표본 20개의 판정과 근거:

- `com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess$Companion#from:36:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. membershipId가 null이면 userId 검사와 무관하게 거부되어 변이와 원래 동작이 같음
- `com.dogGetDrunk.meetjyou.post.PostService#saveCompPreference:414:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 선호 조건이 비어도 저장할 것이 없어 결과가 같음(로그만 다름)
- `com.dogGetDrunk.meetjyou.party.PartyService#resolveApplication:243:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 인증된 현재 사용자라 사용자 없음은 사실상 도달 불가인 방어 코드
- `com.dogGetDrunk.meetjyou.user.SocialAccountService#link:44:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. transactionTemplate.execute가 null을 돌려주지 않는 방어 코드
- `com.dogGetDrunk.meetjyou.image.cleanup.OrphanImageSweepScheduler#alert:93:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 운영 알림의 예외 이름 칸만 바뀌고 응답과 상태는 같음
- `com.dogGetDrunk.meetjyou.auth.social.google.GoogleVerifier#verifyIdToken-Ra6h4Rk:79:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. subject가 없는 구글 id_token을 넣는 테스트가 없음
- `com.dogGetDrunk.meetjyou.user.dto.LoginRequest#isValidAuthentication:13:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. idToken과 accessToken이 둘 다 비어 있는 로그인 요청 테스트가 없음
- `com.dogGetDrunk.meetjyou.auth.jwt.JwtAuthFilter#doFilterInternal:51:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 이미 인증된 요청을 다시 인증해도 결과가 같음
- `com.dogGetDrunk.meetjyou.chat.connection.ChatSessionTracker#disconnectUser$lambda$2:44:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. 마지막 세션이 끊길 때 사용자 맵에서 지워지는지 검사하는 테스트가 없음
- `com.dogGetDrunk.meetjyou.party.dto.CreatePartyResponse$Companion#of:38:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. 장소 없이(직접 입력) 만든 파티의 생성 응답을 검사하는 테스트가 없음
- `com.dogGetDrunk.meetjyou.loadtestdata.SqlCatalog$Companion#read:29:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 부하 데이터 도구의 SQL 리소스 누락 방어 코드
- `com.dogGetDrunk.meetjyou.party.PartyService#approveJoinRequest:297:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 파티장 멤버십 검사 뒤라 파티 없음은 사실상 도달 불가
- `com.dogGetDrunk.meetjyou.chat.connection.ChatSessionTracker#disconnectUser$lambda$2:43:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. 세션이 비면 사용자 항목을 지우는지 검사하는 테스트가 없음
- `com.dogGetDrunk.meetjyou.place.RegionCatalog#search$lambda$6:60:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. 이름이 검색어와 정확히 같은 지역이 먼저 오는지 검사하는 테스트가 없음
- `com.dogGetDrunk.meetjyou.common.exception.GlobalExceptionHandler#handleExceptionInternal:311:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 운영 알림의 요약 문구만 바뀜
- `com.dogGetDrunk.meetjyou.user.SocialRegistrationService#inTransaction:94:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. transactionTemplate.execute가 null을 돌려주지 않는 방어 코드
- `com.dogGetDrunk.meetjyou.party.PartyController#requestJoinParty:138:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. 본문 없이 보낸 가입 신청 요청 테스트가 없음
- `com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService#requestPar:217:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. OCI SDK가 PAR 없이 성공을 돌려주는 경우에 대한 방어 코드
- `com.dogGetDrunk.meetjyou.post.dto.UpdatePostResponse$Companion#of:55:RemoveConditionalMutator_EQUAL_ELSE`: 검사되지 않는 입력이 실제로 있음. 계획서 없는 모집글의 수정 응답을 검사하는 테스트가 없음
- `com.dogGetDrunk.meetjyou.auth.social.kakao.KakaoVerifier#verifyAccessToken-D0iU4Hc:100:RemoveConditionalMutator_EQUAL_ELSE`: 동작이 같거나 도달할 수 없는 방어 코드. 카카오 사용자 정보가 빈 응답인 경우의 방어 코드

#### 5.4 가짜로 테스트된 메서드

| 소스셋 | 극단 변이 | 검출 | 생존 | 미실행 | 시간 초과 | 가짜로 테스트된 메서드 |
|---|---|---|---|---|---|---|
| test | 951 | 717 | 126 | 108 | 0 | 93 |
| dockerTest | 1079 | 342 | 147 | 587 | 3 | 107 |
| gatlingTest | 381 | 97 | 4 | 280 | 0 | 2 |
| test+dockerTest 합침 | 1079 | 877 | 123 | 78 | 1 | 88 |

- 판정 단위는 메서드: 그 메서드의 극단 변이가 하나 이상 실행되고 전부 살아남으면 가짜로 테스트된 메서드. `test` 와 `dockerTest` 는 합쳐서 판정(어느 쪽 테스트도 잡지 못해야 해당), `gatlingTest` 는 따로

- 가짜로 테스트된 메서드는 테스트가 실행은 하지만 결과를 확인하지 않는 메서드라, 이 측정에서 오판이 가장 적은 신호임(메서드 전체를 바꿔도 통과한다는 사실은 연산자 종류의 한계와 무관함). 다만 로그만 남기는 메서드나 결과가 외부 알림으로만 나가는 메서드도 여기에 들어가므로, 목록의 모든 항목이 결함 위험은 아님

test와 dockerTest를 합쳐 판정한 목록(패키지별):

- auth (1): `CustomUserPrincipal.getUsername`
- chat (13): `ChatReadService.updateLastReadPosition`, `ChatReadService.validateReadPermission`, `ChatReadService$getChatRooms$$inlined$compareByDescending$1.compare`, `ChatReadService$getChatRooms$$inlined$thenByDescending$1.compare`, `ChatSessionTracker.disconnectAllSessions$lambda$4`, `ChatSessionTracker.disconnectAllSessions$lambda$5`, `ChatStompInterceptor.validateMembership`, `ChatStompInterceptor$ChatPrincipal.getName`, `ChatWebSocketSessionRegistry$decorate$1.afterConnectionClosed`, `WebSocketEventListener.handleDisconnect`, `ChatRoomEventBroadcaster.broadcastMemberJoined`, `ChatRoomEventBroadcaster.broadcastPartyCompleted`, `ChatRoom.markNotNew`
- cloud (1): `OracleObjectStorageService.buildParName`
- common (5): `GlobalExceptionHandler.alert`, `GlobalExceptionHandler.handleAsyncRequestNotUsableException`, `GlobalExceptionHandler.handleClientAbortException`, `GlobalExceptionHandler.handleUnexpectedException$lambda$3`, `RequestLoggingFilter.shouldNotFilter`
- config (20): `ApiVersionConfig.configurePathMatch`, `ApiVersionConfig.configurePathMatch$lambda$0`, `DevBypassKillSwitch.guard`, `OpenInViewConfig.addInterceptors`, `ScheduleConfig.configureTasks`, `SecurityConfig.managementSecurityFilterChain$lambda$0`, `SecurityConfig.managementSecurityFilterChain$lambda$1`, `SecurityConfig.securityFilterChain$lambda$3`, `SecurityConfig.securityFilterChain$lambda$4`, `SecurityConfig.securityFilterChain$lambda$5`, `SecurityConfig.securityFilterChain$lambda$6`, `SecurityConfig.securityFilterChain$lambda$8`, `SecurityConfig.webSecurityCustomizer$lambda$2`, `SwaggerSecurityConfig.swaggerFilterChain$lambda$0`, `SwaggerSecurityConfig.swaggerFilterChain$lambda$1`, `WebSocketConfig.configureClientInboundChannel`, `WebSocketConfig.configureMessageBroker`, `WebSocketConfig.configureWebSocketTransport`, `WebSocketConfig.fixedExecutor`, `WebSocketConfig.registerStompEndpoints`
- image (2): `DeletedImageCleanupListener.namedThreads`, `DeletedImageCleanupListener.namedThreads$lambda$4`
- loadtestdata (4): `AccountWriter.insertMarkers`, `AccountWriter.insertPreferences`, `SchemaGuard$Companion.followed`, `Seeder.dataSize`
- notification (16): `NotificationDispatcher.reportDeadItems`, `NotificationDispatcher.scheduledDispatch`, `PushToken.setAppVersion`, `PushTokenService.toAppVersionPlatform`, `ChatMessageTemplate.makeBody`, `ChatMessageTemplate.makeTitle`, `PartyHostDelegatedTemplate.makeBody`, `PartyHostDelegatedTemplate.makeTitle`, `PartyJoinAcceptedTemplate.makeBody`, `PartyJoinAcceptedTemplate.makeTitle`, `PartyJoinRejectedTemplate.makeBody`, `PartyJoinRejectedTemplate.makeTitle`, `PartyJoinRequestTemplate.makeBody`, `PartyJoinRequestTemplate.makeTitle`, `PartyMemberJoinedTemplate.makeBody`, `PartyMemberJoinedTemplate.makeTitle`
- notificationcenter (1): `NotificationCenterService.markNoticesRead`
- party (7): `PartyService.broadcastPartyCompleted`, `PartyService.enterChatRoom`, `PartyService.getAllParties$lambda$4`, `PartyService.getAllParties$lambda$5`, `PartyService.getPartiesByPlanUuid$lambda$6`, `PartyService.getPartiesByPlanUuid$lambda$7`, `PartyService.removeFromChatRoom`
- place (4): `RegionCatalog.search$lambda$6`, `RegionCatalog.search$lambda$8`, `PlaceImportService.shutdown`, `TourPlaceSearch.elapsedMs`
- plan (6): `MarkerService.replaceMarkers$lambda$2`, `MarkerService.replaceMarkers$lambda$3`, `Plan.setItinFinish`, `Plan.setItinStart`, `Plan.setTitle`, `PlanPartyWindow.cut$lambda$2`
- post (2): `Post.setContent`, `PostService.setPostReadTransaction$meetjyou`
- terms (3): `TermsService.validateRequiredTermsAgreement$lambda$3`, `TermsService.validateRequiredTermsAgreement$lambda$6`, `TermsType.toObjectKey`
- user (3): `SocialAccountService$getMySocialAccounts$$inlined$sortedBy$1.compare`, `UserSessionRevoker.deleteAll`, `RegistrationRequestKt.normalizeOrNull`

gatlingTest:

- loadtest (2): `RequestSpec.of`, `RequestSpec.withExpected`

#### 5.5 테스트 냄새

| 냄새 | 검출 |
|---|---|
| 검증문 없음 | 2 |
| 빈 테스트 | 0 |
| 잠자는 테스트 | 15 |
| 조건문과 반복문 | 27 |
| 예외를 직접 잡아 판정 | 0 |
| 출력문 | 0 |
| 같은 검증 반복 | 27 |
| toString 비교 | 2 |
| 문자열 부분 일치로 부재 검사 | 16 |
| 실제 시계 사용 | 69 |
| 외부 파일과 환경 읽기(파일 단위) | 7 |

- 냄새별 정밀도는 4.2절 표의 아래쪽 행. 정밀도 50% 미만인 규칙은 "신뢰 낮음"이며 건수를 결론에 쓰지 않음

- 정밀도가 쓸 만한 규칙은 잠자는 테스트(100.0%), 검증문 없음(100.0%), 같은 검증 반복(50.0%)
- 잠자는 테스트 15개는 고정 시간 대기(`delay`, `Thread.sleep`)로 비동기 결과를 기다리거나 "오지 않음"을 확인함. CI 불안정 실패가 가장 많은 채팅 STOMP 테스트와 채팅 접근 회수 테스트가 이 방식을 씀
- 같은 검증 반복의 냄새 맞음 사례는 대부분 여러 시나리오를 한 테스트에 묶은 경우였음
- 실제 시계 사용, 조건문, 문자열 부재 검사, 외부 파일 읽기, toString 비교 규칙은 정밀도 50% 미만이라 건수를 결론에 쓰지 않음. 문자열 부재 검사는 PR #125와 #126 이후 키 집합을 파싱해 정확한 이름으로 비교하는 방식으로 바뀌어 있어 헛돌 위험이 남은 표본은 1개였음

#### 5.6 과거 실제 결함을 되살렸을 때

| 되살린 결함 | test 실패/전체 | dockerTest 실패/전체 |
|---|---|---|
| A1 계획서 요청의 `@JsonIgnore` 제거(JSON 키 새어 나감) | 0/1284 | 0/248 |
| A2 파티 요청의 `@JsonIgnore` 제거(시각 의존 해시) | 2/1284 (AssertTrueValidatorJsonIgnoreTest, IdempotencyKeyServiceTest) | 0/248 |
| B 멱등 키 `resource_uuid` 의 `@JdbcTypeCode(VARCHAR)` 제거 | 0/1284 | 0/248 |

- 되살린 방법: 결함을 고친 커밋의 반대 diff를 지금 코드에 적용(브릭 폴더 `analysis/data/past-defects/*.diff`, `git apply --check` 로 그대로 적용됨을 확인), 임시 워크트리에서 `test` 와 `dockerTest` 전체 실행
- A1(계획서 요청 `CreatePlanRequest.isItinFinishAfterItinStart` 의 `@JsonIgnore` 제거): 아무 테스트도 실패하지 않음. 같은 메서드의 변이 측정 결과는 `false` 반환 변이를 테스트 257개가 잡고 `true` 반환 변이는 생존. 메서드의 논리는 촘촘히 검사되지만 JSON 직렬화에서 빠지는지는 파티와 모집글 요청에만 검사가 있음
- A2(파티 요청 `CreatePartyRequest.isItinStartAfterNow` 의 `@JsonIgnore` 제거): `AssertTrueValidatorJsonIgnoreTest` 와 `IdempotencyKeyServiceTest` 의 회귀 테스트 2개가 잡음. 이 두 테스트는 변이 측정에서는 무검출이나 중복으로 분류됨(4.2절 무검출 표본의 `IdempotencyKeyServiceTest` 항목). 변이 측정이 가치를 0으로 본 테스트가 실제 결함을 잡은 사례
- B(멱등 키 `resource_uuid` 의 `@JdbcTypeCode(Types.VARCHAR)` 제거): 아무 테스트도 실패하지 않음. 멱등 키 테이블에 행을 쓰는 dockerTest가 하나도 없어(`src/dockerTest` 에 `IdempotencyKey` 참조 0건) 실제 MySQL 칼럼 타입(`CHAR(36)`)과의 불일치를 볼 기회가 없음. H2 테스트는 이 차이를 보지 못함. 변이 측정에서도 `IdempotencyKey` 생성자 변이는 test에서 생존, dockerTest에서 미실행
- 종합: 이 레포의 실제 결함 이력은 애너테이션과 스키마 매핑 쪽에 몰려 있고, 변이 측정은 이 종류를 원리상 보지 못함. 변이 점수가 높아도 이 종류의 결함을 막는다는 근거가 되지 않음

### 6. 측정의 한계

- 변이 연산자가 표현하는 결함만 잼: PIT 1.30 `DEFAULTS` 는 조건을 한 방향으로만 비틀고, Kotlin non-null 반환에는 null 반환 변이를 만들지 않으며, 상수, 애너테이션, SQL 문자열, JPA 매핑, 트랜잭션 경계, 설정 파일은 바꾸지 않음. 이 때문에 무검출과 중복 판정의 정밀도가 0.0%와 30.0%로 낮고, 과거 실제 결함 3개 모두 이 측정이 표현하지 못하는 종류였음
- 지표와 실제 버그 검출력의 상관: 변이 점수와 커버리지가 실제 버그 검출력을 얼마나 대변하는지는 상황에 따라 다르고, 코드에 이미 버그가 있을 수 있는 상황에서는 믿을 만한 지표가 아니라는 연구가 있음([arXiv 2607.22880](https://arxiv.org/abs/2607.22880)). 이 보고서의 과거 결함 재현(5.6절)도 같은 방향의 근거
- Kotlin 바이트코드 잡음과 필터: 무료 PIT는 Kotlin 컴파일러 생성 코드를 거르지 못해, 잡음 메서드 규칙으로 변이 464개를 점수에서 뺌. PIT의 `avoidCallsTo` 로 미리 빼지 않은 것은, 이 옵션이 해당 호출이 있는 줄 전체를 빼는데 Kotlin은 객체 비교도 같은 내부 호출로 컴파일해 조건문이 측정에서 사라지기 때문임
- 남은 대조군 잡음: `test` gregor에서 대조군 438개 중 3개가 검출됨(측정이 남긴 상태로 인한 거짓 검출 가능성). dockerTest는 0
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
- CI 이력은 최근 200회(2026-11-07~2026-12-14): 그 전의 실패와 로컬 실행 실패는 포함되지 않음. 불안정 판정은 실패 로그를 읽고 같은 코드가 다른 실행에서 통과했는지로 함
- 실무 비교의 출처 일부는 대기업 사례와 실무 블로그: 1인 개발 규모와 직접 비교되는 수치 기준이 아니라 방향의 기준으로 씀. 등급(실무 수준 이상, 실무 수준, 부분, 미흡)은 판정자 1명의 판단

### 7. 재실행 방법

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

### 8. 용어

- 변이(mutant): 운영 코드에 일부러 심은 작은 결함 하나(조건 뒤집기, 반환값 바꾸기, 호출 지우기 등)
- 검출(killed): 변이를 심은 상태에서 테스트가 실패함
- 생존(survived): 변이를 실행하는 테스트가 있는데 모두 통과함
- 미실행(no coverage): 변이가 든 코드를 실행하는 테스트가 없음
- 대조군: 동작을 바꾸지 않는 변이. 검출되면 측정 잡음
- leaf 테스트: 더 쪼갤 수 없는 테스트 케이스 하나
- 가짜로 테스트된 메서드(pseudo-tested): 테스트가 실행은 하지만 메서드 본문을 통째로 바꿔도 아무 테스트도 실패하지 않는 메서드
- 정밀도: 도구가 "해당"이라고 한 것 중 표본을 읽어 실제로 해당인 비율

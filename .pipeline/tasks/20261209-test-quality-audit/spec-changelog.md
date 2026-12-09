# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-10 | REQ-003, 용어 | 동일 집합 그룹 분리와 대표 규칙 | 비평 C-r1-01 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-001, 용어 | 테스트 식별자 정의와 식별 사전 확인 수용 기준 | 비평 C-r1-02 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-003, 용어 | 통합 행렬 기준과 소스셋별 병기, 분모 정의 | 비평 C-r1-03 수용 | claude-opus-5-5 |
| 2026-12-10 | 용어 | 측정 범위 밖 판정 규칙 상수화 | 비평 C-r1-04 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-001, REQ-004 | DEFAULTS 연산자 고정, 검증 누락 분류 수정 | 비평 C-r1-05 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-002 | Kover 소스셋 분리 실행 방식 | 비평 C-r1-06 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-001 | gatlingTest 대상 클래스 명시 | 비평 C-r1-07 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-006 | 파이프라인 정책 검사 단계 항목 추가 | 비평 C-r1-08 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-007 | md와 HTML 수치를 같은 데이터에서 생성, 대조 검사 | 비평 C-r1-09 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-001, REQ-002 | PIT 상태 점수 규칙과 실행 중단 기준 | 비평 C-r1-10 수용 | claude-opus-5-5 |
| 2026-12-10 | REQ-001 | 패키지별 순차 실행, 중단 기준 test 12시간(나머지 6시간), Descartes는 전체 행렬 없이 | 알림 패키지 실측: 변이 167개 29분(변이당 테스트 141회), 전체 test 소스셋 추정 6~7시간으로 6시간 기준을 넘을 수 있음. 사람이 감수한 "수 시간" 비용 안에서 중단 기준만 조정 | claude-opus-5-5 |
| 2026-12-10 | REQ-001 | PIT Gradle 플러그인의 JUnit launcher 자동 추가를 끄고(`addJUnitPlatformLauncher=false`), PostIdempotencyIntegrationTest를 PIT에서 제외 | 플러그인이 launcher 1.13.x를 테스트 클래스패스에 넣어 Spring Boot의 엔진 1.11.4와 섞이면서 일반 `test` 태스크까지 NoClassDefFoundError로 실패함(원본 빌드는 1.11.4로 일관, dependencyInsight 비교로 확인). 동시성 테스트 2개는 PIT 단일 JVM 커버리지 단계에서만 실패해 PIT가 시작을 거부, 보고서 발견 사항으로 기록 | claude-opus-5-5 |
| 2026-12-10 | REQ-004 | 경계와 분기 누락 분류에 `RemoveConditional`(EQUAL_ELSE, ORDER_ELSE) 추가 | 실측에서 PIT 1.30 `DEFAULTS` 는 `NegateConditionals` 대신 조건 제거 변이를 씀(일반 테스트 결과 2362개 중 `NegateConditionals` 0개, 조건 제거 1093개). 둘 다 "분기를 확인하는 테스트가 없음"을 뜻해 같은 분류로 둠 | claude-opus-5-5 |
| 2026-12-10 | REQ-001 | PIT 실행에 `--no-build-cache`, 끝까지 쓰인 보고서만 완료로 봄, place 패키지 재실행 | 레포 `org.gradle.caching=true` 로 pitest 태스크가 캐시 적중 시 예전 보고서를 실행 없이 복원(version 패키지 7초). PIT는 mutations.xml을 실행 중에 이어 씀. place 패키지 첫 실행은 다른 패키지 통합 테스트 61개가 변이 없이 실패해 PIT가 시작을 거부했고, 같은 설정 재실행에서는 통과해 재실행 결과를 씀(일시 실패 원인 미확인, 보고서 발견 사항) | claude-opus-5-5 |
| 2026-12-10 | REQ-002 | Kotlin 잡음 규칙은 유지, 실측 해당 0개 | 측정 설정(`avoidCallsTo kotlin.jvm.internal`)과 PIT 1.30에서 `componentN`, `copy`, `equals`, `hashCode`, `toString`, `Intrinsics` 변이가 하나도 생성되지 않음. 잡음 포함과 제외 점수가 같음을 보고서에 밝힘 | claude-opus-5-5 |
| 2026-12-10 | REQ-003 | 테스트 이름 정규화: 퍼센트 인코딩 해제, 중첩 구분자 ` › `, Kotest 상위 묶음 제거 | 행렬의 테스트 이름은 `/`, `:` 를 `%2F`, `%3A` 로 인코딩하고 Gradle은 풀어서 씀. 이름 안에 " / " 가 들어 있어 구분자를 바꿈. 실패한 상위 묶음이 테스트처럼 따로 나와 leaf 경로의 접두사인 키는 뺌. 정규화 뒤 일반 테스트 Gradle leaf 1283개와 행렬 합계 일치 | claude-opus-5-5 |
| 2026-12-10 | REQ-001, REQ-002 | `avoidCallsTo kotlin.jvm.internal` 제거, 일반 테스트 변이 측정 전체 재실행, dockerTest 측정 중단 후 재시작 | PIT의 avoidCallsTo는 해당 클래스를 호출하는 줄 전체를 변이에서 뺌. Kotlin은 객체 `==`/`!=` 를 `Intrinsics.areEqual` 로 컴파일하므로 조건 줄이 통째로 빠졌음(plan 패키지 변이 73개 → 92개, 계획 소유자 검사 조건 줄 변이 0개 → 1개 검출). 컴파일러가 넣은 null 검사 호출 제거 변이는 분석 단계 잡음 규칙으로 뺌. 폐기한 측정의 요약은 비교용으로 `analysis/data/pit-discarded-avoidcalls.json` | claude-opus-5-5 |

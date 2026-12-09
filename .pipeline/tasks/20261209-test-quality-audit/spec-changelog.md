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

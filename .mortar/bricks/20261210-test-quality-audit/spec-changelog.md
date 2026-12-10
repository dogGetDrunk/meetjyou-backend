# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-10 | REQ-001 | 자기 점검 예시 한 줄 포함 두 줄 변경, `.pipeline/tasks/` 예외 유지 명시 | C-r1-09, 사람 결정 "두 줄 허용" | claude-opus-5-5 |
| 2026-12-10 | REQ-002 | `ddl-auto=create` 를 `test` 소스 세트에만, Kover 힙은 `-Pkover` 일 때만 | C-r1-01, C-r1-05 | claude-opus-5-5 |
| 2026-12-10 | REQ-002 | 건너뜀 검사의 로그 형식을 실제 실행으로 고정, 대체 산출 방식 | C-r1-02 | claude-opus-5-5 |
| 2026-12-10 | REQ-002 | 식별 확인을 부분집합과 세 범주 분해로, 분모 출처를 Gradle 보고서로 | C-r1-03 | claude-opus-5-5 |
| 2026-12-10 | REQ-002 | 설정 불변 확인을 init-script 출력 diff로, 세 테스트 태스크 모두 | C-r1-06 | claude-opus-5-5 |
| 2026-12-10 | REQ-004 | 표본 시드 고정 추출과 판정 데이터 파일 | C-r1-07 | claude-opus-5-5 |
| 2026-12-10 | REQ-005 | Descartes 소스 세트 범위와 합산 규칙 | C-r1-08 | claude-opus-5-5 |
| 2026-12-10 | REQ-007 | 실행기를 PIT 기준 실행으로 명시, 보정 집합을 간헐 실패 테스트로, 보정값을 모든 점수에 | C-r1-04, C-r1-05 | claude-opus-5-5 |
| 2026-12-10 | REQ-008 | 변이 없는 결함의 비교 규칙, 임시 워크트리로 한정 | C-r1-10 | claude-opus-5-5 |
| 2026-12-10 | REQ-007 | 동등성 비교를 PIT 기준 실행(검사한 테스트 수, 건너뜀, 대상 패키지 줄 커버리지와 변이 결과)과 Kover 실행(`test` 전체 줄, 분기 커버리지)으로 나눔 | PIT Gradle 플러그인 1.19.0에 커버리지만 재는 dry run 옵션이 없어(확장 속성 목록 확인) PIT 기준 실행만으로는 전체 줄 커버리지를 낼 수 없음. C-r1-05의 "점수를 내는 실행기, 또는 둘 다"에 해당 | claude-opus-5-5 |
| 2026-12-10 | REQ-007 | 진단 실행을 `analysis/diag_runs.sh`, `analysis/diag-test-props.gradle`(그 실행에만 시스템 프로퍼티를 넣는 init-script), `analysis/diag_summary.py` 로 고정 | SC7 재실행 가능성. 빌드 설정을 진단 전용 속성으로 늘리지 않고 init-script로 한정 | claude-opus-5-5 |

# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-03 | REQ-001, REQ-002 | 파티 기록과 계획서 삭제를 `WithdrawnUserPurgeService` 의 private 헬퍼 대신 새 컴포넌트 `WithdrawnUserActivityPurger`(`@Transactional(propagation = MANDATORY)`)로 분리 | 레포지토리 3개를 서비스 생성자에 넣으면 8개로 detekt `LongParameterList` 기본 상한(7) 초과, baseline 추가 금지 | 태스크 세션 |
| 2026-12-03 | REQ-003 | 쿼리 수 비교를 Hibernate `queryExecutionCount` 대신 `prepareStatementCount` 로 | 일괄 삭제(`executeUpdate`)는 `queryExecutionCount` 에 안 잡혀 장소 삭제를 반복문으로 바꿔도 테스트가 통과함을 실제로 확인. `prepareStatementCount` 로 바꾼 뒤 같은 변형에서 실패 확인 | 태스크 세션 |

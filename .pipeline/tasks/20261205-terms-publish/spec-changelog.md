# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-05 | REQ-002 | OCI 412를 `IllegalStateException`(500)에서 `ExternalServiceException`(503)으로 | C-r1-04: SDK 재시도로 버그 없이 412 발생 | claude-opus-5-5 |
| 2026-12-05 | REQ-003 | barrier를 게시 작업 스레드 2개에만 armed, 시간 제한, 통과 확인 | C-r1-02 | claude-opus-5-5 |
| 2026-12-05 | REQ-003, REQ-005 | 이전 활성 조회는 상태만(시행일 필터 없음), 미래 시행일 ACTIVE 행 순차 게시 경계 케이스 | C-r1-03 | claude-opus-5-5 |
| 2026-12-05 | 설계 요약 | 롤백 시 게시 500 감수와 복구 DDL 기록 | C-r1-01, 사람 결정 | claude-opus-5-5 |
| 2026-12-05 | REQ-003 | 겹침 강제를 `@SpyBean` barrier에서 `SqlPausePoint`(작업 스레드별 첫 쓰기 직전 정지, 둘 다 도착 후 해제)로 | Spring Data 레포지토리 프록시 spy는 `callRealMethod` 불가(Mockito 오류). 보장은 같음: 두 트랜잭션 모두 읽은 뒤 쓰기, 다른 스레드와 순차 케이스는 정지 안 함 | claude-opus-5-5 |
| 2026-12-05 | REQ-002 | `getObjectContent` 의 404 외 OCI 오류를 원시 `BmcException`(500)에서 `ExternalServiceException`(503)으로, 기존 테스트 고침 | C-r1-04와 같은 분류: 게시 경로 OCI 장애는 503(프로젝트 규칙), 호출자는 약관 게시뿐 | claude-opus-5-5 |
| 2026-12-05 | REQ-005 | 테스트 프로필 `hikari.minimum-idle: 2` 추가 | merge queue CI 실패(dockerTest 19개 `SQLNonTransientConnectionException`, 로컬 재현): 운영 `minimum-idle: 50` 이 테스트 컨텍스트마다 커넥션 50개를 미리 열어, 풀 미제한 docker 컨텍스트 10개(이 태스크와 #331이 하나씩 추가) + 제한 7개 x5 = 535 > 공유 MySQL `max_connections` 500. 이 테스트만 풀 제한은 490으로 다음 테스트 추가 때 재발해 기각. 수정 후 dockerTest 203개 통과 | claude-opus-5-5 |

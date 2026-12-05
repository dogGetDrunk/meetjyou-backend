# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-05 | REQ-002 | OCI 412를 `IllegalStateException`(500)에서 `ExternalServiceException`(503)으로 | C-r1-04: SDK 재시도로 버그 없이 412 발생 | claude-opus-5-5 |
| 2026-12-05 | REQ-003 | barrier를 게시 작업 스레드 2개에만 armed, 시간 제한, 통과 확인 | C-r1-02 | claude-opus-5-5 |
| 2026-12-05 | REQ-003, REQ-005 | 이전 활성 조회는 상태만(시행일 필터 없음), 미래 시행일 ACTIVE 행 순차 게시 경계 케이스 | C-r1-03 | claude-opus-5-5 |
| 2026-12-05 | 설계 요약 | 롤백 시 게시 500 감수와 복구 DDL 기록 | C-r1-01, 사람 결정 | claude-opus-5-5 |

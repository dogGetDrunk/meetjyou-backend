# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-07 | REQ-001~007 | 최초 작성 | intent 승인 후 계획 | claude-opus-5-5 |
| 2026-12-07 | REQ-002 | 거부 코드 401로 확정 | 사람 결정(기존 거부 코드와 같게) | claude-opus-5-5 |
| 2026-12-07 | REQ-004, REQ-001 | 통합 테스트는 요청마다 다른 remoteAddr | C-r1-01 | claude-opus-5-5 |
| 2026-12-07 | REQ-006 | 전체 행 수 대신 lt- 이름 공간 행 수로 단언 | C-r1-02 | claude-opus-5-5 |
| 2026-12-07 | 마일스톤 | auth.md, user.md 갱신 추가 | C-r1-03 | claude-opus-5-5 |
| 2026-12-07 | REQ-001, REQ-003 | 소셜 행 없는 lt- 계정은 닉네임으로 찾아 소셜 행 복구 | C-r1-04 | claude-opus-5-5 |
| 2026-12-07 | 확정 인터페이스 | 묶음 조회를 LoadTestAccountRepository로, 계정 찾기와 생성을 LoadTestAccountProvisioner로 분리 | 게이트의 detekt TooManyFunctions(UserRepository 12, 서비스 14 > 11), baseline 추가 금지 | claude-opus-5-5 |

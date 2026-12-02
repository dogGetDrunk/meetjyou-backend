# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-02 | 전체 | spec 초안 작성 | 승인된 intent(A + N1, 사람 결정 6개) | Claude Opus 5.5 |
| 2026-12-02 | REQ-005 | Flyway 번호 규칙 하나로 정리, AT-008 dockerTest 추가와 로컬 dockerTest 실행 | C-r1-01, C-r1-02 | Claude Opus 5.5 |
| 2026-12-02 | REQ-001 | 겹치는 날 없음 결과(`null`) 명시, 기존 케이스로 확인 | C-r1-03 | Claude Opus 5.5 |
| 2026-12-02 | REQ-003 | 작성자 목록의 메모 유지를 수용 기준과 테스트에 추가 | C-r1-04 | Claude Opus 5.5 |
| 2026-12-02 | REQ-006, REQ-007 | 공지 단위 테스트를 `GetPartyNoticeTest`, `UpdatePartyNoticeTest` 두 파일로 나눔 | 파티 규칙 "유스케이스당 BehaviorSpec 하나" | Claude Opus 5.5 |
| 2026-12-02 | REQ-005 | 마이그레이션 파일명을 `V51__add_party_notice.sql` 로 확정 | 검증 1라운드 Follow-up: 규칙대로 머지 직전 `origin/main` 최신(`V50`) + 1. party-first-creation이 나중에 머지하면 그쪽이 다시 맞춤 | Claude Opus 5.5 |

# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-02 | 전체 | spec 초안 작성 (REQ-001~007, AT-001~005) | intent 승인 후 계획 | Claude Opus 5.5 |
| 2026-12-02 | REQ-004 | 통합 테스트의 두 거절이 다른 초에 찍히도록 대기 방식 명시, 재시도 조항의 테스트 연결 | C-r1-01, C-r1-05 | Claude Opus 5.5 |
| 2026-12-02 | REQ-003 | 통합 측정 대상을 잠금 JPQL 실행 1회와 `entityFetchCount` 동일로 좁힘 | C-r1-02 | Claude Opus 5.5 |
| 2026-12-02 | REQ-001 | 헬퍼를 private로 두는 근거(에픽 공유 인터페이스, 예상 변경 위치) 추가 | C-r1-04 | Claude Opus 5.5 |
| 2026-12-02 | REQ-006 | outbox `title`, `body` 칸이 관측 위치임을 명시 | C-r1-03 (기각-오판, 설명 보강) | Claude Opus 5.5 |
| 2026-12-02 | 마일스톤 | `./gradlew dockerTest` 직접 실행과 기록 추가 | C-r1-06 | Claude Opus 5.5 |
| 2026-12-02 | 확정 인터페이스 | `rejectionDedupKey` 에 `applicantUuid` 인자 추가 (코드에 맞춤) | V-r1-01 기각-감수, 사람 승인 "1번으로" | Claude Opus 5.5 |

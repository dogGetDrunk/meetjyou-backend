# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-04 | REQ-001 | `DeletePartyTest` 403 케이스, 탈퇴 통합 케이스 2개 추가 | C-r1-03 수용 | Claude Opus 5.5 |
| 2026-12-04 | REQ-002 | `awaitIdle` 테스트 훅, 케이스별 실행기 비우기, latch `finally` 해제 | C-r1-05 수용 | Claude Opus 5.5 |
| 2026-12-04 | REQ-004 | `findExistingUuids` 예외 케이스 추가 | C-r1-04 수용 | Claude Opus 5.5 |
| 2026-12-04 | REQ-002 | 탈퇴 케이스 기준을 "한 이벤트로"에서 "6건 삭제"로 바로잡음, 파티 삭제 API 케이스의 모집글을 자식 행 없이 저장 | 통합 테스트는 이벤트 개수를 볼 수 없음, H2 스키마에 MySQL의 cascade가 없어 자식 행이 있으면 FK 위반 | Claude Opus 5.5 |
| 2026-12-04 | REQ-004 | 존재 확인 쿼리를 `PartyRepository`, `PostRepository` 대신 정리 전용 `ImageOwnerRepository` 로 이동 | detekt `TooManyFunctions`(`PostRepository` 11개 한도). 억제 대신 정리 작업 전용 조회를 한곳에 두어 집합 저장소를 키우지 않음 | Claude Opus 5.5 |

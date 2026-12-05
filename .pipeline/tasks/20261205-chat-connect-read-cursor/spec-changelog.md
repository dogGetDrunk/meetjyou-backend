# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-05 | REQ-003 | AT-003-1을 미커밋 중 B 미반환과 `chat_room` 잠금 대기 확인으로 변경, 보내는 사람 분리 | C-r1-01 | claude-opus-5-5 |
| 2026-12-05 | REQ-001 | `enter` 트랜잭션 경계(각 호출 자기 트랜잭션)와 실패 시 참여 행 유지 명시, AT-001-2 단언 추가 | C-r1-02 | claude-opus-5-5 |
| 2026-12-05 | REQ-004 | intent의 "조건부 UPDATE 한 번"과 다른 점(잠금 읽기 + 일괄 UPDATE)과 이유 명시, 사람 승인 | C-r1-03 | claude-opus-5-5 |
| 2026-12-05 | REQ-003, REQ-004 | 작성 경로 전수 목록, `lastReadMessageId` setter private | C-r1-05 | claude-opus-5-5 |
| 2026-12-05 | REQ-004 | 빈 목록 0쿼리, 전진 없음 시 UPDATE 생략, 테스트 추가 | C-r1-06 | claude-opus-5-5 |
| 2026-12-05 | 마일스톤 | `.claude/rules/party.md` 커서 설명 갱신 추가, 사람 승인 | C-r1-07 | claude-opus-5-5 |
| 2026-12-05 | REQ-004 | 커서 저장소를 `UserPartyRepository` 메서드 대신 `chat/ChatReadCursorStore` 로 | 같은 날 등록된 `20261205-list-display-errors` 가 `UserPartyRepository.kt` 를 고침, 머지 충돌 회피. 커서 쓰기는 채팅 규칙이라 채팅 패키지가 소유 | claude-opus-5-5 |
| 2026-12-05 | REQ-004 | AT-004-2를 새 저장소 테스트 대신 기존 `UserPartyLostUpdateIntegrationTest` 에 합침, 같은 파일의 커서 lost-update 케이스 고침 | Test choice: 기존 테스트 합침 우선 | claude-opus-5-5 |
| 2026-12-05 | REQ-002 | AT-002-1 지연 수단을 ChatReadService spy에서 `@Primary` 트래커 하위 클래스로 | Mockito 매처가 Kotlin non-null 인자에 null 전달, 지연 효과는 동일(CONNECTED가 입장 처리를 기다리는지) | claude-opus-5-5 |
| 2026-12-05 | 확정 인터페이스 | sessionId 검사를 기존 거절 검사 뒤로 | 세션 id 없는 메시지로 기존 거절 케이스(토큰 없음 등)의 errorCode가 바뀌지 않게 | claude-opus-5-5 |

# Spec

## 요구사항

### REQ-001 참가자 등록 대기 헬퍼

- 요구사항: `ChatTestDataHelper.awaitParticipant(roomUuid, userUuid)` 추가. `chat_participant` 행이 보일 때까지 짧은 간격으로 확인하고, 제한 시간(5초) 안에 안 보이면 `error(...)` 로 실패
- 수용 기준:
  - 메서드 자체는 트랜잭션 밖(확인마다 레포지토리 호출이 각자 트랜잭션이라 MySQL REPEATABLE READ 스냅샷에 갇히지 않음)
  - 매직넘버는 companion 상수
- 수용 테스트 ID: AT-001 (REQ-002, REQ-003의 실험으로 함께 확인)
- 테스트: 헬퍼 단독 테스트 없음. 헬퍼의 효과는 아래 대상 테스트가 지연 실험에서 통과하는 것으로만 증명됨

### REQ-002 FrameGuard 연결 경로 대기

- 요구사항: `ChatStompFrameGuardIntegrationTest` 의 공용 `connected()` 가 CONNECTED 뒤 `awaitParticipant` 호출, command 인자를 받아 AT-005-2도 이 헬퍼를 씀
- 수용 기준: CONNECTED만 받고 끝나는 성공 연결 경로가 모두 등록 완료까지 대기. 거절 경로(AT-005-1, 중복 CONNECT의 두 번째 프레임)는 그대로
- 수용 테스트 ID: AT-002
- 테스트: 기존 `ChatStompFrameGuardIntegrationTest` 고침(AT-005-2 본문과 `connected()`). 지연 실험에서 수정 전 실패, 수정 후 통과

### REQ-003 AccessRevocation 연결 헬퍼 대기

- 요구사항: `ChatAccessRevocationIntegrationTest` 의 `connect()` 와 `connectRaw()` 가 CONNECTED 뒤 `awaitParticipant` 호출. `connect()` 는 STOMP 세션이 CONNECTED를 받은 뒤 반환되므로 반환 직후 호출
- 수용 기준: 클래스 안 모든 성공 연결이 등록 완료까지 대기
- `connectRaw` 는 같은 유저의 두 번째 연결이라 참가자 행이 이미 있어 행 확인만으로는 즉시 통과함. 연결 전 `ChatTestDataHelper.deleteParticipant(roomUuid, userUuid)` 로 그 행을 지워, 이 연결의 리스너 INSERT를 완료 신호로 씀(지우지 않으면 리스너가 `removeParticipant` 뒤에 행을 다시 넣어 정리와 경합)
- 수용 테스트 ID: AT-003
- 테스트: 기존 `ChatAccessRevocationIntegrationTest` 고침(연결 헬퍼 2개). 지연 실험에서 수정 전 실패, 수정 후 통과

### REQ-004 제외 전제 확인

- 요구사항: 같은 지연 실험에서 `ChatIntegrationTest` 통과 확인(intent 성공 기준 3)
- 수용 테스트 ID: AT-004
- 테스트: 기존 `ChatIntegrationTest` 그대로

## 지연 실험(커밋하지 않음)

- `WebSocketEventListener.handleConnect` 의 `enterRoom` 호출 앞 `Thread.sleep(300)`, `ChatTestDataHelper.cleanup()` 의 `chatParticipantRepository.deleteAll()` 바로 뒤 `Thread.sleep(500)`
- 수정 전: 두 대상 클래스 실행 → 실패 기대. 수정 후: 대상 두 클래스 + `ChatIntegrationTest` 통과 기대
- 실험 diff는 되돌린 뒤 gate(지연 없음) 실행

## 확정 인터페이스

### API 시그니처·DTO

- `fun awaitParticipant(roomUuid: UUID, userUuid: UUID)`, `fun deleteParticipant(roomUuid: UUID, userUuid: UUID)` (테스트 소스, `ChatTestDataHelper`)

### DB 스키마

- 없음

## 마일스톤

1. 수정 전 지연 실험(실패 재현)
2. REQ-001~003 구현
3. 수정 후 지연 실험, 실험 diff 되돌림
4. gate

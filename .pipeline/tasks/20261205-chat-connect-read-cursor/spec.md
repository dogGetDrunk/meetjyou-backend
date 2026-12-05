# Spec

Intent success criteria map: SC1 → REQ-001, SC2 → REQ-002, SC3 → REQ-003, SC4 → REQ-004, SC5 → REQ-005.

## 요구사항

### REQ-001 CONNECT 처리 실패는 ERROR 프레임과 연결 종료

- 요구사항: 접속 등록, 참여 기록(`ChatParticipantService.enterRoom`), 최신 메시지 읽음 처리(`ChatReadService.markLatestMessageAsRead`)를 `ChatStompInterceptor` 의 CONNECT 승인 경로(검증 통과, 세션 속성 설정 뒤)에서 수행. 새 컴포넌트 `ChatRoomEntry.enter(roomUuid, userUuid, sessionId)` 가 순서대로 수행: ① `ChatSessionTracker.connectUser` ② `enterRoom`(유니크 제약 `ChatParticipant.UNIQUE_USER_ROOM` 위반은 동시 연결이 이미 기록한 것으로 흡수, 그 외 위반은 전파) ③ `markLatestMessageAsRead`. ②나 ③이 던지면 ①을 되돌리고(`disconnectUser`) 원래 예외를 그대로 전파 → `ChatStompErrorHandler` 가 ERROR 프레임(도메인 예외는 그 errorCode, 그 외는 `INTERNAL_SERVER_ERROR`)을 보내고 연결 종료
- `WebSocketEventListener.handleConnect` 와 그 의존성(`ChatParticipantService`, `ChatReadService`) 제거. `handleDisconnect` 유지
- 트랜잭션 경계: `enter` 는 트랜잭션 없음, ②와 ③은 각자 자기 트랜잭션(기존과 동일). 한 트랜잭션으로 묶으면 ②의 유니크 위반이 트랜잭션을 rollback-only로 만들어 흡수가 불가능. ③이 실패해도 이미 커밋된 참여 행은 남김: "방에 들어온 적 있음" 기록일 뿐 접근 권한이 아니고, 강퇴와 탈퇴 경로가 지움 (C-r1-02)
- 접속 등록을 DB 처리보다 먼저 하는 이유(기존 순서 유지): 처리 도중 도착한 메시지가 이 사용자를 접속자로 보고 읽음 처리하게 해서, 연결 직후 메시지에 푸시가 가지 않게 함
- 수용 기준: 참여 기록 또는 읽음 처리가 던지면 클라이언트가 CONNECTED 없이 ERROR 프레임(errorCode)을 받고 연결이 닫히며, `ChatSessionTracker.isUserConnected` 가 false. 유니크 제약 경합은 연결을 유지
- 수용 테스트 ID: AT-001-1(단위, 흡수와 되돌리기), AT-001-2(통합, ERROR 프레임과 종료)
- 테스트:
  - AT-001-1 `ChatRoomEntryTest`(새 파일): `WebSocketEventListenerTest` 의 두 케이스(유니크 경합 흡수, 다른 제약 위반 시 되돌리고 전파)를 대상만 `ChatRoomEntry` 로 바꿔 옮김(합침: 검사 내용 동일) + 읽음 처리 실패 시 되돌리고 전파 케이스 추가. 리스너에서 연결 처리가 사라지므로 `WebSocketEventListenerTest` 는 삭제(검사가 옮겨짐 = 합침)
  - `ChatStompInterceptorConnectTest`(고침): 생성자에 `ChatRoomEntry` mock 추가, "연결 허용" 케이스에 `enter(roomUuid, userUuid, sessionId)` 호출 검증 추가, 새 케이스 "enter가 던지면 같은 예외 전파". 기존 거절 케이스들에는 `enter` 미호출 검증 추가(검증 실패 시 부수 효과 없음)
  - AT-001-2 `ChatConnectEntryIntegrationTest`(새 파일): 실제 STOMP 연결 경로에서 ERROR 프레임과 연결 종료를 기존 테스트로는 증명할 수 없음(기존 ERROR 테스트는 인터셉터 검증 거절만 다룸). `@SpyBean ChatReadService` 로 `markLatestMessageAsRead` 가 `ChatRoomAccessDeniedException` 을 던지게 하고, `RawStompClient` 로 연결 → ERROR 프레임의 `message` 헤더 = `CHATROOM_ACCESS_DENIED`, CONNECTED 미수신, 세션 닫힘, tracker 미등록, 참여 행은 존재(②는 커밋됨). 수정 전 코드에서는 CONNECTED를 받으므로 red

### REQ-002 CONNECTED는 연결 처리 완료 뒤

- 요구사항: REQ-001 이동의 결과. 인터셉터 `preSend` 는 브로커가 CONNECTED를 보내기 전에 끝나므로, CONNECTED 수신 시점에 처리가 끝나 있음
- 수용 기준: CONNECTED 수신 직후(대기 없이) 참여 행이 있고, 연결 사용자의 `lastReadMessageId` 가 방의 최신 메시지 id이고, tracker에 등록됨
- 수용 테스트 ID: AT-002-1
- 테스트: `ChatConnectEntryIntegrationTest`(AT-001-2와 같은 새 파일, 같은 이유). 테스트 설정의 `@Primary` `ChatSessionTracker` 하위 클래스가 접속 등록을 300ms 늦춤(Mockito 매처는 Kotlin non-null UUID 인자에 null을 넘겨 쓰지 않음). CONNECTED 수신 즉시 세 조건 확인. 수정 전 코드(CONNECTED 뒤 이벤트에서 처리)는 늦춤 때문에 확정적으로 red. 기존 테스트의 `awaitParticipant` 는 그대로 둠(intent 제외 범위)

### REQ-003 같은 방 메시지 저장 직렬화

- 요구사항: `ChatService.handleChatMessage` 의 첫 읽기를 `chatRoomRepository.findByUuid` 에서 `chatRoomRepository.lockByUuid`(`SELECT ... FOR UPDATE`, PESSIMISTIC_WRITE)로 교체. 트랜잭션의 첫 채팅방 읽기이므로 locked refresh 불필요(KDoc에 명시). 같은 방 보내기는 앞 트랜잭션 커밋 뒤에 INSERT(= id 할당)
- 작성 경로 전수: `chat_message` INSERT는 `ChatService.kt:77` 하나뿐(2026-12-05 base 기준, C-r1-05)
- 수용 기준(MySQL): 보내기 A가 커밋 전이면 같은 방 보내기 B는 채팅방 행 잠금을 기다림(`performance_schema.data_lock_waits` 의 대기 대상 OBJECT_NAME = `chat_room`). A가 커밋하기 전까지 B는 반환하지 않고 B의 메시지 행은 다른 연결에서 보이지 않음. A 커밋 뒤 B가 완료. 다른 방 보내기 C는 A 커밋 전에 끝남
- 수용 테스트 ID: AT-003-1
- 테스트: `ChatMessageOrderDockerTest`(새 파일): 커밋 순서와 잠금 대기는 MySQL에서만 의미가 있고(H2는 READ COMMITTED, 잠금 대기 관측 불가), 기존 dockerTest에 보내기 동시성 테스트가 없음. A는 `TransactionTemplate` 안에서 `handleChatMessage` 후 래치로 커밋 보류, B와 C는 별도 스레드. A와 B의 보내는 사람을 다르게 하고 tracker 접속자를 두지 않아, 채팅방 행 말고는 B가 기다릴 이유가 없게 고정(C-r1-01). 수정 전에는 B가 기다리지 않고 A보다 먼저 커밋(= 늦게 커밋되는 작은 id A가 생김)하므로 red

### REQ-004 읽음 커서 단조 갱신과 정확한 이벤트

- 요구사항: 커서 쓰기 4경로(연결 시 `markLatestMessageAsRead`, `getMessages` 최신 페이지, `markAsRead`, 보내기 시 `markLatestMessageAsReadForUsers`)를 하나의 private 헬퍼로 통일. 헬퍼는 대상 멤버십 id 목록에 대해 ① 잠금 읽기 1회: `ChatReadCursorStore.lockCursors(ids)` = `select id, last_read_message_id ... where id in (:ids) for update`(스칼라 결과라 영속성 컨텍스트의 이전 값에 영향받지 않음) ② 새 id보다 작거나 null인 행만 골라 ③ 일괄 UPDATE 1회: `ChatReadCursorStore.advance(ids, messageId)` = `update ... set last_read_message_id = :messageId where id in :ids and (last_read_message_id is null or last_read_message_id < :messageId)` ④ ②에서 고른 행마다 잠금 읽기 값을 previous로 `broadcastChatReadUpdated` 발행. 대상 수와 무관하게 쿼리 2회(N+1 없음)
- intent와 다른 점(C-r1-03, 사람 승인): intent는 "조건부 UPDATE 한 번"이라 적었으나, MySQL 다중 행 UPDATE는 어느 행이 바뀌었는지와 이전 값을 돌려주지 않아 성공 기준 4(바뀐 행만, 정확한 이전 값으로 이벤트)를 만족할 수 없음. 행마다 UPDATE는 N+1 금지 위반. 그래서 잠금 읽기 1회 + 조건부 일괄 UPDATE 1회. 잠금 읽기는 이 행들이 원래 커밋 시 UPDATE에서 잡히던 잠금을 앞당긴 것이고, 조회 경로(`getMessages`, `markAsRead`)는 자기 멤버십 한 행만 잠가 다른 잠금과 순서가 엇갈리지 않음. intent의 "읽기 경로 잠금 없음"(채팅방 행 잠금)은 그대로
- 경계: 대상 id 목록이 비면 쿼리 0회로 반환(접속자 없는 방 보내기). 잠금 읽기에서 전진할 행이 없으면 UPDATE 생략, 이벤트 0 (C-r1-06)
- 작성 경로 전수: `last_read_message_id` 쓰기는 지금 `UserParty.kt:84`(`updateLastReadMessageId`) 하나(C-r1-05). 이 메서드를 삭제하고 `lastReadMessageId` setter를 private로 막아, 쓰는 곳은 위 일괄 UPDATE 하나만 남김
- 일괄 UPDATE는 영속성 컨텍스트를 거치지 않음: 같은 트랜잭션의 관리 중 `UserParty` 는 이전 커서 값을 들고 있지만 `@DynamicUpdate` 라 그 칼럼을 쓰지 않음. `clearAutomatically` 는 쓰지 않음(같은 트랜잭션의 다른 관리 엔티티를 분리하므로). 헬퍼 뒤에 관리 엔티티의 커서를 읽는 호출자는 없음(C-r1-04 근거), 헬퍼 KDoc에 명시
- 수용 기준: 두 커서 쓰기가 겹쳐 큰 값(11)이 먼저 커밋되고 작은 값(10)이 나중에 오면 저장값은 11, 나중 쓰기는 읽음 이벤트를 발행하지 않음. 커서가 바뀌는 쓰기는 정확히 바뀐 행만, 잠금 아래에서 읽은 이전 값으로 이벤트 발행
- 수용 테스트 ID: AT-004-1(MySQL 동시성), AT-004-2(단조 규칙), AT-004-3(쿼리 수)
- 테스트:
  - AT-004-1 `ReadCursorMonotonicDockerTest`(새 파일): 잠금 대기와 커밋 순서 역전은 MySQL에서만 재현되고 기존 테스트에 없음. T1이 `markLatestMessageAsReadForUsers(..., 11)` 후 커밋 보류, T2가 같은 사용자에 10 → T2 대기 관측(`performance_schema.data_lock_waits`, 대상 `user_party`) → T1 커밋 → 저장값 11, T2의 이벤트 0건(`ChatRoomEventBroadcaster` 발행 이벤트를 테스트 리스너로 수집). 수정 전에는 T2의 flush가 10을 덮어써 red
  - AT-004-2: `UserPartyTest` 의 커서 3케이스(null→설정, 큰 값→갱신, 작거나 같은 값→무시)를 `UserPartyLostUpdateIntegrationTest` 로 옮김(합침: 검사 동일, 대상이 엔티티 메서드에서 `ChatReadCursorStore.advance` 로, H2 실DB). 같은 파일의 "잠금 없이 읽어 둔 멤버십 + 커서 쓰기" 케이스는 커서를 저장소로 쓰고 다른 칸 하나를 바꿔, 오래된 관리 엔티티가 상태와 커서를 되돌리지 않음을 확인(고침, `@DynamicUpdate` 유지 근거). `ChatUnreadAggregationIntegrationTest` 의 데이터 준비 4줄(`updateLastReadMessageId`)은 같은 의미의 저장소 호출로 바꿈(고침, 검사 변화 없음)
  - AT-004-3 `ChatReadServiceQueryOptimizationTest`(고침): 기존 "파티 uuid 1회, 멤버십 일괄 로드" 검증 유지 + 잠금 읽기 1회와 UPDATE 1회만 호출되는지, 바뀐 행만 이벤트 발행되는지로 mock 기대값 갱신. 케이스 추가: 대상 빈 목록 → 저장소 호출 0회, 전진할 행 없음 → 잠금 읽기 1회와 UPDATE 0회, 이벤트 0

### REQ-005 기존 채팅 동작 유지

- 요구사항: 연결 거절 규칙, 강퇴와 탈퇴 시 연결 종료, 보내기와 푸시 수신자, 안 읽은 수 집계 변화 없음
- 수용 테스트 ID: AT-005-1
- 테스트: 기존 테스트 그대로 — `ChatIntegrationTest`, `ChatAccessRevocationIntegrationTest`, `ChatStompFrameGuardIntegrationTest`, `ChatPushRecipientIntegrationTest`, `ChatBroadcastAfterCommitIntegrationTest`, `ChatUnreadAggregationIntegrationTest`, `ChatServiceTest`, `ChatPushOutboxDockerTest`. `ChatServiceTest` 는 `findByUuid` mock을 `lockByUuid` 로 바꾸는 수준만 고침. `./gradlew build`(detekt, Konsist) + `dockerTest` 통과

## 확정 인터페이스

### API 시그니처·DTO

- 외부 API, STOMP 프레임 형식, 읽음 이벤트 페이로드 변경 없음. 바뀌는 것은 시점뿐: CONNECTED가 처리 완료 뒤, 처리 실패는 ERROR 프레임
- 내부:
  - `ChatRoomEntry.enter(roomUuid: UUID, userUuid: UUID, sessionId: String)` (`chat/connection/`)
  - `ChatRoomRepository.lockByUuid(uuid: UUID): ChatRoom?`
  - `ChatReadCursorStore.lockCursors(membershipIds: Collection<Long>): Map<Long, Long?>`(멤버십 id → 커서, 행이 없으면 키 없음), `ChatReadCursorStore.advance(membershipIds: Collection<Long>, messageId: Long): Int` (`chat/`, EntityManager 기반 `@Repository`)
- `ChatStompInterceptor` 는 CONNECT의 `accessor.sessionId` 가 없으면 `InvalidInputException`(Spring이 항상 채우므로 방어용). 검사 위치는 기존 거절 검사(토큰, 탈퇴, 방, 멤버십) 뒤라 기존 거절의 errorCode는 그대로

### DB 스키마

- 변경 없음

## 마일스톤

1. 커서 저장소 메서드와 `ChatReadService` 헬퍼 통일, `UserParty.updateLastReadMessageId` 제거 (REQ-004)
2. `ChatRoomRepository.lockByUuid` 와 보내기 잠금 (REQ-003)
3. `ChatRoomEntry` 와 인터셉터 이동, 리스너 정리 (REQ-001, REQ-002)
4. 테스트 전부, `.claude/rules/chat.md`(CONNECTED 의미, 보내기 방 잠금, 커서 단조 갱신, 보내기와 파티 삭제의 잠금 순서 교착은 기존 409 처리 대상) 갱신, `.claude/rules/party.md` 의 무잠금 쓰기 목록에서 "chat read cursor" 제거와 `@DynamicUpdate` 유지 이유 추가(C-r1-07, 사람 승인)

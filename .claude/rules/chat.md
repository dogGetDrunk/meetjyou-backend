---
description: Chat module rules — loaded only when working in chat/ package
paths:
  - "**/chat/**"
  - "**/config/WebSocketConfig.kt"
  - "**/config/ScheduleConfig.kt"
---

# Chat Module

STOMP over WebSocket (`/ws-chat`, pub `/pub/**`, sub `/sub/**`). Key classes:
- `ChatRoom` / `ChatMessage` / `ChatParticipant` — core domain (`room/`, `message/`, `participant/`)
- `ChatService` — message handling; `ChatReadService` — read/unread state
- `connection/` — `ChatStompInterceptor` (with `ChatConnectHandler`, `ChatSubscriptionHandler`), `ChatSessionLimits`, `ChatSessionTracker` (presence), `WebSocketEventListener`, `ChatWebSocketSessionRegistry` (open sessions, for server-side close)
- `event/ChatRoomEventBroadcaster` — room events to subscribers

**Channel threads:** the inbound and outbound STOMP channels run on their own executor beans (`WebSocketConfig.chatInboundChannelExecutor` 8 threads, `chatOutboundChannelExecutor` 4). Boot puts the app's only `AsyncTaskExecutor` bean (otherwise the one named `applicationTaskExecutor`) on both channels, and that overrides `registration.taskExecutor()`, so adding, removing or renaming an executor bean anywhere can silently move chat onto other threads. That once put chat on the two `@Scheduled` threads, which made STOMP the first API to fail under load (task 20261207-loadtest-round-3). `ChatChannelExecutorIntegrationTest` pins the wiring. The `preSend` interceptor still runs on the Tomcat thread; only `@MessageMapping` handlers and frame delivery use these pools

**Notifications:** publish `NotificationEvent` (see `.claude/rules/notification.md`). Do NOT call push senders directly.

**WebSocket sends:** never call `SimpMessagingTemplate` from business code. Publish `ChatMessageBroadcastEvent` / go through `ChatRoomEventBroadcaster`; `ChatBroadcastListener` sends after commit (`fallbackExecution = true` covers callers without a transaction). Sending mid-transaction exposes uncommitted or rolled-back rows to clients (#151).

**Access lifetime (#221):** a connection is authorized once on CONNECT, so access loss must close it — nothing filters outbound frames
- One connection = one room (`roomUuid` CONNECT header, stored as a session attribute). SUBSCRIBE is an allowlist: `/sub/chat/room/{connected room}` (+ `/events`) and `/user/queue/errors` only. The simple broker treats a subscription as an Ant pattern, so a looser rule lets a wildcard receive every room
- Kick / leave → `ChatParticipantService.removeParticipant` publishes `ChatAccessRevokedEvent`; withdrawal → `UserSessionRevoker.revokeAll` publishes `UserSessionsRevokedEvent`. `ChatSessionRevocationListener` closes the matching sessions after commit — close code 1008, reason `MEMBER_BANNED` / `MEMBER_LEFT` / `COMPANION_DELETED` (`ChatAccessRevocationReason`; the last when the host deletes the post and the room with it) or `USER_WITHDRAWN`; the reconnect is rejected on CONNECT
- The removed member never receives the room's MEMBER_BANNED / MEMBER_LEFT event (its session closes first, and sending the event first would still race the async outbound channel) — the close reason is its only signal. A new removal path needs its own reason value
- A new way to lose room access must publish one of these events
- One CONNECT per connection: a second CONNECT (or its STOMP 1.2 alias `STOMP`, checked the same way) on a bound session is rejected, since rebinding the room would let a kicked connection survive (#295). Spring refuses it first (see Entry rules), but forgets the connection once it did, so `ChatConnectHandler.rejectIfAlreadyConnected` has to stay for the frame that follows
- SEND only to `/pub/**` (`ChatStompInterceptor.APP_DESTINATION_PREFIX`, shared with `WebSocketConfig`). The simple broker also accepts client SENDs to `/sub`, `/queue`, `/user` and delivers them to subscribers unchecked, skipping `ChatService` (#294)
- `SimpUserRegistry` stays empty (the interceptor sets the user on a copied accessor), so name-based `/user/{uuid}/...` routing reaches nobody — per-session replies (`@SendToUser(broadcast = false)`) work. Fixing the registration opens that path, still closed by the SEND rule
- SEND rechecks membership and `User.isActive()` per message — covers the gap between commit and close
- Accepted race: a CONNECT validated just before the removal commits can set its attributes after the close scan and stay open until it reconnects (#221 PR)

**Entry rules** (`ChatStompInterceptor.preSend`, an allowlist — a new command has to be listed there):
- Heartbeats and DISCONNECT always pass (the server sends its own DISCONNECT through the same channel). CONNECT / STOMP run the connect check. SUBSCRIBE, UNSUBSCRIBE, SEND, ACK, NACK need a connected session (`UNAUTHENTICATED`). Everything else is `CHAT_COMMAND_NOT_ALLOWED`: the simple broker forwards a client's MESSAGE frame to subscribers
- Limits are per connection (`app.websocket.*`, defaults in `WebSocketProperties`), counted in session attributes (`ChatSessionLimits`). Over the SEND rate: the frame is dropped and `RATE_LIMIT_EXCEEDED` goes to the sender's error queue (`ChatErrorQueueSender`), connection kept. Over the live subscription count, or a SUBSCRIBE without an `id`: ERROR and close
- A user with several connections gets the rate on each. Rejected: capping connections per user, since a dead one stays open for a while and would lock out a reconnect
- A socket that hasn't passed CONNECT within `connect-timeout` is closed (1008 `CONNECT_TIMEOUT`, `ChatWebSocketSessionRegistry`) on the broker's scheduler, not the `@Scheduled` one
- Spring's own `StompSubProtocolHandler` (seen in 6.2.19, not in 6.2.1) stops some frames before the interceptor: a second CONNECT, and anything sent before the first one, heartbeats and DISCONNECT included. `ChatStompErrorHandler` gives them the answer the rules above give, asking `ChatStompInterceptor.refusalWithoutLogin`, so a new command still needs listing only in the interceptor. It tells such a frame by the missing session id (Spring sets it right after its check) and the `IllegalStateException`, never by the exception text; any other failure stays `INTERNAL_SERVER_ERROR`

**Connect entry:** presence, participant row and read cursor run on CONNECT (`ChatRoomEntry`, called last in `ChatConnectHandler`'s CONNECT check), never in a `SessionConnectEvent` listener. Spring publishes that event after the CONNECT went through and only logs a listener's exception, so a failure there left an open, untracked connection (push while in the room, cursor stuck). A failure here becomes an ERROR frame and the connection closes; presence is undone, a committed participant row stays (each step has its own transaction so a lost unique race can be absorbed)

**Round trips per request:** CONNECT and SEND were the first APIs past the 1s p95 in the production load baseline (each request went to the DB a dozen times in a row). `ChatStompQueryCountIntegrationTest` pins their statement counts
- CONNECT resolves room, post and membership once (`ChatRoomRepository.findAccess` → `ChatRoomAccess`) and the entry steps reuse it; the read step rechecks the membership on the row it locks for the cursor (`ChatReadCursorStore.lockMembership`)
- SEND reads the party's JOINED memberships once under the room lock; the permission check, the response's unread count (taken before any cursor moves), the read cursors and the push receivers all come from those rows. Don't add a lookup per member or per step

**Message order and read cursor:** the cursor (`companion_member.last_read_message_id`) counts every id at or below it as seen
- `ChatService.handleChatMessage` takes the room row lock first (`ChatRoomRepository.lockByUuid`), so a room's sends commit in id order. Without it a smaller id committing after a larger one was read never counts as unread. A new path that inserts `chat_message` must take the same lock
- Only `ChatReadCursorStore` writes the cursor: locked read of the rows (`FOR UPDATE`, scalar values), then one guarded bulk UPDATE for the rows that move; read events go only for those rows, with the value read under the lock. Two queries whatever the number of readers. A plain load-compare-flush let the smaller of two overlapping writes land last
- The bulk UPDATE leaves a managed `CompanionMember` with its old cursor; `@DynamicUpdate` keeps it from being flushed back, and no caller reads the field after the write in the same transaction
- Send takes room → membership rows; party exit and deletion lock membership rows, then delete the room (`CompanionExitService` → `CompanionBulkDeleter`), so a send overlapping a party's deletion can deadlock. Rare, handled like the party rules' accepted deadlocks (409 `CONCURRENT_REQUEST_CONFLICT`)

**Errors to the client:** throw domain exceptions (`BusinessException`), never `IllegalArgumentException` — the app branches on `errorCode`
- CONNECT / SUBSCRIBE rejected in `ChatStompInterceptor` (checks in `ChatConnectHandler` and `ChatSubscriptionHandler`) → `ChatStompErrorHandler` sends an ERROR frame (`message` header = errorCode, body = `ErrorResponse` JSON) and the connection closes. JWT exceptions pass through unchanged: `EXPIRED_TOKEN` means refresh and reconnect
- A body that can't be read is `INVALID_INPUT_VALUE`. Only the body's two exceptions are handled, not their parent `MethodArgumentResolutionException`
- A failed SEND (`@MessageMapping`) keeps the connection: `ChatController`'s `@MessageExceptionHandler` replies to the sender only on `/user/queue/errors` (needs `/queue` on the simple broker)

**Testing:** `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `WebSocketStompClient` — see `ChatIntegrationTest`.
- CONNECTED means the room entry is done: `ChatRoomEntry` (presence, `chat_participant` row, read cursor) runs inside `ChatConnectHandler`'s CONNECT check, before the broker answers. Older tests still call `ChatTestDataHelper.awaitParticipant` after connecting; it returns at once now and is harmless

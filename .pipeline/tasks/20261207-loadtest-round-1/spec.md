# Spec

Scope recap (intent): cut the DB round trips of the two chat paths that broke first in the production baseline, STOMP CONNECT and STOMP SEND, without changing their behavior or the chat module rules (`.claude/rules/chat.md`); record the baseline (G2) in `result.md`. Statement counts below are from reading the code; M1 measures them on the unchanged code and the measured values replace these in `spec-changelog.md`.

## Current round trips (code reading)

CONNECT, member re-entering a room it already entered, one new message since its cursor (13):
1. interceptor `validateActiveUser`: user by uuid
2. interceptor: `findPartyUuidByRoomUuid`
3. interceptor `validateMembership`: membership by party uuid + user uuid
4-6. `ChatParticipantService.enterRoom` (own tx): party uuid, membership, participant exists (first entry adds room, user, insert: +3)
7-13. `ChatReadService.markLatestMessageAsRead` (own tx): party uuid, membership, latest message (fetch-joins sender and room), `updateLastReadPosition` party uuid, membership, `lockCursors` (FOR UPDATE), `advance` (UPDATE, only when the cursor moves)

SEND, sender JOINED, no `clientMessageId`, k offline receivers (12 + receivers' outbox writes), all inside one tx after the room row lock:
1. `lockByUuid` (FOR UPDATE) 2. party uuid 3. sender user 4. party by uuid 5. sender membership 6. insert message 7. unread count 8. party uuid (`markLatestMessageAsReadForUsers`) 9. memberships of connected users + sender 10. `lockCursors` 11. `advance` 12. JOINED members with user (push receivers); then per offline receiver the AFTER_COMMIT notification handler's statements

## 요구사항

### REQ-001 CONNECT resolves the room access once and reuses it

- 요구사항:
  - One query resolves, for (room uuid, user uuid), whether the room exists, its room id (= party id, `@MapsId`), its party uuid and the user's membership id and status: `ChatRoom` left-joined to the user's `UserParty` of that party. Room missing → `ChatRoomNotFoundException(roomUuid)`; membership missing or not JOINED → `ChatRoomAccessDeniedException(roomUuid)` — the same exceptions and order as today (user check first, then room, then membership)
  - The interceptor passes the resolved access (room uuid, room id, party uuid, membership id, user uuid, user id; the user id from the user it already loads) to `ChatRoomEntry.enter`; the entry steps do not look the party up again
  - `ChatParticipantService.enterRoom`: participant-exists check first; when the row exists, return without further queries (no write happens, and the read step below still re-checks the membership). Only before an insert does it re-check the membership (one query) and it inserts with entity references (`getReferenceById`) for room and user instead of loading them. The other caller (`PartyService` approval) keeps a `(roomUuid, userUuid)` entry point with the same effect
  - The read step on entry (own tx, as today): one query for the room's latest message id (`max(id)`, no entity fetch); one locked scalar read of the user's membership row returning cursor and member status (`ChatReadCursorStore`, extended); status not JOINED or row gone → `ChatRoomAccessDeniedException(userUuid)` as today; no latest message → return; cursor behind → `advance` + read event, as today
  - Each entry step keeps its own transaction (participant unique race absorbed by `ChatRoomEntry`)
  - Party completion: no CONNECT step checks it today, so a JOINED member of a COMPLETED party still connects (unchanged; C-r1-03)
- 수용 기준:
  - Re-entry with one new message: ≤ 7 statements (target 6: user, access, participant exists, latest id, locked cursor read, advance), ≥ 40% below the measured baseline
  - First entry: participant row inserted as today, statements ≤ 8
  - JOINED member of a COMPLETED party: CONNECT accepted, as today
  - Rejections unchanged: withdrawn user → `UserWithdrawnException`; unknown room → `ChatRoomNotFoundException`; non-member, banned, left → `ChatRoomAccessDeniedException`; JWT errors unchanged; a failed entry step still yields an ERROR frame and removes presence
- 수용 테스트 ID: AT-001
- 테스트:
  - New `ChatStompQueryCountIntegrationTest` (CONNECT cases): calls `ChatStompInterceptor.preSend` with a built CONNECT frame (real JWT from `JwtProvider`) and counts statements of the test thread with a `StatementInspector`, the pattern of `ChatUnreadAggregationIntegrationTest`'s `UnreadSqlInspector`. New because no existing test counts CONNECT statements; it asserts the exact count so a reintroduced lookup turns it red, and it is run red on the unchanged code first
  - Counting check (C-r1-04): M1 lists the SQL each counted path captured; every expected statement (Hibernate queries, `ChatReadCursorStore` native lock and bulk UPDATE, AFTER_COMMIT outbox writes) must appear, else the counter moves to the JDBC level
  - New `ChatParticipantEntryIntegrationTest` (C-r1-06): `ChatParticipantService.enterRoom(roomUuid, userUuid)` — the approval's entry point — first call inserts the participant row, a repeat is a no-op, a non-member is rejected. New because `ApproveJoinRequestTest` mocks the service and no integration test asserts the row
  - CONNECT of a JOINED member of a COMPLETED party is accepted: case in `ChatStompQueryCountIntegrationTest`'s CONNECT group (C-r1-03)
  - Behavior: `ChatConnectEntryIntegrationTest` (changed: its stub targets the read-step method, whose signature changes), `ChatStompInterceptorConnectTest` and `ChatRoomEntryTest` (changed: mocks follow the new repository calls; same rejection cases and assertions), `ChatIntegrationTest`, `ChatAccessRevocationIntegrationTest`, `ChatStompFrameGuardIntegrationTest` as they are

### REQ-002 SEND loads the party's JOINED memberships once

- 요구사항:
  - After the room lock (kept first, rule: room → membership rows), one query loads the JOINED memberships of the room's party (`party.id = room.id`, `@MapsId`) with user and party fetched. It serves: the permission check (sender in the list and party not COMPLETED, else `ChatRoomAccessDeniedException(senderUuid)` as today), the response's unread count, the read-cursor update for connected users + sender, and the push receivers
  - Sender user lookup and its `isActive` check stay where they are (before the permission check); duplicate `clientMessageId` check unchanged
  - Unread count computed from the loaded rows: JOINED, not the sender, cursor null or below the saved message id — the predicate of `countUnreadByPartyUuidAndMessageId`, read in the same transaction before any cursor write. The count query is removed only if no other caller uses it
  - Read cursors: `ChatReadService` takes the already resolved membership ids (connected users + sender, filtered from the loaded rows) and the party uuid, then `lockCursors` + `advance` + read events exactly as today. Managed `UserParty` rows keep their stale cursor after the bulk UPDATE; nothing reads it afterwards (unread count is computed before)
  - Push receivers: loaded rows minus sender minus users connected to the room — same set as `findAllWithUserByPartyUuidAndMemberStatus(JOINED)` filtered today
- 수용 기준:
  - Zero offline receivers, no `clientMessageId`: ≤ 8 statements (target 6: room lock, user, memberships, insert, locked cursor read, advance), ≥ 30% below the measured baseline; statements after the room lock also fall
  - Each extra offline receiver adds no more statements than it does today (measured delta +4)
  - Behavior unchanged: broadcast payload and unread count, read events (who, previous and current cursor), push receivers, rejections (unknown room, withdrawn sender, non-member, completed party), duplicate resend no-op
- 수용 테스트 ID: AT-002
- 테스트:
  - `ChatStompQueryCountIntegrationTest` (SEND cases): calls `ChatService.handleChatMessage` directly. Fixtures (C-r1-05), identical in M1 and after: sender + one member connected to the room (presence via `ChatSessionTracker`), plus zero or one offline JOINED member; no `clientMessageId`. Exact counts, run red first. New for the same reason as AT-001
  - New SEND unread-count behavior case (C-r1-02) in the same test class, asserting the broadcast `unreadCount` and read events: members with null cursor and cursor below the new id count, the sender does not, LEFT and BANNED members with old cursors do not; connected readers count (the count is taken before their cursor moves, as today). Run on the unchanged code first to record today's value. New because no existing test asserts the SEND broadcast unread count
  - Behavior: `ChatServiceTest` (changed: mocks follow the new repository calls, same cases), `ChatPushRecipientIntegrationTest`, `ChatBroadcastAfterCommitIntegrationTest`, `ChatIntegrationTest`, `ChatUnreadAggregation*`, `ChatReadServiceQueryOptimizationTest` (changed only if it stubs the changed read method)

### REQ-003 Baseline record (G2) and stop-rule judgment

- 요구사항: `result.md` holds the v2 baseline: per repetition limit stage, flows/s, rps, first-FAIL APIs, limit-stage p95 margin, per-stage DB steal and resources, PAR count, server and tool commits; median 8.86 flows/s (stage 2.5), spread 45.8%, first-collapsing APIs (STOMP CONNECT 4/5, STOMP SEND echo 4/5, POST join-requests 3/5), cleanup (synthetic rows 0, real rows unchanged), accepted residue, v1 results as reference, stop-rule judgment with the human decisions; G2 "two data scales" marked not met
- 수용 기준: every G2 item present with its source; nothing claimed beyond what was measured
- 수용 테스트 ID: AT-003
- 테스트: document review in self-review and verification (no code test)

## 확정 인터페이스

### API 시그니처·DTO

- No HTTP or STOMP contract change: frames, headers, error codes, payloads unchanged
- New internal types and methods (names may be adjusted in M2, recorded in the changelog):
  - `ChatRoomRepository`: access projection query for (roomUuid, userUuid) → room exists, party uuid, membership id, member status
  - `ChatRoomAccess` value (room uuid, room id, party uuid, membership id, user uuid, user id) passed interceptor → `ChatRoomEntry.enter` → entry steps
  - `ChatMessageRepository`: latest message id of a room (`max(id)`)
  - `ChatReadCursorStore`: locked read returning cursor and member status for one membership (same `FOR UPDATE`, id order, scalar columns)
  - `UserPartyRepository`: JOINED memberships of a party by party id with user and party fetched
  - `ChatReadService`: entry read method taking `ChatRoomAccess`; SEND read method taking party uuid and the membership-id → user-uuid map

### DB 스키마

- None (no migration)

## 마일스톤

1. M1: add `ChatStompQueryCountIntegrationTest` and `ChatParticipantEntryIntegrationTest` on the unchanged code; the behavior cases pass there; list the captured SQL per path (C-r1-04); record the measured counts (CONNECT re-entry, first entry; SEND 0 and 1 offline receiver; statements after the room lock) in the changelog; tests set to the target counts fail
2. M2: CONNECT path (REQ-001), adjust its unit tests; count tests for CONNECT pass
3. M3: SEND path (REQ-002), adjust its unit tests; count tests for SEND pass
4. M4: full gate; `result.md` with the baseline (REQ-003)

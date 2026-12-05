### C-r1-01 AT-003-1 can pass on the old code: the id check proves nothing, and the wait it observes may not be on the room row

- **Defect:** The acceptance criterion and the red claim do not separate the old behavior from the new one.
  - REQ-003 asserts "A 커밋 뒤 B의 메시지 id > A의 메시지 id". In the test, A calls `handleChatMessage` (and so INSERTs) before it holds its commit. A therefore always gets the smaller id, with or without the lock. The intent's bug is not about which id is larger. It is that B commits its larger id before A commits.
  - The red claim says "수정 전에는 B가 기다리지 않고 id를 먼저 받아 커밋" ("before the fix, B doesn't wait, takes its id first and commits"). Part of that is wrong: B does not get its id first.
  - The other half of the check, "B waits (`data_lock_waits` shows a wait)", is not tied to the chat room row. On the old code B can still block on a `user_party` row. That happens if the send advances the sender's own cursor and A and B share a sender, or if any connected user is cursor-updated by both sends. In that case "B waits" and "B is not committed before A" both hold before the fix too, and the test is green on the old code.
- **Impact:** SC3 ("같은 방의 다른 보내기는 잠금을 기다렸다가 더 큰 id로 저장됨", a same-room send waits on the lock and is saved with a larger id) may have no test that actually fails without the fix.
- **Suggested fix:**
  - Replace the id-order assertion with "B's message row is not committed/visible, and B's thread has not returned, while A is uncommitted".
  - Assert that the observed `data_lock_waits` entry is on the `chat_room` table (`OBJECT_NAME`), not just any wait.
  - Pin the fixture so nothing else can make B wait: different senders for A and B, and no tracker-connected users.
  - AT-004-1's "T2 대기 관측" (T2 wait observed) should also name `performance_schema.data_lock_waits` as its detection method, as CLAUDE.md requires.

### C-r1-02 `ChatRoomEntry.enter` has no stated transaction boundary, and both choices break something the spec asserts

- **Defect:** REQ-001 lists steps ① to ③ and the rollback of ①. It never says whether `enter` (or the interceptor path) runs in one transaction or whether each call commits on its own.
  - **One transaction:** the `UNIQUE_USER_ROOM` violation from `enterRoom` marks the transaction rollback-only and leaves the Hibernate session unusable. "흡수" (absorb the violation and keep the connection, the REQ-001 acceptance criterion "유니크 제약 경합은 연결을 유지") then cannot work, because ③ and the commit fail.
  - **Separate transactions:** when ③ throws, ② stays committed, and only the tracker is rolled back. The intent names "연결 검사 직후 강퇴" (kicked right after the connect check) as a failure cause. In that case a `chat_participant` row is left behind for a user who was just removed. No requirement or test says whether that row is acceptable.
- **Impact:** The implementer has to pick a transaction design the spec leaves open. One of the two choices silently breaks an acceptance criterion.
- **Suggested fix (main designer's decision):**
  - State the boundary explicitly. Most likely: `enter` is non-transactional and each service call has its own transaction.
  - Say what happens to the participant row when ③ fails.
  - Add the matching assertion to AT-001-2 (participant row present or absent after the ERROR frame).

### C-r1-03 The cursor-write mechanism differs from the approved intent, and the difference is not recorded

- **Defect:**
  - The intent's "커서 역행" section approves "조건부 UPDATE 한 번으로 바꿈" (replace it with a single conditional UPDATE).
  - REQ-004 instead uses a `SELECT ... FOR UPDATE` (`lockReadCursors`) plus the conditional UPDATE. It also uses the locked values to decide which events to publish.
  - The change is probably necessary: one multi-row UPDATE cannot report which rows changed or their previous values. But it changes the approved approach. It also adds a `FOR UPDATE` row lock on the message-fetch path (`getMessages`) and the read API (`markAsRead`), and the intent's option-A text says "읽기 경로 잠금 없음" (no locks on read paths).
  - `spec-changelog.md` is empty, and the spec does not mention the difference.
- **Impact:** An approved option gets redefined without the human seeing it. `decisions.md` requires asking before changing an existing premise.
- **Suggested fix:**
  - State the difference from the intent in the spec, with the reason: per-row previous values are needed for events.
  - Record it in `spec-changelog.md`.
  - Get human confirmation before implementing.

### C-r1-04 After the bulk UPDATE, the managed `UserParty` still holds the old cursor, and the spec only covers writes

- **Defect:**
  - REQ-004 line 37 argues the old in-memory value is harmless because `@DynamicUpdate` will not write the column back. That covers writes only.
  - It says nothing about anything in the same transaction or response that reads `userParty.lastReadMessageId` after the helper runs. Examples: a `getMessages` or `markAsRead` response field, an unread count derived from the entity, or a later comparison.
  - Any such read now returns the old value, where the old entity-update code returned the new one.
- **Impact:** A cursor that was advanced correctly in the DB could be reported to the client as the old value. No test would catch it.
- **Suggested fix:**
  - Either state, with grounds, that no caller of the four paths reads the field after the helper, or update the managed entity's field after the UPDATE without dirtying it, or refresh it.
  - Add an assertion on the response value in an existing `getMessages` or `markAsRead` test.

### C-r1-05 The completeness claims SC3 and SC4 depend on are not backed by a list of all writers

- **Defect:**
  - SC3 / intent: "같은 방 메시지는 id 순서대로 커밋" (messages in the same room commit in id order). REQ-003 adds the room lock only to `ChatService.handleChatMessage`. If any other path INSERTs into `chat_message` for a room without that lock, the cursor-gap problem stays for those rows. Examples: system or room-event messages on enter, leave or kick, or party events.
  - REQ-004: "`last_read_message_id` 를 쓰는 곳은 위 일괄 UPDATE 하나" (the bulk UPDATE is the only writer). This is asserted without listing the other `UserParty` writers. If membership creation, approve or re-join sets an initial cursor through the entity, that writer stays unlocked.
- **Impact:** Either guarantee can fail through a path the spec never looked at.
- **Suggested fix:**
  - List every `chat_message` INSERT path and every `last_read_message_id` writer, with `path:line`.
  - Either confirm each list has exactly the one entry, or add the missing paths to REQ-003 / REQ-004.

### C-r1-06 The cursor helper's edge cases are unspecified and untested

- **Defect:** REQ-004 does not say what the helper does when:
  - the target id list is empty, which is likely on every send to a room with no connected users (`where id in ()` with an empty list);
  - the locked read finds no row to advance.
- AT-004-3 expects exactly "잠금 읽기 1회와 UPDATE 1회" (one locked read and one UPDATE). That conflicts with skipping queries in either case, and neither case has a test.
- **Impact:** A possible SQL error or a pointless lock query on the hot send path. The query-count test would then be pinning undefined behavior.
- **Suggested fix:**
  - Specify early return for an empty list (0 queries).
  - Specify skipping the UPDATE when ② selects nothing (1 query, 0 events).
  - Add both as cases in AT-004-3 or AT-004-2.

### C-r1-07 `.claude/rules/party.md` will be stale about the read cursor

- **Defect:**
  - `party.md` lists "chat read cursor" among the unlocked `@DynamicUpdate` entity write paths on `UserParty`. After REQ-004 the cursor is written only by a locked bulk UPDATE, and `updateLastReadMessageId` is deleted.
  - REQ-004 also now depends on `@DynamicUpdate` to keep a stale managed cursor from being written back. That is a new reason the annotation must stay.
  - Milestone 4 updates only `chat.md`.
- **Impact:** Future agents loading `party.md` get a wrong description of how the cursor is written, and no warning that removing `@DynamicUpdate` would bring back the rollback bug.
- **Suggested fix (main designer's decision):** The intent's scope names only `chat.md`. Either add the `party.md` line update, or record that leaving it out is deliberate.

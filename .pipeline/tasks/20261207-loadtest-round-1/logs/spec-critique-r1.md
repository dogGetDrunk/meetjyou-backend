### C-r1-01 `ChatRoomAccess` has no room id or user id, so the first-entry insert via `getReferenceById` cannot be built from it

- **Defect:** REQ-001 says the participant insert uses "entity references (`getReferenceById`) for room and user instead of loading them". `getReferenceById` needs primary keys. The access value the spec fixes carries only uuids: "`ChatRoomAccess` value (room uuid, party uuid, membership id, user uuid)" (spec.md, 확정 인터페이스). The access projection is also defined as returning only "room exists, party uuid, membership id, member status".
- **Impact:** Built as written, the implementer must either add two lookups by uuid (room and user) or change the fixed interface without saying so. With two extra lookups, first entry counts user, access, participant exists, membership re-check, room, user, insert, latest id, locked read and advance. That is 10 statements, which breaks the "First entry: … statements ≤ 8" acceptance criterion.
- **Fix:** Add the room id (equal to the party id under `@MapsId`) to the access projection. Add the user id, which the interceptor's `validateActiveUser` already loads, to `ChatRoomAccess`. Alternatively, state which lookups the insert performs and restate the first-entry bound.

### C-r1-02 The in-memory SEND unread count replaces a SQL count, and no test pins its equivalence classes

- **Defect:** REQ-002 replaces `countUnreadByPartyUuidAndMessageId` with a predicate over the loaded rows: "JOINED, not the sender, cursor null or below the saved message id". The behavior criterion only says "broadcast payload and unread count … unchanged". The named tests cover other things:
  - `ChatUnreadAggregation*` covers the room-list unread aggregation.
  - `ChatPushRecipientIntegrationTest` covers push recipients.
  - `ChatServiceTest` is changed to follow the new repository calls, so it would mock whatever the new code does.
- **Impact:** None of these is identified as asserting the broadcast `unreadCount` across the cases the predicate must reproduce: null cursor, cursor below the new id, sender excluded, and a LEFT or BANNED member with an old cursor excluded. A wrong predicate, such as counting the sender, treating null as read, or reading cursors after the advance, could pass the gate. That breaks intent success criterion 4 ("안 읽은 수 … 바뀌지 않음").
- **Fix:** Name an existing integration test that asserts the SEND broadcast unread count over these partitions. If none exists, add one and run it on the unchanged code first so that it records today's values.

### C-r1-03 CONNECT behavior for a COMPLETED party is not pinned, and the new access query drops any party-state check

- **Defect:** Intent success criterion 4 lists "완료된 파티" among the rejection conditions that must not change, without limiting it to SEND. REQ-002 keeps the completed-party rejection for SEND. REQ-001's rejection list (withdrawn, unknown room, non-member, banned, left) leaves the completed party out. Its access projection also returns no party status.
- **Impact:** If any CONNECT step checks party completion today, folding the checks into one projection silently removes that check. If no step checks it, a JOINED member's reconnect to a completed party must still succeed, and nothing pins that either. In both cases the outcome for this case is unverified.
- **Fix:** In REQ-001, state today's CONNECT outcome for a JOINED member of a COMPLETED party, whether accepted or rejected with a given error code. Pin that outcome in a named CONNECT test.

### C-r1-04 The counting method may not see every statement, which makes AT-001 and AT-002 unverifiable

- **Defect:** The count tests use "a `StatementInspector`, the pattern of … `UnreadSqlInspector`", counting "statements of the test thread". A Hibernate `StatementInspector` sees only SQL that Hibernate prepares. The spec does not establish that every statement on the two paths goes through Hibernate. At risk are the `ChatReadCursorStore` locked read and bulk UPDATE, the outbox writes in the AFTER_COMMIT notification handler, and the idempotency or presence helpers.
- **Impact:**
  - A statement issued through `JdbcTemplate` or plain JDBC would be invisible. The baseline and the "after" counts would both undercount, so the ≥40% and ≥30% reductions and "statements after the room lock also fall" could be met on paper only.
  - Intent criterion 2's per-offline-receiver delta depends on the handler's statements being on the test thread. If any listener in that chain is asynchronous, the delta reads 0 before and after, and the test proves nothing.
- **Fix:** M1 should confirm, and record in the changelog, that every statement of the measured paths is visible to the counter, including the per-receiver outbox writes. If that cannot be confirmed, count at the JDBC level, for example with a DataSource proxy restricted to the test thread.

### C-r1-05 The SEND count fixture is undefined for connected non-sender members

- **Defect:** AT-002 specifies only "zero and one offline receiver; exact counts". "Zero offline receivers" can mean a party with only the sender, or one where every other JOINED member is connected. The two run different code: in the second, `lockCursors`, `advance` and the read events cover several memberships.
- **Impact:**
  - If the fixture is sender-only, the count test never exercises the changed SEND read method with more than one reader. A per-reader query introduced by the new `ChatReadService` signature would not be caught. This conflicts with the chat rule that the cursor write is "Two queries whatever the number of readers", which intent criterion 4 requires to hold.
  - The M1 baseline and the post-change assertion also need the identical fixture, or the reduction percentages are not comparable.
- **Fix:** Define the SEND fixtures explicitly, for example sender plus one connected member, with zero and one offline receivers. Use the same fixtures in M1 and after the change. Alternatively, name the existing test that pins the read-cursor query count for several connected readers on the new method (`ChatReadServiceQueryOptimizationTest` is listed only as "changed only if it stubs").

### C-r1-06 The approval path's participant creation changes, but no test is named for it

- **Defect:** REQ-001 rewrites `ChatParticipantService.enterRoom`: exists-check first, a membership re-check only before the insert, and an insert through references. It states that "The other caller (`PartyService` approval) keeps a `(roomUuid, userUuid)` entry point with the same effect". None of the tests under REQ-001 covers approval: all of them are CONNECT tests.
- **Impact:** A regression in the approval path would pass the listed tests. Examples are a missing participant row after approve, a re-check that cannot see the membership approve just inserted, or a broken reference insert. This changes behavior outside the two measured paths without coverage.
- **Fix:** Name the existing approval test that asserts the chat participant row is created on approve, or add one to the REQ-001 test list.

# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-07 | REQ-001 | access projection and `ChatRoomAccess` carry room id and user id | C-r1-01: reference insert needs ids | 메인 설계자 |
| 2026-12-07 | REQ-001 | state and test: COMPLETED party does not block CONNECT | C-r1-03 | 메인 설계자 |
| 2026-12-07 | REQ-001 | M1 lists captured SQL per path; JDBC-level counter if any statement is missing | C-r1-04 | 메인 설계자 |
| 2026-12-07 | REQ-001 | new `ChatParticipantEntryIntegrationTest` for the approval entry point | C-r1-06 | 메인 설계자 |
| 2026-12-07 | REQ-002 | SEND fixtures fixed: sender + one connected member, 0 or 1 offline receiver | C-r1-05 | 메인 설계자 |
| 2026-12-07 | REQ-002 | new SEND broadcast unread-count behavior case over its partitions | C-r1-02 | 메인 설계자 |
| 2026-12-07 | REQ-001 | M1 measured on unchanged code (H2, `ChatPathSqlInspector`, test thread): CONNECT re-entry with one new message 13, first entry 16. Every expected statement was captured, incl. native `FOR UPDATE` cursor lock and bulk UPDATE (C-r1-04 confirmed, no JDBC-level counter needed). After the change: 6 and 8 | M1 baseline replaces the code-reading estimates | 메인 설계자 |
| 2026-12-07 | REQ-002 | M1 measured: SEND (sender + one connected member) 13, 12 after the room lock; one offline receiver 17 (+4: user, preference, dedup check, outbox insert — synchronous AFTER_COMMIT handler on the same thread). Reading also found a hidden per-reader user load (`it.user.uuid` on lazily loaded memberships in the cursor step). After the change: 6, 5 after the lock, 10 with one offline receiver (+4 unchanged) | M1 baseline; AT-002-2 expectation fixed from 9 to the measured +4 delta | 메인 설계자 |
| 2026-12-07 | REQ-001 | Approval entry point resolves access with the same `findAccess` query (also returns user id); `enterRoom(access)` rechecks the membership by id only before an insert | Implementation detail of C-r1-01/C-r1-06 | 메인 설계자 |
| 2026-12-07 | REQ-002 | `countUnreadByPartyUuidAndMessageId` and `findAllByParty_UuidAndUser_UuidIn` removed (no other callers); `markLatestMessageAsReadForUsers` replaced by `markMessageAsReadForMembers`, `markLatestMessageAsRead` by `markLatestMessageAsReadOnEntry` | Spec said remove when unused | 메인 설계자 |
| 2026-12-07 | REQ-001 | Access check shared as `ChatRoomAccess.from(row, …)` (no new bean: the interceptor and `ChatParticipantService` would exceed detekt's function and constructor limits); user id comes from the access row (same user by uuid) instead of the loaded user | detekt gate (TooManyFunctions, ThrowsCount, LongParameterList) without new baseline entries | 메인 설계자 |
| 2026-12-07 | REQ-001, REQ-002 | Rejection tests for every membership check moved into the new queries (CONNECT, approval entry, entry read step, SEND: LEFT, BANNED, unknown room), unit and against the real queries | V-r1-02, V-r1-03 | 메인 설계자 |

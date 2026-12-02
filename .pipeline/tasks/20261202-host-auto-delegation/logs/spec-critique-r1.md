### C-r1-01 Withdrawal lock order contradicts the approved intent's lock order

- **Grounds:** intent.md:68 fixes the order as "잠금 순서: 파티 행 → 멤버십 행 → 모집글 행" with no exception for member withdrawal. spec.md:28-30 and spec.md:59 lock the user's own memberships first (`lockAllByUserIdAndMemberStatusIn`) and the parties after that. Line 59 admits this "(회원 탈퇴만) 내 멤버십 → 파티" and accepts a new deadlock with `banMember` (party → my membership).
- **Impact:** the spec changes an approved intent decision on its own. CLAUDE.md "승인된 intent 수정 금지, 변경 필요 시 사람 결정 게이트" applies. It also adds a new accepted deadlock. The project rule in party.md is that accepted deadlocks are pinned by a dockerTest (`PartyAggregateDeadlockDockerTest`). No requirement or test covers the withdraw ↔ `banMember` case or checks that it ends in 409 `CONCURRENT_REQUEST_CONFLICT` with a full rollback.
- **Suggested fix:** there are two ways forward, and the main designer picks one.
  - Take this to the human decision gate and record it in decisions.md. If approved, add an AT that pins withdraw ↔ `banMember` → 409 plus full rollback in `PartyAggregateDeadlockDockerTest`.
  - Or redesign step 1 so parties are locked before memberships. One example: a plain read of membership party ids, then lock the parties, then take the locked membership read. This needs a statement of how memberships approved after the snapshot are handled.

### C-r1-02 Multi-party lock without refresh has no fresh-read test, and the lazy-proxy premise is unverified

- **Grounds:** spec.md:153 says `lockAllByIdIn` has "refresh 없음" and relies on a code comment ("그 파티들을 이 트랜잭션에서 먼저 읽지 말 것"). spec.md:30 assumes `UserParty.party` is an uninitialized proxy after step 1 ("프록시 id, 초기화 없음"). party.md says "Never replace the locked refresh with a plain one (REPEATABLE READ re-reads the old snapshot)", and freshness is pinned by `PartyLockFreshReadDockerTest`. intent.md:73 says "최신 행 읽기는 필요 시 MySQL dockerTest". REQ-009 only reuses the existing deadlock test.
- **Impact:** if the party was already loaded in the withdraw transaction, `party.joined--` writes from a stale snapshot. That happens if the mapping is EAGER, or if any earlier step in `withdrawUser` touches the party. A concurrent approve's `joined++` would then be lost silently. CLAUDE.md "Concurrency bugs" puts lost updates outside the 409 safety net, and H2 (READ COMMITTED) cannot catch them.
- **Suggested fix:** add a MySQL dockerTest AT for the withdraw path. Start the withdraw transaction's snapshot, let an approve into a party where the user is host commit, then withdraw, and assert the final `joined` and the successor set reflect the committed approve. Alternatively, keep a locked refresh, batched as one query.

### C-r1-03 Plan-copy path has no batch load for plans or plan owners, and AT-007 may not exercise it

- **Grounds:** spec.md:48 selects parties by `party.plan?.owner?.id == user.id`. spec.md:50 builds `GetPlanResponse` per plan. Only markers get a batch query (spec.md:49). Parties come from `lockAllByIdIn` with `SELECT p FROM Party p` and no fetch of `plan` (spec.md:153). REQ-007 (spec.md:115) compares 1 vs 2 parties "per kind" but does not require that the delegation parties carry a plan owned by the leaving host with overlapping days and markers.
- **Impact:** each delegated party's plan proxy (and its owner, if `GetPlanResponse` reads it) loads separately. That is an N+1, against CLAUDE.md "N+1 prevention" and intent.md:69. If the AT-007 fixture has no plans, `entityFetchCount` never sees it and the defect ships.
- **Suggested fix:** specify one batch query for the plans, with owners if needed, of the delegated parties, for example `planRepository.findAllByIdIn`. Require the AT-007 fixtures to give every delegation party a plan owned by the leaving host, with overlapping days and markers.

### C-r1-04 Chat access revocation is missing on party deletion, and the close reason for withdrawal is unspecified

- **Grounds:** chat.md says "A new way to lose room access must publish one of these events" and "A new removal path needs its own reason value". spec.md:57 (party deletion) only purges room data and deletes rooms. It publishes no `ChatAccessRevokedEvent` for the leaving host, whose WebSocket to that room stays open. spec.md:43 passes `reason` to `removeParticipantFromRooms` but never says which value the withdrawal path uses. The withdrawal also publishes `UserSessionsRevokedEvent` (`USER_WITHDRAWN`, spec.md:26), so the same sessions get two after-commit closes with different reasons, and which one wins is racy.
- **Impact:** after the leave API deletes a party, the solo host's connection to the deleted room stays open. During withdrawal, the client may receive `MEMBER_LEFT` instead of `USER_WITHDRAWN`, and the app branches on that close reason.
- **Suggested fix:** state the deletion path's revocation event and reason. State the withdrawal path's behavior: either skip per-room revocation because all sessions close anyway, or use a defined reason. Add assertions to AT-004 and AT-006. If a new `ChatAccessRevocationReason` value is introduced, include the chat.md update.

### C-r1-05 Batch party deletion does not list every dependent row and external object that the current delete handles

- **Grounds:** spec.md:13 says the order matches `PartyService.deleteParty`. spec.md:57 enumerates only chat data, chat room, post, user_party and party, and never says where the `posts` list comes from (locked or plain read). user.md mentions `post_view_logs` (per-post usage rows). party.md mentions party images in Object Storage, and says methods calling OCI must stay outside transactions, but this path runs inside `withdrawUser`'s transaction.
- **Impact:** if a child table such as `post_view_logs` references `post` without cascade, `deleteAllInBatch(posts)` fails with an FK error in production data. AT-004 only passes if its fixture lacks those rows. Image objects would be orphaned or need an OCI call inside a transaction.
- **Suggested fix:** enumerate every child-row delete and external-object step that `deleteParty` and `deletePost` perform. Name the source query for `posts` and its lock. Decide how image objects are handled, outside the transaction or as a recorded follow-up. Extend the AT-004 fixture with those child rows and images.

### C-r1-06 Mixing deferred derived deletes with immediate bulk deletes risks FK violations and lost dirty changes

- **Grounds:** spec.md:57 sequences `purgeRoomsData` (`deleteAllByRoomUuidIn`), `chatRoomRepository.deleteAllInBatch`, `postRepository.deleteAllInBatch`, `userPartyRepository.deleteAllByParty_UuidIn`, then `partyRepository.deleteAllInBatch`. Spring Data derived `deleteAllBy...` methods load the entities and `em.remove` them, so those DELETEs wait for flush. `deleteAllInBatch` runs a JPQL bulk delete immediately, and Hibernate auto-flushes only actions overlapping the query's table space.
- **Impact:** the party bulk delete can run before the deferred `user_party` deletes are flushed, and likewise chat_room before chat_message. That gives FK violations. If an implementer adds `@Modifying(clearAutomatically = true)` to work around it, the pending `leave()`, `promoteToHost()` and `joined--` changes are detached and lost.
- **Suggested fix:** specify that every step in the delete chain is an immediate bulk `@Modifying` JPQL delete with `flushAutomatically = true` and no automatic clear, or require an explicit flush before each bulk step.

### C-r1-07 Rollback test does not guarantee the failure happens after writes

- **Grounds:** spec.md:106 injects a throwing chat broadcaster and asserts that user status, memberships and parties are unchanged. spec.md:43 does not fix the order of `broadcastMemberLeft` relative to the PENDING delete, `leave()`, the plan copy and the party deletion.
- **Impact:** if the broadcaster runs before any membership, plan or party write, "멤버십, 파티가 그대로" holds trivially. Intent criterion 7 ("중간 실패 시 … 전부 롤백") is then only shown for the account status.
- **Suggested fix:** require the injected failure to come after at least the PENDING delete, the plan-copy insert and a party deletion, for example by throwing from the last step. Assert that those specific rows are restored: the PENDING row exists, no copied plan row exists, and the deleted party exists.

### C-r1-08 The zero-party withdrawal and empty-IN boundaries are untested

- **Grounds:** REQ-006 and REQ-007 (spec.md:106, spec.md:115) only test users with memberships in every category. Withdrawing with no memberships at all is the common case. It runs `lockAllByIdIn(emptyList)`, `lockAllByPartyUuidInAndMemberStatus(emptyList, …)` and the other batch calls, and the spec does not define an empty-input short-circuit. The existing withdraw tests are mock-based (spec.md:109).
- **Impact:** if a batch query renders an empty `IN ()` that MySQL or Hibernate rejects, every ordinary account withdrawal fails, and no AT catches it.
- **Suggested fix:** add an integration case to AT-006 for withdrawing a user with no memberships and one with only a PENDING request. Specify that each batch step is skipped when its input is empty.

### C-r1-09 One acceptance criterion in REQ-002 has no test

- **Grounds:** spec.md:76 includes "파티 계획서 소유자가 떠나는 파티장이 아니면 그대로". The test list at spec.md:79 covers only partial overlap, no overlap and no plan.
- **Impact:** the owner check (`party.plan?.owner?.id == user.id`) is unverified. Copying another user's plan would leak it and break intent.md:107.
- **Suggested fix:** add an AT-002 scenario where the party plan is owned by someone other than the leaving host. Assert there is no copy and `party.plan`, `post.plan` and the plan row count are unchanged.

### C-r1-10 post-plan.md would keep a now-false invariant

- **Grounds:** post-plan.md says capacity, itinerary, destination and plan live on the party, and "The party-info update (`PartyInfoService.updatePartyInfo`) is their only writer". The spec makes `PartyExitService` write `party.plan` and `post.plan` (spec.md:52-54). REQ-010 (spec.md:135) revises only party.md and user.md.
- **Impact:** module rule documents guide later agents and reviewers. A false "only writer" claim invites future changes that ignore the exit path's party → post lock and plan switch.
- **Suggested fix:** the main designer decides whether to include a post-plan.md revision (plan writers and lock order), and chat.md if C-r1-04 adds a reason value. Intent criterion 11 names only two files, so record whether this falls inside "새 동작과 맞게".

### C-r1-11 Read state of pending requests after delegation is undefined

- **Grounds:** party.md says the status methods reset the `hostRead`/`applicantRead` unread flags, and the received-applications view depends on them. spec.md:46 keeps PENDING rows untouched on delegation. REQ-001 (spec.md:66) only checks that pending rows appear in `findAllPendingRequestsForHost`.
- **Impact:** the new host inherits the previous host's read marks, so requests the new host has never seen can show as read. The spec neither decides nor tests this.
- **Suggested fix:** this is an open choice for the main designer: keep the flags as they are, or reset `hostRead` on the party's PENDING rows during delegation with a batch update. Record the choice and assert it in AT-001.

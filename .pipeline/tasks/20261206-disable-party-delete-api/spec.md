# Spec

Base: `origin/main` at task start (`c748f3a`). Epic `20261206-sprint103-fe-feedback` v1, G2.

## Requirements

### REQ-001 — The direct delete endpoint is gone

- Requirement: remove `PartyController.deleteParty` (`@DeleteMapping("/{partyUuid}")`). Nothing else on `/parties/{partyUuid}` changes
- Acceptance: a host sending `DELETE /api/v1/parties/{partyUuid}` for an in-progress party with another JOINED member, a chat room and a post gets 405; afterwards the party, the chat room, the post and both memberships still exist, and no image delete reaches Object Storage
- Acceptance test ID: AT-001
- Test: change the existing case `DeletedImageCleanupIntegrationTest` "AT-002 삭제 경로가 커밋되면 / 파티 삭제 API" (it calls this endpoint today and expects deletion; that expectation is exactly what this task reverses). Move it out of that `given` into its own `given("AT-001 제거된 파티 삭제 API로 요청하면")` (the old heading says a deletion commits and carries another task's ID): seed host + JOINED member + `seeder.room` + `seeder.post`, call DELETE, assert 405, look the four rows up through repositories, `drain()` then `deletes.shouldBeEmpty()`. Fails on the base code (204 and rows gone). The obsolete H2 CASCADE comment in that case goes with it. Fully qualified test name recorded in `result.md`

### REQ-002 — The direct delete service method is gone

- Requirement: remove `PartyService.deleteParty` and the import only it uses (`DeletedImageOwnersEvent`). Constructor dependencies stay: `chatParticipantService`, `chatRoomRepository`, `postRepository`, `publisher` are all used by other methods
- Callees of `deleteParty` and their callers after removal (checked with `git grep -nw` over `src`, base `c748f3a`):
  - `ChatParticipantService.purgeRoomData` → no caller left (bulk path uses `purgeRoomsData`). Remove; reword the `purgeRoomsData` KDoc that links to it
  - `ChatMessageRepository.deleteAllByRoomUuid`, `ChatParticipantRepository.deleteAllByRoomUuid` → only caller is `purgeRoomData`. Remove (the `...In` variants stay)
  - `UserPartyRepository.deleteAllByParty_Uuid` → no caller left. Remove
  - `chatRoomRepository.findByParty_Uuid`, `postRepository.findByParty_Uuid` → other callers remain. Keep
  - `chatRoomRepository.delete`, `postRepository.delete`, `partyRepository.delete` → inherited `CrudRepository` methods. Nothing to remove
- Acceptance:
  - `git grep -nwE 'deleteParty|purgeRoomData|deleteAllByParty_Uuid' -- src` returns nothing, and `git grep -nw deleteAllByRoomUuid -- src` returns nothing
  - party hard-delete check: `git grep -nE 'partyRepository\.delete|delete from Party|DELETE FROM party' -- src/main` returns only `PartyBulkDeleter.kt` (`partyRepository.deleteAllByIdIn`). Output recorded in `result.md`
- Acceptance test ID: AT-002
- Test: no runtime test can prove an absence; proven by compilation of all source sets (`./gradlew build dockerTest` compiles `test`, `dockerTest`, `gatling`) and the grep above, recorded in `result.md`. Tests that only exercised the removed method are removed (its behavior leaves the approved scope):
  - `src/test/.../party/DeletePartyTest.kt` — whole file (5 cases, all on `deleteParty`)
  - `src/dockerTest/.../party/PartyAggregateDeadlockDockerTest.kt` — the `given("멤버가 파티를 나가는 중일 때")` block (AT-003, delete vs leave). Remove helpers/constants/fields that become unused
  - `src/dockerTest/.../party/PostUpdatePartyCompleteDeadlockDockerTest.kt` — `Writer.PARTY_DELETE` (drops the "completion holds the lock, party delete waits" instance of the `Writer.entries` loop) and the `given("파티 삭제 트랜잭션이 파티 락을 보유한 경우")` block. The loop keeps POST_EDIT, PARTY_INFO_EDIT, POST_DELETE unchanged. Remove imports/fields that become unused

### REQ-003 — Automatic deletion is unchanged

- Requirement: no change to `PartyBulkDeleter`, `PartyExitService`, `PartyExitProcessor`, `PartyExitEvents` behavior
- Acceptance: lone host leave and withdrawal still delete the party with its chat data, post and memberships, publish the image cleanup event and send `PARTY_DELETED` to pending applicants
- Acceptance test ID: AT-003
- Test: existing tests as they are — `PartyExitIntegrationTest`, `WithdrawalPartyExitIntegrationTest`, `PartyExitEventsTest`, and `DeletedImageCleanupIntegrationTest` cases "나가기 API(혼자인 파티장)", "탈퇴(혼자인 파티 2개…)", "탈퇴(파티원으로만 속함)". None of these files is edited except `DeletedImageCleanupIntegrationTest` in the two cases named in REQ-001 and REQ-004
- Note: `DeletedImageCleanupIntegrationTest` "AT-002 OCI 삭제가 막혀 있을 때" also calls the removed endpoint. Change it to the lone-host leave API (`POST /parties/{uuid}/leave`, the same `loneParty(host, withPost = false)` seed): it keeps every check (response does not wait on OCI, no pooled connection held while blocked, party images deleted after release) on a deletion path that still exists. Rename "삭제 API는" → "나가기 API(혼자인 파티장)는"

### REQ-004 — No text assumes direct deletion

- Requirement: update every rule, KDoc and comment that names the removed method or endpoint
  - `.claude/rules/party.md`
    - locked list: "deletes (`deleteParty`, `PostService.deletePost`: … a completed party or its post gets deleted …)" → only `PostService.deletePost` (a completed party's post)
    - accepted-deadlock note: drop the `deleteParty` ↔ `leaveParty` sentence
    - image cleanup: publishers are `deletePost` and `PartyBulkDeleter`
    - delete order: one place, `PartyBulkDeleter` (lone host leave and withdrawal); state that there is no direct party delete API (the current feature spec has none; a host deleting a party with members is an open team decision)
  - `PartyBulkDeleter` KDoc: describe the FK order on its own instead of "the order `PartyService.deleteParty` uses", and drop "same as `deleteParty`"
  - `src/gatling/.../FullApiScenarioSimulation.java`: drop `deleteParty` from the excluded destructive endpoints list
  - File-level and block comments of `DeletedImageCleanupIntegrationTest`, `PartyAggregateDeadlockDockerTest`, `PostUpdatePartyCompleteDeadlockDockerTest` that describe the removed direct delete
- Acceptance:
  - identifiers: `git grep -nwE 'deleteParty|purgeRoomData|deleteAllByParty_Uuid' -- .claude src docs` returns nothing (word match, so `deletePartyImg` and `deletePartyRecordsAndUnlinkedPlans` don't hit); `git grep -nF 'DELETE /parties/{partyUuid}' -- .claude src docs` returns nothing
  - prose: `git grep -niE '파티 삭제|party delet|delete party|direct delet' -- .claude/rules src/main src/test src/dockerTest src/gatling` — every remaining hit describes the post delete, the automatic delete (leave, withdrawal, `PartyBulkDeleter`), the `PARTY_DELETED` notification, the new AT-001 case, or the rule doc's "no direct delete API" sentence. Hits and their classification recorded in `result.md`
- Acceptance test ID: AT-004
- Test: none (documentation); grep result recorded in `result.md`

### REQ-005 — Build gates

- Acceptance: `./gradlew build`, `./gradlew dockerTest`, `agent-pipeline gate` pass
- Acceptance test ID: AT-005
- Test: run outputs recorded in `result.md`

## Fixed interfaces

### API signatures / DTOs

- Removed: `DELETE /api/v1/parties/{partyUuid}`. After removal Spring answers 405 (GET/PUT/PATCH remain mapped on the same path), handled by the existing `GlobalExceptionHandler.handleExceptionInternal`
- No other endpoint, DTO or error code changes

### DB schema

- None (no migration)

## Frontend doc note (for result.md)

- `DELETE /parties/{partyUuid}`: removed; now 405. Parties are deleted only automatically when a lone host leaves or withdraws

## Milestones

1. Remove controller and service method, delete `DeletePartyTest`, trim the two docker tests
2. Change the two `DeletedImageCleanupIntegrationTest` cases
3. Update rules, KDoc, gatling comment
4. `./gradlew build`, `./gradlew dockerTest`, gate

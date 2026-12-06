### V-r1-01 The admin party list has no integration test showing it holds only memberships after the split

- **Kind:** an accepted critique item not implemented (an acceptance criterion with no test that exercises it).
- **Grounds:**
  - `spec.md` REQ-008 says the admin `GET /parties/user/{userUuid}` "lists memberships only after the split … pinned by a case in the integration scene: a user with a PENDING and a REJECTED application and one JOINED membership → the admin list holds only the JOINED party".
  - `decisions.md` C-r1-07 (수용) says: "분리 뒤 멤버십만 반환하고 통합 테스트로 고정".
  - The only test that calls `getPartiesByUserUuid` is `src/test/java/com/dogGetDrunk/meetjyou/party/PartyQueryOptimizationTest.kt:89-101`. It is a mockk unit test that only checks the join-fetch repository method is used. No test seeds applications next to a membership and checks the admin list output. `ReapplicationTimeIntegrationTest` has no such case either.
- **Decision broken:** C-r1-07; REQ-008 (AT-008).
- **Impact:** this endpoint now returns something different from before (PENDING and REJECTED applicants no longer appear), and nothing pins that. If the change regresses, or if it reverts to including applications, the gate still passes.

### V-r1-02 The join-order exception is tested on the members list only, not on my-parties

- **Kind:** an acceptance criterion not met (no test exercises it as written).
- **Grounds:**
  - `spec.md` REQ-008 acceptance says: "the array order of surfaces 5 and 6 follows `UserParty.joinedAt`; in a scene where member A applied before B but B was accepted first, **both lists** put B before A while each item's `appliedAt` stays its application time".
  - C-r1-05 (수용) says: "순서가 다른 장면으로 고정".
  - `src/test/java/com/dogGetDrunk/meetjyou/party/ReapplicationTimeIntegrationTest.kt:174-187` checks the order only through `partyService.getPartyMembers`. No test checks the array order of `getMyParties` (`/users/me/parties`, default sort `joinedAt` in `UserController.getMyParties`) when application order and join order differ. `GetMyPartiesTest` is mockk-based and does not cover this either.
- **Decision broken:** C-r1-05; REQ-008 (AT-008), surface 6.
- **Impact:** the human decision on my-parties order (real join time) has no test. If that list's sort source changed, for example back to application time, the gate would not catch it.

### V-r1-03 The post status enum is named `ViewerApplicationStatus`, not the fixed `PostApplicationStatus`

- **Kind:** a fixed interface that differs from the code.
- **Grounds:**
  - `spec.md` 확정 인터페이스 (fixed interfaces) says: "`GetPostResponse.myApplicationStatus` type changes from `MemberStatus` to `PostApplicationStatus` with the same serialized values". REQ-008 item 8 says: "New enum `PostApplicationStatus` with those five values". Decision D-6 names the same enum.
  - The code adds `com.dogGetDrunk.meetjyou.partyapplication.ViewerApplicationStatus` (`src/main/java/com/dogGetDrunk/meetjyou/partyapplication/ViewerApplicationStatus.kt`) and uses it in `GetPostResponse.myApplicationStatus` (`src/main/java/com/dogGetDrunk/meetjyou/post/dto/GetPostResponse.kt`). The rename is not recorded in `spec-changelog.md`.
- **Decision broken:** the 확정 인터페이스 API/DTO line; REQ-008 item 8; D-6.
- **Impact:** the serialized JSON values are unchanged, so the app is not affected. The code and the fixed interface disagree on the type name, though, and the deviation is unrecorded.

### V-r1-04 The withdrawal write-order choice is not recorded in `spec-changelog.md`

- **Kind:** an accepted critique item not implemented (its required record is missing).
- **Grounds:**
  - `spec.md` REQ-006 says: "`UserService.withdrawUser` calls `exitAllParties` before `user.withdraw(now)`, unless … in which case `exitAllParties` takes its locks before the first flush … — the choice and its reason go in `spec-changelog.md`".
  - The code takes the first option (`src/main/java/com/dogGetDrunk/meetjyou/user/UserService.kt`, `withdrawUser`: `partyExitService.exitAllParties(user)` now runs before `user.withdraw(Instant.now())` and `userSessionRevoker.revokeAll(user)`).
  - `spec-changelog.md` has no row recording this choice or its reason. The only C-r1-02 row is "탈퇴의 user 행 쓰기를 신청과 멤버십 잠금 뒤로 | 비평 C-r1-02 수용", written before the implementation. The row about `WithdrawalApproveRaceDockerTest` covers only the test.
- **Decision broken:** C-r1-02; REQ-006.
- **Impact:** low. The behaviour is implemented, and `.claude/rules/party.md` and `.claude/rules/user.md` describe it. Only the spec-level record of the choice is missing, and the spec asks for it explicitly. The same change also moved `revokeAll` after `exitAllParties`, and that is not recorded anywhere.

## Follow-ups

- `UserPartyLostUpdateIntegrationTest` has a stale-write case (#222). It used to dirty an unrelated column (`applicationNote`), and now it dirties `statusChangedAt`, the same column `ban()` writes. The test still checks that `member_status` survives. It no longer shows that a column the stale writer never touched is preserved, apart from `member_status` itself.

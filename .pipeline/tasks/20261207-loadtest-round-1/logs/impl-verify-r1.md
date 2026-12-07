### V-r1-01 `result.md` does not hold the G2 baseline or the stop-rule judgment

- **Kind:** an acceptance criterion not met.
- **Grounds:** At the verified commit, `.pipeline/tasks/20261207-loadtest-round-1/result.md` is still the empty template. Every section is blank: "결과 요약", "변경 내용" with `추가 _, 고침 _ ...`, "gate 근거", "핵심 결정과 기각한 대안" and "남은 후속 작업".
  - REQ-003 requires: "`result.md` holds the v2 baseline: per repetition limit stage, flows/s, rps, first-FAIL APIs, limit-stage p95 margin, per-stage DB steal and resources, PAR count, server and tool commits; median 8.86 flows/s (stage 2.5), spread 45.8%, first-collapsing APIs …, cleanup …, accepted residue, v1 results as reference, stop-rule judgment with the human decisions; G2 "two data scales" marked not met".
  - The REQ-003 test line says it is reviewed "in self-review and verification".
- **Decision broken:** REQ-003 / AT-003, intent success criterion 6 ("`result.md` 에 G2 기준선과 중단 규칙 판정이 기록됨"), and milestone M4.
- **Impact:** The epic criterion G2, which this task owns in full, has no record. That covers the limit, the first-collapsing APIs, the spread, resources, measurement commits, cleanup and the stop-rule judgment. The measurements themselves live only in the uncommitted `build/loadtest-results/`. The next round's before/after comparison (G3) has no committed baseline to compare against.

### V-r1-02 No test covers rejecting a LEFT member's CONNECT

- **Kind:** an acceptance criterion not met (no test exercises it as written).
- **Grounds:** REQ-001's acceptance criterion says: "Rejections unchanged: … non-member, banned, left → `ChatRoomAccessDeniedException`".
  - In `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorConnectTest.kt`, the diff covers only a missing membership (`accessRow(null, null)`, diff lines 1884-1888) and BANNED (`accessRow(MEMBERSHIP_ID, MemberStatus.BANNED)`, diff lines 1891-1903).
  - No CONNECT test in `src/test/java/com/dogGetDrunk/meetjyou/chat` uses `MemberStatus.LEFT`. The grep found LEFT only in the participant-entry, push-recipient and SEND unread-count tests.
  - The LEFT case in `ChatParticipantEntryIntegrationTest` (AT-001-5) goes through the approval entry point `ChatParticipantService.enterRoom(roomUuid, userUuid)`, not CONNECT. It also asserts a different denied value (the user uuid), while CONNECT reports the room uuid.
- **Decision broken:** REQ-001 acceptance criterion "Rejections unchanged" (AT-001) and intent success criterion 4 (거부 조건 … 멤버 아님).
- **Impact:** CONNECT now decides membership with the new `ChatRoomRepository.findAccess` projection and `ChatRoomAccess.from`, replacing `isActiveMember()`. Nothing on the CONNECT path pins that a LEFT member is refused. A change to that predicate, or to the left join, that let LEFT through would pass the gate.

### V-r1-03 No test covers rejecting a SEND to an unknown room

- **Kind:** an acceptance criterion not met (no test exercises it as written).
- **Grounds:** REQ-002's acceptance criterion says: "Behavior unchanged: … rejections (unknown room, withdrawn sender, non-member, completed party)".
  - `ChatServiceTest` (diff lines 1386-1424) covers non-member, banned, withdrawn and completed party.
  - Neither it nor any other test under `src/test/java/com/dogGetDrunk/meetjyou/chat` stubs `chatRoomRepository.lockByUuid` to return null. A grep for `ChatRoomNotFoundException` and `returns null` in `ChatServiceTest.kt` finds nothing, and `CHATROOM_NOT_FOUND` appears in no chat test.
  - The diff removes the second room check in `ChatService.handleChatMessage` (the `findPartyUuidByRoomUuid … ?: throw ChatRoomNotFoundException`, diff lines 414-416). That leaves the room lock as the only unknown-room guard.
- **Decision broken:** REQ-002 acceptance criterion "Behavior unchanged … rejections (unknown room …)" (AT-002) and intent success criterion 4 (거부 조건 … 없는 방).
- **Impact:** The unknown-room rejection on SEND, and its error code, can regress unnoticed. This is the path whose checks this change restructured.

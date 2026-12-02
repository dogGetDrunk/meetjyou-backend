### V-r1-01 `PartyService.deleteParty` has no comment pointing to `PartyBulkDeleter`

- **Kind:** decision not implemented.
- **Grounds:** spec.md:13 requires that "`deleteParty` 자체는 바꾸지 않음(intent 제외 범위). 두 곳에 서로를 가리키는 주석". Only one direction exists:
  - `PartyBulkDeleter.kt:16-21` (KDoc) does reference `PartyService.deleteParty`.
  - `PartyService.kt:559-582` (`deleteParty`) has no reference to `PartyBulkDeleter`. Its only comment, at lines 572-573, explains the FK order. A grep for `PartyBulkDeleter` in `src` finds no match in `PartyService.kt`.
- **Decision broken:** spec "설계 요약" line 13, the paired-comment requirement. Related: REQ-010's "삭제 순서 두 곳".
- **Impact:** someone changing the delete order or adding a child-row step in `deleteParty` gets no in-code pointer to the second implementation that must stay in step. Only `.claude/rules/party.md` records the pairing. The two delete chains can drift apart, and the FK failure would show up only on the leave or withdrawal path.

### V-r1-02 AT-005 does not exercise "스냅샷 불변" for completed parties

- **Kind:** acceptance criterion with no test that exercises it as written.
- **Grounds:** the REQ-005 acceptance criterion (spec.md:115) lists "계획서 연결과 스냅샷 불변" for a completed party.
  - The AT-005 scenario (`PartyExitIntegrationTest.kt`, given "종료된 파티의 파티원과 파티장 (AT-005)") builds its completed party with `PartyExitSeeder.party(..., PartyArgs(completed = true))`. That calls only `Party.complete()` (`Party.kt:77-80`), which sets progress and recruitment status and never writes `planSnapshot` (`Party.kt:58`). So the snapshot is null before and after.
  - The test asserts `partyPlanId` and `plansOwnedBy` but never reads `party.plan_snapshot`.
  - The completed party in `WithdrawalPartyExitIntegrationTest` (`Mix.completed`) has no plan or snapshot either.
- **Decision broken:** REQ-005 acceptance criterion (AT-005), intent success criterion 6.
- **Impact:** no test fails if a leave or withdrawal from a completed party rewrites or clears the completion snapshot. Per post-plan.md, that snapshot is the only plan view of a completed party. The current code does not touch it, but this criterion is unprotected against regression.

### V-r1-03 Spec-named interfaces differ from the code, with no spec-changelog entry

- **Kind:** fixed interface that differs from the code. Also includes 처리 흐름 method names implemented differently.
- **Grounds:** spec.md "확정 인터페이스 > 새 레포지토리 메서드" (lines 169-181) and "처리 흐름" (lines 28, 46, 52) name methods that the code does not have. A grep over `src` finds none of the spec names below.
  - `UserPartyRepository.findJoinedPartyIdsByUserId(userId)` → code has `findPartyIdsByUserIdAndMemberStatus(userId, memberStatus)` (`UserPartyRepository.kt`, diff lines 1500-1504).
  - `UserPartyRepository.deleteAllByParty_UuidIn` (party uuid) → code has `deleteAllByPartyIdIn` (party id) (diff lines 1512-1514).
  - `ChatRoomRepository.findAllByParty_UuidIn` → not added. `PartyExitProcessor.kt` uses the existing `findAllWithPartyByPartyUuidIn` (diff line 888).
  - `ChatRoomRepository.deleteAllByPartyUuidIn` → code has `deleteAllByIdIn` (room ids) (diff lines 519-522).
  - `ChatParticipantService.removeParticipantFromRooms(roomUuids, userUuid, reason?)` (spec.md:46) → split into `removeParticipantRows(userUuid, roomUuids)` and `revokeAccess(userUuid, roomUuids, reason)` (diff lines 479-489).
  - `UserParty.role` as `var ... private set` plus `promoteToHost()` / `demoteToMember()` (spec.md:52) → code has `protected set` and a single `leave(successor: UserParty?)` that changes both rows (diff lines 1452-1477). `.claude/rules/party.md` was revised to describe `leave(successor)`.
  - spec-changelog.md has no entry for any of these.
- **Decision broken:** spec "확정 인터페이스 / 새 레포지토리 메서드", and spec "처리 흐름: 탈퇴(위임 포함)" and "위임".
- **Impact:** no behavior difference found. Every renamed method does the same statement on an equivalent key, and the delete chain order and lock order match the spec. But the approved spec no longer describes the code's interfaces. Later rounds, reviewers, and follow-up tasks that read the spec will look for methods that do not exist.

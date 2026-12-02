## Closure
- V-r1-01: closed — `src/main/java/com/dogGetDrunk/meetjyou/party/PartyService.kt:574` adds the pointer comment in `deleteParty` ("PartyBulkDeleter runs the same order for leave and withdrawal: change both together."). The KDoc in `PartyBulkDeleter` still points the other way, so the comment now runs both ways.
- V-r1-02: closed — `src/test/java/com/dogGetDrunk/meetjyou/party/PartyExitIntegrationTest.kt:284` checks that `plan_snapshot` is unchanged after both leaves from the completed party (AT-005). The seeder now stores the completion snapshot at `src/test/java/com/dogGetDrunk/meetjyou/party/support/PartyExitSeeder.kt:66`, and the withdrawal path is covered at `src/test/java/com/dogGetDrunk/meetjyou/user/WithdrawalPartyExitIntegrationTest.kt:197`.
- V-r1-03: closed — `.pipeline/tasks/20261202-host-auto-delegation/spec.md:172` now names `findPartyIdsByUserIdAndMemberStatus`, which matches `src/main/java/com/dogGetDrunk/meetjyou/userparty/UserPartyRepository.kt:114`. The rest also match the code:
  - spec lines 46, 52, 59 and 174-178 match `ChatParticipantService.kt:80` and `:87`, `UserParty.kt:40-41` and `:63`, `PlanCopy.kt:14`, `PartyExitProcessor.kt:54`, `ChatRoomRepository.kt:40` and `UserPartyRepository.kt:127`
  - the renames are recorded at `spec-changelog.md:21`

No defects found.

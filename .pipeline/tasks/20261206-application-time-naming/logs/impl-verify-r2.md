## Closure

- V-r1-01: closed — `src/main/java/com/dogGetDrunk/meetjyou/party/dto/GetPartyMembersResponse.kt:16` is now a KDoc block (`/** Latest application time; on the host's own row the party creation time, since the host never applied. */`) on `appliedAt`, and `src/main/java/com/dogGetDrunk/meetjyou/party/dto/GetMyPartyResponse.kt:29` carries the same KDoc directly above `appliedAt` at line 30

No defects found.

## Follow-ups

- The round 1 follow-up on outbox scoping is handled in the fix diff. `ReapplicationTimeIntegrationTest.joinRequestOutboxData(scene)` now filters `PARTY_JOIN_REQUEST` rows by the `partyUuid` that `PartyService.requestJoinParty` writes into the data map, so it no longer depends on the order tests run in.
- The other round 1 follow-ups were not part of this fix diff and are still open: `result.md` (REQ-006 frontend notes and the follow-ups) and confirming the rewritten `LongParameterList:NotificationOutbox` entry in `config/detekt/baseline.xml`.

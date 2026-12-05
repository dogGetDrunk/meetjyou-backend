# Disable the direct party delete API (FE-03)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criterion G2: DELETE /parties/{partyUuid} no longer deletes a party (endpoint removed). Automatic deletion when a lone host leaves or withdraws (PartyBulkDeleter via PartyExitService) keeps working.

Human decision (2026-12-06): the current Notion feature spec (chat) has no delete-party menu, only the retired old spec had one; team discussions (week 82 meeting, board task 253) cover only auto-deletion of a lone host's party. The endpoint is not admin-only and sends no notification even when members exist, so disable it. Whether a host may delete a party with members is a team decision (FE-37), out of scope.

Decide in the intent (ask the human):
- Remove only the endpoint, or also PartyService.deleteParty. The service method is called by src/test/.../party/DeletePartyTest.kt (5 calls), src/dockerTest/.../party/PartyAggregateDeadlockDockerTest.kt:341 (deadlock contender) and src/dockerTest/.../party/PostUpdatePartyCompleteDeadlockDockerTest.kt:169 (PARTY_DELETE writer). Removing it removes those scenarios.
- Whether the frontend's confirmation that the app does not call this API is a merge gate.

If the method goes, also update: .claude/rules/party.md (locked deletes list, the deleteParty vs leaveParty deadlock note, the image-cleanup event publishers, "delete order kept in two places"), PartyBulkDeleter KDoc, src/gatling/.../FullApiScenarioSimulation.java comment. Size M. No migration.

# Unify the application-time field name and order the pending list (FE-15)

Epic: 20261206-sprint103-fe-feedback (version 1; the full document is copied to epic.md in the task folder). Source: the human reviewed the backend-to-frontend sprint 103 doc item by item on 2026-12-06 and asked for this fix. Base: origin/main f7ed2b8. After merge, the main session updates the frontend doc; the task only notes in result.md what the doc should now say.

Owned criterion G7: the response fields that expose the application time (per-party pending list, host's received applications in the notification center, sent applications /users/me/applications and the notification center's sent list, party members list, my parties list, the join-request push data) use one name, and that name does not read as a join time. The name is decided in the intent and the JSON keys are pinned by tests. Entity field, DB column and the existing sort key (sort=joinedAt) stay unchanged. The per-party pending list has a defined order, and other callers keep theirs.

Human decision (2026-12-06): the value is the same thing everywhere (user_party.joined_at = last application time, rule in .claude/rules/party.md), so unify the names by meaning, and the pending list needs ordering.

Decide in the intent (ask the human): the name; app compatibility (add the new field alongside the old one and remove the old later, or replace at once; renaming is BREAKING for the app); the pending-list order (key and direction).

Evidence: requestedAt at PartyService.kt:446 (pending) and NotificationCenterService.kt:71; appliedAt at PartyService.kt:515 and NotificationCenterService.kt:109; joinedAt in GetPartyMembersResponse.kt:15/26 and GetMyPartyResponse.kt:28/51 (shows the application time, not the join time); requestedAt in the join-request push data at PartyService.kt:251. The pending list uses UserPartyRepository.findAllWithUserByPartyUuidAndMemberStatus (:34), shared with ChatService.kt:121 and PartyService.kt:345, :460, so do not add ORDER BY there; order in the service or a new query. sort=joinedAt defaults at NotificationCenterController.kt:46 and UserController.kt:229.

Out of scope: storing a real join time (needs a new column). Size M. No migration.

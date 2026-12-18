# Spec

Approved intent: party-owned plan copy. Structure: human decision P1 in `decisions.md` — the party's plan is a separate entity of the party aggregate (`PartyPlan` + `PartyPlanMarker`), not a row of `plan`. Personal plans (`plan`, `marker`) keep their owner (NOT NULL) and their routes. Paths below are under `src/main/java/com/dogGetDrunk/meetjyou/` unless stated.

## 요구사항

### REQ-001 Party plan schema and entities (SC3, SC6, SC7)

- 요구사항:
  - Flyway `V60__party_owned_plan.sql`:
    - `party_plan`: `id` (AI PK, same integer type as `plan.id`), `uuid CHAR(36) NOT NULL UNIQUE`, `party_id NOT NULL` FK → `party(id)` with named unique `uk_party_plan_party`, `title`, `destination`, `center_lat`, `center_lng`, `region_code`, `place_id` (FK → `place`), `tour_content_id`, `created_at`, `updated_at`; column types and lengths copied from the current `plan` columns of the same name; named CHECK `chk_party_plan_single_place (place_id IS NULL OR tour_content_id IS NULL)`. No period (the party's itinerary is the period), no memo, no favorite
    - `party_plan_marker`: `id`, `uuid` UNIQUE, `party_plan_id NOT NULL` FK → `party_plan(id)`, `lat`, `lng`, `date`, `day_num`, `idx`, `place`, `place_id` (FK → `place`), `tour_content_id`, types copied from `marker`; CHECK `chk_party_plan_marker_single_place`; index `(party_plan_id, day_num, idx)`. No memo
    - Expand step only (C-r1-01): `party.plan_id`, `post.plan_id`, `party.plan_snapshot` stay in the table but no entity maps them, so a rolled-back image still finds its columns. A later contract migration drops them (follow-up). Production has 0 parties and 0 posts with a plan and 0 snapshots (intent premises), so nothing is migrated and the old FKs never block a personal plan delete
  - Entities in package `party.plan` (new): `PartyPlan` (`@OneToOne(fetch = LAZY, optional = false) @JoinColumn(name = "party_id", unique = true) party`, owning side, so it loads lazily) and `PartyPlanMarker` (`@ManyToOne(fetch = LAZY) partyPlan`). Every UUID column carries `@JdbcTypeCode(Types.VARCHAR)`. Named constraints declared on the entities too (`@Table(uniqueConstraints)`, `@Check`) so the H2 schema matches
  - Shared code, no duplicated logic:
    - `plan/MarkerFields` (`@MappedSuperclass`): `lat`, `lng`, `date`, `dayNum`, `idx`, `place`, `placeRef`, `tourContentId`, `id`, `uuid`, `pointAt`. `Marker` (adds `memo`, `plan`) and `PartyPlanMarker` (adds `partyPlan`) extend it
    - `plan/PlanFields` (`@MappedSuperclass`): `title`, `destination`, `centerLat`, `centerLng`, `regionCode`, `place`, `tourContentId`, `id`, `uuid`, timestamps, `travelDestination()`, `applyTravelDestination()`. `Plan` (adds period, memo, favorite, owner) and `PartyPlan` (adds party) extend it
    - `MarkerFactory.build` resolves place refs once and builds through a constructor function, used for both kinds
    - `MarkerResponse.of(MarkerFields)`; memo read only from a `Marker`
  - `Party.plan`, `Party.planSnapshot`, `Post.plan` removed from the entities (columns stay until the contract step). A party's plan is read through the new `party/plan/PartyPlanReader` component (`find`, `exists`, `planUuidsByPartyId` and `plansByPartyId` for lists, `response`/`listedResponse` for the cut view), over `PartyPlanRepository` (`findByPartyUuid`, `findAllByPartyIdIn`); writes lock with `findForUpdateByPartyUuid`
- 수용 기준:
  - V60 applies on MySQL; the old columns are still present and unmapped; `party_plan` rejects a second row for one party (`uk_party_plan_party`), a row without a party, and a row with both place refs; same place CHECK on `party_plan_marker`
  - A party plan's uuid on any `/plans` route → 404 (it is not a `plan` row); personal plan routes and their owner checks are unchanged
- 수용 테스트 ID: AT-001
- 테스트:
  - New `src/dockerTest/.../party/PartyPlanSchemaDockerTest.kt`: no existing test runs V60 against MySQL; H2 builds the schema from annotations and cannot catch a migration that differs (CHECKs, unique, dropped columns)
  - `party/PartyOwnedPlanIntegrationTest.kt` (REQ-002, real repositories, C-r1-03): the linking user calls `GET`, `PUT`, `DELETE /plans/{partyPlanUuid}` and `GET`, `PUT /plans/{partyPlanUuid}/markers` → 404 each; `GET /users/me/plans` lists only the source
  - `plan/MarkerPlaceRefIntegrationTest.kt` as it is (personal markers keep their place-ref behavior through `MarkerFields`)

### REQ-002 Linking a plan copies it into the party (SC1, SC2, SC7)

- 요구사항:
  - `PlanCopy` (moved to `party.plan`): `PlanCopy.toParty(source: Plan, cut: GetPlanResponse, party: Party, placeOf)` → `PartyPlan` + `PartyPlanMarker`s: header fields from the source, markers from the cut (the party's dates, dayNum counted from the party's first day), no memos
  - `PartyInfoService.createParty`: with `planUuid`, `findOwnedPlan` (caller's own personal plan, else 403 `PlanUpdateAccessDeniedException`), read source + markers in this transaction, cut to the request's itinerary, save party, then the party plan and its markers. Idempotent replay returns the stored party (no second copy)
  - `PartyInfoService.updatePartyInfo` (party row lock held, existing check order kept, plan step after `applyInfo`): `planUuid` is
    - the current party plan's uuid → keep it
    - null → delete the party plan (markers, then row); the post's `isPlanPublic` is cleared as today
    - anything else → must be the caller's own personal plan (a party plan uuid is not a `plan` row → 404 `PlanNotFoundException`, another user's plan → 403); the old party plan is deleted (markers, then row) and a new copy over the party's new itinerary is saved; the post's `isPlanPublic` is kept as it was (requested value, else the current one, else private), as a switch between two plans does today
  - The copy reads the source plan and its markers in one transaction (REPEATABLE READ snapshot), so a concurrent replace on the source is seen whole or not at all; the source is never written
  - `Post.followPartyPlan(partyHasPlan: Boolean, requestedPublic: Boolean?)` keeps its name and today's visibility rules (kept while a plan stays, private when newly attached, null when removed). `PostService.createPost` and `updatePost` both learn whether the party has a plan from `PartyPlanReader` (C-r1-04): a post of a party without a plan keeps `isPlanPublic` null whatever the request says
  - Party responses' `planUuid` (`GetPartyResponse`, `GetMyPartyResponse`, `CreatePartyResponse`, `UpdatePartyResponse`) and post responses' `planUuid` = the party plan's uuid; lists batch-load party plans by party ids (`findAllByPartyIdIn` + `associateBy`), never per row
- 수용 기준:
  - After create or update with a personal `planUuid`: a `party_plan` row for the party with the source's header, markers = the source's markers inside the party's dates, no memos; party and post responses show its uuid; the source plan and markers unchanged
  - Editing or deleting the source afterwards changes nothing visible through the party; editing the party plan changes nothing in the source
  - Re-sending the party plan uuid keeps it; switching replaces it; clearing deletes it and its markers
  - Another user's plan → 403; a party plan uuid of another party → 404
- 수용 테스트 ID: AT-002
- 테스트:
  - The existing post update test (`post/` update-post spec) changed: `isPlanPublic = true` on a party without a plan stays null (C-r1-04)
  - `party/PlanCopyTest.kt` changed: the existing cut-to-copy case asserts a party plan for the party, no memos
  - `party/CreatePartyTest.kt` changed: the existing create-with-plan case asserts a party plan is saved, not a link to the source
  - `party/UpdatePartyPlanSyncTest.kt` changed: replace, keep and null cases assert copy creation, old copy deletion, post visibility
  - `party/PartyPlanOwnershipTest.kt` changed: "another user's plan → 403" kept; the delegated-host case re-sends the party plan uuid; add "another party's plan uuid → 404"
  - New `party/PartyOwnedPlanIntegrationTest.kt` (HTTP over H2, real repositories): link → copy; edit and delete the source → party view unchanged; edit the party plan → source unchanged; switch and clear leave no old rows; party and post list responses carry the party plan uuid. No existing test runs the link, the source and the copy end to end; the unit tests above mock the repositories

### REQ-003 Party plan routes for the current host (SC4)

- 요구사항:
  - New `party/plan/PartyPlanService.kt` and routes on `PartyController`:
    - `PUT /parties/{partyUuid}/plan` body `party/plan/UpdatePartyPlanRequest(title, location, centerLat, centerLng, regionCode, placeId, tourContentId)` (same validation as those fields of `UpdatePlanRequest`) → `GetPlanResponse` of the party plan (party's period, `userUuid` null, no memo)
    - `PUT /parties/{partyUuid}/plan/markers` body `ReplaceMarkersRequest { markers: List<CreateMarkerRequest> }`, the personal route's own wrapper and limits (200 markers); a `memo` in the body is ignored → `List<MarkerResponse>`
  - Order in both: party row lock (`partyRepository.lockByUuid`) → current host (`UserParty.isCurrentHost`, else 403 `PartyUpdateAccessDeniedException`) → `Party.requireNotCompleted()` (409 `PARTY_COMPLETED`) → the party plan (else 404 `PlanNotFoundException`) → for markers, party plan row lock (`findForUpdateByPartyUuid`) then build, delete, save. Lock order party → party plan; completion takes the same party lock, so no write lands on a completed party
  - Period and markers (C-r1-02, human decision): a party plan's period is the party's current itinerary; reads keep `PlanPartyWindow.cut` (shown day from the marker date, day 1 = the party's first KST day). A party date change never deletes markers; markers outside the new dates are hidden on read and shown again when the dates widen. Marker replace stores exactly the request's markers (like the personal route), so hidden markers are gone after a replace
  - `CompletedPartyWriteIntegrationTest` classifies both routes as blocked. `ApiErrorDocs` (C-r1-06): the "still allowed on a completed party" entry for plan edit, marker replace and plan delete is rewritten to say personal plan routes are not party writes (a party shows its own party plan), and the two party plan routes are listed as blocked with 409
- 수용 기준:
  - Current host edits the header and markers; another member, a non-member, a former host → 403; completed party → 409; party without a plan → 404
  - After a host hand-over the new host can edit at once
  - Party dates shrink → outside markers hidden, still stored; dates widen → shown again; shrink then replace → only the replaced set remains
- 수용 테스트 ID: AT-003
- 테스트:
  - New `party/plan/PartyPlanServiceTest.kt` (Kotest BehaviorSpec, mockk): host, non-host, completed, no-plan for both routes. No existing test covers these routes
  - `party/CompletedPartyWriteIntegrationTest.kt` changed: two BLOCKED entries
  - `config/ApiErrorDocsIntegrationTest.kt` changed if it pins the allowed or blocked lists, otherwise as it is
  - `party/PartyOwnedPlanIntegrationTest.kt` (REQ-002) also covers host edit over HTTP and the shrink / widen / replace sequence above. The hand-over case (the new host edits at once, the old host gets 403, the party plan uuid stays) is in `party/PartyExitIntegrationTest.kt`, changed, which already runs the hand-over over HTTP

### REQ-004 Reads use the party plan; snapshot, hand-over and detach removed (SC5, SC6, SC9)

- 요구사항:
  - `GetPlanResponse.ofParty(partyPlan, party, markers, region)`: period = the party's itinerary, `userUuid` null (field becomes `UUID?`), memo null, favorite false
  - `GET /parties/{uuid}/plan` (`PartyService.getPartyPlan`): access = JOINED member or the party's post `isPlanPublic` (unchanged), always `PlanPartyWindow.cut`; no snapshot branch, no owner shortcut
  - Post responses (`PostService.resolvePlanView`): `isPlanPublic` → the party plan cut to the party's itinerary for every viewer; lists keep `markers = []`. `PlanPartyWindow.forViewer` removed
  - `GetPartyResponse.planSnapshot` removed; `completeParty` writes no snapshot
  - `PartyPlanHandover` deleted; `PartyExitProcessor` no longer calls it (the party plan belongs to the party, a hand-over changes nothing)
  - `PlanService.deletePlan` no longer detaches; `PartyRepository.detachPlan`, `PostRepository.detachPlan` removed
  - Admin `GET /parties/plan/{planUuid}` finds the party of a party plan uuid (empty for a personal plan uuid), as the intent scope keeps it; covered by `PartyOwnedPlanIntegrationTest` (C-r1-05)
  - `PartyBulkDeleter.deleteAll`: party plan markers, then party plans of the deleted parties, before the parties (FK order)
- 수용 기준:
  - A completed party and its public post show the party plan cut to the party's dates, memo-free, for every allowed viewer, the linking user included
  - A hand-over creates or changes no plan row
  - A party removed by the bulk delete leaves no party plan or marker
- 수용 테스트 ID: AT-004
- 테스트:
  - `party/PartyPlanViewTest.kt` changed: "owner gets it whole" becomes "the linking user gets the cut view"; add a completed-party case
  - `post/GetAllPostsPlanResolutionTest.kt` changed: completed-party case reads the party plan
  - `plan/PlanPartyWindowTest.kt` changed: `forViewer` cases removed (the cut cases that remain hold their checks)
  - `plan/PlanPartyWindowIntegrationTest.kt` changed: two parties linking one plan get two party plans; the "snapshot stored before this change" case removed (behavior removed by the approved scope)
  - `party/PartyExitIntegrationTest.kt`, `user/WithdrawalPartyExitIntegrationTest.kt`, `party/support/PartyExitSeeder.kt`, `PartyExitProbe.kt` changed: hand-over keeps the party plan; lone-host deletion removes it
  - `src/dockerTest/.../party/PlanSnapshotSizeDockerTest.kt` removed (snapshot column gone); `src/dockerTest/.../plan/PlanDeleteCompletedPartyDockerTest.kt` removed (detach gone); `PartyAggregateDeadlockDockerTest`, `WithdrawalApproveRaceDockerTest`, `WithdrawalPartyExitFreshReadDockerTest` changed only where they set up party plans or the plan-switch ↔ delete case

### REQ-005 Personal plan list and withdrawal purge (SC8)

- 요구사항:
  - `PlanSummaryResponse.recruitStatus`, `PlanRecruitStatus`, `PlanService.resolveRecruitStatuses`, `PostRepository.findAllByPlan_UuidIn` removed
  - `PlanRepository.findUnlinkedIdsByOwnerIdIn` → `findIdsByOwnerIdIn` (no party or post links a personal plan any more)
- 수용 기준: `GET /users/me/plans` items carry no `recruitStatus` and never a party plan; purge deletes every plan of the purged users
- 수용 테스트 ID: AT-005
- 테스트: `plan/PlanServiceTest.kt` changed (`getMyPlans` case); `user/WithdrawnUserActivityPurgerTest.kt` changed (renamed call)

### REQ-006 Rules and docs

- 요구사항: `.claude/rules/party.md`, `.claude/rules/post-plan.md`, `.claude/rules/user.md` rewritten for the party plan entity (no snapshot, no hand-over copy, no detach, no post plan link, party plan routes, lock order party → party plan, completed party blocks party plan writes, personal plan writes still allowed on a completed party's former source)
- 수용 기준: no rule file describes the removed snapshot, hand-over copy, detach or post plan link as current behavior
- 수용 테스트 ID: AT-006
- 테스트: `./gradlew build` convention checks as they are

## 확정 인터페이스

### API 시그니처·DTO

- New `PUT /parties/{partyUuid}/plan` (`UpdatePartyPlanRequest` → `GetPlanResponse`), `PUT /parties/{partyUuid}/plan/markers` (`ReplaceMarkersRequest { markers: List<CreateMarkerRequest> }` → `List<MarkerResponse>`)
- `GetPlanResponse.userUuid`: `UUID?` (null for a party plan)
- Removed fields: `GetPartyResponse.planSnapshot`, `PlanSummaryResponse.recruitStatus`
- Party and post responses' `planUuid` = the party plan's uuid; `UpdatePartyInfoRequest.planUuid`, `CreatePartyRequest.planUuid` keep their names (personal plan to copy, or the current party plan uuid to keep)

### DB 스키마

- `V60__party_owned_plan.sql`: create `party_plan`, `party_plan_marker` (constraints above). `party.plan_id`, `post.plan_id`, `party.plan_snapshot` stay unmapped until a later contract migration (follow-up)

## 마일스톤

1. REQ-001 schema, entities, shared superclasses
2. REQ-002 link copies, response planUuid with batch loading
3. REQ-003 party plan routes
4. REQ-004 reads, removals
5. REQ-005 list and purge
6. REQ-006 rules; full `./gradlew test` and `./gradlew dockerTest`

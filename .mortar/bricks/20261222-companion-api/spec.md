# Spec

Terms: "legacy party uuid" = `post.legacy_party_uuid`, the id the old `/parties/{partyUuid}` routes take. "Hidden draft" = a post with `hidden = true`; after this brick only the old `POST /parties` makes one (never published yet, host only). "Post uuid" = `post.uuid`. `B/` = `src/main/java/com/dogGetDrunk/meetjyou/`, `T/` = `src/test/java/com/dogGetDrunk/meetjyou/`, `D/` = `src/dockerTest/java/com/dogGetDrunk/meetjyou/`.

Structure (intent, option A): new routes translate the post uuid to the legacy party uuid once, at the controller, then call the existing service methods. Old routes and their service code paths stay as they are, except where a shared route's meaning changes (`POST /posts`, `PUT /posts/{postUuid}`, `DELETE /posts/{postUuid}`). Where an old service method returns an old DTO, the service gains a sibling method for the new DTO that shares a private loader (controllers never call `.of()`).

## 요구사항

### REQ-001 Post uuid entry (AC19)

- 요구사항: `B/companion/CompanionRouteResolver` (`@Component`): `legacyPartyUuidOf(postUuid): UUID` = `postRepository.findLegacyPartyUuidByVisibleUuid(postUuid) ?: throw PostNotFoundException(postUuid)`. New `PostRepository` query: `select p.legacyPartyUuid from Post p where p.uuid = :uuid and p.hidden = false` (scalar, no entity load)
  - Called only from the new controller, never inside a service transaction: services whose first read must be the post lock (`requestJoinParty`, `createPost`, `cancelJoinRequest`) open their own transaction after it returns. The query runs in the repository's own read-only transaction
  - Why safe: the legacy party uuid never changes, and after REQ-004 a visible post never turns hidden again. A post deleted between the translation and the service call makes the service answer as the old route does for a missing party (404 `PARTY_NOT_FOUND`, or 403 where the old method reads the membership first)
- 수용 기준: AC19
- 수용 테스트 ID: AT-001
- 테스트: new `T/companion/CompanionRouteIntegrationTest` (HTTP): every new `{postUuid}` route with an unknown uuid, a hidden draft's post uuid called by its own host, and a legacy party uuid → 404 `POST_NOT_FOUND`. New because no existing test calls these routes

### REQ-002 New companion routes under the post (AC7, AC8, AC9, AC10, AC11, AC16)

- 요구사항: new `B/companion/CompanionController`, `@RequestMapping("/posts/{postUuid}")`, path variable named `postUuid` (the completed-write classification collects routes by that name). Each route = `resolver.legacyPartyUuidOf(postUuid)` then the same service method the old route calls, same status code:

  | New route | Old route | Service | Response |
  |---|---|---|---|
  | `POST /join-requests` | `POST /parties/{partyUuid}/join-requests` | `requestJoinCompanion` (new sibling of `requestJoinParty`) | `JoinCompanionResponse(postUuid, status)` (new) |
  | `DELETE /join-requests/me` | `DELETE .../join-requests/me` | `cancelJoinRequest` | 204 |
  | `GET /join-requests` | `GET .../join-requests` | `getCompanionJoinRequests` (new sibling) | `CompanionJoinRequestsResponse(postUuid, requests: List<CompanionJoinRequest>)` (new, no `partyUuid`, no `requestedAt`) |
  | `POST /join-requests/{applicantUuid}/approve` | same | `approveJoinRequest` | 204, no body (as old) |
  | `POST /join-requests/{applicantUuid}/reject` | same | `rejectJoinRequest` | 204, no body (as old) |
  | `GET /members` | `GET .../members` | `getCompanionMembers` (new sibling) | `List<CompanionMemberResponse>` (new, no deprecated `joinedAt` alias) |
  | `POST /members/{targetUserUuid}/ban` | same | `banMember` | 204, no body (as old) |
  | `POST /leave` | `POST .../leave` | `CompanionExitService.leaveParty` | 204, no body (as old) |
  | `POST /complete` | `POST .../complete` | `completeParty` | 204, no body (as old) |
  | `GET /plan` | `GET .../plan` | `getPartyPlan` | `GetPlanResponse` |
  | `PUT /plan` | `PUT .../plan` | `CompanionPlanService.updatePlan` | `GetPlanResponse` |
  | `PUT /plan/markers` | `PUT .../plan/markers` | `replaceMarkers` | `List<MarkerResponse>` |
  | `GET /plan/notice` | `GET .../plan/notice` | `CompanionPlanNoticeService.getCompanionNotice` (new sibling) | `CompanionNoticeResponse(postUuid, content)` (new) |
  | `PUT /plan/notice` | `PUT .../plan/notice` | `updateCompanionNotice` (new sibling) | `CompanionNoticeResponse` |

  - Not mirrored: `GET /parties/{uuid}` (→ `GET /posts/{uuid}`), `PUT /parties/{uuid}` (→ `PUT /posts/{uuid}`, REQ-005), `PATCH /parties/{uuid}` (no name), party image routes and `PUT /parties/{uuid}/img/confirm` (the post image routes exist; confirm only checks the host today)
  - New DTOs live in `B/companion/dto/` and carry no party name, party image, legacy party uuid or deprecated alias key. The sibling service methods share the old method's private loader and differ only in the final `.of()`; every gate (lookups, host or member checks, order) stays in the shared part
  - `CompletedPartyWriteIntegrationTest`: every new write route classified with the same rule as its old route (blocked for its normal caller → 409 `PARTY_COMPLETED`, or allowed with the same reason)
  - `ApiErrorDocs` and `@Operation` text for every new route, worded with '동행' and '호스트'
- 수용 기준: AC7, AC8, AC9, AC10, AC11, AC16
- 수용 테스트 ID: AT-002
- 테스트: AC16 existing `T/companion/CompletedPartyWriteIntegrationTest` changed (new entries in `BLOCKED`/`ALLOWED`; its route-set equality already fails until they exist). AC7, AC8, AC10, AC11 the new `CompanionRouteIntegrationTest`: one case per route group runs the same scenario through the old and the new route on two identical companions and compares status, error code and the resulting rows and notifications (the old-route behavior itself stays pinned by the existing tests). Every new route with a body is also checked to have no `partyUuid`, `partyName`, `name` or `imageState` key anywhere in its JSON (C-r1-02). New because no existing test calls the new paths. AC9 new `D/companion/CompanionRouteRaceDockerTest`: complete and join request at once through the new routes, both orders (MySQL; H2 is READ COMMITTED). Existing `JoinRequestRaceDockerTest` stays as it is for the old route

### REQ-003 One-request create on `POST /posts` (AC1, AC2, AC3, AC4)

- 요구사항: `CreatePostRequest.partyUuid` becomes `UUID?` and gains `companion: CompanionInfoRequest?`. Exactly one of the two (class-level `@AssertTrue`, `@JsonIgnore`, 400 `INVALID_INPUT_VALUE` otherwise)
  - `CompanionInfoRequest` (new, `B/companion/dto/`): `capacity` (`@Min(1)`, `@Max(MAX_CAPACITY)`), `itinStart`, `itinFinish`, `location` (`@NotBlank`, `@Size(max = TravelDestination.NAME_MAX_LENGTH)`), `regionCode`, `placeId`, `tourContentId`, `planUuid`, finish-after-start `@AssertTrue`. Same field names and limits as `CreatePartyRequest`/`UpdatePartyInfoRequest`, so the app sends one shape for create and edit. `@field:Valid` on the nested field
  - `partyUuid` present → today's publish flow, unchanged
  - `companion` present → `PostService.createCompanionPost` in one transaction: validate key length → current user → key replay (scope `CREATE_POST`, resource = post uuid) → start not in the past (`PartyInfoLimits.isStartInPast` → 400, same message as `POST /parties`) → owned plan (`PlanNotFoundException` 404 / `PlanUpdateAccessDeniedException` 403, before any write) → save a **visible** post (`Post` built like `CompanionInfoService.buildParty` but title/content/isInstant from the request, `hidden = false`) → plan copy (`CompanionPlanLinker.copyInto`) → HOST member → chat room → `followPlan(hasPlan, isPlanPublic)` → companion spec → key record. Building the post, plan copy, member and room moves into one shared `CompanionCreator` used by both `CompanionInfoService.createParty` (hidden) and this path (visible), so the two cannot drift
  - Response: `CreatePostResponse`, 200, same JSON as today (shared response keeps `partyUuid`/`partyName`, intent)
  - No notification: neither old create step sends one today (`PARTY_CREATED` has no sender, C-r1-03)
  - Docs: `ApiErrorDocs` and `@Operation` for `POST /posts` list both body shapes and the errors 400 (both or neither of `partyUuid`/`companion`, invalid companion fields, start in the past), 403 and 404 for the plan, plus today's (C-r1-08)
  - Same-key race: no lock (a new row); the loser fails on the key's unique index and `PostController` resolves it through `resolveAfterConflict` as today (scope `CREATE_POST`, post uuid)
- 수용 기준: AC1, AC2, AC3, AC4
- 수용 테스트 ID: AT-003
- 테스트: AC4 existing `CreatePostOnPartyTest`, `PostIdempotencyIntegrationTest`, `CreatePartyIntegrationTest` as they are. AC1, AC2, AC3 new `T/post/CreateCompanionPostIntegrationTest` (HTTP: rows, lounge listing, each invalid input against the same input on `POST /parties`, key replay and conflict). New because the existing create tests all go through `partyUuid`. `CreatePostIdempotencyTest` (unit) changed only if the request constructor change breaks it

### REQ-004 `DELETE /posts/{postUuid}` deletes the companion (AC12, AC13, AC14, AC15)

- 요구사항: `CompanionExitService.deleteCompanion(postUuid)`, `@Transactional`, called by `PostController.deletePost` (replaces `PostService.deletePost`):
  1. `postRepository.lockVisibleByUuid(postUuid) ?: throw PostNotFoundException` — the transaction's first read
  2. `companionMemberRepository.lockAllByPartyUuidInAndMemberStatus([legacy], JOINED)` — the transaction's first read of those memberships (the batch lock takes no refresh, so no plain membership read may come before it, C-r1-01)
  3. the caller is not a current host among the locked rows → 403 `PostUpdateAccessDeniedException` (today's DELETE gate, now decided on locked rows)
  4. `post.requireNotCompleted()` → 409 `PARTY_COMPLETED`
  5. any locked JOINED member other than the caller → 409 new `COMPANION_HAS_MEMBERS` (`CompanionHasMembersException`, message "동행에 다른 멤버가 있어 삭제할 수 없어요")
  6. `processor.exit(host, [post], joined)` (classifies it as a deletion: in-progress host alone) and `events.finish(host, outcome, ChatAccessRevocationReason.COMPANION_DELETED)`
  - Same lock order as the leave API's actual code (`CompanionExitService.leaveParty`: post → JOINED memberships → pending applications inside `CompanionExitProcessor`). Every step after the post lock waits behind it, so a concurrent approve (post → application → membership insert) is serialized on the post row and then finds no post or no host membership (AC15). The withdrawal's different order exists because it locks posts chosen from a plain snapshot; the delete locks its one post first
  - `CompanionExitEvents.finish(leaver, outcome, revokeChatAccess: Boolean)` becomes `finish(leaver, outcome, revocation: ChatAccessRevocationReason?)`: leave passes `MEMBER_LEFT`, withdrawal `null`, delete `COMPANION_DELETED`. New enum value `COMPANION_DELETED` in `ChatAccessRevocationReason`
  - Removed: `PostService.deletePost`, `Post.hide`, anything only they used. `Post.publish` and `hidden` stay for the old two-step create
  - `ErrorCodeStatusTest` gets `COMPANION_HAS_MEMBERS` → 409; `ApiErrorDocs` for `DELETE /posts/{postUuid}` lists 403, 404, 409 `PARTY_COMPLETED`, 409 `COMPANION_HAS_MEMBERS`
- 수용 기준: AC12, AC13, AC14, AC15
- 수용 테스트 ID: AT-004
- 테스트: new `T/companion/CompanionDeleteIntegrationTest` (HTTP; reuses `CompanionExitSeeder`): the gate table (AC12, AC13) and the full delete with 0 and 2 pending applicants, a chat room with messages, a plan copy with markers (AC14; rows, notifications, image event, close reason, then 404 on `GET /posts/{uuid}` and `GET /parties/{legacy}`). New because `CompanionExitIntegrationTest` reaches the deletion only through leave. AC15 new `D/companion/CompanionDeleteApproveRaceDockerTest` (both orders). Changed: the existing tests that pinned DELETE as hiding — `HiddenPostIntegrationTest` (its delete-then-publish-again cases go; the hidden-draft cases from `POST /parties` stay), `PostHostAuthorizationTest`, `DeletedImageCleanupIntegrationTest` (delete path), `CompanionExitIntegrationTest` only if it asserts the leave close reason through the changed `finish` signature. Locked `HiddenPostAcceptanceTest` (data-move) pins DELETE as hiding: raised as a dispute after the tester's first run, not edited

### REQ-005 `PUT /posts/{postUuid}` takes the companion info (AC5, AC6)

- 요구사항: `UpdatePostRequest` gains `companion: CompanionInfoRequest?` (`@field:Valid`). `PostService.updatePost` after its existing post lock → current host → not completed: when `companion != null`, run the same steps as the party-info update, in the same order (changed start not in the past → `capacity >= joined` → plan change → destination → apply), then the post fields, then `followPlan(hasPlan, isPlanPublic)`. Absent → today's behavior (post fields only)
  - The party-info steps move from `CompanionInfoService.updatePartyInfo` into a shared `CompanionInfoApplier.apply(post, info, userUuid): CompanionPlan?` (post already locked, host and completed already checked by the caller). `updatePartyInfo` keeps its own lock and checks and calls it, so the old route's order and error codes stay. `UpdatePartyInfoRequest` and `CompanionInfoRequest` map to one internal `CompanionInfo` value
  - A companion field at the top level of the body (any of `capacity`, `itinStart`, `itinFinish`, `location`, `regionCode`, `placeId`, `tourContentId`, `planUuid` present as a key, a null value included, with or without `companion`) → 400 `INVALID_INPUT_VALUE`, nothing written, so a misplaced value never looks saved. Every other unknown key stays ignored as today. This holds for `PUT /posts/{postUuid}` only (human decision, acceptance-tests-r1 Q1)
  - A partial `companion` object fails bean validation → 400, nothing written. `planUuid` absent or null in a present `companion` → the copy is removed (the party-info update's rule)
  - Response `UpdatePostResponse` (shared, same JSON); `planUuid` reflects the plan change
  - Docs: `ApiErrorDocs` and `@Operation` for `PUT /posts/{postUuid}` list the `companion` object and its errors: 400 (partial object, a companion field outside `companion`, finish before start, changed start in the past), 409 `PARTY_CAPACITY_BELOW_JOINED`, 403 and 404 for the plan, plus today's (C-r1-08)
- 수용 기준: AC5, AC6
- 수용 테스트 ID: AT-005
- 테스트: existing `UpdatePartyInfoTest`, `UpdatePartyPlanSyncTest`, `PostPartySyncIntegrationTest` as they are (old route through the shared applier). AC6 old body: existing `UpdatePostCompPreferenceIntegrationTest`/`PostHostAuthorizationTest` as they are plus one new case in the new `T/post/UpdatePostCompanionInfoIntegrationTest`, which also covers AC5 (each gate) and the partial body. New because no test sends companion fields to `PUT /posts`

### REQ-006 Lists by post (AC18, AC25)

- 요구사항: new routes, each the same query as its old route plus `post.hidden = false`, same sort translation (`LegacyPartySort`), new DTO `CompanionSummaryResponse` (post uuid, title, itinerary, destination, region, place, tour id, joined, capacity, progress, recruitment status, created/last-edited, plan uuid) and `MyCompanionResponse` (that plus room uuid, role, `appliedAt`):
  - `GET /users/me/companions` (`UserController`) ← `/users/me/parties`
  - `GET /admin/companions`, `GET /admin/users/{userUuid}/companions`, `GET /admin/plans/{planUuid}/companions` (new `CompanionAdminController`, each `@PreAuthorize("hasAuthority('ADMIN')")`) ← `/parties`, `/parties/user/{userUuid}`, `/parties/plan/{planUuid}`
  - New repository variants filter `hidden = false` in the query (count included), never in memory
- 수용 기준: AC18, AC25
- 수용 테스트 ID: AT-006
- 테스트: new `T/companion/CompanionListIntegrationTest` (same companions and order as the old route, a hidden draft absent, no party keys, admin-only 403, and after `PATCH /posts/{uuid}/status` the changed `recruitmentStatus` in the new lists: AC28, C-r1-04). AC25 existing `WithdrawalCompanionExitIntegrationTest`, `WithdrawnUserPurgeIntegrationTest`, `PostAuthorSummaryIntegrationTest`, `ChatConnectEntryIntegrationTest` as they are

### REQ-007 Post uuid in chat responses and events (AC20, AC29)

- 요구사항:
  - `ChatRoomSummaryResponse` and `ChatRoomResponse` gain `postUuid: UUID?` = `post.publicUuid` (null for a hidden draft). `partyUuid`, `partyName` stay
  - `ChatRoomEvent` gains `postUuid: UUID?`. `ChatRoomEventBroadcaster` methods take the `Post` (or both uuids) instead of `partyUuid` alone; the read-updated event's lookup `findPartyUuidByRoomUuid` becomes a projection of both uuids (one query, as today)
- 수용 기준: AC20, AC29
- 수용 테스트 ID: AT-007
- 테스트: changed `T/chat/ChatUnreadAggregationIntegrationTest` (room list: one more field) and `ChatMessageResponseTest`/broadcaster unit tests whose constructor calls change. New `T/chat/ChatRoomPostUuidIntegrationTest` for the event payloads over STOMP (approve, ban, leave, complete, read) and the draft's null. New because no existing test reads `postUuid` from these

### REQ-008 Push data and wording (AC21, AC22, AC23)

- 요구사항:
  - One builder `B/companion/CompanionPushData.of(post, type)` = `type`, `partyUuid` (legacy), `partyName` (title), plus `postUuid` when the post is visible. Every `PARTY_*` push built in `CompanionService` (request, accept, member joined, reject, auto-reject) and `CompanionExitEvents` (delegated, deleted) uses it, so no site can drop the new key
  - Wording (`PartyTemplates.kt`, `PartyCreatedTemplate.kt`): '파티' → '동행', '파티장' → '호스트', name slot = post title (already). Titles: `[동행 참여 요청]`, `[동행 참여 신청 승인]`, `[동행 참여 신청 거절]`, `[동행 참여 신청 마감]`, `[새 동행 멤버]`, `[호스트 위임]`, `[동행 삭제]`, `[새 동행 생성]`. Bodies: "'{제목}' 동행의 호스트가 되었어요." (fallback "동행의 호스트가 되었어요."), "'{제목}' 동행이 삭제되어 신청이 취소되었어요." (fallback "동행이 삭제되어 신청이 취소되었어요."), "{제목} 동행이 생성되었어요." (fallback name "동행"); the others already say 동행
  - Notification center: received and sent lists already name the post title and carry `postUuid`; only the `@Operation` descriptions change '파티' → '동행'
- 수용 기준: AC21, AC22, AC23
- 수용 테스트 ID: AT-008
- 테스트: new `T/notification/template/CompanionTemplateWordingTest` (every `PARTY_*` template, with and without the title: no '파티', expected text). Changed: existing tests asserting the old text (`CompanionExitIntegrationTest`, `CompletionAutoRejectIntegrationTest` and any other found by `grep '파티' src/test`, listed in result). AC21 changed `CompanionNotificationAcceptanceTest` is locked: the new key goes in the new `CompanionRouteIntegrationTest` notification checks. AC23 existing `NotificationCenterServiceTest`, `GetMyApplications*` as they are

### REQ-009 Unchanged behavior (AC17, AC24, AC26, AC27, AC28)

- 요구사항: no code change for these beyond the above; they pin that the shared routes keep their gates through this brick
- 수용 기준: AC17, AC24, AC26, AC27, AC28
- 수용 테스트 ID: AT-009
- 테스트: existing, as they are: AC17 `ChatIntegrationTest` completed-room case; AC26 `PostDetailConnectionIntegrationTest`, `GetAllPostsPlanResolutionTest`; AC27 `ImageParConnectionIntegrationTest` and post image route cases in `CompletedPartyWriteIntegrationTest`; AC28 `UpdatePostStatusServiceTest`, `PostPartySyncIntegrationTest`; AC24 the full `./gradlew test` and `dockerTest` suites with the changed-test list in result
- dockerTest: the gate runs `./gradlew test build` only. AC9, AC15 and the dockerTest half of AC24 are checked by `./gradlew dockerTest` run locally when Docker is available, and always by the required CI check on the PR; result names which (C-r1-06)
- Locked acceptance tests of `20261222-companion-data-move` that pin the old DELETE meaning (`HiddenPostAcceptanceTest`) are disputed in `decisions.md` right after this brick's tester run, before code; any other locked test the run shows red against an intent case follows the same path (C-r1-05)

### REQ-010 Rules and docs

- 요구사항: `.claude/rules/party.md` and `post-plan.md`: delete meaning (DELETE = companion deleted with the gate; `Post.hide` gone; a companion is hard-deleted by `CompanionBulkDeleter` through leave, withdrawal or DELETE) and the delete's lock order (post → JOINED memberships → pending applications, no plain membership read first), the new route family and its resolver, hidden = draft only. `chat.md`: `COMPANION_DELETED` close reason. No line-number references

## 확정 인터페이스

### API 시그니처·DTO

- `POST /posts` body: `{ partyUuid?: UUID, companion?: CompanionInfoRequest, title, content, isInstant, companionSpec?, isPlanPublic? }`, exactly one of `partyUuid`/`companion`. Header `Idempotency-Key` optional. 200 `CreatePostResponse` (unchanged JSON)
- `PUT /posts/{postUuid}` body: `UpdatePostRequest` + `companion?: CompanionInfoRequest`. 200 `UpdatePostResponse` (unchanged JSON). A `CompanionInfoRequest` field name as a top-level key → 400 `INVALID_INPUT_VALUE`
- `CompanionInfoRequest { capacity: Int, itinStart: Instant, itinFinish: Instant, location: String, regionCode?: String, placeId?: Long, tourContentId?: String, planUuid?: UUID }`
- `DELETE /posts/{postUuid}`: 200 with an empty body (as today). 403 not current host, 404 unknown/hidden, 409 `PARTY_COMPLETED`, 409 `COMPANION_HAS_MEMBERS`
- `/posts/{postUuid}/...` routes and DTOs: REQ-002 table
  - `JoinCompanionResponse { postUuid: UUID, status: String }`
  - `CompanionJoinRequestsResponse { postUuid: UUID, requests: [ { userUuid, nickname, hasProfileImage, isWithdrawn, applicationNote?, appliedAt } ] }`
  - `CompanionMemberResponse { userUuid, nickname, hasProfileImage, isWithdrawn, role, appliedAt }`
  - `CompanionNoticeResponse { postUuid: UUID, content: String? }`
- `GET /users/me/companions`, `GET /admin/companions`, `GET /admin/users/{userUuid}/companions`, `GET /admin/plans/{planUuid}/companions`: `Page<MyCompanionResponse>` / `Page<CompanionSummaryResponse>`
  - `CompanionSummaryResponse { postUuid, title, itinStart, itinFinish, destination, region, place?, tourContentId?, joined, capacity, progressStatus, recruitmentStatus, createdAt, lastEditedAt, planUuid? }`
  - `MyCompanionResponse` = `CompanionSummaryResponse` fields + `roomUuid`, `role`, `appliedAt`
- `ChatRoomSummaryResponse`, `ChatRoomResponse`, `ChatRoomEvent`: + `postUuid: UUID?`
- Push data of `PARTY_*`: + `postUuid` (absent for a hidden draft)
- `ChatAccessRevocationReason.COMPANION_DELETED` (STOMP close reason)
- `ErrorCode.COMPANION_HAS_MEMBERS` (409)

### DB 스키마

- No change. `IdempotencyScope` is stored as text and gains no value (the new create uses `CREATE_POST`)

## 마일스톤

1. REQ-004 delete and REQ-005 applier refactor (shared routes' meaning; old routes must stay green)
2. REQ-003 create
3. REQ-001 resolver, REQ-002 routes and DTOs, REQ-006 lists
4. REQ-007 chat, REQ-008 push
5. REQ-010 rules and docs, result

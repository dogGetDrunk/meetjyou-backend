# Spec

Terms: "hidden post" = a post row with `hidden = true` (mission document: "초안 모집글"). "Legacy party uuid" = the uuid the old `/parties/{partyUuid}` routes take, stored on the post. Source root `src/main/java/com/dogGetDrunk/meetjyou/` is written as `B/`.

Test sources: `T/` = `src/test/java/com/dogGetDrunk/meetjyou/`, `D/` = `src/dockerTest/java/com/dogGetDrunk/meetjyou/`. `./gradlew test build` runs `T/`; `./gradlew dockerTest` (MySQL containers) runs `D/` and is required in CI.

## 요구사항

### REQ-001 Migration (AC1, AC2, AC3)

- 요구사항: one Flyway file `V62__companion_on_post.sql` (renumbered to base's last + 1 at each base merge). No copy, no re-run support. Steps, in this order:
  1. Delete rows: `comp_preference`, `post_view_counts`, `post_view_logs`, `post`, then `idempotency_key` rows with scope `CREATE_PARTY` or `CREATE_POST`. `CREATE_PLAN` keys, `user`, `plan`, `marker`, `notification*` are not touched
  2. `DROP TABLE chat_participant, chat_message, chat_room, party_plan_marker, party_plan, party_application, user_party` (children first)
  3. Drop the foreign keys of `post.party_id` and `post.plan_id` by looking their names up in `information_schema.KEY_COLUMN_USAGE`: `GROUP_CONCAT` of every matching `DROP FOREIGN KEY` into one prepared `ALTER TABLE`, or `DO 0` when there is none, so zero, one or several keys all work. Then in one `ALTER TABLE post`: drop `uk_post_party`, `party_id`, `plan_id`, replace `idx_post_created_at` with `idx_post_hidden_created_at (hidden, created_at)`, add the new columns
  4. `DROP TABLE party` (takes `notice`, `plan_id`, `plan_snapshot`, `image_state` with it, #388)
  5. Create `companion_member`, `companion_application`, `companion_plan`, `companion_plan_marker`, `chat_room`, `chat_message`, `chat_participant`
- Why names are looked up and chat tables recreated: production was baselined at V1 (`baseline-version: 1`), so V1 did not run there and its auto-generated FK names are not proven to be `*_ibfk_N`. `DROP TABLE` needs no FK name. The indexes dropped by name come from migrations that did run in production (`idx_post_created_at` V27, `uk_post_party` V51). Rejected: `ALTER TABLE chat_room` to AUTO_INCREMENT (blocked by the child FKs, whose names would be needed)
- 수용 기준: AC1, AC2, AC3
- 수용 테스트 ID: AT-001
- 테스트: new migration test in `D/companion/` (migrate to V61, insert old rows by SQL, migrate to latest, compare), plus the same run on a schema whose `post.party_id` FK was renamed and whose `post.plan_id` FK was dropped before the migration. New because `PartyApplicationMigrationDockerTest` pins V56 only. That test, `PartyPlanSchemaDockerTest` and `PartyNoticeColumnDockerTest` are changed: the first targets V56 explicitly; the schema checks of the other two move to `companion_plan` (same checks: unique plan per parent, single-place CHECK, notice column). `TourContentRefSchemaDockerTest` and `RegionSchemaDockerTest` change too: their `party` checks move to `post` (single-place CHECK, region and place FKs, column widths) and to `companion_plan` and `companion_plan_marker`. The migration test also checks on MySQL that every constraint and index named under `### DB 스키마` exists and that `chk_post_single_place`, `chk_companion_plan_single_place` and `chk_companion_plan_marker_single_place` reject a row with both values

### REQ-002 Post is the root (AC3, AC4, AC14, AC18)

- 요구사항: `B/post/Post.kt` owns itinerary, destination, region/place/tour id, `joined`, `capacity`, `progressStatus`, `legacyPartyUuid`, `hidden`; `uuid` and `createdAt` become `var` with a non-public setter and a plain updatable column (no `updatable = false`; `@CreationTimestamp` goes, the constructor sets the time), because `hide()` and `publish()` write them. Stays `@DynamicUpdate`. `@Check chk_post_single_place` mirrors the migration for H2
  - Methods moved from `Party`: `complete()` (progress COMPLETED + status RECRUITMENT_COMPLETED), `requireNotCompleted()` (`PartyCompletedException(legacyPartyUuid)`), `applyInfo`, `travelDestination`, `applyTravelDestination`
  - `Post.hidden(...)` factory, `publish(author, title, content, isInstant)`, `hide()` (REQ-004). `showsPlan()` = not hidden and `isPlanPublic == true`
  - Times: `@UpdateTimestamp` goes. Each edit property (title, content, isInstant, isPlanPublic, status, progress, itinerary, capacity, destination, region, place, tour id) sets `lastEditedAt = now` in its setter only when the value really changes, which is what the annotation did for a dirty flush. `joined` does not (AC14). Hibernate uses field access, so loading never calls the setters. Rejected: bulk JPQL for `joined` (leaves the managed entity stale), an explicit `touch()` per service method (an unchanged PUT would move the time)
- Packages and classes (AC4). `git mv` in a first commit that only renames, then the root move:
  - `B/party` → `B/companion`, `B/userparty` → `B/companion/member`, `B/partyapplication` → `B/companion/application`, `B/party/plan` → `B/companion/plan`; tests follow (`T/`, `D/`)
  - `UserParty*` → `CompanionMember*`, `PartyApplication*` → `CompanionApplication*`, `PartyPlan*` → `CompanionPlan*`, `PartyRole` → `CompanionRole`, `PartyProgressStatus` → `CompanionProgressStatus`, `PartyService` → `CompanionService`, `PartyInfoService` → `CompanionInfoService`, `PartyExit*` → `CompanionExit*`, `PartyBulkDeleter` → `CompanionBulkDeleter`, `PartyImageDownloadService` → `CompanionImageService`
  - Deleted: `Party`, `PartyRepository`, `PartyRowLock`, `B/image/cloud/oracle/service/PartyImgService.kt` (nothing writes `image/party/` any more)
  - Kept by name because the app or the next brick depends on them: `PartyController`, all request/response DTOs, `PartyRecruitmentStatus` and `PartyImageState` (response values only, moved to `companion/dto`), `PARTY_*` error codes with their exceptions, `PARTY_*` notification types. Service methods keep taking `partyUuid`; `companion-api` adds the post uuid entry points
- 수용 기준: AC3, AC4, AC14, AC18
- 수용 테스트 ID: AT-002
- 테스트: AC4 new check in `T/convention/ConventionTest.kt` (changed: one more rule, Konsist already scans `src/main`). AC14 changed `T/party/UpdatePartyNameIntegrationTest` for rename, new integration test for approve/leave (none looks at `lastEditedAt` today). AC18 existing `CompletedPartyWriteIntegrationTest` as it is plus the completed state read from the post row, chat part by the existing `ChatIntegrationTest` case for a completed party

### REQ-003 Old two-step create (AC7, AC8, AC17)

- 요구사항:
  - `POST /parties`: `CompanionInfoService.createParty` saves a hidden post (title = name, content = "", isInstant = false, author = requester, status RECRUITING, `joined` = 1, new `legacyPartyUuid`), copies the plan, saves the HOST member and the chat room, records the key with the legacy party uuid. Response `uuid` = legacy party uuid
  - `POST /posts`: publishes the hidden post. **The post row lock (`lockByLegacyPartyUuid`) is the transaction's first database read**, before the current user is loaded: a locking read creates no snapshot, so the key lookup that follows reads a snapshot taken after the lock and a same-key loser finds the winner's key row (AC8). Then: key replay → current host (403) → not completed (409) → already visible (409 `PARTY_POST_ALREADY_EXISTS`) → publish, companion spec, key record
  - `PostController`/`resolveAfterConflict` stays for the remaining unique race: the same key sent at once for two different parties
  - An unknown legacy party uuid, a migrated-away one included → 404 `PARTY_NOT_FOUND`, answered before "user not found" (order changes only for a deleted caller)
- 수용 기준: AC7, AC8, AC17
- 수용 테스트 ID: AT-003
- 테스트: changed `CreatePartyIntegrationTest`, `CreatePostOnPartyTest`, `PostIdempotencyIntegrationTest`, `CreatePostIdempotencyTest`, `ConflictRecoveryServiceTest`, `PostPerPartyUniqueIntegrationTest` (its unique-index check becomes the second-attach 409, since one row is the companion). New: MySQL concurrent same-key publish in `D/post/` (H2 is READ COMMITTED and cannot show the snapshot problem). AC17's key part is in the migration test

### REQ-004 Hidden posts (AC7, AC9, AC12, AC13, AC15)

- 요구사항: "no post" everywhere a user looks for a post, "a companion" everywhere a party is shown
  - `DELETE /posts/{uuid}` = `hide()` under the post lock: host → not completed → delete `comp_preference`, `post_view_counts`, `post_view_logs`; `hidden = true`, `content = ""`, `isPlanPublic = null`, new random `uuid`; publish `DeletedImageOwnersEvent(old uuid)`. Title, status, members, applications, plan, chat stay. Content is wiped because the user deleted that text and nothing reads it again; the title stays because the old name slot shows it
  - `publish()`: `hidden = false`, status RECRUITING, author = requester, `createdAt = lastEditedAt = now`, `isPlanPublic` = request value (false when absent, null without a plan)
  - Post lookups by post uuid (`findVisibleByUuid`, `lockVisibleByUuid`) and lists (`findPageIds`, its count, `findAllByHost`, its count) filter `hidden = false`. While hidden, the row's uuid is in no `uuid` or `postUuid` field and no post route resolves it. The one place it shows is the object name inside the upload PAR an old party image upload returns, to the current host only (REQ-005)
  - `postUuid` in the pending list, my applications and both notification center lists = `Post.publicUuid()` (null when hidden). This removes their extra post query
  - Plan of a companion for a non-member: `showsPlan()`
  - `recruitmentStatus` = OPEN when status is RECRUITING, else CLOSED, in one mapping function; the join gate reads `post.status`
- 수용 기준: AC7, AC9, AC12, AC13, AC15
- 수용 테스트 ID: AT-004
- 테스트: changed `GetPendingJoinRequestsTest`, `PartyPlanViewTest`, `PostPartySyncIntegrationTest`, `UpdatePostStatusServiceTest`, `DeletedImageCleanupIntegrationTest`. New `T/companion/HiddenPostIntegrationTest` over HTTP; no existing test follows one companion through these states. It covers, by name:
  - While hidden, shown in: `/users/me/parties`, admin `/parties`, `/parties/{uuid}`, `/parties/user/{uuid}`, `/parties/plan/{planUuid}`, the chat room list; members, applications, plan and notice work through `partyUuid`
  - While hidden, absent from content and `totalElements` of: `/posts`, `/posts/author/{uuid}`, `/users/me/posts`, `/users/{uuid}/advanced-info` (the last three all read `PostService.getPostsByHostUuid`)
  - `postUuid` null in: pending list, `/users/me/applications`, received and sent notification center lists
  - After delete: old uuid 404 on every post route; read from the DB: new uuid, `hidden`, empty content, no `comp_preference`, view count or view log rows. After publishing again: the new uuid from the response resolves by `GET /posts/{uuid}`, the first uuid does not, `created_at` in the DB is the publish time, view count 0, author = requester, `isPlanPublic` = request value
  - Close → delete → publish again → another user applies: OPEN and accepted

### REQ-005 Old party routes from post values (AC6, AC10, AC11, AC16, AC21)

- 요구사항:
  - DTO `.of(post, ...)`: `uuid`/`partyUuid` = `legacyPartyUuid`, `name`/`partyName` = title, times = post times, `imageState` = INHERITED. JSON keys unchanged
  - Rename (`PATCH /parties/{uuid}`) writes the title; limits stay 20
  - Images: upload PAR and delete go to the post image objects of the post's current uuid after host (403) and not-completed (409) checks; confirm only runs the checks (204); download original/thumbnail: hidden → 204 / `null`, visible → post image PAR, unknown party → 404 / `null` as today. An upload to a hidden post lands on the uuid that `publish` keeps, so it shows after publishing. DB work ends before the storage call
  - `OrphanImageSweepScheduler`: the party prefix has no owner any more, so its lookup answers "none exist" and the daily sweep deletes `image/party/` objects. `DeletedImageOwnersEvent` keeps only post uuids. `findExistingPostUuids` includes hidden posts
  - Sort: `LegacyPartySort` in `companion`. Path map from an old party property to the post's: `name`→`title`, `uuid`→`legacyPartyUuid`, `recruitmentStatus`→`status` **with the direction flipped** (CLOSED < OPEN but RECRUITING < RECRUITMENT_COMPLETED), `imageState`→ dropped (constant), and same-name `id`, `itinStart`, `itinFinish`, `destination`, `joined`, `capacity`, `createdAt`, `lastEditedAt`, `progressStatus`, `regionCode`, `tourContentId`, `place` and paths below `place`. Any other old party property stays untranslated with its old path, so it still fails as an unknown property (400)
    - The default sort of a route (no `sort` sent), such as `party.createdAt` of `/parties/user/{uuid}`, goes through the same translation. A client's own `post` or `post.X` on a membership or application list was unknown before and stays 400
    - `GET /posts`, `/posts/author/{uuid}`, `/users/me/posts`: `party.X` → `X`
    - `/parties`, `/parties/plan/{uuid}`: `X` → mapped; a post-only property such as `content` is not an old party property → 400
    - `/parties/user/{uuid}`, `/users/me/parties`, `/users/me/applications`, notification center lists: `party.X` → `post.X`
  - Notifications: data keys, `dedupKey` formats and types unchanged, `partyUuid` = legacy party uuid, `partyName` = title
- 수용 기준: AC6, AC10, AC11, AC16, AC21
- 수용 테스트 ID: AT-005
- 테스트: changed `UpdatePartyNameTest`, `UpdatePartyNameIntegrationTest`, `PartyImageDownloadServiceTest`, `PartyImageAndPlanTest`, `ImageParConnectionIntegrationTest`, `OrphanImageSweepSchedulerTest`; `DeletedImageCleanupIntegrationTest` (real sweep query on H2) gains: an object of a hidden post's uuid survives, an `image/party/` object is deleted; `ApplicationSortTest` changed and `SortParameterIntegrationTest` as it is for 400. `PartyImgServiceTest` removed with the class (approved scope removes the behavior). New sort order test over HTTP: no existing test asserts the order of an old party sort. It covers the admin per-user list without `sort`, one translated sort for each of the three route families below, the flipped `recruitmentStatus`, and a post-only property → 400. AC21 by existing `RequestJoinPartyTest`, `ApproveJoinRequestTest`, `RejectJoinRequestTest`, `CompletePartyAutoRejectTest` and the notification center tests, changed in setup only

### REQ-006 Locks, exit and deletion (AC19, AC20)

- 요구사항: one root lock. Order **post → application → membership** (chat send stays room → membership)
  - `PostRowLock`: `lockVisibleByUuid`, `lockByLegacyPartyUuid` (both locked query + locked refresh), `lockAllByIdIn` (id order, no refresh). `lockPartyOfPost` and the second lock in `updatePost`, `updatePostStatus`, `deletePost`, `updatePartyInfo` go away
  - Every rule of `.claude/rules/party.md` about what is checked under the lock, and in which order the errors come, stays; only the locked row changes. `requestJoinParty` keeps the lock as its first read
  - `CompanionExitProcessor`: no separate post lock (the post is the locked root). A lone in-progress host → `CompanionBulkDeleter`: chat data → rooms → `comp_preference`, view counts, view logs → applications → members → plan markers → plans → posts, one statement each, then `DeletedImageOwnersEvent` with the posts' uuids (hidden ones included, since an old-route upload may exist)
- 수용 기준: AC19, AC20
- 수용 테스트 ID: AT-006
- 테스트: existing race tests in `D/party/` moved to `D/companion/` with setup changed and the same outcomes: `CompletionJoinRace`, `JoinRequestRace`, `PartyAggregateDeadlock`, `PartyApplicationLockFreshRead`, `PartyLockFreshRead` and `PostLockFreshRead` (merged: both prove a fresh read under what is now one lock; every assertion kept), `PostUpdatePartyCompleteDeadlock`, `WithdrawalApproveRace`, `WithdrawalPartyExitFreshRead`. H2: `PartyExitIntegrationTest`, `WithdrawalPartyExitIntegrationTest`, `UserPartyLostUpdateIntegrationTest`, `PartyPostLostUpdateIntegrationTest` changed in setup; `PartyExitIntegrationTest` gains the hidden-post case

### REQ-007 Chat (AC3, AC7, AC18)

- 요구사항: `ChatRoom` gets its own generated id (`room_id`) and `@OneToOne post` (`post_id`, unique); `Persistable` goes. `findAccess`, `findPartyUuidByRoomUuid`, room list and send permission join the post; the statement counts pinned by `ChatStompQueryCountIntegrationTest` do not grow. `ChatReadCursorStore` native SQL uses `companion_member`. STOMP and HTTP payloads unchanged
- 수용 기준: AC3, AC7, AC18
- 수용 테스트 ID: AT-007
- 테스트: existing chat tests changed in setup only

### REQ-008 Load-test data tool (AC22)

- 요구사항: `src/loadtestData` writes `post` + `companion_*` + new `chat_room`, `SchemaGuard`'s FK edges, `closure.sql`, `cleanup.sql`, `seed.sql`, `guard.sql`, `report.sql` follow the new schema; the `party` step disappears; `docs/ops/loadtest-data.md` updated
- 수용 기준: AC22
- 수용 테스트 ID: AT-008
- 테스트: existing `LoadtestSeedDockerTest`, `LoadtestCleanupDockerTest`, `LoadtestSchemaGuardDockerTest`, `LoadtestFixture` changed

### REQ-009 Rules and documents (AC5, AC23, AC24)

- 요구사항: new text for `.claude/rules/{party,post-plan,chat,notification,user,place}.md` prepared under `.mortar/bricks/20261222-companion-data-move/rules/` (this session cannot write `.claude/`); the human applies them with `mortar lock-write` before the final gate. `party.md` is replaced by its new content under the same file name with `paths: "**/companion/**"`. Root `CLAUDE.md`: package tree and N+1/lock references. `result.md` lists every existing test whose expectation changed (AC24): built from `git diff -M <base>...HEAD -- src/test src/dockerTest`, keeping each removed or changed assertion line (`shouldBe`, `shouldThrow`, `andExpect`, `verify`, status, JSON path, counts, constraint names) after the rename mapping is applied, and classifying each as intended difference 1 to 4 or a non-HTTP change with its reason. An HTTP assertion that fits none is a defect to fix, not to list; that is the evidence for AC6. Comments in `src/main` that say "party row" are corrected where the row is now the post
- 수용 기준: AC5, AC23, AC24
- 수용 테스트 ID: AT-009
- 테스트: new check in `T/convention/` that every `paths:` glob of `.claude/rules/*.md` matches at least one tracked file (no existing test reads the rule files). AC23 and AC24 are checked by the human

## 확정 인터페이스

### API 시그니처·DTO

- No route, method, status code, request key or response key is added or removed. Old values come from the post as REQ-005 says
- `uuid` of party responses, `partyUuid` everywhere (REST, STOMP events, push data) = `post.legacy_party_uuid`. `postUuid` = `post.uuid` or null when hidden
- Class names acceptance tests may rely on: `com.dogGetDrunk.meetjyou.companion.member.CompanionMember`, `...companion.member.CompanionMemberRepository`, `...companion.application.CompanionApplication`, `...companion.application.CompanionApplicationRepository`, `...companion.plan.CompanionPlan`, `...companion.plan.CompanionPlanMarker`, `...companion.plan.CompanionPlanRepository`, `...post.Post`, `...post.PostRepository`, `...chat.room.ChatRoom`, `...image.cleanup.DeletedImageOwnersEvent(postUuids: Set<UUID>)`. Acceptance tests should prefer HTTP and SQL over these
- `LoadtestDataCli.run(args, env, out)` and its commands stay

### DB 스키마

```sql
-- post: existing id, uuid, title, content, is_instant, created_at, last_edited_at, status, is_plan_public, author_id
--   removed: party_id, plan_id, uk_post_party, idx_post_created_at
--   added:
legacy_party_uuid CHAR(36)    NOT NULL,          -- uk_post_legacy_party_uuid
hidden            BOOLEAN     NOT NULL DEFAULT FALSE,
itin_start        TIMESTAMP   NOT NULL,
itin_finish       TIMESTAMP   NOT NULL,
destination       VARCHAR(50) NOT NULL,
joined            INT         NOT NULL,
capacity          INT         NOT NULL,
progress_status   VARCHAR(30) NOT NULL DEFAULT 'PLANNING',
region_code       VARCHAR(5)  NOT NULL DEFAULT '00',  -- fk_post_region
place_id          BIGINT      NULL,                   -- fk_post_place
tour_content_id   VARCHAR(20) NULL,                   -- chk_post_single_place
-- index idx_post_hidden_created_at (hidden, created_at)

companion_member (id INT AI PK, role VARCHAR(10), joined_at, member_status VARCHAR(20) DEFAULT 'JOINED',
  status_changed_at, last_read_message_id BIGINT NULL, post_id INT, user_id INT)
  -- uk_companion_member_user_post (user_id, post_id), idx_companion_member_post_user (post_id, user_id)
  -- fk_companion_member_post, fk_companion_member_user
companion_application (id BIGINT AI PK, post_id INT, applicant_id INT, status VARCHAR(10), note VARCHAR(500) NULL,
  applied_at, status_changed_at, host_read, applicant_read)
  -- fk_companion_application_post, fk_companion_application_applicant
  -- idx_companion_application_post_status (post_id, status), idx_companion_application_applicant_post (applicant_id, post_id)
companion_plan: party_plan's columns with post_id instead of party_id, plus notice TEXT NULL
  -- uk_companion_plan_uuid, uk_companion_plan_post, fk_companion_plan_post/region/place, chk_companion_plan_single_place
companion_plan_marker: party_plan_marker's columns with companion_plan_id
  -- uk_companion_plan_marker_uuid, fk_companion_plan_marker_plan/place, chk_companion_plan_marker_single_place,
  -- idx_companion_plan_marker_plan_day_idx (companion_plan_id, day_num, idx)
chat_room (room_id INT AI PK, uuid CHAR(36), post_id INT NOT NULL)  -- uk_chat_room_uuid, uk_chat_room_post, fk_chat_room_post
chat_message, chat_participant: columns and unique keys as at V61, room_id → chat_room.room_id
```

- No FK to `post` from `companion_*` or `chat_room` cascades (as today for party)
- `UniqueConstraintConflicts` (every other entry stays as it is):
  - `uk_user_party` → `uk_companion_member_user_post`, same code
  - `uk_post_party` (`Post.UNIQUE_PARTY`) → removed with the constraint: a second attach meets the visible row under the post lock and gets the same 409 `PARTY_POST_ALREADY_EXISTS`, so no unique index is left to lose on
  - `uk_party_plan_party` → `uk_companion_plan_post`: not mapped today and stays so (every plan link holds the root lock)
  - New `uk_chat_room_post`, `uk_post_legacy_party_uuid`: not mapped (written once, in the transaction that creates the row with a random uuid)
  - Tests that pin the names change with them: `UniqueConstraintConflictsTest`, `GlobalExceptionHandlerTest`, `UniqueConstraintConflictsDockerTest`, `TourContentRefSchemaDockerTest`

## 마일스톤

1. Acceptance tests (headless tester), red gate
2. Rename-only commit: packages and class names, `Party` still there, tests green
3. Root move: migration, `Post`, repositories, services, chat, image, exit; tests converted
4. Load-test tool, rule file drafts, root `CLAUDE.md`, ops doc
5. Base merge, gate, verification, result, PR to `integration/dongheng`

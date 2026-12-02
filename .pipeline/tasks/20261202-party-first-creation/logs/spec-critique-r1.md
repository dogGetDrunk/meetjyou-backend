### C-r1-01 The V51 migration splits into two ALTERs, so a failure leaves a state that cannot be retried

- **Grounds:** spec.md:165-177 uses two statements. The first is `ALTER TABLE post DROP CHECK ..., DROP FOREIGN KEY ...`. The second drops the 7 columns and runs `ADD CONSTRAINT uk_post_party UNIQUE (party_id)`. spec.md:181 itself says the unique add fails if any party has 2 or more posts. MySQL DDL is not transactional under Flyway. The project's own rule for these tables is "one `ALTER` each: InnoDB atomic DDL, so a failed one leaves nothing behind and `flyway repair` + redeploy resumes there" (`.claude/rules/place.md`, Destinations section).
- **Impact:** if the second ALTER fails, for example on duplicate `party_id` in prod, the CHECK and FKs are already gone. Flyway marks V51 failed. After `repair`, the rerun fails on the first statement because `chk_post_single_place`, `fk_post_region` and `fk_post_place` no longer exist. The deploy can only be recovered by hand-editing the DB.
- **Suggested fix:** put everything in one atomic `ALTER TABLE post` statement. If MySQL rejects dropping an FK and its column together, split it into separately versioned migrations, each one ALTER, with the failure-prone `uk_post_party` add first or on its own. Pin the chosen shape with the AT-003-6 docker test.

### C-r1-02 "Current host" has three different meanings across permission, display and the per-user list

- **Grounds:** intent.md:28 says write permission and displayed representative are judged by one notion, "현재 파티장 하나로 판정". intent.md:38 defines it as "진행 중인 파티의 JOINED HOST". The spec uses three variants:
  - Permission uses `isCurrentHost` = HOST && JOINED with no progress condition (spec.md:62).
  - Display uses "`role == HOST` 멤버십의 사용자, 상태 무관" (spec.md:75).
  - `/posts/author/{uuid}` uses HOST JOINED with completed parties unspecified (spec.md:77).
- **Impact:** if a HOST row is not JOINED, the post shows B as `authorUuid` while B is denied writes and the post is missing from `/posts/author/{B}`, so AT-005-1 and AT-005-2 can disagree. It is also unspecified whether a completed party's post stays in its host's per-user list, given intent's "진행 중인 파티" wording.
- **Suggested fix:** the main designer picks one definition and applies it to display, the list query and permission. It must also say whether completed parties count. The fallback to `post.author` should key on that same definition. Add a test case where the HOST membership is not JOINED, or state why that state cannot occur.

### C-r1-03 A new host check is added alongside the existing ones instead of one place

- **Grounds:** intent.md:38 says "판정은 한 곳에 두고 host-auto-delegation이 그대로 씀". `.claude/rules/party.md` says "Reuse host checks: `verifyPartyHost`, `assertCurrentUserIsHost`, `requireActiveHostMembership` ("active" = JOINED)". The spec adds `UserParty.isCurrentHost()` and `assertCurrentUserIsPartyHost` / `assertCurrentUserIsPostHost` (spec.md:62, 152-153) and keeps the existing helpers. REQ-003's party-update check (spec.md:43, "현재 파티장(아니면 403 ...)") does not say which helper it uses.
- **Impact:** after this task, posts and the party-info update can judge "host" through different code paths. host-auto-delegation would then have to pick between them, which defeats the single-judgment requirement.
- **Suggested fix:** state how `isCurrentHost` relates to `requireActiveHostMembership`, `assertCurrentUserIsHost` and `verifyPartyHost`: rebuild them on top of it, or explain why a parallel check is needed. Name the helper `updatePartyInfo` and `createPost` use. This is a choice for the main designer.

### C-r1-04 The new party-creation path has no integration test, and its DB and rollback criteria are assigned to a mock unit test

- **Grounds:** AT-001-1 asserts DB rows ("DB에 파티 1행 ..., 모집글 0행") and AT-001-2 asserts "아무 행도 생기지 않음". Both are assigned to `CreatePartyTest`, a "서비스 단위, relaxed mockk" test (spec.md:11-12, 17). The rollback check "생성이 롤백되면 Post/Party/ChatRoom이 남지 않음" moves from `PostIdempotencyIntegrationTest` to a new unit test, `CreatePartyIdempotencyTest` (spec.md:18). No test covers the concurrent same-key race for party creation: controller `DataIntegrityViolationException` → `resolveAfterConflict` (post-plan.md step 3). CLAUDE.md requires "New features ship with unit + integration tests".
- **Impact:** a relaxed mockk accepts any save, so row counts and rollback cannot be checked. The idempotency race that is currently covered for post creation would have no coverage on the path that now owns it. Nothing checks end to end that the host ends up in the new chat room as a participant.
- **Suggested fix:** add an integration test for `POST /api/v1/parties` covering AT-001-1 rows, including the host's chat participation if that is part of party creation, the AT-001-2 rollback, and the AT-001-3 same-key concurrent request. It should reuse the two-thread setup of `PostIdempotencyIntegrationTest`.

### C-r1-05 No test is named for the `capacity >= joined` check under lock after it moves

- **Grounds:** intent.md:33 moves "지금 `updatePost` 에 있는 잠금과 검사" into the party-info update. The guarantee is "checks `capacity >= joined` under the lock" with a locked refresh (party.md, Locked today; "Never replace the locked refresh with a plain one"). Today it is pinned by `PartyPostLostUpdateIntegrationTest` and `PartyLockFreshReadDockerTest` (party.md Testing). The spec's test list only covers sequential boundary cases (AT-003-3, `UpdatePartyInfoTest`, spec.md:55). For locking it mentions only `PostUpdatePartyCompleteDeadlockDockerTest` and `PartyAggregateDeadlockDockerTest` (spec.md:58).
- **Impact:** a capacity reduction racing a concurrent approve, and the stale-read safety after a preload, may be left pinning `updatePost`, which no longer writes capacity. That would leave the moved check unguarded.
- **Suggested fix:** state which existing tests move to `updatePartyInfo`, with `PartyPostLostUpdateIntegrationTest` and `PartyLockFreshReadDockerTest` checked first. Add an acceptance criterion: approve concurrent with a capacity reduction never leaves `capacity < joined`.

### C-r1-06 The query-count criterion can miss N+1 on the party's place and on the general list's party load

- **Grounds:** list responses now fill `itinStart`, `capacity`, `region`, `place` and `tourContentId` from `post.party` (spec.md:42). The spec only says the per-user query fetches `author`/`party`/`plan` (spec.md:77). It says nothing about fetching the party for `GET /posts`, or `party.place` for either list. AT-005-3 only compares query counts for 1 vs many posts (spec.md:82) and does not require the posts' parties to have places.
- **Impact:** a lazy load of `party` or `party.place` per row would pass AT-005-3 if the fixture parties have no place, which breaks the N+1 rule and SC5.
- **Suggested fix:** state the fetch plan for both list queries, covering party and place. AT-005-3 fixtures should use parties with distinct `placeId`s, and a `tourContentId` if relevant.

### C-r1-07 `.claude/rules/place.md` keeps rules this change makes false

- **Grounds:** place.md says "Party gets its destination only from the post (`createParty`, `syncFromPost` under the party row lock)". It also says "the name shown is the free-text field: post `location`" and refers to the post's `chk_<table>_single_place` / V48 CHECK. The spec removes `syncFromPost`, the post's `location` and `chk_post_single_place` (spec.md:40-41). REQ-006 revises only `party.md` and `post-plan.md` (spec.md:89-96), as does SC7 (intent.md:67, "규칙 문서 두 개").
- **Impact:** module rules that auto-load for `place/` and the migration paths would tell later agents things that are no longer true about where a party's destination comes from.
- **Suggested fix:** add the place.md updates to REQ-006. SC7 names only two documents, so the main designer decides whether this needs a human decision.

### C-r1-08 The spec does not list the queries, filters and sorts that use the dropped `post` columns

- **Grounds:** REQ-003 lists the entity fields, DTOs and migration to change (spec.md:40-42). It does not list repository queries, list filters or sort orders that read `post.capacity`, `itin_start`, `location`, `region_code`, `place_id` or `tour_content_id`. That includes any region filter using `selfAndDescendants` (place.md, Region section). The six input documents do not show whether such queries exist.
- **Impact:** derived or JPQL queries on removed fields fail at startup, which tests would catch. But a filter that is silently re-pointed, or a dropped index the post list relied on, changes list behavior or performance with no acceptance criterion.
- **Suggested fix:** add a step listing every read of the dropped columns and its replacement on `party`, with an acceptance criterion that existing list filters return the same results. Also say whether a party-side index is needed.

### C-r1-09 The party-info update rejects a caller who does not own the already-stored plan

- **Grounds:** the update order includes "계획서 소유 확인(403)" with no exception for re-sending the current `planUuid` (spec.md:43). `UpdatePartyInfoRequest` is a full PUT (spec.md:130), so every edit re-sends the plan. intent.md:28 requires the host judgment to stay usable "위임 뒤에 그대로". The project already has a precedent for accepting a re-sent stored value without re-checking (`TravelDestinationResolver`, place.md).
- **Impact:** once the host is not the plan's owner, for example after delegation, they cannot change capacity or dates without also removing the party's plan.
- **Suggested fix:** the main designer decides whether a `planUuid` equal to `party.plan` skips the ownership check. Whatever is chosen should be pinned by an AT-003-4 case.

### C-r1-10 Full-PUT update with the "start not in the past" check blocks all edits once a trip has started

- **Grounds:** `UpdatePartyInfoRequest` is "CreatePartyRequest 와 같은 필드와 검증" (spec.md:130), which includes `isItinStartAfterNow` (2-minute buffer, spec.md:119). Because PUT requires the full itinerary, every request carries the stored `itinStart`. No acceptance criterion covers update-request validation; AT-001-4 covers create only.
- **Impact:** after the start time, the host cannot change capacity, region or plan through the only API that edits them (G2/SC3). Whether this matches today's `UpdatePostRequest` is not stated.
- **Suggested fix:** the main designer decides the rule for updates, for example skipping the past-start check when `itinStart` is unchanged. Add a validation acceptance criterion and test for `UpdatePartyInfoRequest`.

### C-r1-11 New "completed party" rejections use 400, while project rules map state rejections to 409

- **Grounds:** CLAUDE.md Error responses says "Rejected for the current state (full, closed, already member) → 409, malformed input → 400". The spec uses 400 `InvalidInputException` for a completed party in two places that are new or reshaped: post creation on a completed party (spec.md:23, AT-002-2) and the new `PUT /parties/{partyUuid}` (spec.md:43, AT-003-5). Its reason is "기존 `validatePostWritable` 과 같은 규칙".
- **Impact:** the two new endpoints add more state rejections with a status the project convention says is wrong, and that fixes it into the new API contract.
- **Suggested fix:** the main designer either uses a 409 `ErrorCode` for the new paths or records why matching the existing 400 is preferred. In both cases list the expected `ErrorCode` in `ErrorCodeStatusTest`.

### C-r1-12 The party-info update accepts `name`, which intent does not include

- **Grounds:** intent.md:33 defines the party-info update as "정원, 일정, 지역, 계획서". The spec's body adds "이름" (spec.md:43, via `CreatePartyRequest`'s fields, spec.md:130) and also keeps `PATCH /parties/{partyUuid}` for name only.
- **Impact:** two endpoints would write `name`. That widens the API contract beyond the approved intent and doubles the rename paths that have to be kept under the `name` lock.
- **Suggested fix:** drop `name` from `UpdatePartyInfoRequest`, or record it as a scope change for a human decision.

### C-r1-13 SC2's "no path to create a post without a party" has no acceptance criterion

- **Grounds:** SC2 (intent.md:62) ends with "파티 없는 모집글을 만들 경로가 없음". AT-002-1 to AT-002-4 (spec.md:27-30) cover host, non-host, missing, completed and duplicate parties. None covers a request without `partyUuid`, or confirms that `post.party_id` cannot be null at the schema level.
- **Impact:** that clause of SC2 is not verified.
- **Suggested fix:** add an acceptance criterion: a request missing `partyUuid` returns 400 with no row created. Also check, or add, `post.party_id NOT NULL` in the AT-003-6 schema test.

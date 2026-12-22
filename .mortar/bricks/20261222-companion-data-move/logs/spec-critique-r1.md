### C-r1-01 FK name lookup assumes exactly one FK per column, though the spec says the production FK state is unproven

- **Defect:** REQ-001 step 3 looks up the FK names of `post.party_id` and `post.plan_id` in `information_schema.KEY_COLUMN_USAGE` and runs them with `PREPARE`. The stated reason is that "production was baselined at V1 ... its auto-generated FK names are not proven". That reasoning also leaves two other cases unproven, and the spec does not say what happens in either:
  - The FK is missing. The looked-up string is then NULL, and `PREPARE ... FROM NULL` fails.
  - There are two or more FKs on the column. A `SELECT ... INTO` then fails with "more than one row".
- **Impact:**
  - The migration stops partway in production, after steps 1 and 2 have already deleted rows and dropped tables. The intent accepts that DDL cannot be undone and that the service stays down until someone fixes it by hand.
  - The planned migration test cannot show either case. It builds the schema from V1, which always has exactly one `*_ibfk_N` per column.
- **Fix:** Build the statement so that zero matching FKs becomes a no-op and several matches all get dropped (for example, `GROUP_CONCAT` into one `ALTER`, with a `DO 0` fallback). Add a migration-test case where the FK has a non-default name or is absent. The same reasoning applies to the indexes the step drops by name (`uk_post_party`, `idx_post_created_at`): state which post-baseline migration created each, so the names are known to exist in production.

### C-r1-02 Publish and hide write fields that are normally immutable, and no test reads the stored values back

- **Defect:** REQ-004 changes two values that are usually fixed after insert:
  - `publish()` sets `createdAt = lastEditedAt = now` (intent: "생성 시각은 공개 시각").
  - `hide()` assigns a new random `uuid`.

  REQ-002 only says `uuid` becomes `var` with a non-public setter. It does not say that the column mappings of `uuid` and `createdAt` become updatable, or that `@CreationTimestamp` is removed or overridden. With the usual `updatable = false` mapping, Hibernate silently skips both writes. The response still shows the in-memory value.
- **Impact:** AC9's "옛 uuid 404" passes even when the uuid never changed, because the hidden filter alone returns 404.
  - A republished post keeps its hidden-creation time. It then sorts by the wrong `created_at` in `idx_post_hidden_created_at` lists, and the old response time slot is wrong (intended difference 3).
  - The new uuid in the response does not resolve.
- **Fix:** State the mapping change for `uuid` and `createdAt`. In `HiddenPostIntegrationTest`, after hide and after republish, read back from the database or via `GET /posts/{newUuid}`. Check that the new uuid resolves, the old one does not, and `createdAt` equals the publish time.

### C-r1-03 "The hidden row's uuid is never returned to a client" conflicts with old-route image upload on a hidden post

- **Defect:** REQ-004 states the invariant "The hidden row's uuid is never returned to a client". REQ-005, however, sends an old party image upload on a hidden post to "the post image objects of the post's current uuid". An Object Storage PAR URL contains the object name, so the response exposes the hidden post's uuid.
- **Impact:** An acceptance test or verifier that checks the invariant literally fails. Alternatively, the implementer drops the hidden-post upload, which REQ-005 requires so the image "shows after publishing".
- **Fix:** For the main designer to decide: either reword the invariant (for example, "never resolvable through a post lookup or list while hidden") or change the upload object naming. Do not leave both statements as they are.

### C-r1-04 The hidden-post walk test does not name the reads it must cover (AC7, AC15)

- **Defect:** The intent's risk line asks for one test per reader: "읽는 곳마다 숨김을 놓치면 ... 읽는 곳별 테스트로 확인". REQ-004 instead plans one `HiddenPostIntegrationTest` "with every list", without listing which.
  - AC7 names the surfaces: shown in my parties, the admin party list and the chat room list; absent from the post list, the author list, my posts, the user detail info (`/users/{uuid}/advanced-info`) and the total counts. It also requires the members, applications, plan, notice and admin reads to work through `partyUuid`.
  - REQ-004's query list (`findPageIds`, `findAllByHost` and their counts) does not show that the user detail info is covered.
  - AC15's headline scenario has no named test: close the post, delete it, attach it again, then apply and expect OPEN and accepted. The walk is described as create → publish → delete → publish, with no close or apply step.
- **Impact:** A missed hidden filter on one reader, which the intent marks as the main exposure risk, can pass the gate. The verifier also cannot check coverage against "every list".
- **Fix:** List in REQ-004's test line each AC7 surface, both included and excluded, plus the total counts, the AC15 close → delete → reattach → apply sequence, and the AC9 checks (view count 0, author = requester, `isPlanPublic` = request value).

### C-r1-05 AC16's default-sort case has no requirement and no test

- **Defect:** AC16 explicitly includes "관리자 사용자별 파티 목록의 기본 정렬". REQ-005 describes translating client `sort` parameters for `/parties/user/{uuid}` (`party.X` → `post.X`). It does not say whether that list's default sort (a `party.*` path today, given the translation) is rewritten or translated. The planned "New sort order test over HTTP" does not mention the default sort or which of the three route families it covers.
- **Impact:** A default that still points at `party.<field>` fails at runtime on an entity that no longer exists (400 or 500) on a request that sends no `sort` at all, and no planned test catches it.
- **Fix:** State how defaults are handled (translated like client sorts, or rewritten to `post.*`). Make the new HTTP sort test cover the admin per-user list with no `sort` parameter, plus one translated sort per route family, including the flipped `recruitmentStatus`.

### C-r1-06 AC11's "keep hidden posts' images" in the daily sweep is not pinned by a real query

- **Defect:** REQ-005 says `findExistingPostUuids` includes hidden posts. In the test plan, only `OrphanImageSweepSchedulerTest` changes for the sweep. That is a scheduler unit test over the existence lookup, so a `hidden = false` filter added to the repository query would not be noticed. `DeletedImageCleanupIntegrationTest` (sweep on H2) is listed under REQ-004 with no hidden-post case.
- **Impact:** The daily sweep could delete images uploaded to a hidden post through the old route. `publish` is then expected to show them (REQ-005), and they are gone without any test failing.
- **Fix:** Add a hidden-post case to the H2 sweep test in `DeletedImageCleanupIntegrationTest`: an image object named by a hidden post's uuid survives the sweep, and an `image/party/` object is deleted.

### C-r1-07 No step produces AC24's list or checks AC6's "only setup changed"

- **Defect:** AC24 requires `result.md` to list every existing test whose expectation changed, with a reason. That covers the four intended differences and non-HTTP values (query counts, rows read, constraint names). AC6 requires every other HTTP assertion to stay as it is.
  - REQ-009 claims AC24, but its requirement text covers only rule files, `CLAUDE.md` and comments.
  - Milestone 5 says only "result".
  - No method is given for building the list completely or for showing that other tests changed setup only.
- **Impact:** With about 77 test files touched, a silently changed assertion can pass both the gate and the human check. This is the gap the intent's rebuttal 9 was accepted to close.
- **Fix:** Add a requirement that the list is built from a diff of `src/test` and `src/dockerTest` against base. Every changed assertion line (status, body field, query count, constraint name) is classified as intended difference 1–4 or a non-HTTP change, with a reason. Name this as the AC24 and AC6 evidence.

### C-r1-08 Only one renamed unique constraint is mapped; the others are not enumerated

- **Defect:** The interface section maps only `uk_user_party` → `uk_companion_member_user_post` in `UniqueConstraintConflicts`. The migration also removes or renames other named unique constraints:
  - `uk_post_party`, which `post-plan.md` documents as mapping to 409 `PARTY_POST_ALREADY_EXISTS`.
  - `uk_party_plan_party`, which `post-plan.md` cites on the plan-replace path, now `uk_companion_plan_post`.
  - The new `uk_chat_room_post` and `uk_post_legacy_party_uuid`.

  Per `CLAUDE.md`, a name that is not mapped "stays a 500".
- **Impact:** A lost unique race that returns 409 today could return 500 after the rename, which changes an HTTP response outside the four intended differences (AC6). A stale entry for a dropped name also stays in the code.
- **Fix:** List every constraint name the code currently maps, with its new name, its removal, or "not mapped (unreachable race)". Update `UniqueConstraintConflicts` and any test that pins those names to match.

### C-r1-09 MySQL schema tests that pin party constraints, and the post's new CHECK and FKs, are not in the test plan

- **Defect:** REQ-001 changes only `PartyApplicationMigrationDockerTest`, `PartyPlanSchemaDockerTest` and `PartyNoticeColumnDockerTest`.
  - `place.md` states that the per-table `chk_<table>_single_place` CHECK is pinned on MySQL by `TourContentRefSchemaDockerTest`, since H2 does not enforce it. The region schema is pinned by `RegionSchemaDockerTest`. Both cover the `party` table, which this brick drops.
  - REQ-002 adds `chk_post_single_place`, `fk_post_region` and `fk_post_place` on `post`, and `chk_companion_plan_marker_single_place`. No MySQL test is named for these. The migration test is described only as "compare".
- **Impact:** Either those docker tests fail on a missing `party` table, or they get edited without the edit being planned or listed. The new post CHECK and FKs, which only MySQL enforces, could also ship missing or wrong without detection.
- **Fix:** Add `TourContentRefSchemaDockerTest` and `RegionSchemaDockerTest` to REQ-001's changed tests, moving their party checks to `post`. State that the migration test checks, on MySQL, the post CHECK, the post FKs, the `companion_plan` and `companion_plan_marker` CHECKs, and the unique keys from the DB schema section.

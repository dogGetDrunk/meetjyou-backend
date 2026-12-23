# Spec

Post visibility (`isPublic`), one three-value status, and the plan notice for viewers of a plan-public post. Case ids (AC) are those of `intent.md`. Existing keys, values, routes and status codes stay; everything new is additive.

## 요구사항

### REQ-001 Visibility value (AC1, AC3, AC11, AC12, AC13, AC17, AC24)

- `Post.isPublic: Boolean`, default `true`. Separate from `hidden` (draft of the old two-step create), which keeps its meaning.
- Create (`companion` and `partyUuid` shapes): `isPublic` optional, absent → `true`. Edit (`PUT /posts/{postUuid}`): optional, absent → the stored value stays. No separate visibility route.
- `CreatePostRequest.isPublic` is left out of the serialized body while null (`@JsonInclude(NON_NULL)`), so an old-shape body keeps its idempotency hash.
- `createdAt` never moves on a visibility change. `lastEditedAt` moves when the value changes, like every other edited column.
- Written under the post row lock already held by the create (publish) and edit paths. Current host only → 403, completed → 409 `PARTY_COMPLETED`, in today's order.
- Tests: AT-001. New: nothing sends or reads this value today.

### REQ-002 Where a private post is left out (AC2, AC4, AC5, AC6, AC7)

- `GET /posts`: `isPublic = true` is added to the default id query, the association-sort id query, both count queries, and the criteria search with its count (all filters, keyword, all sorts).
- Posts by host (`GET /posts/author/{uuid}`, `GET /users/{uuid}/advanced-info`, `GET /users/me/posts`): private posts only when the caller is that host (`hostUuid == currentUserProvider.uuid`); left out of rows and `totalElements` for everyone else, members included.
- Unchanged: `GET /posts/{uuid}` and every other route by post uuid, applications, `GET /users/me/companions`, `/users/me/parties`, applications lists, notification center, chat, admin lists.
- Tests: AT-002, the default order and search on MySQL too. New. `PostListRowsExaminedDockerTest` is changed to seed private posts and proves the examined rows still follow the page size.

### REQ-003 Private post keeps its plan private (AC8, AC9, AC10)

- `Post.followPlan` stores `isPlanPublic = false` for a private post that has a plan; it stays `null` without a plan or while hidden.
- Effective visibility = the request's `isPublic`, else the stored one (create: else `true`). Effective private with `isPlanPublic = true` → 400 `INVALID_INPUT_VALUE`, checked before any write, with or without a plan. In an edit the check follows 404, 403 and 409.
- Private → public without `isPlanPublic` keeps the stored `false`. With `isPlanPublic = true` in the same request the plan becomes public.
- Plan and notice reads for non-members follow `Post.showsPlan`, so both answer 403 for a private post.
- Tests: AT-003. New.

### REQ-004 One status column (AC14, AC15, AC16, AC18, AC21, AC22, AC23)

- `PostStatus` gains `COMPLETED`; `post.status` is the only stored state. `Post.progressStatus` becomes a derived, unmapped getter: `COMPLETED` when the status is, else `PLANNING`. `CompanionProgressStatus` keeps its three names for the old responses.
- `PATCH /posts/{postUuid}/status` accepts `COMPLETED`. Order: post row lock (404) → current host (403) → already completed (`COMPLETED` → 200 with no side effect, others → 409 `PARTY_COMPLETED`) → apply.
- Completing through this route and through `POST /posts/{postUuid}/complete`, `POST /parties/{partyUuid}/complete` runs one shared `CompanionService` method on the locked post: status, auto-rejection with `PARTY_JOIN_AUTO_REJECTED`, chat room completed event. The two old routes keep 204 and their 403/404 answers.
- Wire values: existing `postStatus` stays two-valued (`COMPLETED` is shown as `RECRUITMENT_COMPLETED`); existing `progressStatus` and `recruitmentStatus` keep today's values (completed → `COMPLETED`/`CLOSED`). The new key `status` carries the three values.
- Every read of `post.status` in main code, and its rule (checked by `grep` over `src/main/java`): the joinable check (`CompanionService.validateJoinable`) and the deadline sort (`PostListSearchImpl.closestStart`) compare with `RECRUITING` only, so `COMPLETED` behaves as closed did; six `PartyRecruitmentStatus.of` calls map `COMPLETED` to `CLOSED`; three post responses map it for `postStatus`; `UpdatePostStatusResponse` shows the stored value. No query, filter or request parameter other than the status route's body takes a `PostStatus`.
- Old sort names keep working and keep today's order: `recruitmentStatus` and `progressStatus` through `LegacyPartySort` (`ofPartyList`, `ofPostList`, `ofPartyChildList`), and the direct post-list properties `status` and `progressStatus` in `ofPostList`, which already serves the default id query, the criteria search and the posts-by-host query. Completed and closed companions stay equal for the recruitment order, so a following order still decides between them.
- Tests: AT-004; the race of AC22 and the migration on MySQL. Existing `CompletionAutoRejectIntegrationTest` and `UpdatePostStatusServiceTest` as they are, `LegacyPartySortTest` changed. AT-004 sorts post lists (plain, searched, by host) and companion lists by both old names, in both directions, with recruiting, closed and completed posts mixed. New: nothing sends `COMPLETED` to the status route or reads `status`.

### REQ-005 Notice for viewers of a plan-public post (AC19, AC20)

- `GET /posts/{postUuid}/plan/notice` and `GET /parties/{partyUuid}/plan/notice` use the same viewer rule as the plan read: JOINED member, or `Post.showsPlan`. One shared function decides for both reads.
- Order stays: companion (404) → plan (404) → access (403 `PartyMemberAccessDeniedException`). Response shapes unchanged: the old one has no `noticeUpdatedAt`.
- Unchanged: `PUT` is host only. The notice stays out of plan and post responses. Chat history, with its `noticeUpdatedAt`, stays JOINED only.
- Tests: AT-005. `PartyNoticeIntegrationTest` changed where it expects 403 for this viewer.

### REQ-006 Current app keeps working (AC24)

- Every existing request shape, response key and value, route and status code stays, except the notice read of REQ-005. No `@Deprecated` or deprecation mark in the API docs.
- Tests: AT-006; the existing `companionapi/OldContractAcceptanceTest` as it is.

### REQ-007 Docs

- Swagger descriptions of the create, edit, status, list, author list and notice routes; comments on `CompanionPlan.notice` and in `.claude/rules/post-plan.md`, `.claude/rules/party.md`. A private post is described as unlisted, not access-controlled.
- App hand-over text (new keys, status route, notice access, private rules, warn on the notice screen) goes into `result.md`.

## 확정 인터페이스

### API 시그니처·DTO

- `POST /posts` body: + `isPublic?: Boolean`. `PUT /posts/{postUuid}` body: + `isPublic?: Boolean`
- `CreatePostResponse`, `UpdatePostResponse`, `GetPostResponse`: + `isPublic: Boolean`, + `status: "RECRUITING" | "RECRUITMENT_COMPLETED" | "COMPLETED"`. `postStatus` unchanged
- `MyCompanionResponse` (`GET /users/me/companions`): + `isPublic: Boolean`, + `status` (same three values). `progressStatus`, `recruitmentStatus` unchanged
- `PATCH /posts/{postUuid}/status` body `{ status }`: the three values. 200 `UpdatePostStatusResponse { uuid, status }`, `status` = the stored value
- Unchanged shapes: `CompanionSummaryResponse` (admin), every `/parties` response, `CompanionNoticeResponse`, `PartyNoticeResponse`
- Private with `isPlanPublic = true` → 400 `INVALID_INPUT_VALUE`

### DB 스키마

`V65__post_visibility_and_single_status.sql`, on `post`:

1. `UPDATE post SET status = 'COMPLETED' WHERE progress_status = 'COMPLETED'` (any other value keeps its `status`)
2. One `ALTER TABLE`: `DROP COLUMN progress_status`, `ADD COLUMN is_public BOOLEAN NOT NULL DEFAULT TRUE`, `ADD INDEX idx_post_lounge (hidden, is_public, created_at)`

- `idx_post_hidden_created_at` stays: the admin list orders all visible posts by it.
- The update is repeatable and the `ALTER` is atomic, so a failed migration can run again.
- No way back to the previous image after this (accepted in the intent).

## 구현 메모

- Old sort names need an order the enum name cannot give (`COMPLETED` < `RECRUITING` < `RECRUITMENT_COMPLETED`). `Post` gets two private read-only `@Formula` properties for ordering only: `progressOrder` (completed 0, else 1; ascending = today's `progressStatus` ascending) and `recruitmentOrder` (recruiting 0, else 1; ascending = today's `status` ascending, and `recruitmentStatus` keeps its reversed direction). `LegacyPartySort` maps to them. Rejected: renaming the third value to sort last (it still separates closed from completed), and JPQL `CASE` through `JpaSort.unsafe` (does not reach the criteria search or `post.` paths).
- The status route must not call the self-locking `completeParty`: `PostService` holds the locked post and calls the shared method.
- Rejected: a `GENERATED` `progress_status` column kept for rollback. It would keep reads of the old image alive but its inserts and updates write the column and would fail.

## 바뀌는 기존 테스트

Updated by the tester only (locked acceptance tests of earlier bricks), before any code:

| Test (under `acceptance/`) | Conflict | Expected after |
|---|---|---|
| `companion/LegacyTwoStepCreateAcceptanceTest` | reads `post.progress_status` by SQL | same check without the column |
| `companion/CompletedCompanionWriteAcceptanceTest` | reads `progress_status` and expects stored `status` `RECRUITMENT_COMPLETED` | stored `status` is `COMPLETED` |
| `companionapi/PlanRouteAcceptanceTest` | non-member notice of a plan-public post is 403 | 200 |
| `companionapi/CompanionListAcceptanceTest` | exact key set of `/users/me/companions` | + `isPublic`, `status`; admin lists unchanged |
| `src/dockerTest` `companionapi/CompanionRouteRaceAcceptanceDockerTest` | `progress_status = 'COMPLETED'` in SQL | `status = 'COMPLETED'` |
| `src/dockerTest` `companion/CompanionConcurrencyAcceptanceDockerTest` | `PROGRESS_SQL`, stored `status` after completion | `status` is `COMPLETED` |
| `src/dockerTest` `companion/CompanionMigrationAcceptanceDockerTest` | `POST_COLUMNS` holds `progress_status`; keep checking the V62 schema at V62 (fixed target version), not at the latest | unchanged meaning |

Changed by the implementer (not locked): `companion/PartyNoticeIntegrationTest`, `companion/LegacyPartySortTest`, `companion/support/CompanionExitSeeder`, `post/PostPartySyncIntegrationTest`, and in `src/dockerTest` `companion/PostUpdatePartyCompleteDeadlockDockerTest`, `companion/CompletionJoinRaceDockerTest`, `post/PostListRowsExaminedDockerTest`. `dockerTest` is outside the local gate and cannot run in this session (no Docker socket): the implementer compiles it (`compileDockerTestKotlin`) and the PR's CI runs it before the merge.

## 마일스톤

1. REQ-004 column, migration, derived values, sorts (old routes stay green)
2. REQ-001, REQ-002, REQ-003
3. REQ-005
4. REQ-007 and the implementer's own list of changed tests

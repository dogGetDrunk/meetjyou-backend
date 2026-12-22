---
description: Post / plan / idempotency rules — loaded only when working in post/, plan/ or common/idempotency/
paths:
  - "**/post/**"
  - "**/plan/**"
  - "**/common/idempotency/**"
---

# Post & Plan Modules

## Idempotent create (`Idempotency-Key` header)
Opting a new create endpoint in:
1. Add a value to `IdempotencyScope`; accept an optional `Idempotency-Key` header
2. Service: `validateKeyLength` first (over 255 chars → 400 `INVALID_INPUT_VALUE`), then `resolveExisting` before creating, `record` after (same transaction)
3. Controller: catch `DataIntegrityViolationException` → `resolveAfterConflict(...) ?: throw e` (see `PostController`) — no key row means the violation was not the idempotency race, so the original exception propagates (mapped unique → 409, unmapped → 500), never a NotFound

- `resolveAfterConflict` re-checks the request hash — never replace it with a plain lookup by key (would return the winner's resource to a different body)
- `IdempotencyKeyService.record` stays non-`@Transactional` and never catches the unique violation (session becomes rollback-only)
- The unique constraint lives in both the JPA annotation and Flyway — tests build the H2 schema from annotations
- Hash = SHA-256 of the serialized request DTO → changing DTO fields changes the hash. Same key + different body → 409
- Known limit: key rows are never expired or cleaned up

## Post ↔ companion ↔ plan
- The post row is the companion's root (companion rules): capacity, itinerary, destination, `joined`, `progressStatus` and recruitment `status` are its own columns. `POST /parties` creates it hidden (`CompanionInfoService.createParty`, with the HOST membership and ChatRoom); `POST /posts` publishes that row (`partyUuid` = `legacyPartyUuid`), at most one listing per companion: a published one → 409 `PARTY_POST_ALREADY_EXISTS`, checked under the post row lock. `DELETE /posts/{uuid}` hides it again with a new `uuid`; the companion stays
- `updatePost` changes only title, content, `isInstant`, companion spec and `isPlanPublic`. Capacity, itinerary, destination and the plan link are written by the party-info update (`CompanionInfoService.updatePartyInfo`), the plan copy's content by the party plan routes (`CompanionPlanService`)
- Post writes (create, edit, status, delete, image PAR/delete) and the representative shown in responses (`authorUuid`/`author`) follow the current host (`CompanionMember.isCurrentHost`: HOST + JOINED), never `post.author`: that column only records who wrote it. Lists batch-load hosts (`findAllWithUserByPartyUuidInAndRoleAndMemberStatus`); a companion without one (completed, its host left: the row stays HOST + LEFT) shows `authorUuid`/`author` as `null`, never the writer and with no log (human decision, 2026-12-06). The create response, which always names a host, uses the current host or else the requester. The per-user list (`/posts/author/{uuid}`, `/users/me/posts`) = published posts the user hosts
- The post shows its plan copy (`Post.followPlan`) and only sets `isPlanPublic` (null while there is no plan). There is no plan column on the post
- Posts of a COMPLETED companion are read-only, images included: the image upload PAR and delete go through `assertCurrentUserIsPostHost` (current host → 403, then completed → 409, no row lock, like the party image routes). `updatePost`, `updatePostStatus` and `deletePost` lock the post row first (`PostRepository.lockVisibleByUuid`), the row `completeParty` writes. `createPost` locks it before its key lookup, so a same-key retry that waited finds the winner's key row instead of failing the one-listing check
- `updatePartyInfo` locks the post row, then checks current host → not completed → a changed `itinStart` not in the past → `capacity >= joined` (409 `PARTY_CAPACITY_BELOW_JOINED`) → plan, before writing anything. Party responses derive `recruitmentStatus` from the post's `status` (RECRUITMENT_COMPLETED → CLOSED, RECRUITING → OPEN)
- Post lists (`GET /posts`, `/posts/author/{uuid}`, `/users/me/posts`, `/users/{uuid}/advanced-info`) return the plan with `markers = []`: markers carry store summaries, and the app opens the plan through the party anyway (human decision 2026-12-14). Only the post detail and the party paths give markers
- **A companion's plan is its own copy** (`companion/plan/`, tables `companion_plan` and `companion_plan_marker`; 83rd weekly meeting item 5). Linking a personal plan (party create, or `planUuid` in the party-info update) copies it through `CompanionPlanLinker.copyInto`: only the markers on the party's days (`PlanPartyWindow.cut`), no plan or marker memo, no owner. From then on the two never affect each other: editing or deleting the source leaves the party plan as it is, and the party plan is never reachable through `/plans` (404, also for the person who linked it) nor listed among anyone's plans
  - `planUuid` in the party-info update: the stored party plan's uuid → keep; another personal plan of the caller → delete the old party plan, then copy (the delete is flushed first: `uk_companion_plan_post`); a party plan uuid of another party → 404; someone else's plan → 403; null → delete it. Party responses' `planUuid` is the party plan's uuid
  - Only the current host writes it, through `PUT /parties/{uuid}/plan` (title, destination, centre), `PUT /parties/{uuid}/plan/markers` (`CompanionPlanService`) and `PUT /parties/{uuid}/plan/notice` (`CompanionPlanNoticeService`; `CompanionPlanWriteLock` takes post lock → current host → not completed → companion plan lock); a completed party → 409. Its period is always the party's itinerary: a date change never touches markers, reads hide the markers outside it, and a marker replace stores exactly the request, so markers hidden at that moment are gone (critique decision C-r1-02 of brick 20261217-party-owned-plan-copy). A `memo` in the request is ignored
- Plan reads by plan uuid (`GET /plans/{uuid}`, `/markers`) are owner-only and cover personal plans only. Everyone sees a party plan only through its party, cut to that party's itinerary by `PlanPartyWindow`: the host who linked it included, with no memo and `userUuid = null`
  - The cut spans the party's itinerary: `itinStart`/`itinFinish` = the party's, markers only on the party's KST dates, day 1 = the party's first KST day (start date + `dayNum` - 1 = marker date, human decision 2026-12-06). Days without markers stay empty; no marker on the party's days gives an empty marker list, never a 404 or `null`
  - Paths: `GET /parties/{uuid}/plan` (JOINED member or the party's post has `isPlanPublic`; a deleted post counts as not public), post responses (`PostService.resolvePlanView`, the post's party, when `isPlanPublic`)
  - A COMPLETED party shows the same party plan: no snapshot is taken, since the plan can no longer change after completion
- Marker replace on a personal plan (`replaceMarkers`) takes the plan row lock (`PlanRepository.findForUpdateByUuid`) as the transaction's first read — no plain plan/marker read before it. Plan delete locks markers then the plan (reverse order), so a concurrent replace + delete deadlock is accepted and handled after the fact as 409 `CONCURRENT_REQUEST_CONFLICT`
- No ON DELETE CASCADE on plan FKs. Deleting a personal plan touches no party or post: no party links one. The copy reads the source with plain reads, so linking and deleting the same plan never wait on each other (`PartyAggregateDeadlockDockerTest`)

## View count (`post/view/`)
- One view per user per post per 10 minutes, decided from `post_view_logs`. Known limit, accepted (human decision, 2026-12-05): the log check and the upsert are not atomic, so two concurrent views by the same user can count twice. Making it atomic needs insert-or-lock ordering to avoid gap-lock deadlocks; not worth it for this metric
- `cleanupOldViewLogs` (every 10 min) deletes older logs in 1,000-row batches until a batch comes back short; the method has no transaction and each `deleteOldLogs` call commits on its own, so a backlog never holds one long transaction

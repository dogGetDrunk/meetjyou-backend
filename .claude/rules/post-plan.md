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

## Post ↔ party ↔ plan
- The party comes first (`PartyInfoService.createParty`, with its HOST membership and ChatRoom); a post is attached to an existing party (`partyUuid`), at most one per party (`uk_post_party` → 409 `PARTY_POST_ALREADY_EXISTS`, also checked under the party row lock). Deleting a post does not delete the party
- Capacity, itinerary, destination (region/place/tour id) and the plan live on the party only; post responses read them from `post.party`, and `updatePost` changes only title, content, `isInstant`, companion spec and `isPlanPublic`. Writers: the party-info update (`PartyInfoService.updatePartyInfo`), and for the plan link also the host hand-over on leave (`PartyPlanHandover`: party and post move to the new host's copy, an empty one when the plan shares no day with the party; under the party → post locks)
- Post writes (create, edit, status, delete, image PAR/delete) and the representative shown in responses (`authorUuid`/`author`) follow the party's current host (`UserParty.isCurrentHost`: HOST + JOINED), never `post.author` — that column only records who wrote it. Lists batch-load hosts (`findAllWithUserByPartyUuidInAndRoleAndMemberStatus`); a party without one (a completed party whose host left: the row stays HOST + LEFT) shows `authorUuid`/`author` as `null`, never the writer and with no log — a post has no representative of its own (human decision, 2026-12-06). The create response, which always names a host, uses the current host or else the requester. The per-user list (`/posts/author/{uuid}`, `/users/me/posts`) = posts of parties the user hosts
- The post's plan follows the party (`Post.followPartyPlan`): the party picks the plan (the new plan must be the caller's own — otherwise `isPlanPublic=true` exposes someone else's plan; re-sending the stored one skips the check, so a delegated host can still edit), the post only sets `isPlanPublic` (null while the party has no plan, except a completed party's post whose plan was deleted: it keeps the flag so its snapshot stays visible)
- Posts of a COMPLETED party are read-only, images included: the image upload PAR and delete go through `assertCurrentUserIsPostHost` (current host → 403, then completed → 409, no row lock, like the party image routes). `updatePost`, `updatePostStatus` and `deletePost` take the party row lock (`PartyService.lockPartyOfPost`) before loading the post, then the post row (`PostRepository.lockByUuid`) — `completeParty` writes post `status` under that lock. `createPost` locks the party row before its key lookup, so a same-key retry that waited finds the winner's key row instead of failing the one-post check
- `updatePartyInfo` locks the party row, then checks current host → not completed → a changed `itinStart` not in the past → `capacity >= joined` (409 `PARTY_CAPACITY_BELOW_JOINED`) → plan, before writing anything; a plan switch then locks the post row (party → post) to move `post.plan`. `updatePostStatus` syncs party `recruitmentStatus` (RECRUITMENT_COMPLETED → CLOSED, RECRUITING → OPEN)
- Post lists (`GET /posts`, `/posts/author/{uuid}`, `/users/me/posts`, `/users/{uuid}/advanced-info`) return the plan with `markers = []`, completed parties' snapshots included: markers carry store summaries, and the app opens the plan through the party anyway (human decision 2026-12-14). Only the post detail and the party paths give markers
- Plan reads by plan uuid (`GET /plans/{uuid}`, `/markers`) are owner-only. Everyone else sees a plan only through a party, cut to that party's itinerary by `PlanPartyWindow` — never build a non-owner plan response without it
  - The cut spans the party's itinerary whatever the plan's own period: `itinStart`/`itinFinish` = the party's, markers only on the KST dates both the plan and the party cover (markers are client-written and can lie outside their plan's period), day 1 = the party's first KST day (start date + `dayNum` - 1 = marker date, human decision 2026-12-06). Days the plan does not cover are days without markers; a plan sharing no day gives an empty marker list, never a 404 or `null`
  - Paths: `GET /parties/{uuid}/plan` (JOINED member or the party's post has `isPlanPublic`; a deleted post counts as not public), post responses (`PostService.resolvePlanView`, the post's party), party detail `planSnapshot` (same rule, `null` instead of 403)
  - `PlanPartyWindow.cut` also drops the plan memo (`Plan.memo` is owner-private; shared content goes in the party notice). Stored snapshots keep it and lose it on read. The admin-only `GET /plans/user/{userUuid}` still returns it (human decision, 2026-12-02)
  - The snapshot freezes each marker's store summary (address, `active`) as of completion, like the plan's own `place`. `party.plan_snapshot` is MEDIUMTEXT (`V59`): 200 markers with summaries outgrow TEXT
  - A COMPLETED party shows its completion snapshot (`PartyService.readPlanSnapshot`), never the live plan: edits after completion stay in the owner's own plan (기능 정의서 파티 종료 정책). No snapshot or an unreadable one → 404, no fallback
- Marker replace (`replaceMarkers`) takes the plan row lock (`PlanRepository.findForUpdateByUuid`) as the transaction's first read — no plain plan/marker read before it. Plan delete locks markers then the plan (reverse order), so a concurrent replace + delete deadlock is accepted and handled after the fact as 409 `CONCURRENT_REQUEST_CONFLICT`
- No ON DELETE CASCADE on plan FKs — deleting a plan detaches `party.plan`, `post.plan`, `post.isPlanPublic` first. A completed party's post keeps `isPlanPublic`: outsiders still see the completion snapshot through it. The completed check is inside the same UPDATE (correlated subquery), not read beforehand, so a completion committing meanwhile is not missed (`PlanDeleteCompletedPartyDockerTest`)
- That detach is a bulk `UPDATE ... WHERE plan = ?` (`detachPlan`), party before post — never load-and-null the rows: a snapshot read would overwrite a link switched to another plan meanwhile (#201), and party-first matches `updatePartyInfo`'s party-row-first lock order (no deadlock while the edit keeps its plan; a plan switch is an accepted deadlock — see party rules)

## View count (`post/view/`)
- One view per user per post per 10 minutes, decided from `post_view_logs`. Known limit, accepted (human decision, 2026-12-05): the log check and the upsert are not atomic, so two concurrent views by the same user can count twice. Making it atomic needs insert-or-lock ordering to avoid gap-lock deadlocks; not worth it for this metric
- `cleanupOldViewLogs` (every 10 min) deletes older logs in 1,000-row batches until a batch comes back short; the method has no transaction and each `deleteOldLogs` call commits on its own, so a backlog never holds one long transaction

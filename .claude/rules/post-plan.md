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
- Creating a post also creates its Party and ChatRoom; deleting a post does not delete the party
- A post may only attach a plan owned by its author (`resolvePlanReference`) — otherwise `isPlanPublic=true` exposes someone else's plan. Plan changes sync to `party.plan`
- Posts of a COMPLETED party are read-only. `updatePost` and `updatePostStatus` take the party row lock (`PartyService.lockPartyOfPost`) before loading the post, then the post row (`PostRepository.lockByUuid`) — `completeParty` writes post `status` under that lock, and `updatePost` writes party `capacity`/itinerary/`destination` (see party rules)
- `updatePost` syncs `capacity`/`itinStart`/`itinFinish`/`location` to the party (`Party.syncFromPost`) and rejects `capacity < party.joined` with 409 `PARTY_CAPACITY_BELOW_JOINED` before any plan/field/compPreference change. `updatePostStatus` syncs party `recruitmentStatus` (RECRUITMENT_COMPLETED → CLOSED, RECRUITING → OPEN)
- Plan reads by plan uuid (`GET /plans/{uuid}`, `/markers`) are owner-only. Everyone else sees a plan only through a party, cut to the days it shares with that party's itinerary (KST dates, days renumbered from 1) by `PlanPartyWindow` — never build a non-owner plan response without it
  - Paths: `GET /parties/{uuid}/plan` (JOINED member or the party's post has `isPlanPublic`; a deleted post counts as not public), post responses (`PostService.resolvePlanView`, the post's party), party detail `planSnapshot` (same rule, `null` instead of 403)
  - `PlanPartyWindow.cut` also drops the plan memo (`Plan.memo` is owner-private; shared content goes in the party notice). Stored snapshots keep it and lose it on read. The admin-only `GET /plans/user/{userUuid}` still returns it (human decision, 2026-12-02)
  - A COMPLETED party shows its completion snapshot (`PartyService.readPlanSnapshot`), never the live plan: edits after completion stay in the owner's own plan (기능 정의서 파티 종료 정책). No snapshot or an unreadable one → 404, no fallback
- Marker replace (`replaceMarkers`) takes the plan row lock (`PlanRepository.findForUpdateByUuid`) as the transaction's first read — no plain plan/marker read before it. Plan delete locks markers then the plan (reverse order), so a concurrent replace + delete deadlock is accepted and handled after the fact as 409 `CONCURRENT_REQUEST_CONFLICT`
- No ON DELETE CASCADE on plan FKs — deleting a plan detaches `party.plan`, `post.plan`, `post.isPlanPublic` first
- That detach is a bulk `UPDATE ... WHERE plan = ?` (`detachPlan`), party before post — never load-and-null the rows: a snapshot read would overwrite a link switched to another plan meanwhile (#201), and party-first matches `updatePost`'s party-row-first lock order (no deadlock while the edit keeps its plan; a plan switch is an accepted deadlock — see party rules)

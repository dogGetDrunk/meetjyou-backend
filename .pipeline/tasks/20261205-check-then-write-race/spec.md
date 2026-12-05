# Spec

Root cause: the check and the write it guards are not under the same lock. Fix = take the row lock the check depends on before reading it (delete paths, app version), plus after-commit cache eviction. View-count double increment is documented only (human decision in intent).

## 요구사항

### REQ-001 deleteParty reads the party under the party row lock

- 요구사항: `PartyService.deleteParty` replaces `partyRepository.findByUuid` with `partyRepository.lockByUuid` (PartyRowLock: `SELECT ... FOR UPDATE` + locked refresh) as the first party read, before `verifyPartyHost` and `requireNotCompleted`. Missing party → `PartyNotFoundException` (404) as today. Delete order and `DeletedImageOwnersEvent` unchanged. Lock order becomes party → chat → post → user_party, the same party-first order as `completeParty` and `PartyExitService`.
- 수용 기준:
  - AC-1a: completion holds the party lock and commits first → deleteParty waits on the lock, then fails with `PartyCompletedException` (409 `PARTY_COMPLETED`); party, post, memberships stay; party is COMPLETED.
  - AC-1b: deleteParty holds the party lock and commits first → completeParty waits, then fails with `PartyNotFoundException` (404); party is gone.
  - AC-1c: existing behavior kept: retry of an already-deleted party → 404, non-host → 403 with nothing deleted, completed party → 409 with nothing deleted, full FK delete order and image event.
- 수용 테스트 ID: AT-001
- 테스트:
  - AC-1a: `PostUpdatePartyCompleteDeadlockDockerTest` (changed): the writer list run while completion holds the party lock gains "party delete". The seed also creates the party's chat room. Existing assertions (party COMPLETED, post present and unchanged, plan links unchanged) plus new ones for every writer: the chat room still exists and the HOST membership is still JOINED (C-r1-04). Expected failure `PartyCompletedException` (already the expected type). Fails on the old code: the old delete waits only on the post row, then deletes everything.
  - AC-1b: same test (changed): new `given` where deleteParty is the lock holder and completeParty the waiter. The `race` helper is generalized to take the holder action (today it hard-codes completion as holder). Behavior pin (old code also gives 404 in this order), required because it is a success criterion.
  - AC-1c: `DeletePartyTest` (changed): mocks move from `partyRepository.findByUuid` to `partyRepository.lockByUuid`; scenarios and assertions unchanged.

### REQ-002 deletePost locks party then post

- 요구사항: `PostService.deletePost` calls `partyService.lockPartyOfPost(postUuid)` (missing post → `PostNotFoundException` 404), then `postRepository.lockByUuid(postUuid) ?: throw PostNotFoundException`, then the host check and `post.party.requireNotCompleted()`. Same order as `updatePost`/`updatePostStatus`.
- 수용 기준:
  - AC-2a: completion holds the party lock and commits first → deletePost waits, then fails with `PartyCompletedException` (409); post remains with status RECRUITMENT_COMPLETED.
  - AC-2b: existing behavior kept: non-host 403, completed party 409, host deletes the post (comp preferences removed, image event).
- 수용 테스트 ID: AT-002
- 테스트:
  - AC-2a: `PostUpdatePartyCompleteDeadlockDockerTest` (changed): writer list gains "post delete", same assertions. Fails on old code (old delete waits on the post row, then deletes the post).
  - AC-2b: `PostHostAuthorizationTest` as it is (already stubs `postRepository.lockByUuid`; `partyService` is a mock so `lockPartyOfPost` is a no-op).

### REQ-003 leave and party delete no longer deadlock

- 요구사항: no code beyond REQ-001. With both paths party-first, the accepted deadlock "deleteParty ↔ PartyExitService.leaveParty" is gone: delete waits on the party row, then deletes after the leave commits.
- 수용 기준:
  - AC-3: leave holds its locks (paused before its chat_participant delete) → deleteParty waits on a lock; leave commits; delete succeeds; party and chat room are gone; neither side gets a deadlock exception.
  - AC-3b: `.claude/rules/party.md` drops this pair from the accepted-deadlock list and adds deletion to the "Locked today" list; `PostService.deletePost` noted in post-plan rules lock order line.
- 수용 테스트 ID: AT-003
- 테스트: `PartyAggregateDeadlockDockerTest` scenario "멤버가 파티를 나가는 중일 때 / 호스트가 같은 파티를 동시에 삭제하면" (changed): expectations from "one side deadlocks" to AC-3 (both succeed, contender waited, party and chat room null). Fails on old code (deadlock rolls one side back).

### REQ-004 app version writes are transactional and lock the version row

- 요구사항:
  - `AppVersionRepository.findForUpdateByVersionAndPlatform(version, platform)`: `@Lock(PESSIMISTIC_WRITE)` JPQL query (same pattern as `PlanRepository.findForUpdateByUuid`). It is the transaction's first read of that row, so no refresh is needed.
  - `updateVersion`, `setForceUpdate`, `setStoreReleased`, `deleteVersion`: `@Transactional`, read the row with `findForUpdateByVersionAndPlatform`; the entity is managed, so the explicit `save` is dropped and dirty checking writes it.
  - `addVersion`, `updateStoreUrl`: `@Transactional` (no lock; out of scope per intent).
  - `checkVersion`, `getLatestVersion`, `getAllVersions`: `@Transactional(readOnly = true)`.
- 수용 기준:
  - AC-4a: two admin writes on different columns of one version overlap (holder `setForceUpdate(true)` holds the lock, contender `setStoreReleased(true)` waits) → both values remain.
  - AC-4b: two writes on the same column overlap (holder `setForceUpdate(true)`, contender `setForceUpdate(false)`) → holder returns previous `false`, contender waits and returns previous `true`; final `false`.
  - AC-4c: existing service behavior unchanged (`AppVersionServiceTest`).
- 수용 테스트 ID: AT-004
- 테스트:
  - AC-4a, AC-4b: new `AppVersionLostUpdateDockerTest` (MySQL). No existing test runs app version writes against a real DB with concurrency; H2 is READ COMMITTED and does not show the row-lock wait. Uses the established holder/contender latch + `data_lock_waits` pattern. Fails on old code (contender never waits; the holder's full-row update overwrites `storeReleased`).
  - AC-4c: `AppVersionServiceTest` (changed): write-path stubs move from `findByVersionAndPlatform` to `findForUpdateByVersionAndPlatform`; `verify { save }` checks on update paths become checks on the entity's fields (no save call).

### REQ-005 cache eviction after commit

- 요구사항: every write evicts `summaryCache[platform]` through one private helper: inside an active transaction synchronization → `TransactionSynchronization.afterCommit`; otherwise immediately. Never evict before commit.
- 수용 기준:
  - AC-5a: a write's transaction is open and not committed; a concurrent `/check` rebuilds the summary from the old committed data; the write commits → the next `/check` shows the new value.
  - AC-5b: the existing in-flight-lookup race stays fixed (lookup paused in its DB read while a write evicts).
  - AC-5c: rollback → no eviction needed for correctness (cache still matches committed data); no assertion beyond no error.
- 수용 테스트 ID: AT-005
- 테스트:
  - AC-5a: new `AppVersionCacheCommitTest` (H2 `@DataJpaTest`, service built by hand with real repositories). `AppVersionCacheStaleTest` uses mocks without a transaction and cannot show a before-commit eviction. Setup (C-r1-01): class annotated `@Transactional(propagation = NOT_SUPPORTED)` so no test-managed transaction exists; seed rows committed first; `/check` once to fill the cache. Thread A runs `setForceUpdate` inside `TransactionTemplate` and blocks on a latch after the service call, before commit. Thread B (no transaction shared) calls `/check` and must see the old value (proves the old summary was re-cached). Release A, it commits; `/check` on the test thread must show the new value. Red run on the pre-change service recorded in result.md.
  - AC-5b: `AppVersionCacheStaleTest` as it is (no transaction synchronization there → immediate eviction path, same as today).

### REQ-006 view-log cleanup drains all old rows

- 요구사항: `cleanupOldViewLogs` loops `deleteOldLogs(cutoff, BATCH_SIZE = 1000)` until a batch deletes fewer than `BATCH_SIZE` rows, cutoff fixed once per run. Each batch commits on its own: the scheduled method is not `@Transactional`; `deleteOldLogs` gets `@Transactional` on the repository method and returns the deleted row count.
- 수용 기준:
  - AC-6: 2,500 rows older than the cutoff and 1 fresh row → one run leaves only the fresh row.
  - AC-6b: each batch commits on its own: `cleanupOldViewLogs` carries no `@Transactional`, `deleteOldLogs` carries `@Transactional` (C-r1-02).
- 수용 테스트 ID: AT-006
- 테스트:
  - AC-6: new `PostViewLogCleanupDockerTest` (MySQL, `src/dockerTest`; C-r1-03: the native `DELETE ... LIMIT` and its affected-row count run as in production; H2 is not relied on). `PostViewServiceTest` is mock-based and never runs the query. Fails on old code (1,000 deleted per run). Rows seeded with one batched JDBC insert.
  - AC-6b: same test class, a reflection check of both annotations (C-r1-02). Chosen over observing commits between batches from a second connection: the service is built by hand in tests, so a proxy-dependent observation would not see a `@Transactional` added to the service anyway; the annotation check catches exactly that regression.

### REQ-007 view-count double increment documented

- 요구사항: comment on `incrementIfEligible` (why the check-then-upsert can count a concurrent same-user view twice and why it is accepted), and a line in `.claude/rules/post-plan.md` (known limit, human decision 2026-12-05).
- 수용 기준: AC-7: both texts present; no behavior change.
- 수용 테스트 ID: AT-007
- 테스트: none (documentation only; `PostViewServiceTest` as it is pins unchanged behavior).

## 확정 인터페이스

### API 시그니처·DTO

- No HTTP contract change. No new error code: losers get existing 409 `PARTY_COMPLETED` / 404.
- `AppVersionRepository.findForUpdateByVersionAndPlatform(version: String, platform: Platform): AppVersion?` (new)
- `PostViewLogRepository.deleteOldLogs(cutoff: Instant, batchSize: Int): Int` (return type Unit → Int, now `@Transactional`)

### DB 스키마

- No change, no migration.

## 마일스톤

1. Delete paths (REQ-001..003) + docker tests + rules
2. App version (REQ-004, 005) + tests
3. View-log cleanup + docs (REQ-006, 007)
4. `./gradlew test`, `./gradlew dockerTest`, gate

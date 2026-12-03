### C-r1-01 Immediate deletion calls the image-delete API methods, but the spec never says they are pure storage calls

**Grounds.** REQ-002 says the async job calls `PartyImgService.deletePartyImg` and `PostImgService.deletePostImg` ("기존 메서드, 원본과 썸네일, 404 성공"). Those names belong to the services behind `DELETE /parties/{uuid}/img` and `DELETE /posts/{uuid}/img`. `.claude/rules/post-plan.md` says post image delete "follow[s] the party's current host (`UserParty.isCurrentHost`)". That means the post image delete path checks the host and loads the row. The spec does not say whether these methods also:
- look up the party or post row,
- check the host through `CurrentUserProvider`, or
- write the party image state.

**Impact.**
- On the `image-cleanup-` thread there is no SecurityContext, and the row was deleted in the commit just made. A lookup or host check would throw (`PartyNotFoundException`, `UserNotFoundException`) before any OCI call. The listener catches it and logs a warn, and nothing is deleted. Every immediate deletion would fail silently, which breaks success criterion 1 (intent line 72).
- Any DB read inside these methods would also open a transaction or take a connection. That contradicts AT-002's "트랜잭션 없이 호출됨".

**Suggested fix.**
- State in REQ-002 the exact method used and confirm it does only the OCI calls: no repository access, no `CurrentUserProvider`, no `@Transactional`.
- If no such method exists, call `OracleObjectStorageService.deleteObject` directly with the `ImageTarget` names, which is the same naming REQ-004 already uses.

### C-r1-02 The spec does not check where an `INHERITED` party image is read from before it deletes `image/post/` files of live parties

**Grounds.**
- REQ-001 lists party image states `INHERITED`, `CUSTOM` and `NONE`, and has `deletePost` publish the post uuid whatever those states are.
- REQ-004 deletes every `image/post/{uuid}` whose post row is gone.
- `.claude/rules/post-plan.md`: "Deleting a post does not delete the party".
- Intent line 39: "살아 있는 파티와 모집글의 이미지는 절대 지우지 않음".

**Impact.** Suppose an `INHERITED` party serves its image from its post's object (`image/post/{postUuid}-*`) instead of its own `image/party/` copy. Then deleting the post, or the next sweep, deletes the image a live party still shows, which violates intent line 39. The spec gives no grounds either way.

**Suggested fix.** Main designer: state where an `INHERITED` party's image download and PAR resolve to. If that is the post's object, raise the conflict with the human before going further. Intent lines 39 and 76 would then contradict each other.

### C-r1-03 Withdrawal, multi-party bulk deletion and the 403 and empty no-publish cases have no test

**Grounds.**
- Intent success criterion (line 72) names "나가기와 탈퇴의 파티 삭제".
- REQ-001's acceptance: "세 경로의 정상 삭제마다 지운 uuid가 정확히 담긴 이벤트 1건, 실패 경로는 0건".
- REQ-001 also says `deleteParty` does not publish on 404, 403 or 409, and `PartyBulkDeleter` does not publish when there are no parties.

What the tests cover:
- `DeletePartyTest` covers only 404 and 409. 403 is not covered.
- `PartyBulkDeleter` is covered only by the leave API case in AT-002, which deletes a single party. Nothing checks:
  - that several parties and posts land in one event (a withdrawal with two lone-host parties),
  - that the withdrawal path triggers deletion at all,
  - that an empty `deleteAll` publishes nothing.

**Impact.** Three things could regress unnoticed: the withdrawal path, the "한 이벤트로 전부" behaviour, and no-publish on failure.

**Suggested fix.** Add these cases:
- a 403 case to `DeletePartyTest`;
- a withdrawal case in `DeletedImageCleanupIntegrationTest`, or by extending `WithdrawalPartyExitIntegrationTest`: a user hosting two lone parties, one with a post, expecting all their images deleted;
- a check that `deleteAll` with no parties publishes nothing.

### C-r1-04 AT-004's acceptance includes a DB query exception, but no test case covers it

**Grounds.** REQ-004 acceptance: "목록 조회나 DB 조회 예외가 메서드 밖으로 나가지 않고 알림 1건". The `OrphanImageSweepSchedulerTest` case list has only "목록 조회 예외 → 알림 1건과 예외 미전파". There is no case where `findExistingUuids` throws.

**Impact.** An acceptance criterion with no test. A DB failure path that leaks the exception, or skips the alert, would pass the gate.

**Suggested fix.** Add a case where `PartyRepository.findExistingUuids` (or `PostRepository`) throws. Expect: no exception propagates, one alert, and no deletes for that page.

### C-r1-05 Async work left over from earlier cases can leak into later cases in the shared test context

**Grounds.** REQ-002 makes the executor a single long-lived thread owned by the listener bean. The tests deliberately share the Spring context with `ImageParConnectionIntegrationTest` (same annotations and `@MockBean` list). In the "막힌 OCI" case, a delete stub waits on a latch. The spec does not require any case to wait until the executor is idle before it ends, and it does not say what happens if the latch case fails before releasing.

**Impact.**
- `@MockBean` mocks reset after each test. A delete still queued from one case can run after that reset and count toward the next case's `verify`, so delete-count assertions (the 4 and 2 deletes) become flaky.
- If the latch case fails before releasing, the only executor thread stays blocked. Every later async case in the cached context then times out.

AT-002's results would not be reliable.

**Suggested fix.** In the test section, require that:
- each case waits for the executor to drain (for example a test-visible idle check or a submitted sentinel task) before it ends;
- the latch is released in `finally` or `@AfterEach`.

### C-r1-06 The sweep's run time on the shared scheduler thread is not bounded or checked (unverified premise)

**Grounds.**
- REQ-004 runs the sweep as a plain `@Scheduled` method.
- Intent line 31: the first run also deletes every file already left in the bucket. That is a one-OCI-call-per-object loop over an unknown backlog.
- `.claude/rules/notification.md`: `NotificationDispatcher` is also `@Scheduled`.
- If the scheduling pool is Boot's default single thread, a long sweep holds that thread. Outbox push dispatch, and the 04:00 purge if it runs late, then wait. The supplied documents do not state this project's pool size, so this is unverified.

**Impact.** Pushes could be delayed for as long as the first sweep runs. The spec has no step to check this.

**Suggested fix.** Main designer:
- confirm the configured `spring.task.scheduling.pool.size`, or whether a scheduler pool is set up;
- if it is 1, either state that the delay is accepted, with an estimate of the backlog, or decide how to bound the sweep.

This design choice is left to the main designer.

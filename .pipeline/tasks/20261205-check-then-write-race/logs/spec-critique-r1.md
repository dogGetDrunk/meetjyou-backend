### C-r1-01 AC-5a test setup is unspecified, so the test can pass on the old code too

- **Defect:** REQ-005's test is described only as "H2 `@DataJpaTest`, service built by hand with real repositories, `TransactionTemplate`". It does not say two things the scenario depends on.
  - **The test-managed transaction must be turned off.** `@DataJpaTest` wraps each test in a transaction that rolls back. A `TransactionTemplate` inside the test joins that transaction, so `afterCommit` never fires.
  - **The concurrent `/check` must run on its own thread and in its own transaction** while the write transaction is still open.
- **Impact:**
  - If `/check` runs on the same thread inside the open write transaction, it reads the writer's uncommitted new value and caches it. The test then passes on the old code too, so the claim "Fails on old code (eviction inside the transaction...)" does not hold.
  - If the test-managed transaction stays on, eviction never happens and the test fails on the new code.
- **Suggested fix:** State the setup in the spec.
  - The test class or method uses `@Transactional(propagation = NOT_SUPPORTED)`. Rows are committed before the race starts.
  - The writer runs on thread A in `TransactionTemplate` and pauses before commit after the service call.
  - `/check` runs on thread B with no shared transaction and must return the old value (proving the old summary was re-cached).
  - Thread A commits, then `/check` returns the new value.
  - Record the red run on the pre-change code.

### C-r1-02 REQ-006 per-batch commit is a requirement with no test

- **Defect:** The intent's included scope says "1,000행 배치 반복, 배치마다 커밋" (intent.md:34). The rationale is to avoid one long lock (intent.md:21). REQ-006 puts this in the code (non-`@Transactional` scheduled method, `@Transactional` repository method), but AC-6 and `PostViewLogCleanupTest` only check that all old rows are gone at the end.
- **Impact:**
  - Under `@DataJpaTest`'s default test transaction, every `deleteOldLogs` call joins the one test transaction. AC-6 passes whether or not batches commit separately.
  - A later `@Transactional` added to `cleanupOldViewLogs` (one long transaction holding every deleted row's lock) would go unnoticed. That is exactly what the human chose to avoid.
- **Suggested fix:** Add a check that each batch commits on its own. For example:
  - Run the test without the test-managed transaction.
  - After the first batch, observe from a separate `REQUIRES_NEW` transaction (or a second connection) that 1,000 rows are already gone while the loop is still running, using a repository spy or a hook between batches.
  - Or state explicitly in the spec that this requirement is checked only by review, so the gap is a decision rather than an oversight.

### C-r1-03 REQ-006 test assumes H2 runs the MySQL-style native `DELETE ... LIMIT`, unverified

- **Defect:** REQ-006 puts AC-6 on H2 (`PostViewLogCleanupTest`, H2 `@DataJpaTest`) and says `PostViewServiceTest` "never runs the `DELETE ... LIMIT`". So no existing test is cited showing that this native query parses and runs on the test profile's H2. The loop also depends on the returned row count (new return type `Int`), which the plan treats as reliable on both databases.
- **Impact:** If H2 in the test profile's mode rejects `LIMIT` in `DELETE`, the planned test cannot run, and milestone 3 stalls or the query gets rewritten to suit H2. Even if it runs, an H2 pass does not show the MySQL batch behavior that production uses.
- **Suggested fix:** Pick one and state it in the spec.
  - Confirm, with the test profile's H2 mode as grounds, that the existing native query runs on H2.
  - Or put AC-6 in `src/dockerTest` (MySQL), where the query and the affected-row count match production.

### C-r1-04 AC-1a promises "memberships stay", but no named assertion checks it

- **Defect:** AC-1a says "party, post, memberships stay; party is COMPLETED". Its test cites the existing assertions of `PostUpdatePartyCompleteDeadlockDockerTest` as "exactly AC-1a's": party COMPLETED, post present and unchanged, plan links unchanged. None of those checks `user_party` rows. The chat room, which `deleteParty` deletes first, is also unchecked.
- **Impact:** Part of the acceptance criterion has no test. A partial delete (for example, chat or membership rows removed before the completed-party check rejects) would not be caught. That matters because REQ-001 deletes chat data and memberships in the same transaction as the check.
- **Suggested fix:** Either:
  - Add assertions to the "party delete" writer case that the party's `user_party` rows and its chat room still exist after the rejected delete.
  - Or narrow AC-1a's wording to what the test checks.

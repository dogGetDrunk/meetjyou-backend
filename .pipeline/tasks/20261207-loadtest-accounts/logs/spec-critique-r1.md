### C-r1-01 Integration spec will exceed the 5-per-minute limit it adds, so it gets 429s

- **Defect:** REQ-004 puts `/api/v1/internal/load-test-tokens` under `AuthRateLimitFilter` at 5 requests per minute per IP. The same plan has the new `LoadTestTokenBatchIntegrationTest` (MockMvc, H2, real filter chain) send at least 7 to 8 requests to that path from one client address:
  - AT-001: one issue plus the 401 case (REQ-002).
  - AT-002: N, N again, then M.
  - AT-004: one call.
  - AT-006: at least one call, plus a seeding call if the BOLD-only account is set up through the endpoint.
- **Gap in the spec:** It does not say how the test avoids the limit. Options include a distinct `remoteAddr` per case, a bucket reset between cases, or a test-profile setting. The spec does not say which one applies, or whether the filter's state is shared across cached Spring contexts.
- **Impact:** AT-001, AT-002, AT-004 and AT-006 fail or flake with 429 depending on execution order. That blocks REQ-007 (intent criterion 9).
- **Fix:** In REQ-001 or REQ-004, state how the integration spec isolates itself from the limit, and pin it in the test setup. Keep AT-005 as the only test that exercises the limit.

### C-r1-02 AT-007 asserts an exact `user` row count on a shared MySQL and leaves 2,000 accounts behind

- **Defect:** REQ-006 asserts that "`user` has 2,000 rows" on "a fresh Flyway-migrated MySQL", but the test runs on `SharedMySql`. Going by the name and the "same setup as `TermsPublishConcurrencyDockerTest`" wording, other dockerTest classes share that container. The spec defines no cleanup, so the 2,000 users plus their social and preference rows (about 10,000 rows in total) stay in the DB after the test.
- **Impact:**
  - The exact-count assertion fails whenever another class has already inserted users.
  - The leftover rows can break later dockerTests that count or scan `user`.
  - Both effects depend on class order, so the result is flaky.
- **Fix:**
  - Assert on the namespace (rows with nickname `lt-%` or KAKAO `loadtest-%` social accounts) or on the delta before and after, instead of the absolute table count.
  - Specify cleanup of the created rows after the test.

### C-r1-03 Milestones omit the module rule docs that list public paths and the load-test account

- **Defect:** `CLAUDE.md` names `.claude/rules/auth.md` as the source for public paths. That file lists only `POST internal/load-test-token (static secret header)`. `.claude/rules/user.md` describes the load-test account as the single KAKAO `loadtest-synthetic` row. REQ-001 to REQ-007 and milestones 1 to 4 add a new `permitAll` path and a family of `loadtest-%07d` accounts, but update neither document.
- **Impact:** After the merge, the rule docs contradict `SecurityConfig` and the account model. Future work on auth or users then starts from a wrong list of public paths, which is a security-relevant inventory.
- **Fix:** Add a milestone step to update both files:
  - `auth.md`: add the new public path and its rate limit.
  - `user.md`: describe the numbered `loadtest-` accounts, the `lt-` nickname format, and why they are unreachable by a real login.

### C-r1-04 Undefined outcome when an `lt-` nickname exists without its `loadtest-` social row

- **Defect:** REQ-001 finds existing accounts only through the social-account lookup (`findSocialAccountsWithUser`) and creates every number not found there. If a `user` row with nickname `lt-000000i` survives without its social row, creating account i violates `uk_user_nickname` on every call. Under the "Known behavior" rule that is an unmapped 500 that rolls back the whole batch, permanently, for every N ≥ i.
  - How the orphan arises: the seed-cleanup task in the intent's exclusions (`가짜 계정과 그 데이터 정리`) deletes social or preference rows but keeps user rows. Users are never hard-deleted elsewhere, and bulk DELETE on `user` is a Konsist violation.
- **Impact:** Intent criterion 2 (reuse plus incremental creation) silently depends on a contract with a later task that is written down nowhere.
- **Decision left open (main designer):** Either record the invariant "cleanup removes the user row together with its social row, or the batch fails" under Known behavior and in the result.md follow-ups for seed-cleanup, or make the batch also look up existing `lt-` nicknames.

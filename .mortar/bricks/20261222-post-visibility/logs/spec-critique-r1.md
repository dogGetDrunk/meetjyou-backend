### C-r1-01 The locked acceptance tests that this change breaks are not listed, and nobody is assigned to update them
- **Grounds:**
  - `intent.md:92` puts three groups of earlier bricks' acceptance tests in scope for updating: those that read the old completion column directly, those that expect 403 on the notice of a plan-public post, and those that pin the key set of the my-companions list. It also says the tester changes them, not the implementer ("고치는 것은 구현자가 아니라 테스터").
  - `spec.md` covers only the second group, through `PartyNoticeIntegrationTest` (REQ-005, `spec.md:45`).
  - REQ-004 (`spec.md:38`) drops `progress_status` but names only `CompletionAutoRejectIntegrationTest`, `UpdatePostStatusServiceTest` and `LegacyPartySortTest`. It names no test that reads the column.
  - The `MyCompanionResponse` additions (`spec.md:63`) name no key-set test to change.
  - Milestone 4 (`spec.md:90`) lists "changed existing tests" as an implementation step and does not say who does it.
- **Impact:**
  - Tests that read `post.progress_status`, or that pin the my-companions keys, will fail after milestones 1 and 2 with no planned change.
  - The implementer must then either stop or edit locked acceptance tests, which the project guardrails and the intent forbid.
  - Any such test in `src/dockerTest` fails late, because the gate command is `./gradlew test build` and `dockerTest` is a separate task.
- **Suggested fix:**
  - List every affected test for all three groups under its REQ, `src/dockerTest` included, with the expected change for each.
  - For earlier migration tests, say whether they migrate to a fixed version or to the latest one.
  - Mark which tests the tester updates before the lock, and limit milestone 4 to tests the implementer may change.

### C-r1-02 Existing logic that treats a completed post as `RECRUITMENT_COMPLETED` is not addressed
- **Grounds:**
  - Today a completed post reads as "모집 마감" in its status field (`intent.md:7`, `intent.md:53`). REQ-004 changes the stored value of those rows to `COMPLETED` (`spec.md:33`, `spec.md:72`).
  - The spec preserves the old meaning in two places only: wire values (`spec.md:36`) and sort order (`spec.md:37`).
  - It says nothing about queries, search filters or service checks that compare `post.status` with `RECRUITMENT_COMPLETED` or `RECRUITING`. It also does not say whether any existing request parameter typed `PostStatus`, other than the status route's body, would start accepting `COMPLETED`.
  - I did not check whether such comparisons exist in the code, because this run may read only the brick documents. The spec does not record a check either.
- **Impact:**
  - Any condition equal to `RECRUITMENT_COMPLETED` would silently stop matching completed posts. A list filter of that kind would return fewer rows and a smaller `totalElements` to the current app, with no error.
  - That would break REQ-006 and AC24 ("지금 있는 응답 칸은 이름과 값이 그대로").
  - AC18 and AC23 check response values and sort order, so they would not catch it.
- **Suggested fix:**
  - Add to REQ-004 the list of existing reads and comparisons of `post.status`, and state the rule for each. For example, an existing "closed" condition matches both `RECRUITMENT_COMPLETED` and `COMPLETED`.
  - If a status filter exists on a list or search, add a test with a completed post for rows and count.
  - If there are none, record the search that shows it.

### C-r1-03 The plan has no mechanism or named test for the old sort names on post lists
- **Grounds:**
  - REQ-004 requires "the direct post-list properties `status` and `progressStatus`" to keep working in today's order (`spec.md:37`).
  - The implementation note maps the new ordering properties only through `LegacyPartySort` ("`LegacyPartySort` maps to them", `spec.md:81`). The project rule limits that class to party lists: "`sort` on party lists goes through `LegacyPartySort`" (`.claude/rules/party.md`).
  - `Post.progressStatus` becomes "a derived, unmapped getter" (`spec.md:33`).
  - The only existing sort test named is `LegacyPartySortTest` (`spec.md:38`). The spec does not say that AT-004 covers post lists.
- **Impact:**
  - Without a translation step, `sort=progressStatus` on `GET /posts` or the posts-by-host lists would refer to a property that is no longer mapped, and would fail.
  - `sort=status` would order by the raw enum name, which puts completed posts before recruiting ones. The spec itself notes this order as wrong (`spec.md:81`).
  - Both break AC23 ("오류 없이 지금과 같은 순서") and AC24, and tests limited to party lists would still pass.
- **Suggested fix:**
  - Name where post-list sorts are translated, covering the default id query, the criteria search and the posts-by-host queries.
  - State the ascending direction of each rank. `COMPLETED` sorts before `PLANNING` by name today, so a `completedRank` of 1 for completed posts would reverse the order.
  - Require AT-004 to sort the post lists by both names, in both directions, with recruiting, closed and completed posts mixed.

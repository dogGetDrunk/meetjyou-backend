### C-r1-01 Host-list "red on unchanged code" requirement is weakened without a human decision

- Grounds: intent success criterion 1 says the rows-examined property must hold for **both** list APIs ("두 목록 API 한 번에 ... 이를 고정하는 테스트가 있고, 개선 전 코드에서 그 테스트가 실패함"). spec.md REQ-002 test line says: "Its result on the unchanged code is recorded whatever it is (the intent requires the red run for the suite, which AT-001 gives)".
- Impact: this reads the criterion as "the suite fails somewhere", so it is satisfied by the all-posts case alone. Under that reading the host-list rewrite has no test showing the old code was bad or that the new code fixes anything. If the old host query already reads only the host's rows (the EXISTS can drive from `user_party`), AT-002 is green both before and after. Then the REQ-002 change is unproven and the criterion is not met as written. decisions.md requires a human decision for a change in how a success criterion is interpreted.
- Suggested fix: make AT-002 red on the unchanged code too, using a seed that shows the problem (see C-r1-03). If it cannot be made red, stop and ask the human whether REQ-002 stays in scope and how criterion 1 applies to the host list. Record the decision in decisions.md.

### C-r1-02 Rows-examined measurement scope is undefined: the count query and the "reads from post" digest filter

- Grounds: REQ-001 test sums `SUM_ROWS_EXAMINED` over "digests whose text reads from `post`". REQ-001 and REQ-002 keep the count queries unchanged (`SELECT COUNT(p) FROM Post p`, and the count with the same EXISTS). The acceptance bound is "≤ 100 rows for a page of 10". "Query count per list call: +1 ... the count query and the context batch loads are unchanged".
- Impact:
  - The unchanged all-posts count query touches every post, so InnoDB's work for it grows with N. Whether `ROWS_EXAMINED` reports N or 0 for a WHERE-less `COUNT` on MySQL 8.0.41 is not stated in the spec, and nothing in it has been checked. If it reports N, AT-001 can never go green after the fix. If it reports 0, the test silently relies on an engine reporting quirk.
  - "Text reads from post" is ambiguous. A substring match also catches the context batch loads on `post_view_counts`, `comp_preference` and similar tables, which `loadPostContextMaps` may run. The measured total then depends on which tables a loose filter happens to pick up.
- Suggested fix: name exactly which statements the delta includes, for example by matching the id-page, fetch-by-ids and count digest shapes. State whether the count query is inside the bound, based on a measured value on the test MySQL image rather than an assumption. Intent criterion 1 says "글 관련 쿼리", so if the count is N-proportional and gets excluded, record that interpretation as a decision.

### C-r1-03 AT-002 seed does not fix where the host's posts sit in `created_at` order, and the 100-row bound is untested against three queries

- Grounds: REQ-002 test is "same seed plus one host with 15 parties", with no position for the host's posts in `created_at` order. The new id query is `SELECT p.id FROM Post p WHERE EXISTS (...)` with the pageable's `order by created_at desc limit 10`. The acceptance bound is "≤ 100 rows ... bounded by the page size and the host's own party count".
- Impact:
  - MySQL can run the new id query by scanning `idx_post_created_at` backwards and testing EXISTS per post until 10 match. When the host's posts are the newest, that reads about 10 posts. When they are the oldest, it reads nearly all N. So the green result can depend on seed placement rather than the fix, and the same seed can hide a regression.
  - Rough total with 15 host parties: the id query reads user, about 15 `user_party` rows and 15 posts; the fetch reads about 40 rows over 5 tables; the count reads about another 30. That lands near 100, so the bound may be flaky or simply wrong, and it has not been derived.
- Suggested fix: seed the host's posts as the oldest rows (the worst case for an ordered scan with an EXISTS filter), or run both placements. Derive the bound from the statements actually counted (C-r1-02) instead of a flat 100, and record the measured before and after numbers in `spec-changelog.md` as is done for AT-001.

### C-r1-04 Association-path sort fallback and its test cover only the all-posts id query

- Grounds: REQ-003 says "the id query declares the same joins as the old query as plain (non-fetch) joins" if Hibernate's implicit join drops rows. The AT-003 test runs `sort=plan.title` through the all-posts path only. Current-code notes say clients may pass `sort` on the list routes, and the host routes (`/posts/author/{uuid}`, `/users/me/posts`) take a pageable too.
- Impact: `findPageIdsByHost` has the same implicit-join risk. With `sort=plan.title` on an empty `plan` table, an inner implicit join returns an empty host page. That breaks intent criterion 2 ("클라이언트가 준 `sort` 포함"), and no test would catch it. The fallback text ("the id query", singular) does not say whether it also applies to the host query.
- Suggested fix: state that the fallback join declaration applies to both id queries. Add a host-list `sort=plan.title` case to AT-003 that asserts the host's posts without a plan still appear.

### C-r1-05 No stop rule if the unchanged code is not red at N = 2,000

- Grounds: REQ-001 test says "N starts at 300 and is raised (up to 2,000, the production size) until the unchanged code is red". M1 says "run it red (AT-001)". Nothing says what happens if it is still green at 2,000.
- Impact: whether the bad plan appears depends on optimizer statistics in the Testcontainers MySQL, which may not match the local reproduction. Without a stop rule, an implementer may change the seed or threshold until the test fails, or move on to M2 with criterion 1's "fails on the unchanged code" unmet.
- Suggested fix: if AT-001 is not red at N = 2,000 with `plan` empty after `ANALYZE TABLE`, stop at M1 and escalate to the human before implementing. Record the measured rows and the `EXPLAIN` output in `spec-changelog.md`.

### C-r1-06 `ANALYZE TABLE` implicitly commits inside the `@DataJpaTest` transaction; seed visibility and cleanup are undefined

- Grounds: the REQ-001 test is "`@DataJpaTest` on `SharedMySql`", it seeds N posts, then "runs `ANALYZE TABLE post, party, plan, user, place`". AT-003 adds several cases that assert `totalElements` = N on the same seed.
- Impact: in MySQL, `ANALYZE TABLE` causes an implicit commit. Inside `@DataJpaTest`'s per-test transaction this has three effects:
  - The seed commits, and the test rollback no longer removes it. A second test method that reseeds doubles the row count and breaks the `totalElements` = N and "first page = 10 newest" assertions.
  - If the seed is not flushed before `ANALYZE`, the statistics are computed on the wrong data.
  - Whether the measured service call shares the test transaction (and its snapshot) changes what is measured.
- Suggested fix: specify the transaction setup. Either seed once, flush and commit outside the test transaction (no rollback, explicit cleanup or a per-class schema), then run `ANALYZE`, then measure; or switch to a non-transactional test with explicit setup and teardown. State it in the spec so every AT-001 to AT-003 case runs against a known N.

### C-r1-07 What happens to an id missing from the fetch result is left open

- Grounds: REQ-001 page assembly is "order the entities by the id page's order (`associateBy(id)`, then walk the id list)". The id query reads `post` alone, while the fetch uses `JOIN FETCH p.party` (an inner join).
- Impact: any id in the page that the fetch does not return (for example a post the inner party join drops) needs a defined outcome. The project forbids `!!`, so the implementer must pick between skipping it (a short page under unchanged `totalElements`) and throwing (a 500 on the list). The two choices behave differently for the client.
- Suggested fix: the main designer should decide and state the behavior. Grounds could be the `post.party_id` NOT NULL constraint, if that makes the case impossible, or an explicit `?: throw` versus skip choice.

### C-r1-08 Follow-ups the intent puts in `result.md` are missing from REQ-005

- Grounds: the intent's exclusion list says "운영 실행 절차 문서 고치기(재시작 전 PAR 집계, `lt_data` 에 `PROCESS` 권한 없음): 후속 작업으로 `result.md` 에 남김". The intent also lists `PartyRepository.findAllWithPlan` / `findAllByPlanUuidWithPlan` and COMMIT round trips as "후속 후보". REQ-005 lists only the measurement and `## 에픽 기준 결과`.
- Impact: the result document could pass REQ-005's acceptance check and still drop follow-ups that the intent explicitly routes there.
- Suggested fix: add to REQ-005 a follow-ups section in `result.md` with these items:
  - the procedure fixes: PAR aggregation before restart, and the missing `PROCESS` grant for `lt_data`
  - the excluded candidate queries
  - the COMMIT and autocommit round trips
  - the operational `EXPLAIN` check handed to round 3

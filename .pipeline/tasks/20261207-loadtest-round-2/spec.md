# Spec

Scope recap (intent): the two post list reads (all posts, posts of the parties a user hosts) run one JPQL query that fetch-joins party, place, author and plan and lets Spring Data append `order by` + `limit`. With an empty `plan` table MySQL 8.0.41 picks a hash join for the plan join, drops the `idx_post_created_at` ordered scan and reads and sorts every post (local `EXPLAIN`: "Using temporary; Using filesort", 4,979 rows examined per call, 55.6% of statement time at stage 3). Split each list into (1) a page of post ids read from the post table alone and (2) a fetch of those ids with the same joins. Responses, order and page metadata stay as they are. Also record the round-2 production measurement (G3 part) in `result.md`.

## Current code

- `PostService.getAllPosts(pageable)` → `PostRepository.findAllWithAuthor(pageable)`: `SELECT p FROM Post p JOIN FETCH p.party pa LEFT JOIN FETCH pa.place LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan`, count `SELECT COUNT(p) FROM Post p`
- `PostService.getPostsByHostUuid(hostUuid, pageable)` (routes `GET /posts/author/{uuid}`, `GET /users/me/posts`, the post list inside `GET /users/{uuid}/advanced-info`) → `existsByUuid` check, then `PostRepository.findAllByHost(hostUuid, HOST, JOINED, pageable)`: same joins + `WHERE EXISTS (UserParty up WHERE up.party = pa AND up.user.uuid = :hostUuid AND role/status)`, count with the same EXISTS
- Both then build responses from `loadPostContextMaps` (batch loads, unchanged by this task)
- Default sort (controllers): `createdAt DESC`, page size 10; clients may pass `sort` (unknown property → 400 via `GlobalExceptionHandler.handleSortFailure`, pinned by `SortParameterIntegrationTest`)

## 요구사항

### REQ-001 All-posts list reads one page of ids first

- 요구사항:
  - The list queries live in `PostListQueries` (`@NoRepositoryBean`, extended by `PostRepository`, so callers and mocks keep using `PostRepository`; detekt TooManyFunctions)
  - New `findPageIds(pageable): Page<Long>`: `SELECT p.id FROM Post p`, count query unchanged (`SELECT COUNT(p) FROM Post p`). Spring Data appends the pageable's sort and limit to this query, so sorting and limiting involve the post table only (plus implicit joins only when the client sorts by an association path)
  - New `findPageIdsSortedByAssociation(pageable): Page<Long>`: the same id page with the old query's joins declared as plain joins (`JOIN p.party pa LEFT JOIN pa.place LEFT JOIN p.author LEFT JOIN p.plan`), count unchanged. `PostService` uses it only when a sort property is a path through an association (contains `.`, e.g. `plan.title`); every other sort uses `findPageIds` (human decision V-r1-01)
  - New `findAllWithAuthorByIdIn(ids): List<Post>`: the current join list (`JOIN FETCH p.party pa LEFT JOIN FETCH pa.place LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan`) with `WHERE p.id IN :ids`, no sort
  - `PostService.getAllPosts` (same `@Transactional(readOnly = true)`, so both reads see one REPEATABLE READ snapshot): ids page → when empty, return the empty page mapped as today without the second query → fetch by ids → order the entities by the id page's order (`associateBy(id)`, then walk the id list) → `PageImpl(content, ids.pageable, ids.totalElements)` → context maps and responses as today
  - An id of the page missing from the fetch (C-r1-07): impossible by schema and snapshot (`post.party_id` NOT NULL with FK, the fetch's only inner join is that party; both reads share the transaction's snapshot), so it is a server defect: `?: throw IllegalStateException` naming the id (500 through the generic handler), never a silent short page
  - `findAllWithAuthor` is removed (no other caller), and so is `PostRepository`'s redeclared `override fun findAll(pageable): Page<Post>` (no caller; the inherited `JpaRepository.findAll(Pageable)` stays)
- 수용 기준:
  - On MySQL with an empty `plan` table and far more posts than a page, one `getAllPosts` call examines a number of `post`-touching rows bounded by the page size, not by the table size (≤ 100 rows for a page of 10; the unchanged code examines several times the post count)
  - Same content, order and metadata as before (REQ-003)
- 수용 테스트 ID: AT-001
- 테스트: new `PostListRowsExaminedDockerTest` (dockerTest, `@DataJpaTest` on `SharedMySql`, Flyway schema, `PostService` built as `PostLockFreshReadDockerTest` builds it). New because no existing test runs the list on MySQL or measures rows
  - Transactions (C-r1-06): the spec runs with `@Transactional(propagation = NOT_SUPPORTED)` (no test transaction, no rollback). The seed is written once in `beforeSpec` by `TransactionTemplate` and committed; then `created_at` is rewritten to one distinct second per post (newest = highest id) and `ANALYZE TABLE post, party, plan, user, place, user_party` runs on the committed data. Every case reads the same committed seed; each service call runs in its own `TransactionTemplate` transaction (the hand-built service has no proxy). The spec owns its database (`SharedMySql.newDatabase()`), so no cleanup is needed
  - Seed: N posts by N hosts (each post with its own party and a HOST + JOINED membership), `plan` empty, plus one busy host whose 15 posts are the oldest rows (written first; C-r1-03)
  - What is counted (C-r1-02): delta of `SUM_ROWS_EXAMINED` in `performance_schema.events_statements_summary_by_digest` for `SCHEMA_NAME` = this spec's database and `DIGEST_TEXT LIKE '%FROM `post` %'` (the post table itself; `post_view_counts`, `post_view_logs` and other tables' batch loads do not match), read before and after one call. This covers the id page, the fetch by ids and the count query of the list. The all-posts count (`SELECT COUNT(p1_0.id) FROM post p1_0`) reported 0 rows examined per call on MySQL 8.0.41 in the local reproduction (`measurement/local/digest-L1.txt`, 2,289 calls); it stays inside the counted set, and M1 records its value on the test image. The digest table is emptied (`TRUNCATE`) right before each measurement: it holds a fixed number of digests for the whole server, so late in a full run new digests went uncounted. Safe because specs run one at a time (no `maxParallelForks`, no Kotest parallelism); if specs ever run in parallel this must change. The test MySQL keeps 4,096 bytes of digest text (`SharedMySql`), enough for the list fetch (about 1,700 bytes)
  - Bound (C-r1-03): derived per statement, not a flat number. All posts: id page ≤ page size + 1 index entries, fetch ≤ 5 rows per page item (post, party, author, place, plan), count 0 → bound 6 × page size = 60. Host list: id page ≤ 1 user + k memberships + k posts (k = the host's parties), fetch ≤ 5 per page item, count ≤ 1 + 2k → bound 5 × page size + 4 × k + 2 = 112 for page 10 and k = 15. M2 records the measured values next to the bounds; a bound is only widened with a written derivation in `spec-changelog.md`
  - Red run (M1): N starts at 300 and is raised up to 2,000 (the production size) until AT-001 and AT-002 are red on the unchanged code. Stop rule (C-r1-05): still green at N = 2,000 → stop at M1, record the measured rows and the `EXPLAIN` of the list statements in `spec-changelog.md`, and ask the human before implementing

### REQ-002 Host list stays as it is (regression guard only)

- 요구사항 (human decision 2026-12-08, see `decisions.md`): `PostService.getPostsByHostUuid` and `PostRepository.findAllByHost` are not changed. M1 measured the unchanged host list at 100 rows examined per page whatever the table size (315 and 2,015 posts, the busy host's posts the oldest rows): MySQL starts from the host (uuid const) → `user_party` → post by `uk_post_party`, so the empty-plan hash join never drives it
- 수용 기준: on MySQL, one host-list call for a host of 15 parties examines ≤ 112 rows (the joined list statement ≤ 1 user + k memberships + k posts + 3k joined rows, the EXISTS count ≤ 1 + 2k, k = 15 → ≤ 107; measured 100), before and after this task
- 수용 테스트 ID: AT-002
- 테스트: case in `PostListRowsExaminedDockerTest`, green on the unchanged code by design (regression guard for the host list; intent criterion 1's "red before the change" is not met for this list and is recorded in `result.md` with the human decision)

### REQ-003 Behavior unchanged

- 요구사항: nothing the client sees changes: items, item fields (representative host, region, companion spec, views, plan view, my application status), order for the default sort and for client sorts, `totalElements`, `totalPages`, `number`, `size`, empty pages, unknown sort → 400, host list membership rule, unknown user → 404
  - Sorting by an association path (e.g. `sort=party.capacity`, `sort=plan.title`) keeps the old row set: a post without a plan still appears when sorting by `plan.title`. The join-free id query lost such rows (Hibernate joins the path implicitly as an inner join), so association-path sorts go to `findPageIdsSortedByAssociation`, which declares the old joins (REQ-001; human decision V-r1-01). The host list keeps its query, so its association sorts are unchanged (its `sort=plan.title` case stays as a guard)
- 수용 기준: as above; all existing tests pass
- 수용 테스트 ID: AT-003
- 테스트:
  - `PostListRowsExaminedDockerTest` (new, as above) also checks on MySQL: first page ids equal the 10 newest posts in `created_at DESC, id` order of the seed (seed gives distinct `created_at` values), page 2 continues without overlap, a page past the end is empty with the same `totalElements`, `totalElements` = N; `sort=plan.title` (via `PageRequest` with that sort) returns posts without a plan (row count of the page unchanged vs the default sort); the same `sort=plan.title` on the busy host's list returns a full page of its posts (C-r1-04)
  - `SortParameterIntegrationTest` as it is (unknown sort → 400 on `/posts`, including `party.nope`; valid sorts → 200)
  - `GetAllPostsPlanResolutionTest` changed: its mocks of `findAllWithAuthor` move to `findPageIds` + `findAllWithAuthorByIdIn`; same plan-view assertions
  - `PostAuthorSummaryIntegrationTest`, `WithdrawnUserVisibilityIntegrationTest`, `PlanPartyWindowIntegrationTest`, `TravelDestinationApiIntegrationTest`, `PostControllerBadInputTest` as they are (they exercise these list routes end to end on H2)

### REQ-004 Local reproduction before and after

- 요구사항: after implementation, rerun the local stage-3 reproduction with the same data shape (1,872 fixture accounts, `plan` empty) and the same script (`measurement/local/run-local.sh`), and record MySQL container CPU (hold-window average), statement time, rows examined and the post list digest's rows per call next to the "before" run (`A-scan`) and the index simulation (`B-idx`)
- 수용 기준: MySQL CPU average ≥ 35% lower than 20.3% (≤ 13.2%) and the post list's rows examined per call ≥ 90% lower than ~5,000. A reference measurement, recorded as measured; production effect is the next round's
- 수용 테스트 ID: AT-004
- 테스트: measurement, not an automated test (records in `measurement/local/`, numbers in `result.md`)

### REQ-005 G3 record

- 요구사항: `result.md` holds the round-2 production measurement (per repetition: limit stage, flows/s, rps, FAIL stage and shape; median and jitter; first-breaking APIs ≥ 3 of 5; stage p95 margins; DB steal/CPU per stage; buffer pool; PAR simulation counts; cleanup results; measured commit; stop-rule judgment) and the `## 에픽 기준 결과` section for G3 (improvement 1 effect measured: 확인됨; improvement 2 executed: 확인됨 once merged with gate evidence; improvement 2 effect: 확인 대기, next round)
  - `## 남은 후속 작업` in `result.md` lists (C-r1-08): the production procedure fixes (count PAR before restarting the app, `lt_data` lacks `PROCESS`), the excluded queries with the same shape (`PartyRepository.findAllWithPlan`, `findAllByPlanUuidWithPlan`), the COMMIT and `SET autocommit` round trips, the production `EXPLAIN` check and the improvement-2 effect handed to round 3, pool exhaustion answered as 500 instead of 503, the DB VM swap stall as a noise source
- 수용 기준: every number traceable to `measurement/` files; every follow-up above present
- 수용 테스트 ID: AT-005
- 테스트: document check in self-review and verification

## 확정 인터페이스

### API 시그니처·DTO

- No HTTP API or DTO change
- New `PostListQueries` (`@NoRepositoryBean`, `PostRepository` extends it): `findPageIds(pageable: Pageable): Page<Long>`, `findPageIdsSortedByAssociation(pageable: Pageable): Page<Long>`, `findAllWithAuthorByIdIn(ids: Collection<Long>): List<Post>`
- `PostRepository`: − `findAllWithAuthor`, − redeclared `findAll(pageable)`; `findAllByHost` unchanged
- Query count per all-posts call: +1 (id page, then fetch); the count query and the context batch loads are unchanged. Host list: no change

### DB 스키마

- No change (no migration; `idx_post_created_at` already exists)

## 마일스톤

1. M1: write `PostListRowsExaminedDockerTest` against the unchanged code; run it red (AT-001) and record N and the measured rows in `spec-changelog.md`
2. M2: implement REQ-001 and REQ-003; AT-001..003 green; full gate
3. M3: local reproduction rerun (REQ-004), records into `measurement/local/`
4. M4: `result.md` (REQ-005), verification, PR

### C-r1-01 AT-003/AT-005 cannot prove the old-format snapshot claim with a relaxed-mocked `PartyService`

- **Grounds:** Intent success criterion: "파티 상세 스냅샷: 이 태스크 전에 저장된 형태의 JSON도 잘려서 내려감". The spec puts the old-format cases (REQ-003 "옛 형태 JSON 포함", REQ-005 "옛 형태 JSON(지역, 장소 필드 없음)도 잘려서 나감") in `PartyPlanViewTest.kt`, and says that file builds `PartyService` with relaxed mockk ("파티 규칙대로 relaxed mockk로 `PartyService` 생성").
- **Problem:** `deserializePlanSnapshot` depends on how JSON is parsed. If the JSON mapper inside `PartyService` is a relaxed mock, or a plain `ObjectMapper` without the app's Kotlin and JavaTime modules, the test never parses real old-format JSON. It would pass even if old rows actually deserialize to `null` or fail.
- **Impact:** The one guarantee that stands in for a migration ("마이그레이션 없음") would go unverified.
- **Fix:** Require these cases to run a real mapper configured like the application's. Feed it a literal JSON string in the pre-task shape (no region or place fields, as the spec describes), not one serialized from the current DTO. Assert both the cut period and the renumbered `dayNum`. Alternatively, cover one old-format case in the H2 integration test AT-006.

### C-r1-02 The list-path "no per-row query" criterion has no test that can see the new `post.party` access

- **Grounds:** Intent success criterion: "목록 경로에서 반복문 안 쿼리가 늘지 않음". REQ-004 reads `post.party.itinStart` and `post.party.itinFinish` for every listed post. The only evidence that this adds no queries is a spec fact (both list queries fetch-join `party`). The AT-004 test is mock-based and checks only "장소 일괄 조회 1회".
- **Problem:** A mock test cannot observe a lazy load of `post.party`. If the fetch join is ever missing or removed, nothing fails. That also applies to any other list query feeding the list `resolvePlanResponse` that the spec facts don't name.
- **Impact:** The criterion is met today by the current query shape, but no test pins it.
- **Fix:** Add a check that sees real SQL. Example: in AT-006, call a list endpoint (`GET /posts`) as a non-owner with two or more posts and assert the Hibernate statement count does not grow with the number of posts. Also state in the spec that every query feeding the list `resolvePlanResponse` fetch-joins `party`, not only the two named.

### C-r1-03 Open design item: post responses of a COMPLETED party show the current plan, not the snapshot

- **Grounds:** Second human decision in decisions.md: for completed parties, `GET /parties/{partyUuid}/plan` serves the stored snapshot. The reason is the feature definition "파티 화면에는 파티 종료 시점의 내용이 그대로 유지". The spec-changelog REQ-003 entry says showing post-completion edits "파티 화면에 보이면 기능 정의서 위반". REQ-004, however, cuts the current plan (`resolvePlanResponse`) for every post, completed parties included.
- **Problem:** Once a party is completed, the post detail and list responses show plan edits the host made after completion. The party plan endpoint shows the snapshot. The same party then exposes two different plans to the same non-owner.
- **Impact:** Possible inconsistency with the feature definition, depending on whether the post screen counts as a "party screen".
- **Fix:** Not decided here. The main designer should state explicitly whether completed-party post responses use the current plan (as now) or the cut snapshot, and record the reasoning.

### C-r1-04 REQ-003 doesn't say what happens when the party's post no longer exists

- **Grounds:** REQ-003 step 4 grants access by "그 파티 모집글(`findByParty_Uuid`)의 `isPlanPublic == true`". The post-plan rules say "deleting a post does not delete the party", so `findByParty_Uuid` can return nothing.
- **Problem:** The spec doesn't say a missing post means "not public". An implementation using the project's `?: throw` habit would answer 404 (post not found) to `JOINED` members of a party whose post was deleted. They should get the cut plan.
- **Impact:** Members lose plan access after a post deletion. No acceptance criterion or test catches it.
- **Fix:** State that a missing post means no public-post access, and that the membership check alone decides. Add an AT-003 case: post deleted, `JOINED` member gets the cut plan, non-member gets 403.

### C-r1-05 The completed-party missing or unreadable snapshot branch has no acceptance criterion or test

- **Grounds:** REQ-003 step 2 ("없으면 `PlanNotFoundException`(404)") and the spec-changelog REQ-003 entry ("완료된 파티인데 스냅샷이 없거나 역직렬화 실패면 현재 계획서로 대체하지 않고 404") specify this behavior. REQ-003's acceptance list and its test list only mention "계획서 없음" in general and "완료된 파티는 … 스냅샷을 자름".
- **Problem:** Nothing pins the "do not fall back to the current plan" rule.
- **Impact:** A fallback to `party.plan` would pass every listed test and break the feature-definition rule the changelog cites.
- **Fix:** Add AT-003 cases. Completed party, `planSnapshot` null, current `party.plan` present: expect 404. Completed party, unreadable snapshot JSON: expect 404, not the current plan.

### C-r1-06 AT-001 checks day renumbering for party b only, but the intent requires it for each party

- **Grounds:** Intent success criterion: "파티 a … 파티 b … 각각 범위 밖 장소는 빠지고 일차는 1부터 다시 매겨짐". AT-001 acceptance asserts "11/15 장소가 1일차" (party b) only.
- **Problem:** Party a is the case where the plan start, not the party start, is the window start (10/25 vs 11/1). That branch of `start = max(...)` is the one where `dayNum` must be computed from the plan start. It has no `dayNum` assertion.
- **Impact:** A bug that renumbers from the party start (11/1 would become day 8) passes AT-001.
- **Fix:** Add to AT-001: for party a, the 11/1 marker has `dayNum = 1`, the 11/3 marker has `dayNum = 3`, and markers from 11/4 on are excluded.

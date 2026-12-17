### C-r1-01 Write-path statement-count checks will grow with marker inserts, so SC9 handover and SC12 cannot pass as written

- **Grounds:** REQ-002 acceptance says "서로 다른 가게 1개 vs 5개 마커 저장의 SQL 문 수가 같음, 생성과 교체 각각". REQ-003 acceptance applies the same "SQL 문 수 같음" check to "파티장 위임(파티장 나가기)" with 1 vs 3 markers. Saving markers issues one INSERT per marker. Replace also deletes the old markers, and the hand-over writes new marker rows through `PlanCopy`. The total statement count therefore rises with marker count even when place loading is perfectly batched. Intent SC12 limits the measure to "가게 조회 쿼리 수", and SC9 limits it to queries growing with markers because of the place reads.
- **Impact:** if the implementer keeps the measure as written, these tests fail whatever the implementation does. If they loosen it ad hoc, the place N+1 the tests exist to catch can slip through. Either way the acceptance criteria for these paths can't be checked as specified.
- **Suggested fix:** name the exact measure for the write paths. Options are SELECTs against `place` only, Hibernate entity-load or fetch count for `Place`, or the total count minus the expected per-marker INSERT/DELETE delta. Apply the same measure to create, replace and hand-over.

### C-r1-02 SC9 read-path count tests do not require markers to point at different places, so they can pass without the entity graph

- **Grounds:** REQ-003 acceptance for SC9 says "가게 마커 1개 vs 3개일 때 SQL 문 수 같음" (owner read, admin list, hand-over, completion). Unlike SC12 ("서로 다른 가게"), it does not say the 3 markers reference distinct places. If all three point to the same `place` row, the persistence context loads that lazy `placeRef` once. A per-marker lazy-load N+1 then costs exactly one extra SELECT in both the 1-marker and 3-marker setups, and the counts match.
- **Impact:** a missing or broken `@EntityGraph(attributePaths = ["placeRef"])` passes the SC9 tests. The intent's R4 concern (N+1 across multi-plan paths) goes unverified.
- **Suggested fix:** require each place-referencing marker in the SC9 fixtures to point at a different `place` row. For the admin list, spread them over more than one plan.

### C-r1-03 Completion snapshot size growth is not checked against the `party.plan_snapshot` column capacity

- **Grounds:** REQ-004 says the completion snapshot serializes the REQ-003 response "그대로", now with a `PlaceSummaryResponse` per marker. That adds id, name, branchName, categoryName, roadAddress, lat, lng and active, with up to 200 markers per plan (intent: "계획서당 최대 200개"). The spec does not state the column type of `party.plan_snapshot` or the worst-case JSON size. These input documents don't show the column type. If it is `TEXT` (64 KB), roughly 200 × a few hundred bytes of added place summary on top of existing marker memos and names could exceed it. MySQL strict mode then fails the completion write, while H2 tests would not catch it.
- **Impact:** possible 500 on party completion for large plans, only on MySQL.
- **Suggested fix:** state the column type and an estimated worst-case snapshot size in the spec. If it can overflow, add a dockerTest completing a party with a 200-marker plan whose markers all carry place summaries and maximal free-text fields.

### C-r1-04 Adding a fetch-join entity graph to the shared marker read methods is unchecked against marker locking queries

- **Grounds:** REQ-003 puts `@EntityGraph(attributePaths = ["placeRef"])` (LEFT JOIN `place`) on `findAllByPlan_UuidOrderByDayNumAscIdxAsc` and `findAllByPlan_UuidInOrderByDayNumAscIdxAsc`, and calls them "모든 읽기 경로의 공통 입구". post-plan rules say "Plan delete locks markers then the plan". The spec does not name the query that takes that marker lock, or confirm it is neither of these two methods. If a `FOR UPDATE` marker query carries the fetch join, MySQL also locks the joined `place` rows. party rules avoid exactly this for users: "doesn't fetch-join the user (MySQL `FOR UPDATE` would lock the user rows)". Locked `place` rows would contend with the SBIZ import's chunked X locks on `place`. These input documents can't settle which method the lock uses.
- **Impact:** possible new lock waits or deadlocks between plan delete or marker replace and the quarterly import. H2 tests would not show it.
- **Suggested fix:** list the marker locking queries in the spec and state they are separate methods that stay unchanged. Otherwise, keep the entity graph off any `@Lock` query.

### C-r1-05 The intent's notification deliverables have no requirement in the spec

- **Grounds:** intent 포함 범위 says "알림(각각 실행 직전 사람 확인): iOS 레포에 이슈 1개(마커 요청과 응답의 새 칸, 목록의 빈 마커), 노션 작업 270에 팀 안건 2개(관광지 마커 주소 표시 방법, 모집글 목록에 마커를 다시 보일지)". The risk section also relies on the iOS issue: the list API change "API 변경이라 iOS 이슈로 알림", and the pre-mortem mitigation is to state the request format in the iOS issue. No REQ, milestone or acceptance item in spec.md covers these three external writes or their pre-execution human confirmation.
- **Impact:** the list response's `plan.markers` silently becomes `[]` with no client notice, and both team agenda items left open by the intent are never filed.
- **Suggested fix:** add a requirement (or a milestone step) for the iOS issue and the two Notion agenda items. Mark the human confirmation before each write, and state the content each one carries (new request and response fields, `[]` markers in the 4 list routes).

### C-r1-06 The ADR-0004 revision in REQ-007 omits part of what the intent approved, and AT-007 cannot verify document content

- **Grounds:** intent 포함 범위 asks for marker in two places: "Decision의 "모집글, 파티, 여행계획서" 와 `tour_content_id` 추가 테이블 목록에 `marker`". REQ-007 only says "Decision의 `contentid` 저장 대상에 계획서 마커 추가, 개정 이력에 2026-12-14 한 줄", and the table-list change is missing. AT-007's acceptance ("`LineReferenceConventionTest` 포함 `./gradlew build` 통과") checks only line-number references, not whether any listed sentence was updated.
- **Impact:** the ADR can stay inconsistent with the schema (a `tour_content_id` table missing from its own list), and nothing in the gate would notice.
- **Suggested fix:** add the table-list entry to REQ-007. Make AT-007 an explicit checklist of the sentences to change: the ADR Decision, the ADR table list, the ADR revision line, the two `place.md` sentences plus its 관광공사 target list, the `post-plan.md` list-markers rule, and the Swagger texts. Verify each item in the implementation review.

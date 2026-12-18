### V-r1-01 No test for the update-post case of C-r1-04: a post on a party with no plan keeps `isPlanPublic` null even when the request sends `true`

- Kind: an accepted critique item not implemented (its test), and an acceptance criterion with no test that exercises it as written.
- Grounds:
  - The code does it. `src/main/java/com/dogGetDrunk/meetjyou/post/PostService.kt:223-224` runs `val partyPlan = partyPlanReader.find(post.party.uuid)` and then `post.followPartyPlan(partyPlan != null, request.isPlanPublic)`.
  - No test runs `updatePost` with `isPlanPublic = true` on a party that has no plan.
  - The only planless-party case is for create: `src/test/java/com/dogGetDrunk/meetjyou/post/CreatePostOnPartyTest.kt:144-150` calls `sut.createPost(...)`.
  - Every `UpdatePostRequest(` in `src/test` sends `isPlanPublic` as null/default or `false`, on a party that has a plan: `PostPartySyncIntegrationTest.kt:142,181`, `PostHostAuthorizationTest.kt:51`, `PostAuthorSummaryIntegrationTest.kt:161`, `UpdatePostCompPreferenceIntegrationTest.kt:101`.
  - No changed update-post spec exists under `src/test/.../post/`.
- Decision it breaks:
  - C-r1-04 (`decisions.md`): "계획서 없는 파티의 모집글은 `isPlanPublic` null 유지 사례를 모집글 수정 테스트에 추가".
  - REQ-002 test list (`spec.md:49`): "The existing post update test (`post/` update-post spec) changed: `isPlanPublic = true` on a party without a plan stays null (C-r1-04)".
  - REQ-002 requirement (`spec.md:40`): "`createPost` and `updatePost` both learn whether the party has a plan ... a post of a party without a plan keeps `isPlanPublic` null whatever the request says".
- Impact: the update path of this rule has no regression guard. Suppose `updatePost` stopped asking `PartyPlanReader`, for example by passing `true` or the stored value. A planless party's post could then hold `isPlanPublic = true`, and a plan linked later would be public without the host choosing it. No test would fail.

### V-r1-02 `PartyPlan` and `PartyPlanMarker` don't declare the place CHECK constraints with `@Check`, so the H2 schema differs from V60

- Kind: an acceptance criterion or requirement implemented differently.
- Grounds:
  - `src/main/java/com/dogGetDrunk/meetjyou/party/plan/PartyPlan.kt:19-20` declares only `@Table(uniqueConstraints = [UniqueConstraint(name = "uk_party_plan_party", ...)])`. It has no `@Check` for `chk_party_plan_single_place`.
  - `src/main/java/com/dogGetDrunk/meetjyou/party/plan/PartyPlanMarker.kt:12-14` has `@Entity` only. It has no `@Check` for `chk_party_plan_marker_single_place`.
  - The shared superclasses (`plan/PlanFields.kt`, `plan/MarkerFields.kt`) declare no `@Check` either.
  - The only `@Check` in `src/main` is on `User`.
  - Both CHECKs do exist in `V60__party_owned_plan.sql:24,43`.
- Decision it breaks: REQ-001 (`spec.md:14`): "Named constraints declared on the entities too (`@Table(uniqueConstraints)`, `@Check`) so the H2 schema matches".
- Impact:
  - The H2 schema built from annotations accepts a party plan or party plan marker that has both `place_id` and `tour_content_id`. MySQL rejects that row.
  - So an H2 test can pass on a row production would reject. Only `PartyPlanSchemaDockerTest` (MySQL) catches it.

### V-r1-03 The marker-replace route takes a different request body than the spec's fixed interface

- Kind: a fixed interface that differs from the code.
- Grounds:
  - `src/main/java/com/dogGetDrunk/meetjyou/party/PartyController.kt:216-221` takes `@Valid @RequestBody request: ReplaceMarkersRequest` (`{ "markers": [...] }`) and passes `request.markers`.
  - `CompletedPartyWriteIntegrationTest` sends `mapOf("markers" to emptyList<Any>())`.
  - The spec's fixed interface section (`spec.md:120`) still says: "`PUT /parties/{partyUuid}/plan/markers` (`List<CreateMarkerRequest>` → `List<MarkerResponse>`)", which means a bare JSON array.
  - REQ-003 (`spec.md:61`) and `spec-changelog.md` (2026-12-17, REQ-003 row: "장소 교체 본문을 맨 목록이 아니라 개인 경로와 같은 `ReplaceMarkersRequest {markers}` 로") describe the wrapper, which is what the code does. The fixed interface section was never updated.
- Decision it breaks: spec "확정 인터페이스 / API 시그니처·DTO", the `PUT /parties/{partyUuid}/plan/markers` line.
- Impact:
  - The spec contradicts itself on the request body that the iOS change will be built against.
  - A client written from the fixed interface section would send a bare array, and this route rejects that with 400.
  - The main designer decides which text stands. If it is the wrapper, the fixed interface section needs the same change the changelog made.

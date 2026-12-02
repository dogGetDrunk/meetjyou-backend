### V-r1-01 Request-validation cases in AT-001-4 and AT-003-7 have no test

- **Kind:** acceptance criterion not met (no test exercises it as written).
- **Grounds:**
  - spec.md:14 AT-001-4 says "이름 공백 또는 20자 초과, 정원 1 미만 또는 10 초과, 시작이 현재보다 2분 넘게 과거, 종료가 시작 이전 → 400".
  - `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyRequestValidationTest.kt:1-96` covers start-in-past, capacity bounds and finish-before-start. It has no case for a blank `name` or a `name` longer than 20 characters (`CreatePartyRequest.kt:17-18`, `Party.NAME_MAX_LENGTH = 20`). No other test in `src/test` builds a `CreatePartyRequest` with an invalid name.
  - spec.md:57 AT-003-7 says "종료가 시작 이전이면 400, 정원 범위 밖이면 400" for the party-info update. spec.md:65 assigns these checks: "정원 범위와 종료 이전 검사는 DTO 검증이라 `CreatePartyRequestValidationTest` 를 두 요청 공용으로 고쳐 씀".
  - `CreatePartyRequestValidationTest` only builds `CreatePartyRequest`. No test validates `UpdatePartyInfoRequest` (`UpdatePartyInfoRequest.kt:19`, `:34`) for capacity out of range or finish before start. `UpdatePartyInfoTest` covers only the service-side start rule. `AssertTrueValidatorJsonIgnoreTest` checks serialization only.
- **Decision broken:** AT-001-4 (name clause). AT-003-7 (capacity range and finish-before-start clauses), and the spec.md:65 test assignment.
- **Impact:** the name constraints on party creation, and the capacity and itinerary-order constraints on the new `PUT /parties/{uuid}`, could be dropped or loosened without any test failing.

### V-r1-02 The `uk_post_party` → `PARTY_POST_ALREADY_EXISTS` mapping is never exercised; the named test was not updated

- **Kind:** acceptance criterion not met (no test exercises it as written).
- **Grounds:**
  - spec.md:24 says "잠금 뒤 존재 확인이 같은 트랜잭션의 이전 스냅샷을 볼 수 있어 동시 작성 경합은 이 제약이 정함 → `UniqueConstraintConflicts` 에 `uk_post_party` → `PARTY_POST_ALREADY_EXISTS`(409) 추가".
  - spec.md:37 assigns the mapping test: "`UniqueConstraintConflicts` 매핑은 기존 `UniqueConstraintConflictsTest`(있으면 고침, 없으면 이 통합 테스트로 충분)".
  - `src/test/java/com/dogGetDrunk/meetjyou/common/exception/UniqueConstraintConflictsTest.kt` exists but was not changed. It still lists only the three #247 constraints (lines 17-30). `UniqueConstraintConflictsDockerTest` has no `uk_post_party` case either.
  - The only AT-002-3 test is `PostPerPartyUniqueIntegrationTest` (H2). Its own doc (line 46) says the 409 comes from "the existence check under the party lock, or uk_post_party behind it". Under H2 READ COMMITTED, the waiting request sees the committed post in `PostService.validatePostCreatable` (`PostService.kt:261`) and throws `PartyPostAlreadyExistsException`. So the mapping at `UniqueConstraintConflicts.kt:30` is not deterministically reached.
- **Decision broken:** REQ-002 (spec.md:24, :37), AT-002-3, SC6 ("동시 작성 경합도 500이 아닌 409").
- **Impact:** on MySQL REPEATABLE READ, the spec's own reasoning says this mapping is the path the race actually takes. Removing it, or a constraint-name mismatch, would turn the concurrent second post into a 500 with every test still green.

### V-r1-03 Post responses' party values (AT-003-1, AT-003-3) are not asserted for the update and list responses, nor for capacity and itinerary after a party update

- **Kind:** acceptance criterion not met (no test exercises it as written).
- **Grounds:**
  - spec.md:50 AT-003-1 says "모집글 응답의 정원, 일정, 지역은 파티 값과 같음(생성, 상세, 목록, 수정 응답)". spec.md:52 AT-003-3 says "파티 수정으로 정원, 일정, 지역이 바뀌고 모집글 응답에도 바로 보임". spec.md:61 assigns both to `PostPartySyncIntegrationTest`.
  - `PostPartySyncIntegrationTest` (`inspect`, around lines 166-171) checks only the `Party` entity and `post.title`. It reads no post response.
  - What is covered:
    - Create response: capacity and itinerary in `CreatePostOnPartyTest.kt:81-83`; region, place and location in `TravelDestinationApiIntegrationTest` "모집글 생성".
    - Detail response: region and place only (`TravelDestinationApiIntegrationTest` "파티 정보 수정", lines 192-208).
  - What is not covered:
    - No test asserts `capacity`, `itinStart` or `itinFinish` in the detail or list `GetPostResponse`.
    - No test asserts any of the three groups (capacity, itinerary, region) in `UpdatePostResponse`. `PostHostAuthorizationTest` checks only `authorUuid`.
    - After a party-info update, only `region.code` is checked on a post response.
- **Decision broken:** AT-003-1 (list and update responses, detail capacity and itinerary). AT-003-3 ("모집글 응답에도 바로 보임" for capacity and itinerary).
- **Impact:** a response DTO reading the wrong source for these fields, in the update or list paths, would pass every test. This is the G2 guarantee that post responses mirror the party.

## Follow-ups

- `PartyPlanOwnershipTest` labels its two cases "AT-003-6", but they exercise AT-003-4 (the AT-003-6 schema check lives in `TourContentRefSchemaDockerTest`). Label only.
- `config/detekt/baseline.xml` replaces the `PostService` LongParameterList entry with the new constructor signature (same parameter count) and keeps the stale pre-V51 `Post` constructor entry. Worth checking against CLAUDE.md's "existing findings frozen in baseline.xml — don't add to it".
- AT-007-1 (`./gradlew test build` and `dockerTest` passing) could not be re-run in this read-only session. `result.md` reports 991 tests and 184 dockerTests passing, but its "gate 근거" section is still empty.

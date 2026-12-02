# Spec

> 기준: 승인된 `intent.md` (SC1~SC7), base `origin/main` `e71e075` 병합 후 코드

## 요구사항

### REQ-001 파티 생성 API (SC1)

- 요구사항: `POST /api/v1/parties` 로 모집글 없이 파티를 만듦. 파티, 파티장 멤버십(`PartyRole.HOST`, JOINED, `joined = 1`), 채팅방을 한 트랜잭션에서 만듦. 계획서는 선택이며 호출자 소유만 허용(아니면 403 `PlanUpdateAccessDeniedException`, 없으면 404). 지역은 `TravelDestinationResolver.resolve(regionCode, placeId, tourContentId)` 로 검증. `Idempotency-Key` 헤더(선택)는 `post-plan.md` 의 3단계 절차를 그대로 따르고 새 `IdempotencyScope.CREATE_PARTY` 를 씀. 새 파티의 `imageState` 는 기존 기본값 `INHERITED`(모집글이 붙으면 그 이미지를 상속, 없으면 이미지 없음)
- 수용 기준
  - AT-001-1: 정상 요청 → 201, 응답에 파티 UUID와 채팅방. DB에 파티 1행(`joined = 1`), HOST JOINED 멤버십 1행, 채팅방 1행, 모집글 0행
  - AT-001-2: 다른 사람 소유 계획서 → 403, 아무 행도 생기지 않음
  - AT-001-3: 같은 키와 같은 본문 재요청 → 같은 파티 UUID, 파티 1개. 같은 키와 다른 본문 → 409 `IDEMPOTENCY_KEY_CONFLICT`. 키 길이 255 초과 → 400
  - AT-001-4: 요청 검증 — 이름 공백 또는 20자 초과, 정원 1 미만 또는 10 초과, 시작이 현재보다 2분 넘게 과거, 종료가 시작 이전 → 400
- 수용 테스트 ID: AT-001
- 테스트
  - AT-001-1, AT-001-2: 새 `CreatePartyIntegrationTest`(H2 통합, `POST /api/v1/parties`). 행 수와 롤백은 relaxed mockk로 확인할 수 없고, 파티 생성 경로가 지금은 `PostService` 를 통해서만 테스트되어 파티 단독 생성을 확인하는 기존 테스트가 없음. 호출 분기(계획서 없음/있음/남의 것)는 새 `CreatePartyTest`(서비스 단위)
  - AT-001-3: 순차 재요청과 다른 본문은 새 `CreatePartyIdempotencyTest`(단위, `CreatePostIdempotencyTest` 의 틀). 같은 키 동시 요청(컨트롤러 `DataIntegrityViolationException` → `resolveAfterConflict`)은 `PostIdempotencyIntegrationTest` 의 두 스레드 틀을 재사용해 `CreatePartyIntegrationTest` 에 둠. 기존 두 모집글 테스트는 모집글 생성 멱등성 확인으로 남아야 해서(REQ-002) 합칠 수 없고, 요청 형태만 고침
  - AT-001-4: 새 `CreatePartyRequestValidationTest`. 기존 `PostRequestValidationTest` 는 모집글 요청만 검증

### REQ-002 모집글 생성은 기존 파티에 현재 파티장만 (SC2, SC6)

- 요구사항: `POST /api/v1/posts` 요청은 `partyUuid` 필수. 서비스 순서: 키 길이 검사 → 파티 행 잠금(`partyRepository.lockByUuid`, 없으면 404 `PartyNotFoundException`) → 멱등 재요청 조회 → 현재 파티장 확인(REQ-004의 판정, 아니면 403 `PartyUpdateAccessDeniedException`) → 완료된 파티면 400(`InvalidInputException`, 기존 `validatePostWritable` 과 같은 규칙) → 이미 모집글이 있으면 409 `PARTY_POST_ALREADY_EXISTS` → 저장. `post.plan` 은 `party.plan`, `isPlanPublic` 은 파티에 계획서가 있으면 요청 값(없으면 `false`), 없으면 `null`. 요청에서 `itinStart`, `itinFinish`, `location`, `capacity`, `regionCode`, `placeId`, `tourContentId`, `planUuid` 제거
- `post.party_id` 에 unique 제약 `uk_post_party`(Flyway + `@Table(uniqueConstraints)`). 잠금 뒤 존재 확인이 같은 트랜잭션의 이전 스냅샷을 볼 수 있어 동시 작성 경합은 이 제약이 정함 → `UniqueConstraintConflicts` 에 `uk_post_party` → `PARTY_POST_ALREADY_EXISTS`(409) 추가. 멱등 키가 있는 요청은 기존 `resolveAfterConflict` 가 먼저 시도되고, 키 행이 없으면 원래 예외가 그대로 나가 409로 매핑됨
- 새 `ErrorCode.PARTY_POST_ALREADY_EXISTS(409)` 와 `ErrorCodeStatusTest` 표 갱신
- 수용 기준
  - AT-002-1: 현재 파티장이 모집글 없는 파티에 작성 → 성공, `post.party` 가 그 파티, 응답의 정원, 일정, 지역은 파티 값
  - AT-002-2: 파티원(MEMBER JOINED), 파티와 무관한 사용자 → 403. 없는 파티 → 404. 완료된 파티 → 400. 이미 모집글 있는 파티 → 409
  - AT-002-3: 같은 파티에 두 모집글을 동시에 작성(키 없음) → 하나만 저장, 다른 하나는 409(500 아님)
  - AT-002-4: 파티에 계획서가 있을 때 `isPlanPublic = true` → `post.plan == party.plan`, 공개. 파티에 계획서가 없을 때 → `post.plan == null`, `isPlanPublic == null`
  - AT-002-5: `partyUuid` 가 없는 요청 → 400, 행이 생기지 않음. 스키마에서 `post.party_id` 는 NOT NULL(V11, AT-003-6에서 확인)
- 완료된 파티 거절은 400 유지(사람 결정, C-r1-11): 기존 `validatePostWritable`/`validatePartyWritable` 과 같은 `InvalidInputException`
- 수용 테스트 ID: AT-002
- 테스트
  - AT-002-1, AT-002-2, AT-002-4: 새 `CreatePostOnPartyTest`(서비스 단위). 기존 생성 테스트(`CreatePostIdempotencyTest`)는 멱등성만 봄
  - AT-002-5: `PostRequestValidationTest` 고침(`partyUuid` 누락 역직렬화 실패 → 400은 MockMvc 사례가 있으면 그 클래스, 없으면 `CreatePartyIntegrationTest` 와 같은 통합 틀의 새 사례)
  - AT-002-3: `PostIdempotencyIntegrationTest` 의 동시 요청 틀(두 스레드, 같은 시작 신호)을 재사용해 새 사례를 같은 클래스에 추가하지 않고 새 `PostPerPartyUniqueIntegrationTest` — 기존 클래스의 두 사례는 같은 키 경합을, 이 사례는 키 없는 unique 경합을 보므로 대상이 다름. `UniqueConstraintConflicts` 매핑은 기존 `UniqueConstraintConflictsTest`(있으면 고침, 없으면 이 통합 테스트로 충분)
  - `ErrorCodeStatusTest`: 고침(새 코드 한 줄)

### REQ-003 정원, 일정, 지역, 계획서의 원본은 파티 (SC3)

- 요구사항
  - `Post` 에서 `itinStart`, `itinFinish`, `location`, `capacity`, `regionCode`, `place`, `tourContentId`, `travelDestination()`, `applyTravelDestination()` 제거. `Party.syncFromPost` 제거
  - Flyway `V51__drop_post_party_duplicates.sql`(번호는 머지 직전 재조정): `chk_post_single_place` CHECK, `fk_post_region`, `fk_post_place` FK 삭제 후 7개 칸 삭제, `uk_post_party` 추가
  - 모집글 응답(`CreatePostResponse`, `GetPostResponse`, `UpdatePostResponse`)의 `itinStart`, `itinFinish`, `location`, `region`, `place`, `tourContentId`, `capacity` 는 `post.party` 에서 채움(필드 이름과 형태 유지)
  - 삭제할 칸을 읽는 곳 목록(2026-12-02 `grep` 확인): 엔티티 `Post`, `PostService`(`createPost`, `updatePost`, `applyPostFields`, `buildPost`), 응답 DTO 3개(`CreatePostResponse`, `GetPostResponse`, `UpdatePostResponse`), dockerTest 2개(`RegionSchemaDockerTest`, `TourContentRefSchemaDockerTest`). 이 칸들로 거르거나 정렬하는 JPQL, 파생 쿼리, 목록 필터는 없음(`PostRepository` 의 쿼리는 `author`, `party`, `plan`, `uuid` 만 씀). 사라지는 인덱스는 FK 보조 인덱스(`region_code`, `place_id`)뿐이고 파티 쪽은 `fk_party_region`, `fk_party_place` 가 이미 가짐 → 새 인덱스 불필요
  - 새 파티 정보 수정 API `PUT /api/v1/parties/{partyUuid}`: 본문 = 정원, 일정, `location`, `regionCode`/`placeId`/`tourContentId`, `planUuid`(선택). 이름은 받지 않음(기존 `PATCH` 가 맡음, C-r1-12). 순서: 파티 행 잠금(없으면 404) → 현재 파티장(REQ-004의 판정, 아니면 403 `PartyUpdateAccessDeniedException`) → 완료된 파티면 400 → `itinStart` 가 저장값과 다를 때만 "현재보다 2분 넘게 과거면 400"(같으면 건너뜀, C-r1-10. 종료가 시작 이후인지는 항상 검사) → `정원 < joined` 면 409 `PARTY_CAPACITY_BELOW_JOINED` → 계획서 소유 확인(`planUuid == party.plan.uuid` 면 건너뜀, 다르면 호출자 소유만, 아니면 403. C-r1-09) → 값 반영. 계획서를 바꾸면 그 파티 모집글을 `PostRepository.lockByUuid` 로 잠근 뒤(파티 → 모집글 순서, 기존 `updatePost` 와 같음) `post.plan` 을 같은 값으로, 새 계획서가 없으면 `isPlanPublic = null`, 있는데 기존 값이 `null` 이면 `false`. 기존 `PATCH /parties/{partyUuid}`(이름만)는 그대로 둠
  - 모집글 수정 `PUT /posts/{postUuid}` 요청은 `title`, `content`, `isInstant`, `companionSpec`, `isPlanPublic` 만 받고 파티를 바꾸지 않음. `isPlanPublic` 은 파티에 계획서가 있을 때만 반영(없으면 `null` 유지)
- 수용 기준
  - AT-003-1: 모집글 응답의 정원, 일정, 지역은 파티 값과 같음(생성, 상세, 목록, 수정 응답)
  - AT-003-2: 모집글 수정 뒤 파티의 정원, 일정, 지역, 계획서가 그대로임
  - AT-003-3: 파티 수정으로 정원, 일정, 지역이 바뀌고 모집글 응답에도 바로 보임. `정원 == joined` 는 성공, `정원 < joined` 는 409이고 아무 값도 안 바뀜
  - AT-003-4: 파티 수정으로 계획서를 바꾸면 `post.plan` 도 같은 값, 계획서를 빼면 `post.plan == null`, `isPlanPublic == null`. 남의 계획서 → 403
  - AT-003-5: 파티 수정은 파티장 아닌 사람 403, 완료된 파티 400
  - AT-003-4에 추가: 위임 뒤처럼 파티장이 계획서 소유자가 아닐 때 같은 `planUuid` 를 다시 보내면 성공
  - AT-003-6: MySQL 스키마 — Flyway 전체 적용 후 `post` 에 7개 칸이 없고 `uk_post_party` 가 있으며 `party_id` 는 NOT NULL
  - AT-003-7: 파티 수정 요청 검증 — 시작 시각이 저장값과 같으면 과거여도 통과, 다르고 2분 넘게 과거면 400, 종료가 시작 이전이면 400, 정원 범위 밖이면 400
  - AT-003-8: 파티 수정의 정원 감소와 신청 승인이 동시에 와도 `capacity < joined` 로 끝나지 않음(파티 행 잠금 아래 검사). 앞서 잠금 없이 파티를 읽어 둔 트랜잭션도 잠금 뒤 최신 `joined` 로 검사
- 수용 테스트 ID: AT-003
- 테스트
  - AT-003-1, AT-003-2, AT-003-3: `PostPartySyncIntegrationTest` 고침 — 지금 "모집글 수정이 파티로 동기화됨"을 확인하는 AT-001-1/AT-002-1~3 사례를 "파티 수정이 원본, 모집글 수정은 파티를 안 바꿈"으로 바꿈. AT-003 사례(모집 상태 동기화)는 그대로
  - AT-003-3, AT-003-5: `UpdatePostPartySyncServiceTest` 를 새 `UpdatePartyInfoTest` 로 옮겨 고침(정원 경계값 `== joined`, `< joined` 유지). 원래 클래스는 확인 대상(모집글 → 파티 동기화)이 사라지므로 삭제가 아닌 이전(합침으로 셈)
  - AT-003-4: `UpdatePostPlanSyncTest` 와 `PostPlanOwnershipTest` 를 파티 수정 기준으로 고침(교체, 유지, 제거, 남의 계획서)
  - AT-003-6: dockerTest `RegionSchemaDockerTest`, `TourContentRefSchemaDockerTest` 고침 — 대상 표에서 `post` 를 빼고, 새 확인(칸 부재, `uk_post_party`)은 `TourContentRefSchemaDockerTest` 의 스키마 확인 방식(`information_schema`)을 그대로 써서 같은 클래스에 추가. 새 클래스를 만들 이유 없음
  - AT-003-7: 새 `UpdatePartyInfoRequestTest` 대신 `UpdatePartyInfoTest`(서비스 단위)에 둠 — 시작 시각 비교가 저장값을 알아야 해서 DTO 검증만으로는 확인할 수 없음. 정원 범위와 종료 이전 검사는 DTO 검증이라 `CreatePartyRequestValidationTest` 를 두 요청 공용으로 고쳐 씀
  - AT-003-8: 지금 `updatePost` 의 잠금 아래 정원 검사를 고정하는 `PartyPostLostUpdateIntegrationTest`(H2)와 `PartyLockFreshReadDockerTest`(MySQL)를 먼저 읽고, `updatePost` 를 부르는 사례를 `updatePartyInfo` 로 고침. 정원 감소와 승인 동시 사례가 없으면 같은 클래스에 추가(같은 두 트랜잭션 틀)
  - 잠금 관련: `PostUpdatePartyCompleteDeadlockDockerTest` 는 모집글 수정이 여전히 파티 행을 먼저 잠그므로 요청 형태만 고침. `PartyAggregateDeadlockDockerTest` 의 "`updatePost`(계획서 교체) ↔ `deletePlan`" 사례는 계획서 교체가 파티 수정으로 옮겨 가므로 `updatePartyInfo` 로 고침

### REQ-004 모집글 쓰기 권한은 현재 파티장 (SC4)

- 현재 파티장 정의(C-r1-02, C-r1-03): `role == HOST && memberStatus == JOINED`, 파티 진행 상태와 무관. 권한, 응답 표시, 사용자별 목록이 모두 이 정의를 씀. 완료된 파티의 쓰기 거절은 이 정의가 아니라 별도의 완료 검사(400)가 맡음 → intent의 "진행 중인 파티의 JOINED HOST" 와 쓰기 결과가 같음. 지금은 파티장이 나가거나 강퇴될 수 없어 HOST 행이 JOINED가 아닌 상태가 생기지 않음(`HostLeaveNotAllowedException`, 강퇴 대상은 MEMBER만). host-auto-delegation이 역할을 옮겨도 정의는 그대로
- 판정 한 곳: `UserParty.isCurrentHost()`. 기존 `PartyService.verifyPartyHost`(완료 검사 + `isCurrentHost`)와 `requireActiveHostMembership`(조회 + `isCurrentHost`)는 이 함수 위에서 다시 만들어 같은 판정을 공유함. 파티 정보 수정은 `requireActiveHostMembership`, 모집글 쓰기와 생성은 `PostService.assertCurrentUserIsPartyHost`(멤버십 조회 + `isCurrentHost`)
- 요구사항: `PostService` 의 `assertIsAuthor` 를 `assertCurrentUserIsPartyHost(post)`(멤버십 조회 → `isCurrentHost` 아니면 403 `PostUpdateAccessDeniedException`)로 교체. 적용: `updatePost`, `updatePostStatus`, `deletePost`, 모집글 이미지 업로드 PAR(`/posts/{postUuid}/img/par/upload`), 모집글 이미지 삭제(`DELETE /posts/{postUuid}/img`). 컨트롤러가 쓰던 `assertCurrentUserIsAuthor`, `verifyPostAuthor`, `PostRepository.existsByUuidAndAuthor_Uuid` 는 `assertCurrentUserIsPostHost(postUuid)` 로 바꾸고 안 쓰는 것은 삭제. 판정 순서는 지금과 같음: 404 조회 → 403 권한 → 400 완료 파티(완료된 파티에서 파티장은 403이 아니라 지금처럼 400을 받음 — `verifyPartyHost` 는 완료 파티를 false로 보므로 쓰지 않음)
- 수용 기준
  - AT-004-1: `post.author` 는 A, 현재 파티장(HOST JOINED)은 B인 데이터(멤버십 역할을 직접 바꿔 만듦)에서 B의 수정, 삭제, 상태 변경 성공, A는 403
  - AT-004-2: 파티원(MEMBER JOINED), 비회원 → 403. 완료된 파티의 현재 파티장 → 400(기존 규칙 유지)
  - AT-004-3: 모집글 이미지 업로드 PAR과 삭제가 현재 파티장만 통과(A 403, B 통과)
- 수용 테스트 ID: AT-004
- 테스트
  - AT-004-1, AT-004-2: `UpdatePostStatusServiceTest` 의 "작성자가 아닌 유저가 호출하면" 사례를 현재 파티장 기준으로 고치고 A/B 사례를 같은 클래스에 추가(같은 서비스, 같은 mock 틀). 수정과 삭제는 새 `PostHostAuthorizationTest` — 지금 `updatePost`/`deletePost` 권한을 확인하는 단위 테스트가 없음
  - AT-004-3: 새 `PostImageHostAuthorizationTest`(MockMvc 또는 컨트롤러 단위). 기존 이미지 컨트롤러 테스트 유무를 구현 때 확인해 있으면 그것을 고침

### REQ-005 응답의 대표자와 사용자별 목록 (SC5)

- 요구사항
  - 모집글 응답의 `authorUuid`, `author`(`PostAuthorSummary`)는 현재 파티장(REQ-004의 정의, HOST JOINED). 상세: HOST JOINED 멤버십 1회 조회. 목록: 새 `UserPartyRepository.findAllWithUserByPartyUuidInAndCurrentHost(partyUuids)`(HOST, JOINED, user fetch) 1회 후 `associateBy`. 현재 파티장이 없으면(지금 데이터에서는 생기지 않음) `post.author` 로 대체하고 warn 로그
  - 목록 조회 fetch 계획(C-r1-06): `findAllWithAuthor`, `findAllByHostUuid` 둘 다 `JOIN FETCH p.party pa LEFT JOIN FETCH pa.place LEFT JOIN FETCH p.plan LEFT JOIN FETCH p.author`. 지역 이름은 기존처럼 `RegionCatalog`(메모리)
  - 생성과 수정 응답은 호출자(이미 현재 파티장으로 확인됨)를 씀
  - `GET /posts/author/{authorUuid}`(경로 유지): 그 사용자가 현재 파티장(HOST JOINED)인 파티의 모집글. 새 쿼리 `PostRepository.findAllByHostUuid` (UserParty 조인, `author`/`party`/`plan` fetch, countQuery 포함). 없는 사용자 404는 유지
  - `post.author` 는 생성 시 기록만 하고 권한과 응답에 쓰지 않음
- 수용 기준
  - AT-005-1: AT-004-1 데이터에서 상세와 목록 응답의 `authorUuid` 가 B
  - AT-005-2: `/posts/author/{B}` 는 그 모집글을 돌려주고 `/posts/author/{A}` 는 돌려주지 않음
  - AT-005-3: 목록 조회(전체, 사용자별)에서 모집글 1개와 여러 개일 때 실행 쿼리 수가 같음. 데이터의 파티는 서로 다른 `placeId` 를 가지고 하나는 `tourContentId` 를 가짐
  - AT-005-4: 탈퇴 표시 규칙(`UserDisplay`)이 대표자(파티장)에게 적용됨
- 수용 테스트 ID: AT-005
- 테스트
  - AT-005-1, AT-005-2, AT-005-4: `PostAuthorSummaryIntegrationTest` 고침 — 지금 "작성자의 탈퇴 표시"를 확인하는 사례를 "파티장의 탈퇴 표시"로 바꾸고, 작성자와 파티장이 다른 사례를 같은 클래스에 추가(같은 통합 틀)
  - AT-005-3: `PartyQueryOptimizationTest` 의 Hibernate 통계 방식이 있으면 그 틀로 새 `PostListQueryCountTest`. 기존 모집글 목록 쿼리 수 테스트가 없음(구현 때 `GetAllPostsPlanResolutionTest` 확인 후 있으면 그것을 고침)

### REQ-006 규칙 문서 개정 (SC7)

- 요구사항
  - `.claude/rules/party.md`: "Parties are created only through `PostService.createPost`" → 파티 생성 API가 생성 경로이고 모집글은 파티당 0~1개. 잠금 목록의 `capacity`/`itinStart`/`itinFinish`/`destination`(`PostService.updatePost`) → `PartyService.updatePartyInfo`. 수락된 교착 목록의 `updatePost`(plan switch) → `updatePartyInfo`
  - `.claude/rules/post-plan.md`: "Creating a post also creates its Party and ChatRoom" → 모집글은 기존 파티에 현재 파티장만, 파티당 1개(`uk_post_party`). "A post may only attach a plan owned by its author" → 계획서는 파티가 고르고 호출자(파티장) 소유만, `post.plan` 은 `party.plan` 을 따름. `updatePost` 의 파티 동기화 문장 삭제, 권한은 현재 파티장(`UserParty.isCurrentHost`), `post.author` 는 기록용
  - `.claude/rules/place.md`(사람 결정, C-r1-07): "Party gets its destination only from the post (`createParty`, `syncFromPost` ...)" → 파티 생성과 파티 정보 수정에서. "the name shown is the free-text field: post `location`, party and plan `destination`" → 모집글은 파티의 `destination`. V48의 post CHECK 설명에 V51 삭제를 덧붙임
- 수용 기준: AT-006-1 세 문서에 옛 규칙 문장이 남지 않음(리뷰로 확인)
- 수용 테스트 ID: AT-006
- 테스트: 문서라 자동 테스트 없음. 검증 단계에서 diff로 확인

### REQ-007 회귀 (SC7)

- 수용 기준: AT-007-1 `./gradlew test build`(gate)와 `./gradlew dockerTest` 통과
- 테스트: 기존 테스트 전체. 모집글 생성 요청이나 `Post` 생성자를 쓰는 테스트 픽스처(약 16개 파일)는 새 형태로 기계적으로 고침(동작 확인 내용은 그대로)

## 확정 인터페이스

### API 시그니처·DTO

```kotlin
// POST /api/v1/parties  (Idempotency-Key 선택) -> 201 CreatePartyResponse
data class CreatePartyRequest(
    @field:Size(max = Party.NAME_MAX_LENGTH) @field:NotBlank val name: String,
    @field:Min(1) @field:Max(10) val capacity: Int,
    val itinStart: Instant,
    val itinFinish: Instant,
    @field:NotBlank val location: String,
    @field:Size(max = Region.CODE_MAX_LENGTH) val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
    val planUuid: UUID? = null,
)  // isItinStartAfterNow(2분 버퍼), isItinFinishAfterItinStart: @AssertTrue + @JsonIgnore

data class CreatePartyResponse(  // 기존 필드 + 지역
    val uuid: UUID, val name: String, val itinStart: Instant, val itinFinish: Instant,
    val destination: String, val region: RegionResponse, val place: PlaceSummaryResponse?,
    val tourContentId: String?, val joined: Int, val capacity: Int, val createdAt: Instant,
    val progressStatus: PartyProgressStatus, val recruitmentStatus: PartyRecruitmentStatus,
    val planUuid: UUID?, val chatRoom: ChatRoomResponse,
)

// PUT /api/v1/parties/{partyUuid} -> 200 UpdatePartyResponse(기존 DTO 재사용)
data class UpdatePartyInfoRequest(/* CreatePartyRequest 에서 name 을 뺀 필드. DTO 검증은 정원 범위와 종료 > 시작만,
    과거 시작 검사는 서비스에서 저장값과 다를 때만 */)

// POST /api/v1/posts  (Idempotency-Key 선택)
data class CreatePostRequest(
    val partyUuid: UUID,
    @field:Size(max = 20) @field:NotBlank val title: String,
    @field:Size(max = 500) @field:NotBlank val content: String,
    val isInstant: Boolean,
    @field:Valid val companionSpec: CompanionSpec?,
    val isPlanPublic: Boolean?,
)

// PUT /api/v1/posts/{postUuid}
data class UpdatePostRequest(
    @field:Size(max = 20) @field:NotBlank val title: String,
    @field:Size(max = 500) @field:NotBlank val content: String,
    val isInstant: Boolean,
    @field:Valid val companionSpec: CompanionSpec?,
    val isPlanPublic: Boolean?,
)

// 공용 판정 (host-auto-delegation 재사용)
fun UserParty.isCurrentHost(): Boolean  // role == HOST && memberStatus == JOINED
fun PostService.assertCurrentUserIsPostHost(postUuid: UUID)  // 이미지 컨트롤러용, 403 PostUpdateAccessDeniedException

enum class IdempotencyScope { CREATE_POST, CREATE_PLAN, CREATE_PARTY }
ErrorCode.PARTY_POST_ALREADY_EXISTS  // 409
```

- 내부 생성 경로 `PartyService.createParty(CreatePartyRequest)`(ownerUuid, joined 받던 것)는 `createParty(request, idempotencyKey)` 로 바뀌고 호출자는 `CurrentUserProvider` 로 정함. `PartyCreationResult` 제거

### DB 스키마

```sql
-- V51__drop_post_party_duplicates.sql (번호는 머지 직전 origin/main 기준 재조정)
-- One ALTER (C-r1-01, place.md): InnoDB atomic DDL, so a failure (e.g. duplicate party_id) leaves nothing behind
-- and `flyway repair` + redeploy resumes. If MySQL rejects dropping an FK and its column in one statement,
-- split into separately versioned single-ALTER migrations with uk_post_party first.
ALTER TABLE post
    DROP CHECK chk_post_single_place,
    DROP FOREIGN KEY fk_post_region,
    DROP FOREIGN KEY fk_post_place,
    DROP COLUMN itin_start,
    DROP COLUMN itin_finish,
    DROP COLUMN location,
    DROP COLUMN capacity,
    DROP COLUMN region_code,
    DROP COLUMN place_id,
    DROP COLUMN tour_content_id,
    ADD CONSTRAINT uk_post_party UNIQUE (party_id);
```

- FK가 만든 보조 인덱스 이름은 구현 때 `SHOW INDEX` 로 확인해 남으면 함께 삭제
- 운영 배포 전 확인 쿼리(후속 작업으로 `result.md` 에 남김): 모집글과 파티 값이 다른 행 수, 파티당 모집글 2개 이상인 파티 수(있으면 unique 추가가 실패)

## 마일스톤

1. 엔티티, 마이그레이션, 공용 판정(`isCurrentHost`), `ErrorCode`, `IdempotencyScope`
2. 파티 생성과 파티 정보 수정(REQ-001, REQ-003의 파티 쪽)
3. 모집글 생성, 수정, 권한, 응답 대표자, 사용자별 목록(REQ-002, REQ-003의 모집글 쪽, REQ-004, REQ-005)
4. 테스트 픽스처 일괄 수정, 규칙 문서(REQ-006), gate와 dockerTest(REQ-007)

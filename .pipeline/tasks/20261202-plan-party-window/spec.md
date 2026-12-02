# Spec

> 기준: 승인된 `intent.md`, 사람 결정은 `decisions.md` 표 밖 `사람 결정` 줄.

## 확인한 사실 (spec 작성 중)

- 파티 상세 `GET /parties/{partyUuid}` 는 관리자 전용(`PartyController.kt:62`, 커밋 `5b3d119`). 스냅샷이 내려가는 경로는 이것 하나뿐이고 지금 파티원은 스냅샷을 못 받음
- 기능 정의서 › 채팅 › 파티 종료 정책(2026-08-24 수정): 종료된 파티의 파티 화면에는 종료 시점 계획서 내용 유지, 파티장이 종료 뒤 고친 내용은 개인 계획서에만 반영
- 모집글 목록 쿼리(`findAllWithAuthor`, `findAllByAuthorUuidWithAuthor`)는 `party` 를 fetch join 함 → 목록에서 파티 기간을 읽어도 쿼리가 늘지 않음
- 계획서 생성은 모집글 작성자 소유 계획서만 연결(`resolvePlanReference`) → 모집글 응답의 계획서 소유자는 작성자이고 이미 영속성 컨텍스트에 있음

## 요구사항

### REQ-001 자르기 규칙 (한 곳)

- 요구사항: `plan/PlanPartyWindow.kt` (object)
  - `ZONE = ZoneId.of("Asia/Seoul")`
  - `fun cut(plan: GetPlanResponse, partyStart: Instant, partyFinish: Instant): GetPlanResponse?`
    - `start = max(plan.itinStart, partyStart)`, `finish = min(plan.itinFinish, partyFinish)`, `startDate`, `finishDate` = 각각의 KST 날짜
    - `startDate > finishDate` → `null`
    - 결과 `itinStart = start`, `itinFinish = max(start, finish)` (같은 날 안에서 시각이 뒤집힌 경우 끝을 시작에 맞춤)
    - 장소: `date` 의 KST 날짜가 `[startDate, finishDate]` 안인 것만, `dayNum = DAYS.between(startDate, 장소 날짜) + 1`, `idx` 그대로, `(dayNum, idx)` 순 정렬
    - 그 밖의 필드(`memo` 포함)는 그대로 (메모는 plan-memo-party-notice 몫)
  - `fun forViewer(plan: GetPlanResponse, viewerUuid: UUID, partyStart: Instant, partyFinish: Instant): GetPlanResponse?` = `plan.userUuid == viewerUuid` 면 그대로, 아니면 `cut`
- 수용 기준
  - G7 예시: 계획서 11/1~11/30(KST), 파티 a 10/25~11/3 → 기간 11/1~11/3이고 11/1 장소가 1일차, 11/3 장소가 3일차, 11/4 이후 장소 제외(창 시작이 계획서 시작인 경우). 파티 b 11/15~11/17 → 기간 11/15~11/17이고 11/15 장소가 1일차, 범위 밖 장소 제외(창 시작이 파티 시작인 경우)
  - 겹치는 날 없음 → `null`
  - KST 경계: `2026-11-14T15:00:00Z`(KST 11/15 00:00) 장소는 11/15로, `2026-11-14T14:59:59Z` 는 11/14로 판정
  - 소유자는 `forViewer` 가 원본 그대로 돌려줌
- 수용 테스트 ID: AT-001
- 테스트: 새 `plan/PlanPartyWindowTest.kt`. 새 순수 함수라 기존 테스트로 확인 불가

### REQ-002 계획서 단위 API는 소유자 전용

- 요구사항: `PlanService.getPlanByUuid`, `MarkerService.getMarkersByPlan` 은 `plan.owner.uuid != currentUserProvider.uuid` 면 `PlanReadAccessDeniedException`(403). `PlanAccessGuard` 삭제(쓰는 곳이 이 둘뿐), 그 전용 저장소 메서드 `PostRepository.existsByPlan_UuidAndIsPlanPublicTrue`, `UserPartyRepository.existsByParty_Plan_UuidAndUser_UuidAndMemberStatus` 삭제
- 수용 기준: 소유자가 아닌 사람은 계획 공개 모집글이 있거나 파티원이어도 403, 소유자는 전체
- 수용 테스트 ID: AT-002
- 테스트
  - `PlanServiceTest` `getPlanByUuid`: "타 유저 + 공개 모집글 → 반환", "타 유저 + 파티원 → 반환", "세 조건 모두 아님 → 403" 세 케이스를 "소유자가 아니면 공개 모집글이나 파티원이어도 403" 하나로 합침(고침 1, 합침 2). 소유자 케이스는 그대로
  - `MarkerServiceTest` "소유자도 아니고 ... 아니면 403" 을 같은 내용으로 고침(고침 1)
  - 생성자에서 `PlanAccessGuard` 를 빼는 기계적 수정: `PlanServiceTest`, `MarkerServiceTest`, `CreatePlanIdempotencyTest`, `IdempotencyKeyLengthServiceTest`, `ConflictRecoveryServiceTest`, `PostPlanOwnershipTest`(주석 포함). 검사 내용 변화 없음

### REQ-003 파티 기준 계획서 조회 `GET /parties/{partyUuid}/plan`

- 요구사항: `PartyController` 에 엔드포인트, `PartyService.getPartyPlan(partyUuid): GetPlanResponse` (`@Transactional(readOnly = true)`)
  1. 파티 없음 → `PartyNotFoundException`(404)
  2. 기준 계획서: 파티가 `COMPLETED` 면 저장된 스냅샷(`deserializePlanSnapshot`), 아니면 `party.plan` 의 현재 계획서와 장소. 없으면 `PlanNotFoundException`(404)
  3. 보는 사람이 소유자(`userUuid`) → 그대로
  4. 열람 권한 없음 → `PlanReadAccessDeniedException`(403). 권한 = 그 파티의 `JOINED` 멤버십(`findByParty_UuidAndUser_Uuid`) 또는 그 파티 모집글(`findByParty_Uuid`)의 `isPlanPublic == true`. 모집글이 없으면(삭제됨) 공개 아님으로 보고 멤버십만으로 판정, 예외를 던지지 않음
  5. `PlanPartyWindow.cut(기준, party.itinStart, party.itinFinish)`, `null` 이면 `PlanNotFoundException`(404)
  - `PartyService` 기존 의존성만 사용(생성자 변경 없음 → 이 클래스를 손으로 만드는 테스트 17개 파일 영향 없음)
- 수용 기준: 소유자 전체 / 파티원과 계획 공개 모집글의 파티는 잘린 계획서 / 그 밖 403 / 파티 없음, 계획서 없음, 겹치는 날 없음 404 / 완료된 파티는 종료 뒤 고친 현재 계획서가 아니라 스냅샷을 자름(옛 형태 JSON 포함) / 완료된 파티인데 스냅샷이 `null` 이거나 읽을 수 없는 JSON이면 현재 `party.plan` 이 있어도 404 / 모집글이 삭제된 파티: `JOINED` 멤버는 잘린 계획서, 비멤버는 403
- 수용 테스트 ID: AT-003
- 테스트: 새 `party/PartyPlanViewTest.kt` (`BehaviorSpec`, 파티 규칙대로 저장소는 relaxed mockk로 `PartyService` 생성). 새 메서드라 기존 테스트 없음. `ObjectMapper` 는 mock이 아니라 실제 `ObjectMapper().findAndRegisterModules()`(Kotlin, JavaTime 모듈, `PartyImageAndPlanTest` 와 같은 구성)이고, 옛 형태 스냅샷은 현재 DTO를 직렬화하지 않은 문자열 리터럴(지역, 장소, 관광공사 필드 없음)로 넣어 잘린 기간과 다시 매긴 `dayNum` 까지 확인

### REQ-004 모집글 응답의 계획서

- 요구사항: `PostService` 의 두 `resolvePlanResponse` 결과에 `PlanPartyWindow.forViewer(응답, 보는 사람, post.party.itinStart, post.party.itinFinish)` 적용. 목록 경로는 `loadPostContextMaps` 가 받은 보는 사람 UUID를 `PostContextMaps` 에 실어 씀
  - 기준 계획서: `isPlanPublic == true` 일 때만(지금과 같음). 파티가 `COMPLETED` 면 현재 계획서 대신 스냅샷(`PartyService.readPlanSnapshot(party)`, 기존 private `deserializePlanSnapshot` 을 공개 메서드로), 아니면 현재 계획서. `PostService` 는 이미 `PartyService` 를 주입받으므로 생성자 변경 없음
  - 스냅샷 읽기는 쿼리 없이 `party.planSnapshot` 문자열만 씀(목록은 `party` 를 fetch join)
- 수용 기준: 소유자가 아니면 그 모집글 파티 기간으로 잘림, 소유자는 전체, 겹치는 날 없음 → `plan = null`. 완료된 파티의 모집글은 종료 뒤 고친 현재 계획서가 아니라 스냅샷을 자름. 목록에서 모집글 수에 따라 SQL 문 수가 늘지 않음
- 목록 경로에 계획서를 싣는 쿼리는 `getAllPosts` 의 `findAllWithAuthor`, `getPostByAuthorUuid` 의 `findAllByAuthorUuidWithAuthor` 둘뿐이고 둘 다 `party` 를 fetch join (`buildGetPostResponse(post, ctx)` 호출처 전부)
- 수용 테스트 ID: AT-004
- 테스트
  - `GetAllPostsPlanResolutionTest` 고침. 기존 케이스(작성자 본인 → 전체, `findByUuid` 미호출)는 그대로 두고, 같은 파일에 "다른 사용자가 목록 조회 → 잘림, 장소 일괄 조회 1회", "다른 사용자가 단건 조회 → 잘림", "겹치는 날 없음 → null", "완료된 파티 → 스냅샷을 자르고 현재 계획서의 장소는 안 씀" 케이스 추가
  - 쿼리 수는 mock으로 볼 수 없으므로 AT-006에서 실제 SQL 문 수로 확인

### REQ-005 파티 상세의 스냅샷 (관리자 경로)

- 요구사항: `PartyService.getPartyByUuid` 가 스냅샷을 역직렬화한 뒤 REQ-003의 3~5단계와 같은 판정 적용(소유자 전체, 권한자 잘림, 그 밖 `null`). 403을 던지지 않고 `null`. 저장 형태와 `snapshotPlan`, `completeParty` 는 그대로
- 수용 기준: 옛 형태 JSON(지역, 장소 필드 없음)도 잘려서 나감, 권한 없는 사용자(파티원 아닌 관리자 포함)는 `null`, 소유자 전체
- 수용 테스트 ID: AT-005
- 테스트: AT-003과 같은 새 파일 `PartyPlanViewTest.kt` 에 `getPartyByUuid` 케이스. 기존 `PartyImageAndPlanTest` 는 저장 쪽만 보므로 그대로

### REQ-006 HTTP 경로와 보안 통합

- 요구사항: 실제 컨텍스트(H2)에서 G7 시나리오를 끝까지 확인
- 수용 기준
  - 소유자가 계획서 11/1~11/30 + 장소를 만들고 모집글 둘(파티 a 10/25~11/3, 파티 b 11/15~11/17, 계획 공개)을 만듦
  - 다른 사용자: `GET /posts/{a}` 의 `plan` 기간 11/1~11/3, `GET /parties/{b}/plan` 기간 11/15~11/17이고 11/15 장소가 1일차
  - 다른 사용자: `GET /plans/{uuid}` 와 `/plans/{uuid}/markers` 403
  - 소유자: `GET /plans/{uuid}` 전체
  - 다른 사용자가 `GET /posts?size=20` 을 계획 공개 모집글 2건일 때와 6건일 때 호출해도 SQL 문 수가 같음(`TravelDestinationApiIntegrationTest` 의 `statementCount` 방식, Hibernate 통계)
  - 완료된 파티에 이 태스크 전 형태의 스냅샷 문자열(지역, 장소, 관광공사 필드 없음)을 저장소로 직접 넣고, `JOINED` 멤버가 `GET /parties/{uuid}/plan` 하면 잘린 기간과 다시 매긴 `dayNum` 이 나옴(앱의 실제 `ObjectMapper`)
- 수용 테스트 ID: AT-006
- 테스트: 새 `plan/PlanPartyWindowIntegrationTest.kt`. `TourContentRefApiIntegrationTest` 와 같은 컨텍스트 설정(같은 캐시 컨텍스트 재사용). 기존 통합 테스트는 소유자 조회만 다룸

### REQ-007 규칙 문서

- 요구사항: `.claude/rules/post-plan.md` 의 "Plan read access goes through `PlanAccessGuard`" 줄을 새 규칙으로 교체(계획서 단위 API는 소유자 전용, 소유자 아닌 사람은 파티 기준 경로와 모집글 응답에서 `PlanPartyWindow` 를 거친 계획서만, 완료된 파티는 스냅샷 기준)
- 수용 테스트 ID: 없음(문서)

## 확정 인터페이스

### API 시그니처, DTO

- 신규 `GET /api/v1/parties/{partyUuid}/plan` → `GetPlanResponse` (기존 DTO, 필드 추가 없음). 인증 필요(기본 `authenticated`)
- `GET /api/v1/plans/{planUuid}`, `GET /api/v1/plans/{planUuid}/markers`: 응답 형태 그대로, 소유자 아니면 403 `ACCESS_DENIED`
- `GetPostResponse.plan`, `GetPartyResponse.planSnapshot`: 형태 그대로, 값만 잘림

### DB 스키마

- 변경 없음(Flyway 없음). `party.plan_snapshot` 저장 형태 그대로

## 마일스톤

1. `PlanPartyWindow` + AT-001
2. 계획서 단위 API 소유자 전용, `PlanAccessGuard` 삭제 + AT-002
3. `PartyService.getPartyPlan`, 스냅샷 판정, 컨트롤러 + AT-003, AT-005
4. `PostService` 적용 + AT-004
5. 통합 AT-006, 규칙 문서

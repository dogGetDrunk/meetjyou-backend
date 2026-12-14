# Spec

> 근거: 승인된 `intent.md`(성공 기준 SC1~SC12). 경로는 `src/main/java/com/dogGetDrunk/meetjyou/` 기준.

## 요구사항

### REQ-001 마커 저장소에 장소 참조 칸

- 요구사항: `marker` 에 `place_id`(FK `place.id`)와 `tour_content_id`(VARCHAR 20) 추가, 둘 다 NULL 허용, 둘 동시 값은 DB CHECK로 거절. 마이그레이션 `V58__add_marker_place_ref.sql` 은 `ALTER TABLE marker` 한 문장(두 칸, `fk_marker_place`, `chk_marker_single_place`): InnoDB 원자적 DDL이라 실패하면 아무것도 남지 않음(V48~V50과 같은 이유). 엔티티 `Marker` 에 `@ManyToOne(fetch = LAZY) @JoinColumn(name = "place_id") var placeRef: Place?`(기존 `place: String` 과 이름이 겹쳐 `placeRef`), `@Column(name = "tour_content_id", length = TravelDestination.TOUR_CONTENT_ID_MAX_LENGTH) var tourContentId: String?`
- 수용 기준: MySQL에서 두 칸을 함께 넣으면 3819(CHECK), 없는 `place_id` 는 1452(FK). 한쪽만이나 둘 다 NULL은 성공
- 수용 테스트 ID: AT-001 (SC10)
- 테스트: 고침 `src/dockerTest/.../place/TourContentRefSchemaDockerTest.kt` — 같은 V48~V50 CHECK, FK 검사 표(`tables`)가 이미 있어 `marker` 를 같은 방식으로 추가. 마커 행은 plan 행이 필요해 `Rows` 헬퍼에 마커 삽입 추가

### REQ-002 마커 쓰기 요청의 장소 참조와 검증

- 요구사항: `CreateMarkerRequest` 에 `placeId: Long? = null`, `tourContentId: String? = null`(기본값 null로 지금 요청 그대로 통과). 계획서 생성(`PlanService.createPlan`)과 마커 교체(`MarkerService.replaceMarkers`)가 `plan/MarkerFactory.build(plan, requests, travelDestinationResolver)` 로 요청 목록 전체를 한 번에 풀어 마커를 만듦
  - 장소 풀기는 `TravelDestinationResolver.resolveRefs(inputs: List<PlaceRefInput>): List<PlaceRef>`(`PlaceRefInput(placeId, tourContentId)`, `PlaceRef(place: Place?, tourContentId: String?)`, 요청 순서와 같은 길이). `MarkerFactory` 는 상태 없는 `object` 라 두 서비스 생성자가 바뀌지 않음
  - 검증 규칙은 `TravelDestinationResolver` 와 같음: 둘 다 → `InvalidInputException`("Choose either a store place or a tour place, not both"), 관광지 id가 `TOUR_CONTENT_ID_PATTERN`(`^[0-9]{1,20}$`) 위반 → `InvalidInputException`, 없는 가게 id → `InvalidInputException`("Unknown place"). 비활성 가게 허용. 지역 검사 없음
  - 가게는 요청의 서로 다른 `placeId` 를 모아 `placeRepository.findAllById(ids)` 한 번(반복문 안 조회 금지). 검증 함수(`validateSinglePlace`, `validateTourContentId`, 없는 가게 예외)는 같은 클래스 안이라 그대로 재사용(규칙 한 곳)
  - `replaceMarkers` 는 plan 행 잠금과 소유자 검사 뒤, `deleteAllByPlan` 전에 검증(400이면 기존 마커가 그대로 남음. 트랜잭션 롤백에만 기대지 않음)
- 수용 기준: SC4(400 `INVALID_INPUT_VALUE`, 저장된 마커 불변), SC5(비활성 가게 저장), SC12(서로 다른 가게를 가리키는 마커 1개 vs 5개 저장: 두 경우의 SQL 문 수 차이가 마커 행 쓰기 수 차이(INSERT 4개)와 같음, 즉 가게 읽기가 마커 수에 따라 늘지 않음. 생성과 교체 각각, 교체는 기존 마커 0개에서 시작)
- 수용 테스트 ID: AT-002
- 테스트
  - 고침 `src/test/.../plan/MarkerInputValidationIntegrationTest.kt` — 이미 마커 입력 400을 HTTP로 검사하는 곳. 셋(둘 다, 없는 가게, 관광지 형식) × 둘(생성, 교체) 추가, 교체 거절 뒤 `GET /plans/{uuid}/markers` 가 이전 목록 그대로
  - 새 `src/test/.../plan/MarkerPlaceRefIntegrationTest.kt` 의 SC5, SC12 케이스 — 장소 행(`Place`)과 SQL 문 수를 쓰는 기존 테스트는 대표 여행지 대상이라 마커 참조를 증명할 수 없음
  - 고침 `MarkerServiceTest` 와 dockerTest `MarkerReplaceLockDockerTest`(생성자에 `TravelDestinationResolver` 추가로 컴파일만 맞춤, `PlaceTestDoubles.resolver()`). `PlanService` 생성자는 그대로라 `PlanServiceTest` 는 바꾸지 않음

### REQ-003 마커 응답의 장소 정보

- 요구사항: `MarkerResponse` 에 `placeDetail: PlaceSummaryResponse? = null`, `tourContentId: String? = null`(기본값: 이 변경 전 스냅샷 JSON 역직렬화). `MarkerResponse.of` 가 `marker.placeRef?.let { PlaceSummaryResponse.of(it) }`. 기존 `place: String` 은 그대로
  - 마커를 읽는 리포지토리 메서드 `findAllByPlan_UuidOrderByDayNumAscIdxAsc`, `findAllByPlan_UuidInOrderByDayNumAscIdxAsc` 는 그대로 두고, 지연 로딩되는 `Marker.placeRef` 를 전역 `default_batch_fetch_size: 100` 이 IN 쿼리로 묶어 읽음(가게 100개당 쿼리 1개, 마커 수와 무관). 이 둘이 모든 읽기 경로(주인 조회, 마커 조회, 생성 같은 키 재요청, 관리자 목록, 파티 계획서, 모집글 상세, 종료 스냅샷 만들기, 위임 사본)의 공통 입구
  - 생성과 교체 응답은 리졸버가 이미 읽은 `Place` 를 엔티티에 넣어 추가 쿼리 없음
  - `PlanPartyWindow.renumber` 는 `copy` 라 새 칸이 따라감(변경 없음)
- 수용 기준: SC1(포함 범위 "마커 응답" 10개 경로에서 `placeDetail.roadAddress`, `placeDetail.active`, `place` 문자열 그대로), SC2(`tourContentId` 그대로, `placeDetail` null), SC3(참조 없는 요청 성공, 두 칸 null), SC5(`active=false` 와 주소), SC9(마커마다 서로 다른 가게를 가리키는 1개 vs 3개: 읽기 경로(주인 조회, 관리자 목록)는 SQL 문 수가 같음, 관리자 목록은 계획서 2개에 마커를 나눠 둠. 쓰기가 섞인 경로(파티장 위임(파티장 나가기), 파티 종료)는 문 수 차이가 마커 행 쓰기 수 차이와 같음(위임 = 사본 INSERT 2개, 종료 = 0개)), SC11(`uuid`, `dayNum`, `idx` 칸 유지)
- 수용 테스트 ID: AT-003
- 테스트
  - 새 `MarkerPlaceRefIntegrationTest`(위와 같은 파일) — 10개 경로를 HTTP로 한 계획서(가게 마커, 비활성 가게 마커, 관광지 마커, 참조 없는 마커)에 대해 확인. 같은 컨텍스트 설정(`TRAVEL_DESTINATION_H2_URL`, statistics)을 써서 캐시 컨텍스트 재사용
  - SC3, SC11: 그대로 `PlanPartyWindowIntegrationTest`(참조 없는 마커로 생성, `uuid`/`dayNum`/`idx`/`place` 검사)와 `MarkerServiceTest` — 기존 요청이 그대로 통과함을 이미 증명. 두 칸 null은 새 테스트의 참조 없는 마커로
  - SC9 위임 경로: 새 테스트에서 `PartyExitSeeder` 같은 헬퍼 없이 HTTP(파티장 나가기)로. 기존 `PartyExitIntegrationTest` 는 위임 규칙 검사라 문 수 검사를 섞지 않음

### REQ-004 종료 스냅샷과 옛 스냅샷 읽기

- 요구사항: 종료 스냅샷(`PartyService.snapshotPlan` → `buildPlanResponse`)이 REQ-003 응답을 그대로 직렬화하므로 마커 장소 정보가 종료 시점 값으로 굳음(코드 변경 없음, 가게는 전역 배치 페치로 묶여 읽혀 N+1 없음). 옛 모양 스냅샷(마커에 `placeDetail`, `tourContentId` 없음, `place` 문자열)은 REQ-003의 기본값으로 읽힘
- 수용 기준: SC7
- 수용 테스트 ID: AT-004
- 테스트
  - 고침 `PlanPartyWindowIntegrationTest` 의 "파티원은 앱 ObjectMapper로 읽혀 파티 기간으로 잘린 스냅샷을 받는다" — 이미 이 변경 전 모양 JSON을 직접 저장해 읽는 테스트. 그 JSON이 이미 `"place":"<문자열>"` 이고 새 칸이 없으므로, 응답 마커의 `placeDetail`, `tourContentId` 가 null임을 단언에 추가
  - 종료 시 장소 정보가 들어가는 쪽은 새 `MarkerPlaceRefIntegrationTest` 의 종료 스냅샷 경로(REQ-003)

- 잠금과의 관계(C-r1-04): 엔티티 그래프를 붙이는 두 메서드는 잠그지 않는 일반 SELECT. 잠금 쿼리는 계획서 행 `PlanRepository.findForUpdateByUuid` 뿐이고 바뀌지 않음(가게 조인 없음). 마커 삭제 `deleteAllByPlan` 도 별도 파생 메서드라 그래프 없음

### REQ-004a 종료 스냅샷 칸 크기

- 요구사항: `party.plan_snapshot` 을 `TEXT`(64KB)에서 `MEDIUMTEXT`(16MB)로. 마이그레이션 `V59__widen_party_plan_snapshot.sql` 은 `ALTER TABLE party MODIFY COLUMN plan_snapshot MEDIUMTEXT NULL` 한 문장. 엔티티 `Party.planSnapshot` 에 `@Column(columnDefinition = "MEDIUMTEXT")`(H2 스키마도 맞춤). 응답 모양 변화 없음(사람 결정 C-r1-03)
- 수용 기준: MySQL에서 마커 200개(마커마다 가게 요약, 자유 입력 이름 100자, 메모 500자 꽉 채움)인 계획서의 파티를 종료하면 성공하고, 저장된 스냅샷을 다시 읽으면 마커 200개와 `placeDetail` 이 그대로
- 수용 테스트 ID: AT-004a
- 테스트: 새 `src/dockerTest/.../party/PlanSnapshotSizeDockerTest.kt` — 칸 크기는 MySQL에서만 드러나고(H2는 TEXT 제한이 다름), 기존 dockerTest 중 스냅샷 크기를 다루는 것이 없음. 서비스 경로(`PartyService.completeParty`)로 종료해 실제 직렬화 크기를 씀

### REQ-005 파티장 위임 사본의 장소 참조

- 요구사항: `PlanCopy.forNewHost(source, cut, newOwner, placeOf: (Long) -> Place)` 가 마커마다 `marker.pointAt(it.placeDetail?.let { placeOf(it.id) }, it.tourContentId)`. `PartyPlanHandover` 는 `placeOf = placeRepository::getReferenceById`(쿼리 없음. 잘린 계획서를 만들 때 마커의 가게가 배치 페치로 이미 같은 영속성 컨텍스트에 읽혀 그 엔티티가 돌아옴)
- 수용 기준: SC8
- 수용 테스트 ID: AT-005
- 테스트: 고침 `src/test/.../party/PlanCopyTest.kt` — 사본 마커 필드를 원본 잘린 목록과 비교하는 기존 단언에 `placeRef?.id`, `tourContentId` 추가(원본 마커 하나는 가게, 하나는 관광지). 위임 경로의 실제 저장은 새 통합 테스트의 SC9 위임 케이스에서 사본 계획서 응답의 `placeDetail.id` 로 함께 확인

### REQ-006 모집글 목록에서 마커 제거

- 요구사항: `PostService` 목록 경로(`getAllPosts`, `getPostsByHostUuid` → `GET /posts`, `GET /posts/author/{uuid}`, `GET /users/me/posts`, `GET /users/{uuid}/advanced-info`)의 `plan` 은 `markers = emptyList()`. `loadPostContextMaps` 의 마커 조회(`markersMap`) 제거, 라이브 계획서는 `GetPlanResponse.of(plan, emptyList(), region)`, 종료된 파티 스냅샷은 `resolvePlanView` 결과에 `copy(markers = emptyList())`. 상세(`GET /posts/{uuid}`)는 그대로. 쓰이지 않게 되는 `MarkerRepository.findAllByPlan_UuidIn` 삭제
- 수용 기준: SC6(4개 경로 모두, 종료된 파티 모집글 포함, 나머지 계획서 칸 그대로, 상세는 마커와 장소 정보 유지)
- 수용 테스트 ID: AT-006
- 테스트
  - 고침 `src/test/.../post/GetAllPostsPlanResolutionTest.kt` — 목록 마커를 단언하는 기존 테스트(`listed.markers`, "장소는 한 번에 조회한다")를 빈 목록 단언으로 바꾸고 `findAllByPlan_UuidIn` 목 제거. 상세 단언은 그대로
  - 새 `MarkerPlaceRefIntegrationTest` 에서 4개 경로를 HTTP로(목 단위 테스트는 `getPostsByHostUuid` 를 거치는 사용자 경로를 다 덮지 못함)
  - 그대로 `PlanPartyWindowIntegrationTest` "다른 사용자가 2건이든 6건이든 조회해도 SQL 문 수가 같다"

### REQ-007 문서

- 요구사항(바꿀 문장 체크리스트, 구현 후 자체 검토에서 항목마다 확인. C-r1-06)
  - ADR-0004 Decision의 "모집글, 파티, 여행계획서는 관광공사 장소의 `contentid` 만 저장" 에 계획서 마커 추가
  - ADR-0004 Decision의 `tour_content_id` 추가 테이블 목록(`post`, `party`, `plan`)에 `marker` 추가
  - ADR-0004 개정 이력에 2026-12-14 한 줄(승인: intent 승인, 민석 2026-12-14)
  - `.claude/rules/place.md`: "Destinations live on party and plan only", "`place` rows are never deleted (parties and plans point at them)", 관광공사 `tour_content_id` 대상 목록에 마커 반영, 마커는 지역 없음과 대표 지역 밖 허용
  - `.claude/rules/post-plan.md`: 모집글 목록은 마커를 주지 않음(상세와 파티 경로만), 마커 응답 `placeDetail`, 종료 스냅샷 칸 `MEDIUMTEXT`
  - Swagger: `MarkerController` 교체 설명, `CreateMarkerRequest`, `MarkerResponse` 새 칸 `@Schema` 설명, 모집글 목록 `@Operation` 설명에 "plan.markers는 빈 배열"
- 수용 기준: 문서가 코드와 일치(`LineReferenceConventionTest` 포함 `./gradlew build` 통과)
- 수용 테스트 ID: AT-007
- 테스트: 그대로 `LineReferenceConventionTest`, `ConventionTest`(빌드 검사)

### REQ-008 알림(외부 쓰기, 각각 실행 직전 사람 확인)

- 요구사항(C-r1-05)
  - iOS 레포(`dogGetDrunk/Meetjyou_iOS`) 이슈 1개: 마커 요청의 `placeId`/`tourContentId`(선택, 동시 불가, 검색 결과 `places[].id`/`tourPlaces[].contentId` 를 그대로), 마커 응답의 `placeDetail`/`tourContentId`, 모집글 목록 4곳의 `plan.markers` 가 `[]`(계획서 화면은 파티 계획서 조회로), 관광지 마커는 주소 없음, `active=false` 는 대표 여행지와 같은 "현재 영업 정보 없음"
  - 노션 작업 270 "팀과 프론트 확인"에 안건 2개: 관광지 마커 주소 표시 방법, 모집글 목록에 마커를 다시 보일지
- 수용 기준: 사람 확인 뒤 세 건이 등록되고 링크를 `result.md` 에 적음. 확인을 못 받으면 `result.md` 남은 후속 작업으로
- 수용 테스트 ID: AT-008(수동 확인, 코드 테스트 없음)

## 확정 인터페이스

### API 시그니처·DTO

- 요청 `CreateMarkerRequest`(생성 `markers[]`, 교체 `markers[]`): 기존 칸 + `placeId: Long?`, `tourContentId: String?`(선택, 동시 불가)
- 응답 `MarkerResponse`: 기존 칸(`uuid`, `lat`, `lng`, `date`, `dayNum`, `idx`, `place`(문자열), `memo`, `planUuid`) + `placeDetail: PlaceSummaryResponse?`(`id`, `name`, `branchName`, `categoryName`, `roadAddress`, `lat`, `lng`, `active`) + `tourContentId: String?`
- 모집글 목록 응답의 `plan.markers`: 항상 `[]`
- 오류: 장소 참조 검증 실패 400 `INVALID_INPUT_VALUE`(새 오류 코드 없음)

### DB 스키마

```sql
-- V58__add_marker_place_ref.sql
ALTER TABLE marker
    ADD COLUMN place_id BIGINT NULL,
    ADD COLUMN tour_content_id VARCHAR(20) NULL,
    ADD CONSTRAINT fk_marker_place FOREIGN KEY (place_id) REFERENCES place (id),
    ADD CONSTRAINT chk_marker_single_place CHECK (place_id IS NULL OR tour_content_id IS NULL);
```

```sql
-- V59__widen_party_plan_snapshot.sql
ALTER TABLE party MODIFY COLUMN plan_snapshot MEDIUMTEXT NULL;
```

- 운영 마커 0행(intent P1)이라 잠금이나 이관 비용 없음. FK 인덱스는 InnoDB가 자동 생성. V59는 `party` 테이블 복사(행이 적어 짧음)
- 삭제 순서: 마커가 가게를 참조하지만 `place` 행은 지우지 않음(분기 적재 규칙). 마커 삭제 경로(교체, 계획서 삭제, 탈퇴 정리)는 변경 없음

## 마일스톤

1. V58 + 엔티티 + 리포지토리 엔티티 그래프 + 응답(REQ-001, REQ-003)
2. 리졸버와 쓰기 경로(REQ-002)
3. 위임 사본(REQ-005), 목록 제거(REQ-006)
4. 스냅샷 칸(REQ-004a)
5. 테스트(AT-001~AT-006, AT-004a), 문서(REQ-007)
6. 알림(REQ-008, PR 단계에서 사람 확인)

## 알려진 영향

- 멱등 키 해시는 요청 DTO 직렬화라 `CreateMarkerRequest` 칸 추가로 배포 전 키의 같은 본문 재요청이 409가 될 수 있음. 운영 계획서 0건(intent P1)이라 해당 키 없음

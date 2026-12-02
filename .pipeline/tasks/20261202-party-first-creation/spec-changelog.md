# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-02 | REQ-003 | V51을 ALTER 한 문장으로 | C-r1-01 | claude-opus-5-5 |
| 2026-12-02 | REQ-004, REQ-005 | 현재 파티장 정의 HOST&&JOINED 통일, 기존 헬퍼를 isCurrentHost 위에 재구성 | C-r1-02, C-r1-03 | claude-opus-5-5 |
| 2026-12-02 | REQ-001 | CreatePartyIntegrationTest 추가(행 수, 롤백, 같은 키 동시 요청) | C-r1-04 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | AT-003-8 잠금 아래 정원 검사 이전 테스트 | C-r1-05 | claude-opus-5-5 |
| 2026-12-02 | REQ-005 | 목록 fetch 계획, AT-005-3 데이터에 place | C-r1-06 | claude-opus-5-5 |
| 2026-12-02 | REQ-006 | place.md 개정 추가 | C-r1-07, 사람 결정 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 삭제 칸 사용처 목록과 인덱스 판단 | C-r1-08 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 같은 planUuid 재전송 시 소유 확인 생략, AT-003-4 사례 | C-r1-09 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 과거 시작 검사는 itinStart 변경 시만, AT-003-7 | C-r1-10 | claude-opus-5-5 |
| 2026-12-02 | REQ-002, REQ-003 | 완료 파티 거절 400 유지 명시 | C-r1-11, 사람 결정 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | 파티 정보 수정에서 name 제외 | C-r1-12 | claude-opus-5-5 |
| 2026-12-02 | REQ-002 | AT-002-5, party_id NOT NULL 확인 | C-r1-13 | claude-opus-5-5 |
| 2026-12-02 | REQ-002 | 파티장 아닌 사람의 모집글 생성 403을 `PartyUpdateAccessDeniedException` 으로 | 구현 중 발견: 글이 아직 없어 `PostUpdateAccessDeniedException` 의 postUuid를 채울 수 없음. 상태(403)는 같음 | claude-opus-5-5 |
| 2026-12-02 | REQ-002 | 모집글 생성 순서를 키 길이 → 파티 행 잠금 → 멱등 재요청 조회 → 권한으로 | 구현 중 발견: 잠금 전에 키를 조회하면 같은 키 재시도가 잠금을 기다린 뒤 1파티 1글 409로 끝남. 잠금 뒤 조회해야 이긴 쪽 키 행을 찾아 같은 응답 | claude-opus-5-5 |
| 2026-12-02 | REQ-001, REQ-003 | 파티 생성과 정보 수정을 새 `PartyInfoService` 에 두고 권한은 `isCurrentHost` 로 직접 판정 | `PartyService` 생성자(12개 의존)를 더 넓히지 않음. 판정 기준은 REQ-004와 같음 | claude-opus-5-5 |
| 2026-12-02 | REQ-005 | `/users/{uuid}/advanced-info`, `/users/me/posts` 도 파티장 기준 목록으로 | 같은 메서드(`getPostsByHostUuid`)를 쓰는 화면, 사람 결정(응답은 파티장)의 연장 | claude-opus-5-5 |
| 2026-12-02 | REQ-005 | 목록용 메서드 이름을 `findAllWithUserByPartyUuidInAndRoleAndMemberStatus`, `PostRepository.findAllByHost` 로 | Spring Data 파생 쿼리 이름 규칙 | claude-opus-5-5 |
| 2026-12-02 | REQ-001, REQ-002 | `PostRequestValidationTest` 를 `CreatePartyRequestValidationTest` 로 이전, AT-002-5는 `CreatePartyIntegrationTest` 에 | 시작 시각 검증이 파티 요청으로 옮겨가 모집글 요청에 남은 시간 검증이 없음 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | AT-003-8 MySQL 사례는 `PostLockFreshReadDockerTest` 에서 고치고 H2 사례는 `PartyPostLostUpdateIntegrationTest` 에 추가 | `updatePost` 정원 경합을 부르던 곳이 `PostLockFreshReadDockerTest`. `PartyLockFreshReadDockerTest` 는 `updatePost` 를 부르지 않아 그대로 | claude-opus-5-5 |
| 2026-12-02 | REQ-005 | AT-005-3을 새 `PostListQueryCountTest` 대신 `TravelDestinationApiIntegrationTest` 에 추가 | 같은 Hibernate 통계 틀과 장소 데이터가 이미 있고, 새 Spring 컨텍스트의 힙 비용을 피함 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | `UpdatePartyNameIntegrationTest` 의 "PUT 405" 사례를 "다른 과거 시작 시각 PUT 400, 이름 불변"으로 | `PUT /parties/{uuid}` 가 파티 정보 수정 API가 됨. 원래 지키던 것(시작된 여행의 임의 수정 차단, 이름 불변)은 그대로 확인 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | `TravelDestinationApiIntegrationTest`, `TourContentRefApiIntegrationTest` 의 모집글 수정 사례를 파티 정보 수정으로 | 지역과 장소의 원본이 파티로 옮겨감 | claude-opus-5-5 |
| 2026-12-02 | REQ-003 | AT-003-1, AT-003-3의 모집글 응답 확인을 `PostPartySyncIntegrationTest` 대신 `TravelDestinationApiIntegrationTest`(HTTP)에 둠 | 구현 후 검증 V-r1-03. 앞의 것은 읽기 트랜잭션이 mockk라 상세 응답을 만들 수 없음 | claude-opus-5-5 |

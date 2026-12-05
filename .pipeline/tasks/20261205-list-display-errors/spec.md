# Spec

## 요구사항

### REQ-001 재신청 시각 갱신

- 요구사항: `UserParty.pending()` 이 `joinedAt`(신청 시각)을 `statusChangedAt` 과 같은 현재 시각으로 갱신. `joinedAt` 은 `@CreationTimestamp val` → `var ... protected set`(기본값 `Instant.now()` 유지). PENDING 재전송 경로는 `pending()` 을 부르지 않으므로 그대로(`PartyService.applyJoinRequestState`)
- 수용 기준:
  - 거절 후 24시간 지나 재신청하면 신청 시각이 재신청 시각으로 바뀌고, DB에 저장됨
  - 파티장 대기 목록(`getPendingJoinRequests.requestedAt`), 알림센터 받은 신청(`requestedAt` 과 최신순 정렬), 보낸 신청과 내 신청(`appliedAt`)이 모두 재신청 시각을 보여줌
  - PENDING 상태 재전송은 신청 시각 불변
- 수용 테스트 ID: AT-001, AT-002, AT-003
- 테스트:
  - AT-001 (고침) `RequestJoinPartyTest` 에 "거절 24시간 뒤 재신청" 케이스 추가: 신청 시각을 과거로 둔 거절 행으로 재신청 → `joinedAt == statusChangedAt` 이고 과거 값이 아님. 기존 `RequestJoinPartyTest` 의 신청 경로 픽스처를 그대로 씀
  - AT-002 (고침) `RequestJoinPartyTest` 의 "이미 PENDING 상태인 신청을 다시 제출하면" 에 신청 시각 불변 확인 추가
  - AT-003 (새로) `ReapplicationTimeIntegrationTest`(H2, `@SpringBootTest`): 신청자 A가 먼저, B가 나중에 신청 → A 거절 → A의 시각을 25시간 전으로 당긴 뒤 A 재신청 → 받은 신청 목록 순서가 A, B(최신순)이고 `requestedAt` 이 재신청 시각, 파티장 대기 목록, A의 보낸 신청과 내 신청 `appliedAt` 도 같은 값. 새로 만드는 이유: 기존 테스트는 mock 저장소(`RequestJoinPartyTest`)라 갱신 값이 DB에 쓰이는지와 정렬을 확인할 수 없고, 받은 신청을 읽는 통합 테스트(`WithdrawnUserDisplayIntegrationTest`, `PartyExitIntegrationTest`)는 각각 탈퇴 표시와 위임 시나리오라 재신청 흐름을 넣으면 관련 없는 동작이 한 테스트에 섞임

### REQ-002 지역 후보 필터 후 자르기

- 요구사항: `RegionCatalog.search(query, limit, allowedCodes: Set<String>? = null)` 가 이름 일치와 허용 코드로 거른 뒤 정렬하고 `limit` 만큼 자름. `PlaceSearchService.search` 는 자른 뒤 거르던 `.filter` 를 없애고 `regionCodes` 를 넘김
- 수용 기준: 지역 필터 안에 이름이 맞는 지역이 `REGION_RESULT_LIMIT`(10)개 이상이면, 필터 밖에 더 앞선 후보가 10개 넘게 있어도 필터 안 후보가 10개 나옴. 필터 없는 검색은 결과와 순서가 같음
- 수용 테스트 ID: AT-004, AT-005
- 테스트:
  - AT-004 (새로) `PlaceSearchRegionFilterTest`(단위, mock `RegionRepository`): 시·도 A 아래 이름 일치 시군구 11개, 코드가 더 앞선 시·도 B 아래 이름 일치 11개 → `region=B뒤쪽 시·도` 필터 검색의 `regions` 가 그 시·도 후보 10개. 새로 만드는 이유: 지역 후보와 필터를 함께 보는 테스트가 없음(`PlaceSearchServicePathTest` 는 장소 조회 경로 선택만, `PlaceSearchDockerTest` "지역 검색" 은 필터 없는 경우만이고 10개 넘는 시드도 없음)
  - AT-005 (새로, AT-004와 같은 클래스): 필터 없이 같은 검색 → 기존 정렬 그대로 상위 10개

### REQ-003 내 파티 목록 채팅방 누락

- 요구사항: 코드 변경 없음. `result.md` 에 종결 근거(생성 같은 트랜잭션, 삭제 함께, V29 백필, 404 의도)
- 수용 기준: `PartyService.getMyParties` 와 `GetMyPartiesTest` 변경 없음
- 수용 테스트 ID: 없음(기존 `GetMyPartiesTest` 그대로)

## 확정 인터페이스

### API 시그니처·DTO

- API와 DTO 변경 없음. `requestedAt`, `appliedAt`, `joinedAt` 필드 값의 의미만 "처음 신청 시각" → "마지막 신청 시각"
- `RegionCatalog.search(query: String, limit: Int, allowedCodes: Set<String>? = null): List<RegionResponse>`

### DB 스키마

- 변경 없음(`user_party.joined_at` 은 이미 갱신 가능한 `TIMESTAMP NOT NULL`)

## 마일스톤

1. REQ-002 + AT-004, AT-005
2. REQ-001 + AT-001~AT-003
3. gate, result.md

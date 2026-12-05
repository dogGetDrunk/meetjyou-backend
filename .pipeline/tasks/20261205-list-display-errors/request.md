# 목록이 틀리게 나오는 곳 (노션 251 #304, 노션 240 #231)

사용자 요청(2026-12-05): "노션에서 내 태스크 가져와서 병렬로 만들어줘" → 노션 내 할 일 중 남은 코드 작업인 리뷰 잔여 체크리스트(노션 251 = 이슈 #304, 노션 240 = 이슈 #231)를 원인별 6개 태스크로 묶어 병렬 등록하는 안에 "6개로 등록" 선택

## 항목 (2026-12-05 재확인, 모두 남아 있음)
- 재신청 시각: `PartyService.kt:446` `requestedAt = up.joinedAt`, `joinedAt` 은 `@CreationTimestamp val`(`UserParty.kt:46-47`)이라 거절 후 재신청해도 처음 신청 시각 표시. 정렬도 `order by up.joinedAt desc`(`UserPartyRepository.kt:143, 157`). 같은 값이 `NotificationCenterService.kt:71, 109` 에도 쓰임 → `statusChangedAt` 기준 검토 (#304)
- 지역 검색: `PlaceSearchService.kt:23-24` 가 전국 상위 10개(`REGION_RESULT_LIMIT`)를 자른 뒤 `regionCodes` 로 거름 → `q=경상, region=48` 이면 경남 시군 누락 (#304)
- 내 파티 목록: `PartyService.getMyParties`(167-176)가 한 파티의 채팅방이 없으면 `ChatRoomNotFoundException` 으로 페이지 전체 실패 (#231)

## Agreed before launch
- 리뷰 잔여 16개 항목을 원인별 6개 태스크로 나눔(사용자 선택 "6개로 등록", 2026-12-05). 이 태스크는 아래 항목만 맡음, 다른 5개 태스크의 항목은 범위 밖
- 에픽 없이 독립 태스크(12/3 방식). 새 GitHub 이슈는 만들지 않고 체크리스트 이슈와 노션 작업만 연결
- 항목 상태는 2026-12-05 main(3175248)에서 재확인한 것. 착수 시 최신 base에서 한 번 더 확인
- 범위에서 뺀 항목(다른 태스크도 안 맡음): 탈퇴 정리 단일 트랜잭션 전원 롤백(실패 알림으로 빈도 확인 후 결정), 알림센터 받은 신청 읽음 범위(기획 확인 대기), 게시글 작성 중 계획서 삭제 500(이미 해결, PlanService detachPlan + 파티 행 잠금)
- `PartyService.kt` 는 "확인 후 잠금 없이 쓰는 경합" 태스크도 건드림(다른 함수). 머지 충돌 가능성만 있음
- 알림센터 받은 신청 "읽음 처리 범위"는 기획 확인 대기라 범위 밖(재신청 시각 표시만 이 태스크)

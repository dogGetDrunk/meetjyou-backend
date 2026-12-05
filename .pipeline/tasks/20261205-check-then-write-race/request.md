# 확인 후 잠금 없이 쓰는 경합 (노션 251 #304, 노션 240 #231)

사용자 요청(2026-12-05): "노션에서 내 태스크 가져와서 병렬로 만들어줘" → 노션 내 할 일 중 남은 코드 작업인 리뷰 잔여 체크리스트(노션 251 = 이슈 #304, 노션 240 = 이슈 #231)를 원인별 6개 태스크로 묶어 병렬 등록하는 안에 "6개로 등록" 선택

## 항목 (2026-12-05 재확인, 모두 남아 있음)
- 파티 완료와 삭제 동시 요청: `PostService.deletePost`(`PostService.kt:243-246`)와 `PartyService.deleteParty`(`PartyService.kt:559-566`)가 잠금 없는 `findByUuid` 뒤 `requireNotCompleted()` → 완료와 겹치면 완료된 파티 삭제(읽기 전용 규칙 위반) 또는 StaleStateException 500. 다른 쓰기 경로(`updatePost`, `updatePostStatus`)는 `lockPartyOfPost`, 파티 쪽은 `lockByUuid` 사용. 잠금 순서 파티 → 게시글 유지 (#304)
- 앱 버전 설정: `AppVersionService` 에 `@Transactional` 없음, `updateVersion` 과 `setForceUpdate` 동시 호출 시 한쪽 변경 유실 (#304)
- 게시글 조회수: `PostViewService.incrementIfEligible`(`PostViewService.kt:22-29`) 확인 후 upsert라 같은 사람 동시 조회 시 +2. 조회 기록 정리는 10분마다 1000행 상한(`PostViewLogRepository.kt:22-25`) (#231)

## Agreed before launch
- 리뷰 잔여 16개 항목을 원인별 6개 태스크로 나눔(사용자 선택 "6개로 등록", 2026-12-05). 이 태스크는 아래 항목만 맡음, 다른 5개 태스크의 항목은 범위 밖
- 에픽 없이 독립 태스크(12/3 방식). 새 GitHub 이슈는 만들지 않고 체크리스트 이슈와 노션 작업만 연결
- 항목 상태는 2026-12-05 main(3175248)에서 재확인한 것. 착수 시 최신 base에서 한 번 더 확인
- 범위에서 뺀 항목(다른 태스크도 안 맡음): 탈퇴 정리 단일 트랜잭션 전원 롤백(실패 알림으로 빈도 확인 후 결정), 알림센터 받은 신청 읽음 범위(기획 확인 대기), 게시글 작성 중 계획서 삭제 500(이미 해결, PlanService detachPlan + 파티 행 잠금)
- 프로젝트 규칙: 드문 경합은 사후 처리(409 `CONCURRENT_REQUEST_CONFLICT`), 데이터가 조용히 틀어지는 경합(lost update 등)은 따로 판단 (CLAUDE.md Concurrency bugs)
- `PartyService.kt` 는 "목록이 틀리게 나오는 곳" 태스크도 건드림(다른 함수). 머지 충돌 가능성만 있음

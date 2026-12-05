# 작은 정리: 알림 설정 조회, 부하 테스트 계정, 관광공사 타임아웃 테스트 (노션 251, #304)

사용자 요청(2026-12-05): "노션에서 내 태스크 가져와서 병렬로 만들어줘" → 노션 내 할 일 중 남은 코드 작업인 리뷰 잔여 체크리스트(노션 251 = 이슈 #304, 노션 240 = 이슈 #231)를 원인별 6개 태스크로 묶어 병렬 등록하는 안에 "6개로 등록" 선택

## 항목 (2026-12-05 재확인)
- 알림 설정 반복 조회: `NotificationPreferenceService.kt:51-58` 가 카테고리마다 `findByUserAndNotificationType`(반복문 안 조회, N+1 규칙 위반). 동시 토글 409 매핑은 이미 됨(`UniqueConstraintConflicts.kt:25`), 반복 조회만 남음. `getSettings`(26)는 이미 한 번에 조회
- 부하 테스트 계정: `LoadTestTokenService.kt:37` 이 `findByEmail` 사용(user 규칙 위반)하고 선호도 없는 합성 유저 생성 → 관리자 회원 목록 `getAllUsersProfile`(`UserService.kt:138-146`)의 `UserPreferenceData.from` 이 PreferenceNotFoundException → 목록 404 (load-test 켠 환경 한정)
- 관광공사 타임아웃 테스트: `TourApiConfig.kt:16-17` 의 connect/read timeout을 검증하는 테스트 없음. 선례 `FirebaseConfigTimeoutTest`, `KakaoRestClientTimeoutTest`

## Agreed before launch
- 리뷰 잔여 16개 항목을 원인별 6개 태스크로 나눔(사용자 선택 "6개로 등록", 2026-12-05). 이 태스크는 아래 항목만 맡음, 다른 5개 태스크의 항목은 범위 밖
- 에픽 없이 독립 태스크(12/3 방식). 새 GitHub 이슈는 만들지 않고 체크리스트 이슈와 노션 작업만 연결
- 항목 상태는 2026-12-05 main(3175248)에서 재확인한 것. 착수 시 최신 base에서 한 번 더 확인
- 범위에서 뺀 항목(다른 태스크도 안 맡음): 탈퇴 정리 단일 트랜잭션 전원 롤백(실패 알림으로 빈도 확인 후 결정), 알림센터 받은 신청 읽음 범위(기획 확인 대기), 게시글 작성 중 계획서 삭제 500(이미 해결, PlanService detachPlan + 파티 행 잠금)
- 세 항목은 서로 무관한 작은 정리라 한 태스크로 묶음(승인과 PR 비용 절감)

# 잘못된 요청이 500으로 나가는 곳 (노션 251, #304)

사용자 요청(2026-12-05): "노션에서 내 태스크 가져와서 병렬로 만들어줘" → 노션 내 할 일 중 남은 코드 작업인 리뷰 잔여 체크리스트(노션 251 = 이슈 #304, 노션 240 = 이슈 #231)를 원인별 6개 태스크로 묶어 병렬 등록하는 안에 "6개로 등록" 선택

## 항목 (2026-12-05 재확인, 모두 남아 있음)
- 작성자별 게시글 목록: `PostController.kt:111-116` 이 `authorUuid: String` 을 `UUID.fromString` 으로 변환, 형식이 틀리면 IllegalArgumentException → `GlobalExceptionHandler` 일반 핸들러 500 + Discord. `UUID` 타입 파라미터면 400
- 애플 로그인: `AppleJwtDecoder.kt:52-57` 가 alg 확인 없이 `RSASSAVerifier` 로 검증, 공개 kid + HS256 위조 토큰 → JOSEException 미처리 500(인증 없이 IP당 분당 5회 유발 가능)
- 구글 로그인: `GoogleVerifier.kt:38-42` 가 IOException만 잡아 503 `SOCIAL_PROVIDER_UNAVAILABLE`. `.` 없는 토큰은 IllegalArgumentException 500, JSON 아닌 헤더는 IOException 503. 둘 다 401이어야 하고 인증서 조회 실패(진짜 장애)와는 구분

## Agreed before launch
- 리뷰 잔여 16개 항목을 원인별 6개 태스크로 나눔(사용자 선택 "6개로 등록", 2026-12-05). 이 태스크는 아래 항목만 맡음, 다른 5개 태스크의 항목은 범위 밖
- 에픽 없이 독립 태스크(12/3 방식). 새 GitHub 이슈는 만들지 않고 체크리스트 이슈와 노션 작업만 연결
- 항목 상태는 2026-12-05 main(3175248)에서 재확인한 것. 착수 시 최신 base에서 한 번 더 확인
- 범위에서 뺀 항목(다른 태스크도 안 맡음): 탈퇴 정리 단일 트랜잭션 전원 롤백(실패 알림으로 빈도 확인 후 결정), 알림센터 받은 신청 읽음 범위(기획 확인 대기), 게시글 작성 중 계획서 삭제 500(이미 해결, PlanService detachPlan + 파티 행 잠금)
- 공통 원인 후보: 외부 입력 파싱 실패가 도메인 예외로 바뀌지 않고 일반 핸들러로 떨어짐. 항목별 땜질보다 같은 종류 전부 찾기

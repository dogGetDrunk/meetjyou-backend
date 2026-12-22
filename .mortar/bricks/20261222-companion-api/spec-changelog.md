# Spec changelog

- r0: 첫 작성 (2026-12-22)
- r1 (비평 1라운드 반영, 2026-12-22)
  - C-r1-01: 삭제의 호스트 확인을 잠근 멤버십 행에서 하도록 단계 순서 변경, 잠금 순서 문장을 나가기 API의 실제 코드 기준으로 고침, 규칙 갱신에 순서 추가
  - C-r1-02: 신청 응답의 형제 메서드 `requestJoinCompanion` 명시, 동작 경로 응답을 204로 명시, 새 경로 응답 JSON의 파티 키 부재 확인 추가
  - C-r1-03 기각-오판에 따라 한 번 생성에 알림 없음을 명시
  - C-r1-04: 새 목록 테스트에 모집 상태 변경 확인 추가
  - C-r1-05: 앞 브릭 잠긴 수용 테스트 이의 시점(테스터 실행 직후, 코드 전) 명시
  - C-r1-06: dockerTest 확인 방법(로컬 실행 또는 CI 필수 검사) 명시
  - C-r1-08: `POST /posts`, `PUT /posts` 의 API 문서 갱신과 새 오류 목록 추가
- r2 (수용 테스트 1라운드 질문 반영, 2026-12-22)
  - acceptance-tests-r1 Q1: `PUT /posts/{postUuid}` 본문의 최상위에 동행 칸이 있으면 400(사람 결정), 확정 인터페이스와 API 문서 오류 목록에 추가

- r3 (구현 중, 2026-12-22)
  - 구현자 테스트 계획 축소: 잠긴 수용 테스트가 이미 HTTP와 MySQL에서 증명하는 기준은 그 테스트를 그대로 쓰고, 새 테스트는 빈틈 두 가지(옛 모양 생성 본문의 멱등 해시 유지, 새 목록의 SQL 문 수)만 추가. 요구사항과 확정 인터페이스 변경 없음
  - 구현 위치: 계획의 `CompanionCreator` 와 `CompanionInfoApplier` 를 별도 클래스로 두지 않고 `CompanionInfoService.createCompanion` 과 `applyInfo` 로 둠. 같은 의존성을 쓰는 클래스 둘을 더 만들 이유가 없음

- r4 (검증 1라운드 반영, 2026-12-22)
  - REQ-004: `COMPANION_HAS_MEMBERS` 의 문구를 영어로 바꿈(사람 승인, V-r1-02)

- r5 (PR CI 실패 반영, 2026-12-22)
  - REQ-004: 삭제가 모집글 행을 모집글 uuid가 아니라 옛 파티 uuid 인덱스로 잠금. 승인과 다른 인덱스로 잠가 CI의 MySQL 테스트에서 AC15가 실패(삭제가 앞선 순서에서 승인이 403이나 404가 아닌 응답)
  - 확인: 사람이 Docker로 실행한 `CompanionRouteRaceAcceptanceDockerTest` 10개와 `PostUpdatePartyCompleteDeadlockDockerTest` 3개 통과(18:29 KST). 같은 테스트가 수정 전 CI에서는 3개 실패

# 결과

> `mortar lang` 이 출력하는 언어로 작성. 개조식.

## 결과 요약

- 앱이 모집글 uuid 하나로 동행의 모든 동작을 부를 수 있는 새 API 완성. 옛 `/parties` 경로는 그대로 동작
- 모집글과 동행을 요청 한 번으로 만들고, 모집글 삭제는 숨기기가 아니라 동행 전체 삭제로 바뀜
- DB migration 없음

## 변경 내용

- **새 경로 `/posts/{postUuid}/...`**: 신청, 취소, 승인, 거절, 멤버, 강퇴, 나가기, 완료, 계획서, 마커, 공지. 모집글 uuid를 옛 파티 uuid로 바꾼 뒤 옛 경로와 같은 서비스 메서드를 부르므로 권한, 상태 검사, 잠금, 알림이 한 벌(`CompanionController`, `CompanionRouteResolver`). 없는 모집글, 숨은 초안, 옛 파티 uuid는 404
- **한 번에 만들기**: `POST /posts` 의 `companion` 객체(정원, 일정, 여행지, 계획서). `partyUuid` 와 정확히 하나만. 옛 두 단계 생성 유지
- **수정**: `PUT /posts/{uuid}` 의 `companion` 객체로 통째 교체. 안 보내면 글만 바뀜. 동행 칸을 객체 바깥에 보내면 400
- **삭제**: `DELETE /posts/{uuid}` 는 현재 호스트, 완료 전, 다른 멤버 없음을 확인한 뒤 멤버십, 신청, 계획서 사본, 채팅방과 메시지까지 삭제. 다른 멤버가 있으면 409 `COMPANION_HAS_MEMBERS`. 대기 신청자에게 `PARTY_DELETED`, 호스트의 채팅 접속은 새 사유 `COMPANION_DELETED` 로 종료. 옛 앱의 모집글 삭제도 같은 경로라 함께 바뀜(사람 결정 "감수")
- **목록**: `GET /users/me/companions`, 관리자용 `/admin/companions`, `/admin/users/{uuid}/companions`, `/admin/plans/{uuid}/companions`. 숨은 초안 제외
- **채팅과 푸시**: 채팅방 응답, 방 이벤트, 푸시 데이터에 `postUuid` 추가(`partyUuid` 유지). 푸시 문구는 '파티' → '동행', '파티장' → '호스트'
- 규칙 문서 3개(`party.md`, `post-plan.md`, `chat.md`)에 새 삭제 의미, 잠금 순서, 새 경로 반영(잠긴 파일이라 사람이 적용)

## 머지 전 사람이 읽을 권한 확인 코드

- `companion/CompanionExitService.kt` 의 `deleteCompanion`, `requireLoneHost`: 삭제할 수 있는 사람과 상태
- `companion/CompanionController.kt`, `companion/CompanionRouteResolver.kt`: 새 경로가 부르는 서비스 메서드, 숨은 초안의 404
- `companion/CompanionAdminController.kt`: 관리자 목록 3개의 권한 표시

## 비평 결정

- 8건 중 수용 6건, 오판으로 기각 2건(`decisions.md`)

## 구현 후 검증

- 1라운드: 규칙 문서 미적용(V-r1-01) 수용해 적용. 오류 문구가 계획의 한국어와 다르게 영어인 것(V-r1-02)은 영어 유지(기각-감수, 사람 승인 "ㅇㅇ")
- 2라운드: 1라운드 지적 종결, 새 결함 없음

## gate 근거

- 최종: `20261222T091000Z-b2f7fe10`, 2026-12-22 18:10 KST, 178초, 커밋 `a53eb0d`, exit 0. H2 테스트 1,674개 통과, 실패 0, 건너뜀 0
- 구현 전 빨간불: 1,656개 중 229개 실패, 전부 이 브릭의 새 수용 테스트. 기존 테스트 실패 0

- MySQL 테스트(`dockerTest`)는 로컬에서 실행 못 함(이 세션의 샌드박스가 Docker 소켓을 막음), 컴파일만 확인. PR의 필수 CI에서 실행

## 미션 기준 결과

미션 `20261222-dongheng` v3

- G4: 맡은 부분 전부. 결과 `확인 대기`. 대응표 행마다 새 경로를 옛 경로와 비교하는 수용 테스트가 통과. 동시 요청의 잠금 순서(완료와 신청)는 MySQL 테스트라 CI 결과로 확인
- G5: 맡은 부분 전부. 결과 `확인 대기`. 관문, 전체 삭제, 알림, 이미지 정리는 수용 테스트 통과. 삭제와 승인이 겹치는 경우는 MySQL 테스트라 CI 결과로 확인
- G6: 새 경로 부분. 결과 `확인됨`. 새 쓰기 경로가 모두 분류되어 완료된 동행에 409, 채팅 보내기는 오류 큐의 `CHATROOM_ACCESS_DENIED`
- G7: 맡은 부분 전부. 결과 `확인됨`. 새 응답에 파티 이름과 이미지 없음, 채팅방 응답에 `postUuid`, 문구 변경을 수용 테스트로 확인

## 핵심 결정과 기각한 대안

- 새 경로는 서비스 로직을 새로 쓰지 않고 uuid만 바꿔 옛 메서드를 부름. 기각: 서비스를 모집글 uuid 기준으로 전부 바꾸기(옛 경로와 새 경로가 함께 사는 동안 변경 범위만 커짐, 옛 경로를 지우는 브릭에서 함)
- 사람 결정: 수정 요청의 동행 정보는 `companion` 객체로 묶고, 바깥에 놓인 칸은 400("ㅇㅇ")
- 에이전트 결정: 새 응답에 옛 별칭 키(`requestedAt`, 멤버의 `joinedAt`)를 넣지 않음
- 에이전트 결정: 생성과 수정 모두 중첩 객체 `companion`. 일부만 든 본문이 구조적으로 400이 됨
- 에이전트 결정: 새 목록은 옛 목록의 정렬 이름을 그대로 받음(`LegacyPartySort`)
- 에이전트 결정: 관리자 목록은 기존 관례대로 `/admin/...`
- 에이전트 결정: 한 번에 만들기의 멱등 범위는 기존 `CREATE_POST`
- 에이전트 결정: 바깥 칸 거절은 값이 null이어도 적용하고 수정 요청에만 둠
- 에이전트 결정: 구현자 테스트는 수용 테스트가 증명하지 않는 두 가지만 새로 작성
- 에이전트 결정: `companion` 칸은 없을 때 멱등 해시에서 뺌. 배포를 사이에 둔 옛 앱 재시도가 409가 되지 않음
- 에이전트 결정: 생성과 정보 적용의 공용 로직은 새 클래스 없이 `CompanionInfoService` 에 둠

## 테스트 수

- 구현자 테스트: 추가 4개(목록의 SQL 문 수 3, 옛 본문의 멱등 해시 1), 합침 2개, 제거 1개
  - 합침: `PostHostAuthorizationTest` 의 삭제 403과 삭제 409. 같은 확인이 잠긴 `CompanionDeleteAcceptanceTest` 에 있음
  - 제거: 같은 파일의 "삭제하면 숨긴다". 승인된 범위가 없앤 동작
- 바뀐 기존 테스트 파일 20개(수용 테스트 제외, `git diff` 기준). 건너뛴 테스트 0개
  - 확인하는 동작이 바뀜: `CompanionExitIntegrationTest`(새 호스트의 삭제는 남은 멤버가 나간 뒤에만 성공, 푸시 문구), `CompletionAutoRejectIntegrationTest`(푸시 문구), `PostHostAuthorizationTest`(위 3개)
  - 확인이 늘어남: `CompletedPartyWriteIntegrationTest`(새 경로 분류), `ErrorCodeStatusTest`, `ChatRoomEventBroadcasterTest`(두 uuid), `ChatReadServiceQueryOptimizationTest`(새 조회도 안 부름), `IdempotencyKeyServiceTest`
  - 준비 방법만 바뀜(숨기기 메서드가 없어져 처음부터 숨은 초안으로 시작): `UpdatePartyPlanSyncTest`, `ImageParConnectionIntegrationTest`
  - 호출 모양만 바뀜(생성자, 인자, 응답 칸 추가): `ReadCursorMonotonicDockerTest`, `PostUpdatePartyCompleteDeadlockDockerTest`(삭제를 새 메서드로 부름), `ChatBroadcastAfterCommitIntegrationTest`, `ChatUnreadAggregationTest`, `ChatRoomEntryTest`, `ChatStompInterceptorConnectTest`, `ChatBroadcastListenerTest`, `NonConflictIntegrityControllerTest`, `PostControllerBadInputTest`, `CompanionExitEventsTest`
- 잠긴 수용 테스트(이 브릭): H2 287개, MySQL 1개 파일(`CompanionRouteRaceAcceptanceDockerTest`, 같은 키 동시 생성, 완료와 신청, 삭제와 승인)
- 구현 시작 뒤 바뀐 수용 테스트: 없음
- 구현 전에 테스터가 고친 이전 브릭의 수용 테스트: `HiddenPostAcceptanceTest` 에서 "삭제 = 숨기기"를 확인하던 경우를 뺌(이 브릭의 목표와 반대). 숨은 초안의 신청 목록 확인은 초안과 공개 뒤로 바꿔 유지

## 남은 후속 작업

- **배포 전 확인**: 2026-12-02 이전 iOS 앱 빌드는 모집글 수정에 정원, 일정, 여행지 칸을 바깥에 보냈음. 그 빌드가 아직 쓰이면 수정이 400. 지금 iOS 코드는 보내지 않음, Android는 확인 못 함
- 옛 앱은 채팅 종료 사유 `COMPANION_DELETED` 를 모름(iOS 이슈로 전달)
- 서비스 안의 조회 기준을 모집글 uuid로 바꾸는 일과 `LegacyPartySort` 정리는 옛 `/parties` 경로를 지울 때
- `PostRowLock.lockVisibleByUuid` 의 주석이 아직 "그 사이 숨겨지면 null"이라고 말함. 동작에 영향 없음(검증 2라운드 의견)
- 게이트 경고: 수용 테스트 폴더 밖 기존 테스트 20개 파일이 바뀜. 파일별 이유는 위 "테스트 수"

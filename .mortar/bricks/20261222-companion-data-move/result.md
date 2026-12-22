# 결과

> 브릭 PR 전에 브릭 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 동행의 뿌리를 파티에서 모집글로 옮김. 일정, 정원, 여행지, 인원 수, 진행 상태가 모집글 행에 있고, 멤버십, 신청, 계획서 사본(공지 포함), 채팅방이 모집글을 가리킴. 파티 엔티티, 저장소, 테이블은 없음
- 옛 `/parties` API는 경로, 메서드, 요청과 응답 키, 상태 코드를 그대로 유지. 앱이 옮겨 갈 때까지 남기는 껍데기(사람 결정)
- 옛 파티 데이터는 옮기지 않고 지움. 계정, 개인 계획서와 그 마커는 그대로(사람 결정)
- 운영에는 아직 반영하지 않음. 이 PR은 `integration/dongheng` 으로 가고, 배포는 미션의 브릭이 모두 끝난 뒤 한 번에 함

## 변경 내용

- DB: `V62__companion_on_post.sql`. 모집글에 옛 파티 uuid, 숨김 여부, 일정, 정원, 여행지, 인원 수, 진행 상태 칸을 더하고 `companion_member`, `companion_application`, `companion_plan`, `companion_plan_marker` 와 채팅 테이블 셋을 새로 만듦. 옛 테이블 다섯과 `post.party_id`, `post.plan_id` 를 지움
- 숨은 모집글: `POST /parties` 가 숨은 모집글을 만들고, `POST /posts` 가 같은 행을 공개하고, `DELETE /posts/{uuid}` 가 다시 숨김(새 uuid, 본문 비움). 두 단계 생성을 쓰는 옛 앱이 그대로 동작하는 이유
- 잠금: 모집글 행 하나가 동행의 잠금 뿌리. 순서는 모집글 → 신청 → 멤버십. 파티 행과 모집글 행을 둘 다 잠그던 단계가 사라짐
- 패키지: `party`, `userparty`, `partyapplication` 을 `companion` 으로 합침
- 이미지: 파티 이미지의 주인이 없어져 옛 파티 이미지 경로는 모집글 이미지를 읽고 쓰고 지움. 남은 옛 파티 이미지는 매일 도는 정리 작업이 모두 지움
- 부하 테스트 데이터 도구, 운영 문서, 규칙 문서(`party.md`, `post-plan.md`, `chat.md`, `place.md`, `user.md`)와 루트 `CLAUDE.md` 를 새 구조에 맞춤
- 테스트 수(base와 비교): 추가 74(잠긴 수용 테스트 70 포함), 고침 300, 합침 1, 삭제 16. 고침은 이름이나 본문이 달라진 테스트를 모두 센 값이고, 대부분 데이터 준비 코드와 이름만 바뀜
- 잠긴 수용 테스트: 70개
- 구현 시작 뒤 바뀐 수용 테스트
  - 3라운드 `LegacyTwoStepCreateAcceptanceTest`: 없는 파티의 멤버 조회를 404로 기대하던 한 줄을 뺌. 지금 동작이 403이고 사람이 403 유지를 결정
  - 4라운드 `CompanionMigrationAcceptanceDockerTest`: 연쇄 삭제 금지 확인을 확정 스키마대로 동행 테이블과 채팅방으로 한정, 계획서 장소 CHECK 확인이 모집글당 계획서 하나인 유일 키에 먼저 걸리던 준비 데이터를 고침. 둘 다 테스트 결함 판정

### 의도한 응답 차이 넷과 기대값이 바뀐 기존 테스트

- 파티 이름 자리 = 모집글 제목: `CompanionExitIntegrationTest`(삭제 알림 문구), `PostHostAuthorizationTest`, `UpdatePartyNameTest`, `UpdatePartyNameIntegrationTest`
- 모집 상태 = 모집글 상태: `PostPartySyncIntegrationTest`, `UpdatePostStatusServiceTest`, `PostLockFreshReadDockerTest`, `PostUpdatePartyCompleteDeadlockDockerTest`. 확인하던 값의 위치만 파티에서 모집글로 바뀜
- 생성과 수정 시각 = 모집글의 시각: 기존 테스트의 기대값 변화 없음, 수용 테스트가 확인
- 파티 이미지 = 모집글 이미지: `ImageParConnectionIntegrationTest`, `DeletedImageCleanupIntegrationTest`, `OrphanImageSweepSchedulerTest`, `PartyImageAndPlanTest`, `CompanionImageServiceTest`

### HTTP 응답이 아니라 저장 방식 때문에 확인 방법이 바뀐 테스트

- 저장과 삭제 호출 횟수 대신 숨김 여부와 제목을 확인: `CreatePostIdempotencyTest`, `CreatePostOnPartyTest`, `PostHostAuthorizationTest`. 모집글을 새로 넣고 지우는 대신 같은 행을 공개하고 숨기기 때문
- 지워진 칸 대신 다른 칸으로 갱신 유실 확인: `PartyPostLostUpdateIntegrationTest`(이미지 상태 → 여행지)
- 새 테이블과 제약 이름: `CompanionPlanSchemaDockerTest`, `PartyNoticeColumnDockerTest`, `TourContentRefSchemaDockerTest`, `UniqueConstraintConflictsDockerTest`, `PostPerPartyUniqueIntegrationTest`, `UpdatePartyPlanSyncTest`, `PartyQueryOptimizationTest`
- `PostListRowsExaminedDockerTest`: 페이지 쿼리 상한 60은 그대로, 전체 개수 쿼리는 글 수 이하로 따로 확인

### 삭제한 테스트 16개

- 파티 이미지 저장소와 이미지 상태: `PartyImgServiceTest` 4개, `PartyImageAndPlanTest` 4개, `ImageParConnectionIntegrationTest` 의 파티 원본 1개, `CompanionImageServiceTest` 의 이미지 상태 1개. 파티 이미지의 주인과 상태 칸이 없어짐
- 파티당 모집글 하나를 지키던 유일 키 `uk_post_party`: `UniqueConstraintConflictsTest`, `UniqueConstraintConflictsDockerTest` 각 1개, `TourContentRefSchemaDockerTest` 3개. 둘이 같은 행이라 유일 키가 필요 없고, 공개 경합은 `PostPerPartyUniqueIntegrationTest` 와 수용 테스트가 확인
- `UpdatePostStatusServiceTest` 의 "게시글보다 파티 행을 먼저 잠금" 1개. 잠글 행이 하나뿐임
- 합침 1개: `CompanionImageServiceTest` 의 모집글 이미지 주소 발급은 트랜잭션 순서 확인 테스트에 들어감

## 비평 결정

- 1라운드 9건 모두 수용. 자세한 내용은 `decisions.md` 와 `spec-changelog.md`

## 구현 후 검증

- 1라운드(513546fc8450fa1b65a2b4a067a478ca38c11fcf): 2건, 모두 수용. 동작 결함 없음. 동행을 통째로 지우는 코드의 설명이 옛 순서였고, 동행 규칙 문서가 엉뚱한 테스트를 가리킴. 같은 종류의 틀린 주석을 파일 6개에서 더 찾아 함께 고침
- 2라운드(427fd34eca67e1a2892efb57d5721f0b80c22d20): 2건 모두 닫힘. `No defects found.`
- 실행 실패와 재시도 없음

## gate 근거

- 최종 게이트 `20261222T064105Z-4a3790c6`: 2026-12-22 15:41 KST, 176.2초, 커밋 8eefff2cab4a0ead3794137d86f8f05d8e37ef12, exit 0. 단위와 통합 테스트 1373개 실패 0, `./gradlew test build`(detekt, 컨벤션 테스트 포함) 통과. 재사용한 통과가 아니라 실제 실행
- 구현 전 빨간불 `20261222T032826Z-350d19e8`: 수용 테스트가 실패하는 것을 코드 작성 전에 확인
- MySQL 8.0.46(시험용 로컬 서버)에서 `dockerTest` 265개: 전체 실행에서 262개 통과, 남은 3개 중 2개는 수용 테스트를 고친 뒤 통과. 1개(`LoadtestSeedDockerTest`)는 Docker가 필요해 CI에서 확인. 이 실행 뒤에 바뀐 코드는 주석뿐

## 미션 기준 결과

미션 `20261222-dongheng` v3

- G1: 맡은 부분 전부. 결과 `확인 대기`. 옛 데이터가 있는 DB, 빈 DB, 외래 키 이름이 다르거나 없는 DB에서 migration이 끝까지 돌고 계정, 개인 계획서와 마커가 그대로임을 MySQL에서 확인(`CompanionMigrationAcceptanceDockerTest`). 운영 DB는 마지막 배포 때 확인
- G2: 맡은 부분 전부. 결과 `확인 대기`. 새 테이블 이름, 파티 엔티티와 저장소 부재, 규칙 파일 경로는 확인(`CompanionPackageAcceptanceTest`, `RulePathsAcceptanceTest`, migration 테스트). 운영 DB의 옛 테이블 삭제는 마지막 배포 때 확인
- G3: 맡은 부분 전부. 결과 `확인됨`. 옛 경로의 수용 테스트와 기존 API 테스트가 통과. 지운 파티의 멤버 목록만 404가 아니라 지금처럼 403(사람 결정: 민석, "3번은 추천대로")
- G6: 옛 경로에서의 유지와 완료 상태를 모집글에 두는 부분. 결과 `확인됨`. 수용 테스트와 `CompletedPartyWriteIntegrationTest` 통과. 새 경로는 `20261222-companion-api` 몫

## 핵심 결정과 기각한 대안

- 숨은 모집글로 두 단계 생성을 유지. 기각: 파티 행을 따로 남김(뿌리가 둘로 남아 이관의 목적과 어긋남)
- 옛 데이터 삭제. 기각: 복사 후 옛 테이블 유지(운영 데이터가 시험용뿐이고 두 구조를 함께 유지할 이유가 없음). 배포 뒤 이른 롤백이 데이터를 잃는 위험은 사람이 감수
- 채팅 테이블은 고치지 않고 지운 뒤 새로 만듦. 운영의 외래 키 이름에 기대지 않기 위함
- 모집글 숨김에 새 uuid 부여. 지운 글의 옛 주소가 다시 공개된 글로 이어지지 않음

### 에이전트 결정

- 모집글을 숨길 때 본문을 비움. 사용자가 지운 글이고 다시 읽는 곳이 없음. 제목은 옛 파티 이름 자리에 쓰여 남김
- 옛 정렬 `recruitmentStatus` 는 방향을 뒤집어 모집글 상태로 번역. 상태 이름의 글자 순서가 옛 값과 반대라 그대로 두면 순서가 바뀜
- 옛 이름을 유지하는 것은 컨트롤러, DTO, 오류 코드, 알림 유형, 서비스 메서드 이름까지. 메서드는 여전히 옛 파티 uuid를 받고 새 경로는 companion-api가 더함
- 운영의 외래 키 이름에 기대지 않으려고 채팅 테이블은 지우고 새로 만듦. 행은 어차피 모두 지워짐
- acceptance-tests-r1 Q1 지금처럼 둠. 모집글 이미지 내려받기 주소는 DB를 읽지 않고 어떤 uuid에나 주소를 주며, 이 브릭은 API를 바꾸지 않음. 지운 글의 이미지는 정리 이벤트가 지움
- acceptance-tests-r1 Q2 지금과 같은 404 `PARTY_JOIN_REQUEST_NOT_FOUND`. 탈퇴가 먼저 끝나면 대기 신청이 지워져 승인할 신청이 없음(기존 `WithdrawalApproveRaceDockerTest` 의 결과)
- acceptance-tests-r1 Q3 보이는 모집글로 씀. 지금 도구도 파티마다 모집글을 만들고, 부하 테스트가 모집글 목록을 읽음
- 모집글 목록의 읽은 행 수 테스트(`PostListRowsExaminedDockerTest`)는 페이지 쿼리 상한 60을 그대로 두고, 전체 개수 쿼리는 "글 수 이하"라는 상한을 따로 둠. 숨은 글을 빼는 조건이 생겨 MySQL이 개수 쿼리가 읽은 인덱스 행을 보고하기 때문(조건 없는 COUNT는 0으로 보고). 실측(글 315개): 페이지 쿼리는 `idx_post_hidden_created_at` 으로 10행, 개수 쿼리는 315행 0.06ms로 옛 형태 0.05ms와 비슷
- `UserUniqueRaceDockerTest` 와 `RefreshTokenRotationConcurrencyDockerTest` 의 설정 클래스에서 `@SpringBootConfiguration` 을 떼고 `@ContextConfiguration` 으로 직접 가리킴. 앱 전체를 띄우는 dockerTest가 이 설정을 스캔해 가짜 탈퇴 부품이 든 `userService` 를 쓰고 있었고, 그래서 승인과 탈퇴 경합 수용 테스트가 진짜 탈퇴를 실행하지 못함

## 남은 후속 작업

- 사람: 마지막 운영 배포 직전에 파티, 모집글, 신청, 멤버십 행 수를 다시 조회. 2026-12-22 조회에서는 시험 데이터뿐이었고, 그 뒤 생긴 데이터도 migration이 지움
- 사람: 배포 뒤 운영 DB에서 새 테이블과 옛 테이블 삭제 확인(G1, G2의 남은 부분)
- 앱이 새 API로 옮겨 가면 옛 `/parties` 껍데기와 `post.legacy_party_uuid` 삭제
- 모집글을 숨긴 뒤 예전 생성 요청을 같은 멱등 키로 다시 보내면 404. 키가 숨기기 전 uuid를 가리키기 때문. 정해진 결정이 없는 경우(검증 1라운드 후속)
- 계획과 다른 배치 둘(검증 1라운드 후속, 동작 차이 없음): 합치기로 했던 `PartyLockFreshReadDockerTest` 와 `PostLockFreshReadDockerTest` 가 따로 남음, `Post.hidden(...)` 팩토리 대신 생성자의 기본값을 씀
- 공개 저장소의 브릭 문서에 시험 계정 닉네임 둘과 운영 행 수가 적혀 있음. 지울지는 사람 판단
- 성공 기준 표의 AC5와 AC23, AC6과 AC24는 같은 내용을 확인 방법별로 나눈 것(엔진이 섞인 확인 방법을 받지 않음)

### 게이트 경고 원문

- warning: acceptance tests changed after the implementation started (acceptance-tests-r3.md, disputes X-4): src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyTwoStepCreateAcceptanceTest.kt
- warning: acceptance tests changed after the implementation started (acceptance-tests-r4.md, disputes X-5, X-6): src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/companion/CompanionMigrationAcceptanceDockerTest.kt
- warning: existing tests changed outside the acceptance folder: `src/dockerTest/java/com/dogGetDrunk/meetjyou/chat/ChatMessageOrderDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/chat/ChatPushOutboxDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/chat/ReadCursorMonotonicDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/common/UniqueConstraintConflictsDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/loadtestdata/LoadtestCleanupDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/loadtestdata/LoadtestSchemaGuardDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/loadtestdata/LoadtestSeedDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/CompletionJoinRaceDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/JoinRequestRaceDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PartyAggregateDeadlockDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PartyApplicationLockFreshReadDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PartyLockFreshReadDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PartyNoticeColumnDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PartyPlanSchemaDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PostLockFreshReadDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/PostUpdatePartyCompleteDeadlockDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/WithdrawalApproveRaceDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/party/WithdrawalPartyExitFreshReadDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/partyapplication/PartyApplicationMigrationDockerTest.kt` (deleted), `src/dockerTest/java/com/dogGetDrunk/meetjyou/place/RegionSchemaDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/place/TourContentRefSchemaDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/plan/MarkerReplaceLockDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/post/PostListRowsExaminedDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/user/RefreshTokenRotationConcurrencyDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/user/SocialAccountConcurrencyDockerTest.kt` (modified), `src/dockerTest/java/com/dogGetDrunk/meetjyou/user/UserUniqueRaceDockerTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/auth/AuthSecurityReproIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatConnectEntryIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatParticipantEntryIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatPushRecipientIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatReadServiceQueryOptimizationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompFrameGuardIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompQueryCountIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatUnreadAggregationIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatUnreadAggregationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorConnectTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorFrameGuardTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/message/ChatMessageResponseTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/chat/support/ChatTestDataHelper.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/cloud/oracle/ImageParConnectionIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/cloud/oracle/OracleObjectStorageServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/exception/GlobalExceptionHandlerTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/exception/UniqueConstraintConflictsTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/idempotency/ConflictRecoveryServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/idempotency/IdempotencyKeyLengthIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/idempotency/IdempotencyKeyLengthServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/idempotency/IdempotencyKeyServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/common/serialization/AssertTrueValidatorJsonIgnoreTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/convention/LineReferenceConventionTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/convention/UnusedRepositoryMethodRemovalTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/image/cleanup/DeletedImageCleanupIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/image/cleanup/OrphanImageSweepSchedulerTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/image/cloud/oracle/service/PartyImgServiceTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/notice/NoticeServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notification/TermsReconsentFailureIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notificationcenter/NotificationCenterServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/notificationcenter/support/NotificationCenterFixtures.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/party/ApproveJoinRequestTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/BanMemberTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CancelJoinRequestTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CompletePartyAutoRejectTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CompletedPartyWriteIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CompletionAutoRejectIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyIdempotencyTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyRequestValidationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/GetMyPartiesTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/GetPartyMembersTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/GetPartyNoticeTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/GetPendingJoinRequestsTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/HostSuccessionTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyControllerTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyExitEventsTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyExitIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyExitServiceTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyImageAndPlanTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyImageDownloadServiceTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyNoticeIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyOwnedPlanIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyPlanOwnershipTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyPlanViewTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyPostLostUpdateIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PartyQueryOptimizationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/PlanCopyTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/ReapplicationTimeIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/RejectJoinRequestTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/RequestJoinPartyTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/UpdatePartyInfoTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/UpdatePartyNameIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/UpdatePartyNameTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/UpdatePartyPlanSyncTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/UserPartyLostUpdateIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/ViewerApplicationStatusesTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/plan/PartyPlanServiceTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/plan/support/PartyPlanTestDoubles.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/support/PartyExitProbe.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/party/support/PartyExitSeeder.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/partyapplication/ApplicationSortTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/partyapplication/PartyApplicationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/partyapplication/PostApplicationStatusTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/place/TravelDestinationApiIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/plan/CreatePlanIdempotencyTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/plan/MarkerPlaceRefIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/plan/MarkerServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/plan/PlanPartyWindowIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/plan/PlanServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/CreatePostIdempotencyTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/CreatePostOnPartyTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/GetAllPostsPlanResolutionTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/GetPostApplicationStatusTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/GetPostJoinedCountTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostAuthorSummaryIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostDetailConnectionIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostHostAuthorizationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostIdempotencyIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostPartySyncIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/PostPerPartyUniqueIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/UpdatePostCompPreferenceIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/post/UpdatePostStatusServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/terms/TermsServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/UserRequestValidationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/UserServiceTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/WithdrawalPartyExitIntegrationTest.kt` (deleted), `src/test/java/com/dogGetDrunk/meetjyou/user/WithdrawnUserActivityPurgerTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/WithdrawnUserDisplayIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/user/WithdrawnUserPurgeIntegrationTest.kt` (modified), `src/test/java/com/dogGetDrunk/meetjyou/userparty/UserPartyTest.kt` (deleted); name each in result.md and tell the human why it changed

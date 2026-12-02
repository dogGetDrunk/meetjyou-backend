# Spec

> 기준: 승인된 `intent.md` (구조 B 집합 단위, 사본은 파티 기간만, 장소 메모 제외). base `origin/main` `6800e1b`.

## 설계 요약

- 새 서비스 `party/PartyExitService.kt` 가 파티 탈퇴의 유일한 구현. 파티 탈퇴 API와 회원 탈퇴가 이것만 부름
  - `leaveParty(partyUuid)`: 현재 사용자, 파티 1개 (`@Transactional`)
  - `exitAllParties(user)`: 회원 탈퇴용, 호출자(`UserService.withdrawUser`)의 트랜잭션 안에서 실행 (`@Transactional` 전파 REQUIRED)
  - 둘 다 `PartyExitProcessor.exit(leaver, parties, joined)` 로 모임
- `PartyService.leaveParty` 는 삭제하고 `PartyController` 가 `PartyExitService` 를 부름 (PartyService 생성자는 그대로 둬서 손으로 만든 기존 테스트를 건드리지 않음)
- `HostLeaveNotAllowedException` 과 `ErrorCode.PARTY_HOST_LEAVE_NOT_ALLOWED` 는 쓸 곳이 없어져 삭제
- 파티 삭제 순서(채팅 데이터 → 채팅방 → 모집글 → 멤버십 → 파티)는 `PartyService.deleteParty` 와 같게 일괄 버전으로 구현. `deleteParty` 자체는 바꾸지 않음(intent 제외 범위). 두 곳에 서로를 가리키는 주석

## 처리 흐름

### 파티 탈퇴 API (`POST /parties/{uuid}/leave`)

1. `partyRepository.lockByUuid(uuid)` (첫 파티 읽기, 없으면 404 `PartyNotFoundException`)
2. `userPartyRepository.lockAllByPartyUuidInAndMemberStatus([uuid], JOINED)` (파티 → 멤버십 순서)
3. 잠근 목록에 내 행이 없으면 일반 조회로 내 행을 읽어 판정: 없음 → 403 `PartyUpdateAccessDeniedException`, LEFT → 성공(재시도), 그 밖 → `InactiveMemberLeaveException` (기존과 같음)
4. `processor.exit(user, [party], joined)`

### 회원 탈퇴 (`UserService.withdrawUser`)

1. `user.withdraw(now)`, `userSessionRevoker.revokeAll(user)` (기존)
2. `partyExitService.exitAllParties(user)` (잠금 순서는 intent대로 파티 → 멤버십 → 모집글)
   1. `userPartyRepository.findPartyIdsByUserIdAndMemberStatus(user.id, JOINED)` — 스칼라 조회(`select up.party.id`), 파티와 멤버십 엔티티를 읽지 않음. 스냅샷이라 오래됐을 수 있음
   2. `partyRepository.lockAllByIdIn(ids)` (`ORDER BY id`, FOR UPDATE). 이 트랜잭션에서 파티 엔티티를 처음 읽는 곳이라 최신 행. 빈 목록이면 건너뜀
   3. `userPartyRepository.lockAllByUserIdAndMemberStatusIn(user.id, [JOINED, PENDING])` — 내 멤버십 잠금 읽기(최신, 파티 fetch join 없음). PENDING만 잠그는 행은 그 파티를 잠그지 않음(신청 취소, 거절과 같은 멤버십 단독 잠금)
   4. 3의 JOINED 중 파티가 2의 잠근 집합 밖이면(1의 스냅샷 뒤에 승인됨) `ConcurrentRequestConflictException` (409 `CONCURRENT_REQUEST_CONFLICT`, 새 `BusinessException`)으로 전체 롤백, 재시도 때 새 스냅샷으로 잡힘. 2에서 잠근 파티 중 내 행이 더 이상 JOINED가 아니면(그 사이 강퇴 등) 그 파티는 처리 대상에서 뺌
   5. PENDING 행 한 번에 삭제 (`deleteAllByIdIn`, 빈 목록이면 건너뜀). 파티장 알림 없음 (신청 취소와 같음)
   6. `lockAllByPartyUuidInAndMemberStatus(uuids, JOINED)` 로 후임 후보 잠금
   7. `processor.exit(...)`

### `PartyExitProcessor.exit` (파티별 분류 후 종류마다 일괄 처리)

| 파티 상태 | 내 역할 | 다른 JOINED | 처리 |
|---|---|---|---|
| COMPLETED | 무관 | 무관 | 탈퇴만 |
| 진행 중 | MEMBER | 무관 | 탈퇴만 |
| 진행 중 | HOST | 있음 | 위임 + 탈퇴 + 계획서 사본 |
| 진행 중 | HOST | 없음 | 파티 삭제 |

- 공통 순서: 모든 DB 쓰기(탈퇴, 위임, 사본, 삭제)를 먼저 하고, 마지막에 알림 이벤트와 채팅 이벤트(접속 해제, `broadcastMemberLeft`)를 발행. 일괄 단계마다 입력이 비면 건너뜀
- 탈퇴(위임 포함): `membership.leave()`, `party.joined--`, 채팅방 일괄 조회(기존 `chatRoomRepository.findAllWithPartyByPartyUuidIn`), 참가자 행 일괄 삭제(`ChatParticipantService.removeParticipantRows(userUuid, roomUuids)`), 접속 해제 이벤트는 따로 `revokeAccess(userUuid, roomUuids, reason)`
  - 파티 탈퇴 API: `revokeAccess` reason `MEMBER_LEFT` → 방마다 `ChatAccessRevokedEvent`. 혼자라 삭제되는 파티의 방도 같은 이벤트(파티장이 떠난 것)
  - 회원 탈퇴: `revokeAccess` 를 부르지 않음 → 방별 이벤트 없음. `UserSessionsRevokedEvent` (`USER_WITHDRAWN`) 하나로 모든 연결이 닫힘. 새 사유 값 없음
  - 남는 방(삭제되지 않는 파티)마다 `broadcastMemberLeft` (DB 없음)
- 위임
  - 후임 = 다른 JOINED 중 `compareBy(statusChangedAt, id)` 최솟값 (순수 함수 `HostSuccession.pick`)
  - `UserParty.role` 을 `var ... protected set` 으로(all-open 엔티티라 `private set` 불가), 역할 변경은 `leave(successor: UserParty? = null)` 하나: 전 파티장 MEMBER + LEFT, 후임 HOST (후임 상태와 `statusChangedAt` 은 그대로)
  - 후임 사용자 일괄 조회(`userRepository.findAllById`), 후임마다 `PARTY_HOST_DELEGATED` 이벤트(dedupKey `host_delegated:<party>:<newHost>`; 한 파티에서 같은 사람이 두 번 파티장이 될 수 없음 — LEFT는 재가입 불가)
- 대기 신청 행은 건드리지 않음 (상태, 읽음 표시 모두 그대로. 사람 결정 C-r1-11)
- 계획서 사본 (위임 파티 중 계획서 소유자가 떠나는 사람인 것)
  - 계획서 일괄 조회 `planRepository.findAllWithPlaceByIdIn(planIds)` (`left join fetch p.place`, 계획서 id는 `party.plan` 프록시 id로 초기화 없이). 소유자 비교는 `plan.owner.id` (FK id, 초기화 없음) == `user.id`
  - 마커 일괄 조회 `markerRepository.findAllByPlan_UuidInOrderByDayNumAscIdxAsc`
  - `GetPlanResponse` 로 만든 뒤 `PlanPartyWindow.cut(plan, party.itinStart, party.itinFinish)` — 파티원이 보는 것과 같은 규칙 하나만 씀
  - 순수 함수 `PlanCopy.forNewHost(source, cut, newOwner)`: 제목, 장소, 중심 좌표, 지역(`travelDestination`) 복사, 기간은 잘린 기간, `memo = null`, `favorite = false`; 마커는 잘린 목록(재번호된 `dayNum`, `idx`, 좌표, 장소), `Marker.memo = null`
  - `cut` 이 null(겹치는 날 없음) → 사본 없이 `party.plan = null`, 모집글 `followPartyPlan(null, null)`
  - `planRepository.saveAll`, `markerRepository.saveAll` 한 번씩
  - 모집글: `postRepository.lockAllByPartyUuidIn(uuids)` (파티 → 모집글 순서, `PostRowLock` 일괄판), `post.followPartyPlan(copy, null)` 로 `isPlanPublic` 유지
- 파티 삭제
  - 대기 신청 잠금 `lockAllByPartyUuidInAndMemberStatus(uuids, PENDING)`, 신청자 일괄 조회, 신청자마다 `PARTY_DELETED` 이벤트(dedupKey `party_deleted:<party>:<applicant>`)
  - 모집글 목록 = `postRepository.lockAllByPartyUuidIn(uuids)` (파티 → 모집글, 위임 파티와 한 번에 잠금)
  - 삭제 사슬 (모든 단계가 즉시 실행되는 `@Modifying(flushAutomatically = true)` JPQL 일괄 삭제, 자동 clear 없음 — 앞서 바꾼 `leave()`, `joined--` 가 버려지지 않게)
    1. 채팅 메시지, 채팅 참가자 (`room.uuid in`)
    2. 채팅방 (`party.uuid in`)
    3. 모집글 자식: `comp_preference`, `post_view_counts`, `post_view_logs` (`post in`; MySQL은 ON DELETE CASCADE지만 H2 테스트 스키마는 어노테이션 기반이라 명시)
    4. 모집글 (`id in`)
    5. 멤버십 (`party.uuid in`, 대기 포함)
    6. 파티 (`id in`)
  - 계획서는 그대로 소유자에게 남음
  - 파티와 모집글 이미지(OCI)는 지우지 않음: 기존 `deleteParty` 와 같은 결함, 후속 작업 (사람 결정 C-r1-05)
- 잠금 순서: 두 경로 모두 파티 → 멤버십 → 모집글 (intent). 회원 탈퇴의 PENDING 행은 파티 잠금 없이 멤버십 단독 잠금(기존 신청 취소와 같음)

## 요구사항

### REQ-001 파티장 위임

- 요구사항: 진행 중 파티의 파티장이 탈퇴하고 다른 JOINED가 있으면 후임에게 HOST 이전
- 수용 기준: intent 성공 기준 1, 2. 후임 = `statusChangedAt` 최소, 동률은 id 최소. 전 파티장 MEMBER + LEFT, 후임 HOST + JOINED, `joined` -1, 전 파티장 채팅 참가자 행 삭제, HOST 행 1개. 대기 신청 PENDING 유지, 후임의 받은 신청 목록(`findAllPendingRequestsForHost`)에 나옴. `PARTY_HOST_DELEGATED` outbox 행은 후임 1건뿐
- 수용 테스트 ID: AT-001 (통합), AT-001-U (단위)
- 테스트
  - AT-001: 새 `party/PartyExitIntegrationTest` (HTTP, H2, outbox와 DB 확인). 기존 `BanMemberAndLeavePartyTest` 는 `PartyService` 를 손으로 만든 mock 단위 테스트라 위임의 잠금 조회, outbox 행, 받은 신청 목록을 증명할 수 없음
  - AT-001-U: 새 `party/HostSuccessionTest` (후임 선택 순수 함수, 동률 경계값). 기존 테스트에 이 함수가 없음
  - `BanMemberAndLeavePartyTest` 의 leaveParty 세 케이스: "일반 멤버 탈퇴"와 "LEFT 재시도"는 AT-001 파일로 합침(같은 확인을 HTTP로), "HOST 탈퇴 시 예외"는 승인된 범위가 그 동작을 없애므로 삭제

### REQ-002 계획서 사본

- 요구사항: 위임 시 떠나는 파티장 소유의 파티 계획서를 파티 기간만 담은 새 파티장 소유 사본으로 교체
- 수용 기준: intent 성공 기준 3. 사본은 겹치는 날만, 일차 1부터, 계획서 메모와 장소 메모 null, 소유자 후임. `party.plan` 과 `post.plan` 이 사본, `isPlanPublic` 유지. 원본 계획서와 마커 행은 그대로(메모 포함). 겹침 없음 → 파티와 모집글 계획서 null, 계획서 행 수 불변. 계획서 없음 → 사본 없음. 파티 계획서 소유자가 떠나는 파티장이 아니면 그대로
- 수용 테스트 ID: AT-002 (통합), AT-002-U (단위)
- 테스트
  - AT-002: AT-001 파일에 시나리오 추가 (겹침 일부, 겹침 없음, 계획서 없음, 다른 사람 소유 계획서 → 사본 없음과 `party.plan`, `post.plan`, 계획서 행 수 불변). 기존 계획서 테스트(`PlanPartyWindowTest` 등)는 응답 자르기만 확인하고 행 생성과 연결 교체는 확인 못 함
  - AT-002-U: 새 `party/PlanCopyTest` (순수 함수: 필드 복사, 메모 비움, 마커 재번호 결과 그대로). 자르기 규칙 자체는 기존 `PlanPartyWindow` 테스트가 그대로 증명하므로 다시 확인하지 않음

### REQ-003 위임 후 모집글 권한 (G3)

- 요구사항: 위임 직후 새 파티장은 모집글 쓰기 가능, 전 파티장은 거절
- 수용 기준: intent 성공 기준 4. 실제 탈퇴 API로 위임한 뒤 새 파티장의 모집글 수정, 모집 상태 변경, 삭제가 2xx, 전 파티장의 같은 요청이 403
- 수용 테스트 ID: AT-003
- 테스트: AT-001 파일에 추가. 기존 `PostHostAuthorizationTest` 는 HOST 행을 미리 꾸민 mock이라 "실제 위임 직후"를 증명 못 함(그 테스트는 그대로 둠)

### REQ-004 혼자인 파티장의 파티 삭제

- 요구사항: 진행 중 파티에서 다른 JOINED가 없는 파티장이 탈퇴하면 파티 삭제와 대기 신청자 알림
- 수용 기준: intent 성공 기준 5. 채팅 메시지, 참가자, 채팅방, 모집글과 그 자식(`comp_preference`, 조회 수와 조회 기록), 멤버십(대기 포함), 파티 행이 없음. 계획서 행은 남음. 대기 신청자마다 `PARTY_DELETED` outbox 1건, 본문 "'{파티명}' 파티가 삭제되어 신청이 취소되었어요". 떠난 파티장에게 `MEMBER_LEFT` 접속 해제 이벤트 1건
- 수용 테스트 ID: AT-004
- 테스트: AT-001 파일에 추가(고정 데이터에 모집글 동행 조건, 조회 수, 조회 기록, 채팅 메시지 포함). 기존 삭제 테스트는 `deleteParty` API만 다루고 알림이 없음

### REQ-005 종료된 파티 탈퇴

- 요구사항: 종료 파티는 역할과 무관하게 탈퇴만
- 수용 기준: intent 성공 기준 6. 파티원과 파티장 각각 2xx, LEFT, `joined` -1, 채팅 참가자 행 삭제, 역할 변화 없음, 계획서 연결과 스냅샷 불변, 혼자여도 파티 남음
- 수용 테스트 ID: AT-005
- 테스트: AT-001 파일에 추가. 지금은 거절되는 동작이라 기존 테스트 없음

### REQ-006 회원 탈퇴 연쇄와 철회

- 요구사항: 회원 탈퇴 한 번에 모든 JOINED 파티 탈퇴와 내 PENDING 삭제, 한 트랜잭션
- 수용 기준: intent 성공 기준 7, 8. 진행 중 파티장(다른 파티원 있음), 진행 중 파티장(혼자), 진행 중 파티원, 종료 파티장, 다른 파티 PENDING 1건을 가진 회원이 탈퇴 API를 부르면 각각 REQ-001~005 결과 + PENDING 행 없음. 방별 `ChatAccessRevokedEvent` 없음(`USER_WITHDRAWN` 만). 멤버십이 없는 회원과 PENDING만 있는 회원도 탈퇴 성공(빈 입력 경계). 탈퇴 중 마지막 단계(채팅 브로드캐스터)에서 예외가 나면 사용자 상태 NORMAL, PENDING 행 존재, 계획서 사본 없음, 삭제될 파티 존재, 멤버십 그대로. 유예 중 복구(`UserAuthService.restoreIfWithdrawn`) 뒤에도 LEFT, 후임 HOST, PENDING과 삭제된 파티 없음
- 수용 테스트 ID: AT-006 (통합), AT-006-U (단위), AT-006-D (MySQL)
- 테스트
  - AT-006: 새 `user/WithdrawalPartyExitIntegrationTest`. 기존 회원 탈퇴 테스트(`UserServiceTest`, `AccountExitServiceTest`)는 mock 단위라 파티 결과를 증명 못 함
  - AT-006-D: 새 `party/WithdrawalPartyExitFreshReadDockerTest` (MySQL). 회원 탈퇴 트랜잭션이 스냅샷을 만든 뒤 (1) 회원이 파티장인 파티에 다른 신청자 승인이 커밋되면 탈퇴 결과의 `joined` 와 후임 후보가 그 승인을 반영, (2) 회원 본인의 대기 신청이 승인 커밋되면 409로 전체 롤백. H2는 READ COMMITTED라 기존 테스트와 H2로는 증명 못 함 (`PartyLockFreshReadDockerTest` 방식)
  - 잠근 파티 밖 JOINED 판정 분기는 AT-006-U에 mock 단위 케이스로도 둠
  - AT-006-U: 기존 `UserServiceTest` 의 withdrawUser 케이스를 고침 — 생성자에 `PartyExitService` mock 추가, 첫 케이스에 `exitAllParties(user)` 호출 검증 추가 (기존 확인은 그대로)

### REQ-007 쿼리 수가 파티 수에 비례하지 않음

- 요구사항: 반복문 안 레포지토리 호출 없음
- 수용 기준: intent 성공 기준 9. 네 종류 파티(위임, 혼자 삭제, 파티원, 종료) 각 1개를 가진 회원과 각 2개를 가진 회원의 탈퇴에서(위임 파티마다 떠나는 파티장 소유이고 파티 일정과 겹치는 날과 마커가 있는 계획서, 삭제 파티마다 모집글과 대기 신청) Hibernate 통계 `queryExecutionCount`, `entityFetchCount`, `collectionFetchCount` 증가량이 같음
- 수용 테스트 ID: AT-007
- 테스트: AT-006 파일에 추가 (`CompletionAutoRejectIntegrationTest` 의 통계 방식). 기존 테스트에 이 경로 없음

### REQ-008 재시도와 기존 동작 유지

- 요구사항: 이미 LEFT인 사용자의 탈퇴 재시도는 성공, `joined` 변화 없음. 파티원이 아닌 사용자는 403, PENDING 사용자는 기존 예외
- 수용 기준: intent 성공 기준 10
- 수용 테스트 ID: AT-008
- 테스트: `BanMemberAndLeavePartyTest` 의 LEFT 재시도 케이스를 AT-001 파일로 합침(REQ-001 참조), 403과 PENDING 케이스는 같은 파일에 추가

### REQ-009 동시성 고정

- 요구사항: 기존 교착 고정 테스트가 새 탈퇴 경로로 계속 돌고, 잠금 순서 문서와 맞음
- 수용 기준: `PartyAggregateDeadlockDockerTest` 의 "멤버 탈퇴 ↔ 파티 삭제" 시나리오가 `PartyExitService.leaveParty` 로 통과 (CI의 dockerTest)
- 수용 테스트 ID: AT-009
- 테스트: 기존 `PartyAggregateDeadlockDockerTest` 를 고침 — 호출 대상만 `partyExitService.leaveParty` 로 바꾸고 기대 결과 그대로. 결과가 달라지면 원인을 보고 사람 결정

### REQ-010 규칙 문서와 오류 코드

- 수용 기준: intent 성공 기준 11. `.claude/rules/party.md` (HOST 행 1개와 역할 변경 메서드, 파티장 탈퇴 = 위임 또는 삭제, 종료 파티 탈퇴 허용, `PartyExitService` 가 유일한 탈퇴 경로, 잠금 순서와 회원 탈퇴의 409 재시도, 삭제 순서 두 곳), `.claude/rules/user.md` (회원 탈퇴가 모든 파티 탈퇴와 신청 삭제, 철회해도 복구 없음), `.claude/rules/post-plan.md` (파티와 모집글 계획서의 writer에 위임 사본 교체 추가, 파티 → 모집글 잠금). `ErrorCodeStatusTest` 의 `PARTY_HOST_LEAVE_NOT_ALLOWED` 행 삭제(코드 삭제에 맞춤)
- 수용 테스트 ID: AT-010
- 테스트: 문서는 리뷰로 확인. `ErrorCodeStatusTest` 는 기존 테스트를 고침(행 1개 삭제)

## 확정 인터페이스

### API 시그니처, DTO

- `POST /api/v1/parties/{uuid}/leave` 요청과 응답 형태 그대로. 파티장도 200, 종료 파티도 200. 409 `PARTY_HOST_LEAVE_NOT_ALLOWED` 는 더 이상 없음
- 회원 탈퇴 API 형태 그대로
- `NotificationType` 에 `PARTY_HOST_DELEGATED`, `PARTY_DELETED` 추가. 템플릿
  - `PARTY_HOST_DELEGATED`: 제목 "[파티장 위임]", 본문 "'{partyName}' 파티의 파티장이 되었어요."
  - `PARTY_DELETED`: 제목 "[파티 삭제]", 본문 "'{partyName}' 파티가 삭제되어 신청이 취소되었어요."
  - data: `type`, `partyUuid`, `partyName`
- 알림 설정 응답의 `categories` 에 두 종류가 자동으로 추가됨(기본 켜짐)

### 새 레포지토리 메서드

- `PartyRowLock.lockAllByIdIn(ids)`: `SELECT p FROM Party p WHERE p.id IN :ids ORDER BY p.id` + PESSIMISTIC_WRITE, refresh 없음(행마다 쿼리가 되므로). 그 파티들을 이 트랜잭션에서 먼저 읽지 말 것(주석). 파티 탈퇴 API는 기존 단건 `lockByUuid` (refresh 있음)
- `UserPartyRepository.findPartyIdsByUserIdAndMemberStatus(userId, memberStatus)` (스칼라)
- `UserPartyRowLock.lockAllByPartyUuidInAndMemberStatus(uuids, status)`, `lockAllByUserIdAndMemberStatusIn(userId, statuses)`
- `UserPartyRepository.deleteAllByIdIn`, `deleteAllByPartyIdIn` (일괄 JPQL), `PartyRepository.deleteAllByIdIn`, `PostRepository.deleteAllByIdIn`
- `PlanRepository.findAllWithPlaceByIdIn(ids)`
- `PostRowLock.lockAllByPartyUuidIn(uuids)`
- 모집글 자식 일괄 삭제: `CompPreferenceRepository`, `PostViewCountRepository`, `PostViewLogRepository` 의 `deleteAllByPostIdIn`
- 채팅방 조회는 기존 `ChatRoomRepository.findAllWithPartyByPartyUuidIn`, 삭제는 `deleteAllByIdIn` (방 id), 채팅 참가자 `deleteByUserUuidAndRoomUuidIn`, 메시지와 참가자 `deleteAllByRoomUuidIn`
- 삭제 메서드는 모두 `@Modifying(flushAutomatically = true)` JPQL
- `ConcurrentRequestConflictException` (`BusinessException`, `ErrorCode.CONCURRENT_REQUEST_CONFLICT`, 409)
- 기존 단건 `lockAllByPartyUuidAndMemberStatus` 는 `completeParty` 가 그대로 씀

### DB 스키마

- 변경 없음 (`user_party.role` VARCHAR, 알림 종류 VARCHAR(64))

## 마일스톤

1. `UserParty` 역할 메서드, `HostSuccession`, `PlanCopy` + 단위 테스트
2. 레포지토리 일괄 메서드, `ChatParticipantService` 일괄 메서드
3. `PartyExitService` (탈퇴, 위임, 사본, 삭제), 컨트롤러 연결, 예외와 오류 코드 삭제, 알림 종류와 템플릿
4. `UserService.withdrawUser` 연결
5. 통합 테스트 AT-001~008, 기존 테스트 수정, 규칙 문서
6. `agent-pipeline gate`

# Spec

> intent: 파티 완료 시 대기 신청 자동 거절과 알림 (에픽 `20261202-party-first-withdrawal` v1, G11). 방향 B.

## 요구사항

### REQ-001 완료 시 대기 신청 일괄 거절과 알림 (성공 기준 1, 2, 7)

- 요구사항
  - `completeParty` 가 파티를 완료 상태로 바꾼 같은 트랜잭션에서 `rejectPendingRequests(party, NotificationType.PARTY_JOIN_AUTO_REJECTED)` 를 호출
  - `rejectPendingRequests` 는 `PartyService` 의 private 헬퍼. 호출자가 파티 행을 이미 잠갔다는 전제(party → membership 순서)로, 파티의 `PENDING` 행을 잠금 조회해 각각 `UserParty.reject()` 를 부르고, 신청자마다 주어진 알림 종류로 `NotificationEvent` 1건을 발행하고, 거절한 멤버십 목록을 돌려줌. host-auto-delegation이 `PartyService` 안에서 다른 알림 종류로 그대로 호출할 수 있는 형태
  - private인 근거: 에픽 문서의 공유 인터페이스가 "파티 탈퇴 단일 동작(파티원 탈퇴, 파티장 위임, 혼자면 삭제)은 host-auto-delegation이 만들고 회원 탈퇴가 모든 파티에 같은 동작을 호출"로 정했고, 그 태스크의 예상 변경 위치가 `party/PartyService.kt` (`leaveParty`, `validatePartyWritable`)임. 회원 탈퇴(`UserService`)는 `PartyService` 의 공개 탈퇴 동작을 부르고, 대기 신청 정리는 그 안에서 이 헬퍼를 부름. 파티 잠금 전제는 `PartyService` 안의 호출자(파티 행을 `lockByUuid` 로 쥔 메서드)만 지키면 되므로 밖으로 열지 않음
  - 알림 payload: `type` = 인자, `bodyArgs` = `partyName`, `data` = `type`(문자열), `partyUuid`, `partyName`, `dedupKey` = REQ-004의 거절 키
- 수용 기준
  - `PENDING` 2건, `JOINED` 1건(파티원), `REJECTED` 1건, 파티장이 있는 파티를 완료하면 `PENDING` 2건만 `REJECTED`, `applicantRead = false`, `statusChangedAt` 갱신. 나머지 행은 상태 그대로
  - 이벤트는 `PENDING` 이던 두 신청자에게만 1건씩, 종류 `PARTY_JOIN_AUTO_REJECTED`. 대기 신청이 없으면 이벤트 0건
  - HTTP로 완료하면 outbox에 두 신청자 몫 `PARTY_JOIN_AUTO_REJECTED` 행이 생기고 제목과 본문이 템플릿대로임. 파티장과 파티원 몫 행 없음
- 수용 테스트 ID: AT-001 (단위), AT-002 (통합)
- 테스트
  - AT-001 새 테스트 `party/CompletePartyAutoRejectTest`: `completeParty` 의 기존 테스트는 `PartyImageAndPlanTest` 의 "파티 종료 시"(계획서 스냅샷과 잠금 조회 확인)뿐이고 대기 신청을 다루지 않음. 이미지와 계획서 테스트에 관련 없는 행동을 섞지 않으려 새 파일
  - AT-002 새 테스트 `party/CompletionAutoRejectIntegrationTest` (H2, HTTP): 완료 API부터 outbox 행까지 이어서 확인하는 기존 테스트 없음. 파티는 저장소로 직접 만듦(party-first-creation이 바꿀 모집글 생성 API에 묶이지 않게)

### REQ-002 이미 완료된 파티 재요청 (성공 기준 3)

- 요구사항: 지금처럼 완료 상태면 바로 성공 반환. 대기 행 잠금 조회, 거절, 알림 없음
- 수용 기준: `progressStatus = COMPLETED` 인 파티에 `completeParty` 를 부르면 예외 없고 `lockAllByPartyUuidAndMemberStatus` 호출 0회, 이벤트 0건
- 수용 테스트 ID: AT-001
- 테스트: AT-001 안의 한 케이스. 이 조기 반환을 확인하는 기존 테스트 없음

### REQ-003 조회 1회와 잠금 순서 (성공 기준 4)

- 요구사항
  - 대기 행은 `UserPartyRowLock.lockAllByPartyUuidAndMemberStatus` 한 번으로 잠금 조회(사용자 join fetch 없음: MySQL `FOR UPDATE` 가 join한 `user` 행까지 잠그는 것을 피함)
  - 알림에 필요한 신청자 UUID는 `userRepository.findAllById` 한 번으로 일괄 조회 후 `associateBy`
  - 순서: `partyRepository.lockByUuid` → 대기 행 잠금 조회
- 수용 기준
  - 단위: `lockByUuid` 가 `lockAllByPartyUuidAndMemberStatus` 보다 먼저 호출되고 후자는 정확히 1회
  - 통합: 완료 요청 한 번 동안 Hibernate 통계의 (1) 잠금 조회 JPQL(`lockAllByPartyUuidAndMemberStatus` 의 쿼리 문자열) 실행 횟수 증가분이 1, (2) `entityFetchCount`(지연 로딩으로 엔티티를 따로 읽은 횟수) 증가분이 대기 신청 1건 파티와 3건 파티에서 같음. 행마다 나가는 `UPDATE user_party` 와 커밋 뒤 outbox 핸들러의 쿼리는 신청자 수에 비례하는 것이 설계라 세지 않음
- 수용 테스트 ID: AT-001, AT-002
- 테스트: AT-001(`verifyOrder`), AT-002(위 두 통계 비교). 기존 테스트 없음

### REQ-004 거절 알림 dedup 키를 신청 단위로 (성공 기준 5)

- 요구사항
  - 키 생성 함수 하나를 수동 거절(`rejectJoinRequest`)과 일괄 거절이 공유: `join_rejected:<partyUuid>:<applicantUuid>:<statusChangedAt epoch 초>`. `reject()` 뒤의 `statusChangedAt` 을 씀. 최대 98자로 `dedup_key VARCHAR(100)` 안
  - 초 단위 근거: 같은 신청자의 두 거절 사이에는 재신청 대기 24시간이 있어 초 단위로 충분히 구분됨. 밀리초면 101자로 칸을 넘음
  - 이미 `REJECTED` 인 행의 수동 재시도는 지금처럼 이벤트를 발행하지 않음(키가 같은지에 기대지 않음). 일괄 거절은 `PENDING` 행만 잠금 조회하므로 이미 거절된 행에 다시 발행하지 않고, 이미 완료된 파티 재요청은 REQ-002대로 헬퍼를 부르지 않음
- 수용 기준
  - 단위: 수동 거절 이벤트의 `dedupKey` 가 `join_rejected:<party>:<applicant>:<reject 뒤 statusChangedAt.epochSecond>` 이고 100자 이하. 자동 거절 이벤트도 같은 형식
  - 통합: 수동 거절 → (거절 시각을 25시간 앞으로 옮겨) 재신청 → 수동 거절이면 두 번째 `PARTY_JOIN_REJECTED` outbox 행이 생김. 수동 거절 → 재신청 → 파티 완료면 `PARTY_JOIN_AUTO_REJECTED` 행이 생김
  - 통합 테스트의 시각 제어: `UserParty.reject()`, `pending()` 은 `Instant.now()` 를 직접 씀. 테스트는 저장된 `statusChangedAt` 만 25시간 앞으로 옮기므로(재신청 대기 통과용) 두 거절이 실제 시계로 같은 초에 찍힐 수 있음. 그래서 첫 거절의 키에 든 초가 지나갈 때까지(`Instant.now().epochSecond` 가 그 값보다 커질 때까지 짧게 대기) 기다린 뒤 두 번째 거절을 부름. 운영에서는 두 거절 사이에 실제 24시간이 있어 이 대기가 필요 없음
- 수용 테스트 ID: AT-003 (단위), AT-002 (통합)
- 테스트
  - AT-003 기존 `RejectJoinRequestTest` 고침: "PENDING 상태의 신청을 거절하면" 케이스에 발행 이벤트를 잡아 키 형식과 길이 확인 추가. 기존 검사(상태 전이, 1회 발행)는 그대로
  - 재시도 조항: 기존 `RejectJoinRequestTest` 의 "이미 REJECTED 상태인 신청을 재거절 시도하면(응답 유실 재시도)" 케이스를 그대로 씀(이벤트 0건 확인). 일괄 거절 쪽은 AT-001의 `REJECTED` 행 미변경과 REQ-002 케이스가 확인
  - AT-002 안의 케이스 (두 번째 거절 푸시 누락은 실제 핸들러의 dedup 조회를 거쳐야 재현되므로 통합 테스트)

### REQ-005 신청 진입과 완료 직렬화 (성공 기준 6)

- 요구사항: `requestJoinParty` 가 파티를 `partyRepository.lockByUuid` 로 읽음(없으면 `PartyNotFoundException`). 모집 상태와 정원 확인이 완료 커밋 뒤의 값을 봄. 잠금 순서 party → membership은 approve, complete와 같음
- 수용 기준
  - 단위: `requestJoinParty` 가 `lockByUuid` 를 쓰고 `findByUuid` 를 쓰지 않음
  - MySQL: (가) 완료가 파티 잠금을 쥔 동안 들어온 신청은 잠금을 기다린 뒤 `PartyRecruitmentClosedException` 으로 거절되고 `PENDING` 행이 남지 않음. (나) 신청이 파티 잠금을 쥔 동안 들어온 완료는 기다린 뒤 그 신청을 `REJECTED` 로 바꿈. 두 경우 모두 끝난 뒤 그 파티에 `PENDING` 행 0건
  - (가)는 고치기 전 코드에서 실패함(잠금 없는 읽기가 `OPEN` 을 보고 `PENDING` 을 넣음)
- 수용 테스트 ID: AT-004 (단위), AT-005 (dockerTest)
- 테스트
  - AT-004 기존 `RequestJoinPartyTest` 고침: 공통 준비의 `findByUuid` 스텁을 `lockByUuid` 로 바꾸고 "잠금 조회만 쓴다" 검사 추가. 기존 케이스의 검사는 그대로
  - AT-005 새 테스트 `party/CompletionJoinRaceDockerTest`: 잠금 대기는 MySQL에서만 재현됨(H2는 READ COMMITTED). 기존 `PostUpdatePartyCompleteDeadlockDockerTest` 의 경합 틀(래치, `performance_schema.data_lock_waits` 폴링)을 따름. 그 테스트는 모집글 수정과 완료의 경합이라 대상이 다름

### REQ-006 새 알림 종류 (intent 포함 범위, 사람 결정)

- 요구사항
  - `NotificationType.PARTY_JOIN_AUTO_REJECTED` 추가, `PartyJoinAutoRejectedTemplate`(`PartyTemplates.kt`): 제목 `[파티 참여 신청 마감]`, 본문 `{partyName} 동행이 완료되어 신청이 마감되었어요.` (`partyName` 없으면 `동행이 완료되어 신청이 마감되었어요.`), `NotificationTemplateFactory` 매핑
  - 알림 설정은 별도 카테고리 그대로(사람 결정 "따로 끄기"): `getSettings` 가 `NotificationType.entries` 를 돌므로 코드 변경 없음
- 수용 기준: AT-002에서 outbox 행의 `title`, `body` 칸이 위 문구 (핸들러가 템플릿으로 만들어 `NotificationOutbox.title`, `body` 에 저장함, `NotificationEventHandler.kt:48-57`, `V1__initial_schema.sql:235-236`)
- 수용 테스트 ID: AT-002
- 테스트: AT-002가 실제 템플릿을 거친 outbox 행을 확인. 템플릿 단위 테스트는 기존에도 없고 AT-002로 충분

### REQ-007 문서

- `.claude/rules/party.md`: 완료 시 대기 신청 일괄 거절(잠금 순서, 사용자 join fetch 금지 이유, 헬퍼 재사용), 신청 진입의 파티 행 잠금, "Locked today" 목록에 `requestJoinParty` 추가
- ADR-0002 "타입별 앱 내 보완"에 `PARTY_JOIN_AUTO_REJECTED`: 알림센터 보낸 신청 + `applicantRead` 한 줄 (intent 승인 범위)
- 테스트 없음

## 확정 인터페이스

### API 시그니처와 DTO

- HTTP API 변경 없음. 완료 응답, 신청 응답 그대로
- 내부
  - `UserPartyRowLock.lockAllByPartyUuidAndMemberStatus(partyUuid: UUID, memberStatus: MemberStatus): List<UserParty>`: `PESSIMISTIC_WRITE`, join fetch 없음. 단건 잠금과 달리 행마다 `refresh` 하지 않음(N회 쿼리가 됨). 대신 "같은 트랜잭션에서 그 파티의 대기 행을 먼저 읽지 않았을 것"을 KDoc 전제로 적음. `completeParty` 는 파티장 행만 먼저 읽음
  - `PartyService.rejectPendingRequests(party: Party, type: NotificationType): List<UserParty>` (private)
  - `PartyService.rejectionDedupKey(partyUuid: UUID, applicantUuid: UUID, membership: UserParty): String` (private). 신청자 UUID는 호출자가 넘김(지연 로딩 `membership.user.uuid` 를 읽지 않음, V-r1-01)
- 푸시 `data.type` 에 새 값 `PARTY_JOIN_AUTO_REJECTED`, 알림 설정 응답 `categories` 에 새 키 (추가만, 프론트 처리 필요)

### DB 스키마

- 변경 없음 (`notification_outbox.type`, `user_notification_preference.notification_type` 모두 `VARCHAR(64)`)

## 마일스톤

1. 알림 종류와 템플릿, dedup 키 함수 (REQ-004, REQ-006) + AT-003
2. 잠금 조회와 일괄 거절, `completeParty` 연결 (REQ-001~003) + AT-001
3. `requestJoinParty` 잠금 (REQ-005) + AT-004, 이 변경으로 깨지는 기존 스텁 정리
4. AT-002, AT-005, 문서 (REQ-007)
5. `./gradlew dockerTest` 를 직접 실행하고 출력 요약을 `result.md` gate 근거에 기록 (gate는 `test build` 만 돌림). Docker 데몬이 없거나 실행할 수 없으면 멈추고 사람에게 알림

# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-03 | 처리 흐름 (회원 탈퇴) | 내 멤버십 먼저 잠그던 순서를 파티 id 스칼라 조회 → 파티 잠금 → 내 멤버십 잠금 읽기로 변경, 잠근 파티 밖 JOINED는 409 | C-r1-01: 승인된 intent 잠금 순서 준수 | 메인 설계자 |
| 2026-12-03 | REQ-006 | MySQL 최신 행 읽기 dockerTest AT-006-D 추가, 409 분기 단위 케이스 | C-r1-02 | 메인 설계자 |
| 2026-12-03 | 계획서 사본, REQ-007 | 계획서 일괄 조회(장소 fetch join), 소유자 FK id 비교, AT-007 고정 데이터에 계획서와 마커 | C-r1-03 | 메인 설계자 |
| 2026-12-03 | 탈퇴 처리, REQ-004, REQ-006 | 채팅 접속 해제: 탈퇴 API는 `MEMBER_LEFT`(삭제되는 방 포함), 회원 탈퇴는 방별 이벤트 없음 | C-r1-04, chat.md 접근 종료 규칙 | 메인 설계자 |
| 2026-12-03 | 파티 삭제, REQ-004 | 모집글 자식 삭제와 모집글 출처(잠금) 명시, 이미지 고아는 후속 작업 | C-r1-05, 사람 결정 | 메인 설계자 |
| 2026-12-03 | 파티 삭제 | 삭제 사슬 전부 `@Modifying(flushAutomatically = true)` 일괄 JPQL, 자동 clear 없음 | C-r1-06 | 메인 설계자 |
| 2026-12-03 | 공통 순서, REQ-006 | DB 쓰기 뒤 이벤트 발행 순서 고정, 롤백 테스트는 마지막 단계 실패와 복원 행 확인 | C-r1-07 | 메인 설계자 |
| 2026-12-03 | 공통 순서, REQ-006 | 빈 입력 건너뜀, 멤버십 없음과 PENDING만 경계 케이스 | C-r1-08 | 메인 설계자 |
| 2026-12-03 | REQ-002 | 다른 사람 소유 계획서 시나리오 | C-r1-09 | 메인 설계자 |
| 2026-12-03 | REQ-010 | `post-plan.md` 개정 추가 | C-r1-10 | 메인 설계자 |
| 2026-12-03 | 위임 | 대기 신청 행(읽음 표시 포함) 불변 명시 | C-r1-11 사람 결정 | 메인 설계자 |
| 2026-12-03 | REQ-007 | AT-007 고정 데이터의 알림 수를 양쪽 4건으로 맞춤(종류별 1개 쪽 삭제 파티 대기 신청 3건, 2개 쪽 파티마다 1건), 측정은 최대 3회 재시도 | 커밋 뒤 outbox 기록기(`NotificationEventHandler`)가 알림 1건마다 쿼리 3개(사용자, dedup, 알림 설정)를 실행하는 기존 공통 구조라 알림 수가 다르면 탈퇴 동작과 무관하게 차이가 남(실측 18 대 24). intent 기준 9는 탈퇴 집합 동작의 쿼리만 대상. 통계는 컨텍스트 전체 값이고 outbox 발송기가 2초마다 돌아 잡음은 더하기만 함, 실제 N+1은 매번 차이 | 메인 설계자 |
| 2026-12-03 | REQ-006 | 롤백 실패 주입: 브로드캐스터 빈 교체 대신 컨텍스트 리스너가 그 회원의 `MEMBER_LEFT` 방 이벤트(브로드캐스터가 발행)에서 예외. 복구는 `restoreIfWithdrawn` (private) 대신 같은 엔티티 변경 `user.restore()` 를 트랜잭션에서 호출 | 캐시된 테스트 컨텍스트를 그대로 쓰기 위함, 실패 위치는 같은 마지막 단계 | 메인 설계자 |
| 2026-12-03 | REQ-009 | `PartyAggregateDeadlockDockerTest` 의 멈춤 지점 SQL 접두사를 `delete cp1_0 from chat_participant` 로 변경(기대 결과 그대로, 통과) | 새 탈퇴 경로가 참가자 행을 사용자와 방을 거친 일괄 JPQL 삭제로 지워 MySQL 다중 테이블 삭제문이 됨. 동작이 아니라 하네스 일치 문제 | 메인 설계자 |
| 2026-12-03 | REQ-001, REQ-006 | 단위 테스트 추가: `PartyExitEventsTest` (탈퇴 API와 회원 탈퇴의 채팅 정리, 알림 발행), `PartyExitServiceTest` (AT-006-U 409 분기, 강퇴된 파티 제외와 대기 신청 일괄 삭제). leave 케이스를 뺀 `BanMemberAndLeavePartyTest` 는 `BanMemberTest` 로 이름 변경 | 남은 내용이 강퇴뿐이라 이름을 맞춤 | 메인 설계자 |
| 2026-12-03 | REQ-010 | `docs/spec/feature-gap.md` 1-2를 남은 차이(채팅 파티장 변경 이벤트)로 줄이고 부록 A에 완료 근거 추가 | `HostLeaveNotAllowedException` 을 가리키던 문서가 사실과 달라짐 | 메인 설계자 |
| 2026-12-03 | 확정 인터페이스, 처리 흐름 | 메서드 이름을 구현에 맞춤: `findPartyIdsByUserIdAndMemberStatus`, `deleteAllByPartyIdIn`, 채팅방은 기존 `findAllWithPartyByPartyUuidIn` 과 `deleteAllByIdIn`, `removeParticipantRows` 와 `revokeAccess` 분리, 역할 변경은 `leave(successor)` 하나(`protected set`), `PartyRepository`, `PostRepository` 의 `deleteAllByIdIn` 명시 , `exitParties` → `PartyExitProcessor.exit`, `PlanCopy.forNewHost(source, cut, newOwner)` 인자 순서 | V-r1-03: 구현 중 바뀐 이름이 spec에 남아 있었음. 동작 차이 없음. `promoteToHost`/`demoteToMember` 는 detekt `TooManyFunctions` 상한 때문에 하나로, 접속 해제는 회원 탈퇴가 부르지 않도록 분리, 채팅방은 party fetch가 필요해 기존 메서드 재사용 | 메인 설계자 |
| 2026-12-03 | REQ-005 | 종료 파티 고정 데이터에 완료 스냅샷을 넣고 AT-005와 AT-006에서 탈퇴 뒤 그대로인지 확인 | V-r1-02 | 메인 설계자 |

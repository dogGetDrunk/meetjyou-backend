# Spec

## 요구사항

### REQ-001 탈퇴 API 위임 시 대기 신청 안 읽음 초기화

- 요구사항: 탈퇴 API로 파티장이 위임되면 그 파티의 PENDING 신청 전부 `hostRead = false`
- 수용 기준: 전 파티장이 `POST /notification-center/received-applications/read` 로 읽음 처리한 뒤 탈퇴하면, 새 파티장의 `countUnreadPendingRequestsForHost` 가 그 신청 수(1)를 셈
- 수용 테스트 ID: AT-001
- 테스트: `PartyExitIntegrationTest` 의 "탈퇴 API를 부르면 (AT-001)" 고침. 탈퇴 전에 전 파티장이 읽음 API 호출(사전 조건으로 안 읽음 0 확인), 탈퇴 뒤 새 파티장 안 읽음 1 단언 추가. 같은 위임 시나리오를 이미 끝까지 실행하는 테스트라 새 테스트 불필요

### REQ-002 회원 탈퇴 위임 시 대기 신청 안 읽음 초기화

- 요구사항: 회원 탈퇴로 위임될 때도 REQ-001과 같음(같은 `PartyExitProcessor`)
- 수용 기준: 탈퇴 회원이 읽음 API를 부른 뒤 탈퇴하면, 위임된 파티의 PENDING 신청이 새 파티장 기준 안 읽음 1
- 수용 테스트 ID: AT-006
- 테스트: `WithdrawalPartyExitIntegrationTest` 의 AT-006 고침. 탈퇴 전 읽음 API 호출, 탈퇴 뒤 새 파티장 안 읽음 1 단언 추가

### REQ-003 쿼리 수 유지

- 요구사항: 대기 신청 잠금은 기존 배치 쿼리 한 번(삭제 파티와 위임 파티를 함께 대상)으로, 파티 수와 무관한 쿼리 수 유지
- 수용 기준: 1벌과 2벌 탈퇴의 쿼리, 엔티티, 컬렉션 조회 수가 같음
- 수용 테스트 ID: AT-007
- 테스트: `WithdrawalPartyExitIntegrationTest` 의 쿼리 수 테스트 그대로

## 확정 인터페이스

### API 시그니처·DTO

- 변경 없음
- `UserParty` 메서드 추가 없음: 위임에서 기존 공개 필드 `hostRead` 를 `false` 로 직접 설정(detekt `TooManyFunctions` 상한 11)
- `PartyExitProcessor`: `lockPending(plan)` 헬퍼가 삭제 파티와 위임 파티의 PENDING 신청을 한 번에 잠그고 삭제 파티 몫과 위임 파티 몫으로 나눔. 사용자 배치 로딩은 삭제 파티 신청자만 대상(위임 파티 신청자는 알림 대상 아님)
- 잠금 순서: party → JOINED membership → PENDING membership → post(기존과 같음). 위임 파티의 PENDING 행은 이 트랜잭션에서 처음 읽는 행이라 refresh 없는 배치 잠금 규칙 충족

### DB 스키마

- 변경 없음

## 마일스톤

1. `PartyExitProcessor` 변경
2. AT-001, AT-006 테스트 고침
3. `.claude/rules/party.md` 위임 규칙 문장 갱신
4. 전체 테스트, dockerTest(Docker 가능 시), gate

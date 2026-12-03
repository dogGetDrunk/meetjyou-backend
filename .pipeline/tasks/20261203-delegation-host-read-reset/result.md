# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 파티장 위임(탈퇴 API, 회원 탈퇴) 때 그 파티의 대기 중 신청을 새 파티장 기준 안 읽음(`host_read = false`)으로 되돌림
- 전 파티장이 알림센터에서 읽은 신청도 새 파티장 알림센터 목록에서 안 읽음으로 보이고 안 읽음 배지(`countUnreadPendingRequestsForHost`)에 잡힘

## 변경 내용

- `PartyExitProcessor`: `lockPending(plan)` 헬퍼 추가. 삭제 파티만 대상이던 PENDING 배치 잠금(`lockAllByPartyUuidInAndMemberStatus`)을 위임 파티까지 넓히고, 결과를 삭제 파티 몫(신청자 알림, 사용자 배치 로딩)과 위임 파티 몫(`hostRead = false`)으로 나눔
  - 잠금 순서 party → JOINED membership → PENDING membership → post 유지
  - 쿼리 수: 삭제 파티 없이 위임만 있는 탈퇴는 PENDING 잠금 쿼리 1회가 새로 실행됨(파티 수와 무관한 고정 1회)
- `.claude/rules/party.md`: "Pending requests stay as they are, read flags included" → 위임 시 안 읽음으로 바뀐다는 문장으로 갱신
- 테스트 지원: `PartyExitProbe.markReceivedApplicationsRead(host)` (알림센터 받은 신청 읽음 API 호출)
- 테스트 수(base와 비교, 없으면 0): 추가 0, 고침 2, 합침 0, 삭제 0
  - 고침: `PartyExitIntegrationTest` AT-001(탈퇴 API 위임), `WithdrawalPartyExitIntegrationTest` AT-006(회원 탈퇴 위임). 탈퇴 전 전 파티장이 읽음 API 호출, 탈퇴 뒤 새 파티장 안 읽음 1 단언
  - 수정 전 코드에서 두 테스트 모두 `expected:<1L> but was:<0L>` 로 실패 확인(결함 재현), 수정 후 통과

## 비평 결정

- S 태스크라 비평 생략

## 구현 후 검증

- S 태스크라 생략

## gate 근거

- `agent-pipeline gate` exit 0, run `20261203T124405Z-689fa193`, 2026-12-03T12:44:05Z 시작, 230.2초, 커밋 `8df212746560c7489847e5c7bace0848fcd3fa3e`, `./gradlew test build` 통과(재사용 아님)
- 첫 gate는 detekt `TooManyFunctions`(`UserParty` 함수 11개 상한)로 실패 → 아래 결정으로 해소
- `./gradlew dockerTest` 는 로컬 Docker 데몬이 없어 미실행

## 핵심 결정과 기각한 대안

- 기존 배치 잠금 쿼리 대상 확대 채택. 기각: 위임 파티 대상 bulk JPQL UPDATE(쿼리 1개 추가, 영속성 컨텍스트와 어긋날 여지), 파티장별 읽음 기록 테이블(파티장이 바뀌는 경로가 위임 하나뿐이라 과설계)
- intent 포함 범위의 "`UserParty` 에 안 읽음 메서드 추가"는 하지 않음. detekt `TooManyFunctions` 상한에 걸려 기존 공개 필드 `hostRead` 를 직접 설정. baseline 추가는 프로젝트 규칙상 금지, `markHostRead` 시그니처 변경은 범위 밖 호출처까지 건드려 기각(`spec-changelog.md`)

## 남은 후속 작업

- dockerTest(MySQL 잠금 테스트)는 로컬 미실행. 위임 경로가 위임 파티의 PENDING 행을 추가로 잠그므로 CI의 dockerTest 결과 확인 필요

# 결과

> 태스크 PR 전에 태스크 세션이 작성. 포트폴리오와 회고 재료.

## 결과 요약

- 진행 중 파티의 파티장이 나가면 가장 먼저 수락된 파티원이 자동으로 파티장이 되고, 파티 계획서는 파티 기간만 담은 메모 없는 새 파티장 소유 사본으로 바뀜
- 파티장 혼자인 진행 중 파티는 탈퇴 시 하위 데이터째 삭제되고 대기 신청자에게 `PARTY_DELETED` 푸시, 종료된 파티는 역할과 무관하게 탈퇴만 됨
- 회원 탈퇴 한 번에 모든 JOINED 파티를 같은 규칙으로 나가고 내 대기 신청을 지움, 한 트랜잭션이라 중간 실패 시 전부 롤백, 철회해도 되돌리지 않음
- 파티 탈퇴 API와 회원 탈퇴가 같은 집합 단위 처리(`PartyExitProcessor`)를 써서 파티 수와 무관하게 쿼리 수가 고정

## 변경 내용

- 새 탈퇴 경로: `PartyExitService` (API와 회원 탈퇴 진입점), `PartyExitProcessor` (분류, 일괄 잠금, 탈퇴와 위임), `PartyPlanHandover` (계획서 사본 교체), `PartyBulkDeleter` (혼자 남은 파티 일괄 삭제), `PartyExitEvents` (모든 쓰기 뒤 채팅 정리와 알림), `HostSuccession`, `PlanCopy`
- `UserParty.role` 은 `leave(successor)` 에서만 바뀜(파티당 HOST 행 1개), `PartyService.leaveParty` 와 `HostLeaveNotAllowedException`, `PARTY_HOST_LEAVE_NOT_ALLOWED` 삭제
- 일괄 잠금(`PartyRowLock.lockAllByIdIn`, `UserPartyRowLock` 두 개, `PostRowLock.lockAllByPartyUuidIn`)과 즉시 실행 일괄 삭제 쿼리, 새 알림 종류 `PARTY_HOST_DELEGATED`, `PARTY_DELETED`, 409용 `ConcurrentRequestConflictException`
- `UserService.withdrawUser` 가 같은 트랜잭션에서 `exitAllParties` 호출
- 규칙 문서: `party.md`, `user.md`, `post-plan.md`, `docs/spec/feature-gap.md`
- 테스트 수(base와 비교, 없으면 0): 추가 28, 고침 4, 합침 2, 삭제 1
  - 추가: `PartyExitIntegrationTest` 9, `WithdrawalPartyExitIntegrationTest` 5, `WithdrawalPartyExitFreshReadDockerTest` 2, `HostSuccessionTest` 3, `PlanCopyTest` 3, `PartyExitEventsTest` 4, `PartyExitServiceTest` 2
  - 고침: `UserServiceTest` 회원 탈퇴 케이스(호출 검증 추가), `PartyAggregateDeadlockDockerTest` 멤버 탈퇴 ↔ 파티 삭제(호출 대상과 멈춤 SQL), `ErrorCodeStatusTest` (코드 행 삭제), `UserUniqueRaceDockerTest` (생성자 인자)
  - 합침: `BanMemberAndLeavePartyTest` 의 일반 멤버 탈퇴와 LEFT 재시도 → `PartyExitIntegrationTest` (남은 강퇴 케이스 파일은 `BanMemberTest` 로 이름 변경)
  - 삭제: "HOST 탈퇴 시 예외" (승인된 범위가 그 동작을 없앰)

## 비평 결정

- 1라운드 11건: 수용 9, 기각-감수 1(C-r1-05 이미지 고아, 사람 승인), 기각-범위 1(C-r1-11 대기 신청 읽음 표시, 사람 승인)
- 영향이 컸던 것: C-r1-01 회원 탈퇴 잠금 순서를 intent 순서(파티 → 멤버십)로 되돌리고 스냅샷 뒤 승인은 409, C-r1-06 삭제 사슬 전부 즉시 실행 JPQL, C-r1-07 이벤트를 모든 쓰기 뒤로 고정
- 비평자와 설계자가 같은 회사 모델(다른 회사 모델 미배정)

## 구현 후 검증

- 1라운드(커밋 5e0a2b3, 재시도 1회): 첫 실행은 검증 중 내가 추적 파일(`result.md`)을 고쳐 엔진이 중단, 같은 커밋으로 다시 실행(effort xhigh)
  - 항목 3건 모두 수용: V-r1-01 `deleteParty` 쪽 역방향 주석 누락, V-r1-02 종료 파티 완료 스냅샷 불변을 확인하는 테스트 없음, V-r1-03 spec 인터페이스 이름이 구현과 다름(동작 차이 없음)
  - 같은 종류로 고침: 종료 파티 고정 데이터 전부에 스냅샷, spec의 모든 메서드 이름을 코드와 대조(커밋 c5ee57a)
- 2라운드(커밋 c2e839f): 세 항목 종결 확인, `No defects found.`

## gate 근거

- `agent-pipeline gate`: `./gradlew test build` 통과, 단위와 통합 1054개 실패 0, detekt와 Konsist 통과
- MySQL dockerTest 전체(로컬 Docker): 31개 클래스 190개 통과, 새 `WithdrawalPartyExitFreshReadDockerTest` 와 고친 `PartyAggregateDeadlockDockerTest` 포함

## 에픽 기준 결과

| 기준 | 에픽 버전 | 이 태스크 몫 | 결과 | 근거 |
|---|---|---|---|---|
| G3 | 1 | 위임 직후 새 파티장 가능, 전 파티장 거절 | 확인됨 | `PartyExitIntegrationTest` AT-003: 실제 탈퇴 API로 위임 뒤 새 파티장의 모집글 수정, 상태 변경, 삭제 2xx, 전 파티장 403 |
| G4 | 1 | 전부 | 확인됨 | AT-001(후임 선정, 대기 신청 유지, 알림은 후임만), AT-004(혼자면 삭제와 대기 신청자 푸시), AT-005(종료 파티 탈퇴만), `HostSuccessionTest` |
| G5 | 1 | 전부 | 확인됨 | AT-002 네 경우(일부 겹침 사본, 겹침 없음 연결 끊김, 계획서 없음, 다른 사람 소유 그대로), `PlanCopyTest` |
| G6 | 1 | 전부 | 확인됨 | `WithdrawalPartyExitIntegrationTest` (네 종류 파티 연쇄, 내 신청 삭제, 마지막 단계 실패 롤백, 복구 뒤 유지, 빈 입력), `WithdrawalPartyExitFreshReadDockerTest` |

## 핵심 결정과 기각한 대안

- 집합 단위 처리(B, 사람 결정): 회원 탈퇴가 파티마다 단일 탈퇴를 반복 호출하는 A안은 코드가 가장 적지만 반복문 안 쿼리 규칙 위반과 잠금 순서 분산 → 기각. 실측으로 종류별 1개와 2개 파티의 쿼리 수가 같음(탈퇴 동작 18개)
- 회원 탈퇴 잠금: 내 멤버십을 먼저 잠그면 구현은 단순하지만 승인된 잠금 순서(파티 → 멤버십)와 어긋나 강퇴와 새 교착 → 파티 id 일반 조회, 파티 잠금, 내 멤버십 잠금 순서로 바꾸고 스냅샷 뒤 승인된 파티는 409로 재시도시킴(드문 겹침, 프로젝트 동시성 규칙)
- 계획서 사본: 원본을 새 파티장에게 넘기는 안은 전 파티장의 다른 날 일정과 메모가 노출됨 → 파티 기간만, 메모 없는 사본(사람 결정 "파티 기간만", "뺌"). 겹침 없으면 연결 해제
- 혼자 남은 파티장: 탈퇴 거절(정의서 초안)은 회원 탈퇴를 막게 됨 → 진행 중 파티는 삭제, 종료 파티는 기록으로 남김
- 테스트 쿼리 수 측정: outbox 기록기가 알림마다 쿼리 3개를 쓰는 기존 구조라 양쪽 알림 수를 같게 맞춰 비교(spec-changelog)

## 남은 후속 작업

- 삭제된 파티와 모집글의 이미지 객체가 Object Storage에 남음(기존 `deleteParty` 와 같은 결함, C-r1-05)
- 채팅방 파티장 변경 이벤트 없음(intent 제외 범위, `feature-gap.md` 1-2로 남김)
- 비평과 검증이 설계자와 같은 회사 모델로 돌았음

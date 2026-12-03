# Spec

## 요구사항

### REQ-001 정리 대상의 `user_party` 행 전부 삭제

- 요구사항: `WithdrawnUserPurgeService.purge` 가 재확인한 대상 id로 `user_party` 행을 상태와 역할에 관계없이 일괄 삭제
- 수용 기준: 대상의 REJECTED, LEFT, BANNED 행과 종료된 파티의 HOST LEFT 행이 사라짐. 같은 파티의 다른 회원 행, 유예 중 회원의 행은 남음 (intent 성공 기준 1, 4)
- 수용 테스트 ID: AT-001 (통합), AT-004 (단위)
- 테스트: 새 통합 테스트 `WithdrawnUserPurgeIntegrationTest`. 기존 통합 테스트(`WithdrawnUserVisibilityIntegrationTest`)는 파티, 계획서 시드가 없고 공개 범위가 주제라 다른 행동을 섞게 됨. 단위는 기존 `WithdrawnUserPurgeServiceTest` 두 케이스를 고침

### REQ-002 연결되지 않은 계획서와 장소 삭제

- 요구사항: 대상이 소유하고 `party.plan_id`, `post.plan_id` 어디서도 참조되지 않는 계획서 id를 한 번에 읽고, 그 `marker` 를 일괄 삭제한 뒤 계획서를 일괄 삭제
- 수용 기준: 미연결 계획서와 장소가 사라짐. 종료된 파티와 그 모집글에 연결된 계획서와 장소, 그 연결은 남음. 다른 회원과 유예 중 회원의 계획서는 남음 (intent 성공 기준 2, 3, 4)
- 수용 테스트 ID: AT-002 (통합), AT-004 (단위)
- 테스트: AT-001과 같은 새 통합 테스트의 같은 시나리오(한 번의 정리로 삭제와 유지를 함께 확인), 단위는 위와 같음

### REQ-003 쿼리 수 일정

- 요구사항: 추가한 삭제는 반복문 안 쿼리 없이 대상 id 목록 단위 일괄 쿼리
- 수용 기준: 각 종류(REJECTED, LEFT, BANNED 행, 미연결 계획서, 연결 계획서)를 하나씩 가진 회원과 둘씩 가진 회원의 정리 쿼리 실행 수와 엔티티, 컬렉션 로딩 수가 같음 (intent 성공 기준 5)
- 수용 테스트 ID: AT-003
- 테스트: 새 통합 테스트. 기존 `WithdrawalPartyExitIntegrationTest` 의 측정 방식(Hibernate statistics, 같은 context 설정으로 캐시 공유, 잡음 시 최대 3회 재측정)을 따름. 정리 서비스의 쿼리 수를 재는 기존 테스트는 없음

### REQ-004 기존 정리 동작 유지

- 요구사항: 기존 삭제(소셜 계정, 설정, 토큰, 알림 설정, 멱등 키), 대상 재확인, 익명화, 반환값 불변
- 수용 기준: 기존 단위, 통합 테스트가 그대로 통과 (intent 성공 기준 5)
- 수용 테스트 ID: AT-004
- 테스트: 기존 `WithdrawnUserPurgeServiceTest`(고침: 새 삭제 호출 검증 추가, 대상 없으면 새 삭제도 호출 안 함), `WithdrawnUserVisibilityIntegrationTest`, `WithdrawnUserPurgeSchedulerTest` 그대로

### REQ-005 규칙 문서

- 요구사항: `.claude/rules/user.md` Purge 항목에 `user_party` 전부와 미연결 계획서 삭제, 연결 계획서는 결정 보류로 유지를 적음
- 수용 기준: 문서와 코드의 삭제, 유지 목록 일치 (intent 성공 기준 6)
- 수용 테스트 ID: 없음 (문서, 자체 리뷰로 확인)

## 확정 인터페이스

### 레포지토리

- `UserPartyRepository.deleteAllByUserIdIn(userIds: Collection<Long>): Int`
  - `@Modifying(flushAutomatically = true) delete from UserParty up where up.user.id in :userIds`
- `PlanRepository.findUnlinkedIdsByOwnerIdIn(ownerIds: Collection<Long>): List<Long>`
  - `select p.id from Plan p where p.owner.id in :ownerIds and not exists (select 1 from Party pa where pa.plan = p) and not exists (select 1 from Post po where po.plan = p)`
- `PlanRepository.deleteAllByIdIn(ids: Collection<Long>): Int` (`@Modifying(flushAutomatically = true)`)
- `MarkerRepository.deleteAllByPlanIdIn(planIds: Collection<Long>): Int` (`@Modifying(flushAutomatically = true)`)
  - `MarkerRepository` 의 기존 주석(일괄 삭제 + 같은 키 insert 데드락)은 `replaceMarkers` 경로 얘기. 정리 대상 계획서는 소유자만 수정할 수 있는데 소유자는 탈퇴(DELETED, 토큰 폐기)라 동시 수정 없음 → 일괄 삭제 안전. 주석으로 남김
- 계획서 id가 비면 장소, 계획서 삭제 쿼리를 생략 (빈 `IN ()` 회피)

### 서비스

- `WithdrawnUserPurgeService` 생성자에 `UserPartyRepository`, `PlanRepository`, `MarkerRepository` 추가
- `purge` 의 순서: 소셜 계정 → 설정 → 토큰 → 알림 설정 → 멱등 키 → `user_party` → 미연결 계획서 장소 → 미연결 계획서 → 익명화. 함수 본문 30줄 상한을 넘지 않도록 파티, 계획서 삭제를 private 헬퍼(`deletePartyRecordsAndUnlinkedPlans`)로 분리
- 동시성: 미연결 판정과 삭제 사이에 다른 요청이 그 계획서를 연결할 수 없음(연결은 소유자 본인만, 저장된 계획서 재전송은 이미 연결된 경우뿐). 만에 하나 연결되면 FK 위반으로 정리 트랜잭션 전체가 롤백되고 다음 날 재시도 → 데이터 손상 없음

### DB 스키마

- 변경 없음

## 마일스톤

1. 레포지토리 메서드와 서비스 변경, 단위 테스트 고침
2. 통합 테스트 (`PartyExitSeeder.member` 에 REJECTED, BANNED 상태 지원 추가)
3. 규칙 문서
4. gate

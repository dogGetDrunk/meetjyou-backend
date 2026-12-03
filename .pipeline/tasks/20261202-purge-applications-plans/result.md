# 결과

## 결과 요약

- 완전 탈퇴 정리(`WithdrawnUserPurgeService.purge`)가 같은 트랜잭션에서 그 회원의 `user_party` 행 전부(REJECTED, LEFT, BANNED)와 파티와 모집글 어디에도 연결되지 않은 계획서와 장소를 일괄 삭제
- 종료된 파티와 그 모집글에 연결된 계획서는 팀 결정 전까지 유지 (사람 결정 "추후 결정", 2026-12-03)
- 에픽 G12 충족, 스키마 변경 없음

## 변경 내용

- `user/WithdrawnUserActivityPurger.kt` (새 컴포넌트, `@Transactional(propagation = MANDATORY)`): `user_party` 일괄 삭제 → 미연결 계획서 id 조회 한 번 → 장소 일괄 삭제 → 계획서 일괄 삭제. id가 없으면 장소, 계획서 삭제 생략
- `user/WithdrawnUserPurgeService.kt`: 멱등 키 삭제 다음, 익명화 전에 위 컴포넌트 호출
- 레포지토리: `UserPartyRepository.deleteAllByUserIdIn`, `PlanRepository.findUnlinkedIdsByOwnerIdIn`(`party.plan`, `post.plan` NOT EXISTS), `PlanRepository.deleteAllByIdIn`, `MarkerRepository.deleteAllByPlanIdIn` (일괄 삭제가 안전한 이유를 주석으로: 소유자만 장소를 고치는데 정리 대상 소유자는 탈퇴 상태)
- `.claude/rules/user.md` Purge 항목: 삭제 목록과 연결 계획서 유지, 그 계획서에 남는 메모
- 테스트 지원: `PartyExitSeeder.member` 가 REJECTED, BANNED 상태를 만듦 (기존 호출부는 이 상태를 쓰지 않아 영향 없음)
- 테스트 수(base와 비교, 없으면 0): 추가 4, 고침 2, 합침 0, 삭제 0
  - 추가: `WithdrawnUserActivityPurgerTest` 2 (삭제 순서, 미연결 계획서 없을 때 생략), `WithdrawnUserPurgeIntegrationTest` 2 (AT-001과 AT-002 삭제와 유지, AT-003 JDBC 문장 수 일정)
  - 고침: `WithdrawnUserPurgeServiceTest` 2 (정리 대상이면 새 컴포넌트 호출, 대상 없으면 호출 안 함)

## 비평 결정

- S 태스크라 생략 (선택 사항, intent 승인 때 고지)

## 구현 후 검증

- S 태스크라 생략 (선택 사항, intent 승인 때 고지)
- 대신 한 확인: AT-003이 반복문 쿼리를 잡는지 변형 시험. 장소 삭제를 계획서마다 도는 반복문으로 바꿔 실행
  - Hibernate `queryExecutionCount` 로 셀 때는 변형이 통과(일괄 `executeUpdate` 는 이 카운터에 안 잡힘) → 테스트가 무력했음
  - `prepareStatementCount` 로 바꾼 뒤 같은 변형에서 실패 확인, 원래 코드에서 통과

## gate 근거

- `agent-pipeline gate` run `20261203T002350Z-b55facb3`, 2026-12-03T00:23:50Z ~ 00:25:35Z (약 1분 45초), 커밋 `85dc7bc`, tests passed
- `./gradlew test build`: 1058 tests, 실패 0, 건너뜀 0, detekt 통과
- 최종 gate: run `20261203T002622Z-33e5227c`, 2026-12-03T00:26:22Z, 1.7초, 커밋 `59207c7`, exit 0. 코드가 같아 위 run `20261203T002350Z-b55facb3`(103.2초, 커밋 `85dc7bc`)의 통과를 재사용(이후 변경은 태스크 폴더 문서뿐)
- 앞선 두 실행(`20261203T002309Z-5a50da64`, `20261203T002332Z-475b0c24`)은 detekt `MaxLineLength` 로 실패, 줄 정리 후 통과

## 핵심 결정과 기각한 대안

- `user_party` 삭제 범위 = 남은 행 전부 (사람 결정, 2026-12-03 "남은 행 전부 (추천)")
  - 근거: 정리 후 같은 소셜 계정의 재가입은 새 user id라 BANNED 행이 아무것도 막지 못함. 종료된 파티의 HOST LEFT 행을 읽는 코드 없음
  - 기각: REJECTED만(원문 문구에 가장 가깝지만 읽는 곳 없는 참여 이력을 남김), REJECTED와 LEFT(BANNED를 남기지만 지금은 차단 효과 없음)
- 종료된 파티 연결 계획서 = 이번엔 손대지 않음 (사람 결정, 2026-12-03 "추후 결정")
  - 기각(보류): 연결을 끊고 삭제. 스냅샷은 남지만 종료된 파티 응답의 `planUuid` 가 null로 바뀌고 11/24 팀 결정 문구보다 넓음
- 삭제 로직을 서비스의 private 헬퍼 대신 별도 컴포넌트로
  - 이유: 레포지토리 3개를 더하면 생성자 파라미터 8개로 detekt `LongParameterList`(기본 7) 초과, baseline 추가 금지
  - 기각: baseline 추가(규칙 위반), detekt 상한 완화(전역 영향)
- 미연결 판정과 삭제 사이 경쟁: 별도 잠금 없음
  - 이유: 계획서 연결은 소유자 본인만 가능한데 정리 대상은 탈퇴 상태(토큰 폐기). 만에 하나 연결되면 FK 위반으로 정리 전체가 롤백되고 다음 날 재시도라 데이터 손상 없음

## 에픽 기준 결과

- 에픽 `20261202-party-first-withdrawal` v1

| id | 몫 | 결과 | 근거 |
|---|---|---|---|
| G12 | 전부 | 확인됨 | `WithdrawnUserPurgeIntegrationTest` AT-001, AT-002 실제 실행(H2): 정리 대상의 REJECTED, LEFT, BANNED, 종료된 파티 HOST LEFT 행 0건, 미연결 계획서와 장소 삭제, 연결 계획서와 연결 유지, 다른 회원과 유예 중 회원 데이터 유지. gate run `20261203T002350Z-b55facb3` 통과 |

## 남은 후속 작업

- **팀 결정 필요**: 종료된 파티와 그 모집글에 연결된 탈퇴 회원 계획서 처리. 지금은 원본이 남고 계획서 메모와 장소 메모가 그대로이며, 관리자 API `GET /plans/user/{userUuid}` 로 읽힘. 화면은 완료 스냅샷만 쓰고 원본은 응답의 `planUuid` 로만 노출
- **다른 테스트의 같은 사각지대**: `WithdrawalPartyExitIntegrationTest` AT-007(host-auto-delegation)도 `queryExecutionCount` 로 쿼리 수를 비교함. 그 경로의 일괄 삭제와 일괄 UPDATE(`@Modifying`)를 반복문으로 바꿔도 잡지 못할 수 있음. 이 태스크 범위 밖이라 고치지 않음, `prepareStatementCount` 로 바꾸는 별도 작업 권장
- MySQL에서의 실행은 확인하지 않음(H2 통합 테스트만). JPQL `NOT EXISTS` 와 일괄 DELETE라 방언 차이는 작다고 봄

# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-17 | 전체 | 첫 초안(주인 칸 비우기, `plan.owner_id` nullable)을 P1 구조(파티 계획서 별도 엔티티 `party_plan`, `party_plan_marker`, `party.plan_id`, `post.plan_id`, `party.plan_snapshot` 삭제)로 다시 씀 | 사람 결정 P1(decisions.md 표 밖 줄) | 메인 설계 세션 |
| 2026-12-17 | REQ-001, REQ-002, REQ-003, REQ-004 | 비평 C-r1-01~06 반영: 옛 칸 삭제를 다음 마이그레이션으로 미룸(expand/contract), 파티 계획서 기간과 마커 교체 규칙, `/plans` 접근 불가 통합 테스트, 모집글 수정의 계획서 존재 판단, 관리자 조회 테스트, `ApiErrorDocs` 허용 목록 수정 | decisions.md 비평 표 | 메인 설계 세션 |
| 2026-12-17 | REQ-002 | 다른 계획서로 바꿀 때 모집글 `isPlanPublic` 을 비공개로 바꾸지 않고 유지(요청값, 없으면 현재값, 없으면 비공개) | 초안이 '오늘 규칙'을 잘못 적음: 지금도 계획서 교체 시 공개 여부를 유지하고(`UpdatePartyPlanSyncTest` 기존 케이스) 의도 범위에 이 규칙 변경이 없음 | 메인 설계 세션 |
| 2026-12-17 | REQ-001, REQ-002, REQ-004 | 파티 계획서 읽기를 새 컴포넌트 `PartyPlanReader` 로 모음(`PartyService`, `PostService`, `PartyInfoService` 가 공용), `Post.followPartyPlan` 이름 유지 | 세 서비스가 같은 조회와 응답 조립을 반복하지 않게 하고, 단위 테스트가 mockk 스텁 대신 메모리 대역(`FakePartyPlanReader`)을 쓰게 함: 여러 스펙의 `clearAllMocks()` 가 스텁을 지움 | 메인 설계 세션 |
| 2026-12-17 | REQ-003 | 장소 교체 본문을 맨 목록이 아니라 개인 경로와 같은 `ReplaceMarkersRequest {markers}` 로, `UpdatePartyPlanRequest` 위치를 `party/plan` 으로 | 같은 검증(200개 상한, 항목 검증)을 그대로 재사용하고 앱이 두 경로에 같은 본문을 보냄 | 메인 설계 세션 |
| 2026-12-17 | REQ-002, REQ-003 | 파티장 위임 시나리오는 새 통합 테스트가 아니라 기존 `PartyExitIntegrationTest` 변경으로 증명, 모집글 생성 응답과 내 파티 목록의 `planUuid` 확인을 새 통합 테스트에 추가 | 시험 선택 규칙(기존 테스트 우선): 위임은 이미 HTTP로 도는 기존 테스트가 있음 | 메인 설계 세션 |
| 2026-12-18 | REQ-001, REQ-003 | 파티 계획서 저장소 메서드 이름에서 밑줄 제거(`findByPartyUuid` 등), 쓰기 잠금 순서(파티 → 현 파티장 확인 → 완료 확인 → 파티 계획서)를 `PartyPlanWriteLock` 컴포넌트로 분리 | detekt `FunctionNaming`, `ThrowsCount`, `LongParameterList`: 밑줄 이름은 기존 저장소만 기준선에 묶여 있고 새 코드에 늘리지 않음, 잠금과 검사를 한곳에 모아 서비스 생성자와 함수당 throw 수를 줄임 | 메인 설계 세션 |
| 2026-12-18 | REQ-001 | 부하 테스트 데이터 도구(시드, 정리, 스키마 검사)와 그 dockerTest, `docs/ops/loadtest-data.md` 에 파티 계획서 두 테이블 반영. 모집글 목록 정렬 dockerTest의 예시 경로를 `plan.title` 에서 `party.place.name` 으로 | 새 외래키를 모르는 스키마 검사가 정리를 거부하고, 모집글에 계획서 연결이 없어져 `plan.title` 정렬은 없는 필드(400)가 됨. 초안의 변경 파일 목록에서 빠졌던 부분 | 메인 설계 세션 |
| 2026-12-18 | 확정 인터페이스 | 파티 계획서 장소 교체 경로의 본문을 `ReplaceMarkersRequest { markers }` 로 고침(REQ-003과 같게) | V-r1-03: 2026-12-17 REQ-003 변경 때 확정 인터페이스 줄을 함께 고치지 않아 spec 안에서 본문 형식이 엇갈림. 코드와 테스트는 감싼 형식 | 메인 설계 세션 |

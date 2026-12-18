# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-17 | 전체 | 첫 초안(주인 칸 비우기, `plan.owner_id` nullable)을 P1 구조(파티 계획서 별도 엔티티 `party_plan`, `party_plan_marker`, `party.plan_id`, `post.plan_id`, `party.plan_snapshot` 삭제)로 다시 씀 | 사람 결정 P1(decisions.md 표 밖 줄) | 메인 설계 세션 |
| 2026-12-17 | REQ-001, REQ-002, REQ-003, REQ-004 | 비평 C-r1-01~06 반영: 옛 칸 삭제를 다음 마이그레이션으로 미룸(expand/contract), 파티 계획서 기간과 마커 교체 규칙, `/plans` 접근 불가 통합 테스트, 모집글 수정의 계획서 존재 판단, 관리자 조회 테스트, `ApiErrorDocs` 허용 목록 수정 | decisions.md 비평 표 | 메인 설계 세션 |
| 2026-12-17 | REQ-002 | 다른 계획서로 바꿀 때 모집글 `isPlanPublic` 을 비공개로 바꾸지 않고 유지(요청값, 없으면 현재값, 없으면 비공개) | 초안이 '오늘 규칙'을 잘못 적음: 지금도 계획서 교체 시 공개 여부를 유지하고(`UpdatePartyPlanSyncTest` 기존 케이스) 의도 범위에 이 규칙 변경이 없음 | 메인 설계 세션 |
| 2026-12-17 | REQ-001, REQ-002, REQ-004 | 파티 계획서 읽기를 새 컴포넌트 `PartyPlanReader` 로 모음(`PartyService`, `PostService`, `PartyInfoService` 가 공용), `Post.followPartyPlan` 이름 유지 | 세 서비스가 같은 조회와 응답 조립을 반복하지 않게 하고, 단위 테스트가 mockk 스텁 대신 메모리 대역(`FakePartyPlanReader`)을 쓰게 함: 여러 스펙의 `clearAllMocks()` 가 스텁을 지움 | 메인 설계 세션 |
| 2026-12-17 | REQ-003 | 장소 교체 본문을 맨 목록이 아니라 개인 경로와 같은 `ReplaceMarkersRequest {markers}` 로, `UpdatePartyPlanRequest` 위치를 `party/plan` 으로 | 같은 검증(200개 상한, 항목 검증)을 그대로 재사용하고 앱이 두 경로에 같은 본문을 보냄 | 메인 설계 세션 |
| 2026-12-17 | REQ-002, REQ-003 | 파티장 위임 시나리오는 새 통합 테스트가 아니라 기존 `PartyExitIntegrationTest` 변경으로 증명, 모집글 생성 응답과 내 파티 목록의 `planUuid` 확인을 새 통합 테스트에 추가 | 시험 선택 규칙(기존 테스트 우선): 위임은 이미 HTTP로 도는 기존 테스트가 있음 | 메인 설계 세션 |

# Spec 변경 로그

| 일시 | 요구사항 ID | 변경 | 이유 | 메인 설계자 |
|---|---|---|---|---|
| 2026-12-17 | 전체 | 첫 초안(주인 칸 비우기, `plan.owner_id` nullable)을 P1 구조(파티 계획서 별도 엔티티 `party_plan`, `party_plan_marker`, `party.plan_id`, `post.plan_id`, `party.plan_snapshot` 삭제)로 다시 씀 | 사람 결정 P1(decisions.md 표 밖 줄) | 메인 설계 세션 |
| 2026-12-17 | REQ-001, REQ-002, REQ-003, REQ-004 | 비평 C-r1-01~06 반영: 옛 칸 삭제를 다음 마이그레이션으로 미룸(expand/contract), 파티 계획서 기간과 마커 교체 규칙, `/plans` 접근 불가 통합 테스트, 모집글 수정의 계획서 존재 판단, 관리자 조회 테스트, `ApiErrorDocs` 허용 목록 수정 | decisions.md 비평 표 | 메인 설계 세션 |

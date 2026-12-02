이번 스프린트 태스크 + 233 진행하는 에픽 만들어줘

## Agreed before launch

- 목표: 노션 260. 맡은 기준 G7: 소유자 아닌 사람에게 내려가는 계획과 장소 목록을 파티 일정과 겹치는 날로 자름
- 에픽 `20261202-party-first-withdrawal` v1의 구성원. 기준 원문은 태스크 폴더의 `epic.md` 를 따름
- 분할은 2026-12-02 승인됨("진행해"). 이 요청에 대해 분할을 다시 제안하지 않음
- 열린 팀 결정은 에이전트가 정하지 않고 intent에 그대로 적어 사람이 정함
- Flyway 번호는 머지 직전 `origin/main` 기준으로 다시 맞춤 (승인 시점 최신 V50)
- 출처: 팀 노션 "작업" 보드 스프린트 103
- 대상 경로: `PlanService.getPlanByUuid`, `MarkerService.getMarkersByPlan`, `PostService.resolvePlanResponse`(기간은 모집글이 아니라 그 파티 기준), `PartyService.snapshotPlan`, `PartyService.getPartyByUuid` 의 스냅샷 반환, 이미 저장된 `party.planSnapshot`
- 수용 테스트 예시: 계획서 11/1~11/30, 파티 a 10/25~11/3 → 11/1~11/3, 파티 b 11/15~11/17 → 11/15~11/17
- 이 태스크가 정한 소유자 아닌 사람용 응답과 스냅샷 형태를 plan-memo-party-notice, host-auto-delegation이 따름. 스냅샷 JSON 형태를 바꾸면 옛 스냅샷이 조용히 null이 되므로 옛 행 처리와 함께
- 경계: 메모 비공개는 plan-memo-party-notice, `completeParty` 의 대기 신청 처리는 completion-auto-reject 몫
- 열린 결정: 일차 번호 기준, 겹치는 날이 없을 때 응답, 빈 날 처리, 저장된 스냅샷을 고쳐 쓸지 읽을 때 거를지, 파티 상세 스냅샷을 파티원이 아닌 사용자에게도 줄지

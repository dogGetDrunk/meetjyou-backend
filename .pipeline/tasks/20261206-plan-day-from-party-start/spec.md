# Spec

Base: `origin/main` `647b6da`. Intent approved 2026-12-06 (direction A, finish = party finish, no overlap → empty plan and empty hand-over copy).

## 요구사항

### REQ-001 Window = the party's itinerary, days counted from the party's first day

- 요구사항: `PlanPartyWindow.cut(plan, partyStart, partyFinish)` returns, for every input, `plan.copy(itinStart = partyStart, itinFinish = partyFinish, memo = null, markers = …)` where markers are those whose KST date is within both the plan's and the party's periods (`[max(plan start, party start) KST date, min(plan finish, party finish) KST date]`; markers are client-written and can lie outside their plan's own period), each with `dayNum = DAYS.between(partyStart KST date, marker KST date) + 1`, sorted by `(dayNum, idx)`. The plan's own period no longer limits the window or the numbering. Return type becomes non-null (`GetPlanResponse`); `forViewer` likewise
- 수용 기준 (intent 성공 기준 1, 2, 3 일부, 6)
  - plan starts after the party (plan 11/1~11/30, party 10/25~11/3): response 10/25~11/3, markers 11/1, 11/2, 11/3 → dayNum 8, 9, 10; for every marker, KST date of `itinStart` + `dayNum` - 1 = marker KST date
  - plan starts before the party (party 11/15~11/17): response and dayNums exactly as today (11/15~11/17, 1, 2, 3)
  - plan ends before the party ends, same-day overlap (plan 11/1~11/3 09:00, party 11/3 15:00~11/5, marker on 11/3): response 11/3 15:00~11/5, marker dayNum 1
  - no shared day, both directions (party after the plan 12/1~12/3, party before the plan 10/1~10/3): response = party period, `markers` empty, memo null, never null
  - party start near KST midnight: party starting 11/15 00:30 KST (UTC 11/14) → a marker on 11/15 is day 1; party starting 11/14 23:30 KST → a marker on 11/14 10:00 (earlier time, same date) is day 1 and a marker on 11/15 is day 2; a plan starting the same KST date as the party but later in the day numbers that date as day 1
  - marker KST date boundary (existing), same-day markers order (existing), memo dropped (existing), owner view whole (existing): unchanged
- 수용 테스트 ID: AT-001
- 테스트: `plan/PlanPartyWindowTest`
  - "파티 a 10/25~11/3": 고침 (expected period and dayNums, plus the start-date identity)
  - "파티 b 11/15~11/17": 그대로 (plan starts before → unchanged)
  - "같은 날 장소가 여러 개", "KST 자정 경계의 장소", "forViewer": 그대로
  - "겹치는 날이 없는 파티": 고침 (empty plan over the party period; adds the party-before-plan direction in the same leaf)
  - "같은 날 안에서 계획서 끝이 파티 시작보다 이른 경우": 고침 (window = party period, adds a marker on the overlapping day → day 1)
  - new: "파티 시작 시각의 KST 날짜" — no existing test varies the party start's time of day across a KST date change; the numbering origin is now the party start's KST date, so this boundary needs its own case

### REQ-002 Party plan read and party detail snapshot follow REQ-001

- 요구사항: `PartyService.getPartyPlan` no longer throws for "no shared day" (only for no plan / no readable snapshot, access denied unchanged); `resolveSnapshotView` returns the cut directly. Owner and access rules unchanged
- 수용 기준 (intent 성공 기준 3, 4)
  - JOINED member, live plan, party 10/30~12/05 (plan 11/1~11/30 starts after and ends before the party): response 10/30~12/05, live-2/16/20 → dayNum 4, 18, 22
  - JOINED member, completion snapshot, same party period: snapshot response 10/30~12/05, snap-15/17/25 → 17, 19, 27
  - no shared day: `GET /parties/{uuid}/plan` returns 200 with an empty marker list over the party period; the party detail snapshot of a completed party with no shared day is a non-null empty plan
  - no plan / no snapshot / unreadable snapshot / not allowed: unchanged (404, 404, 404, 403 / snapshot `null`)
- 수용 테스트 ID: AT-002
- 테스트: `party/PartyPlanViewTest`
  - "계획서와 파티 일정이 겹치지 않으면": 고침 (200 empty plan over the party period; same leaf also checks the completed party's detail snapshot is a non-null empty plan — the same no-overlap rule on the second path)
  - "진행 중인 파티의 계획서 조회 / JOINED 파티원이 조회하면": 고침 (party 10/30~12/05: start and finish = party, dayNums 4, 18, 22) — C-r1-01
  - "파티 상세(관리자 경로)의 스냅샷 / JOINED 파티원이 조회하면": 고침 (party 10/30~12/05 → snapshot 10/30~12/05, dayNums 17, 19, 27) — C-r1-01
  - other leaves: 그대로 (plan before the party → unchanged)
- `plan/PlanPartyWindowIntegrationTest` "계획서 11/1~11/30을 파티 a(10/25~11/3)와 파티 b…": 고침 — post a (plan after the party) now expects 10/25~11/3 and dayNums 8, 10 over HTTP, and adds the party path for party a (`GET /parties/{a}/plan` as a member or public-post viewer) with the same values

### REQ-003 Post responses follow REQ-001

- 요구사항: `PostService.resolvePlanView` keeps calling `forViewer`; with a non-null cut a public plan with no shared day is now an empty plan, not `null`
- 수용 기준 (intent 성공 기준 3, 4)
  - post list and single read with no shared day → `plan` non-null, markers empty, period = party period
  - single read, party 10/30~12/05 (plan starts after and ends before the party): plan 10/30~12/05, live-2/16/20 → 4, 18, 22 (C-r1-01)
  - plan after the party over HTTP: REQ-002's integration test (post a)
- 수용 테스트 ID: AT-003
- 테스트: `post/GetAllPostsPlanResolutionTest` "계획서와 파티 일정이 겹치지 않으면": 고침 (list and single both non-null empty, period = party). "단건으로 조회하면": 고침 (party 10/30~12/05, start, finish, dayNums). Other leaves 그대로

### REQ-004 Hand-over copy = what the party saw

- 요구사항: `PartyPlanHandover.handOver` always builds a copy from the (non-null) cut, so a leaver's plan with no shared day becomes an empty copy owned by the new host, linked to party and post (post `isPlanPublic` kept via `followPartyPlan(plan, null)`). `PlanCopy.forNewHost` unchanged in code (takes the cut's period and dayNums); doc comments updated
- 수용 기준 (intent 성공 기준 5)
  - the copy's period = party period, its markers keep the cut's dayNums, so the copy's own `itinStart` KST date + `dayNum` - 1 = marker date; cutting the copy again with the same party gives the same dayNums (the new host's full view and members' cut view match)
  - no shared day: party and post point at a new plan owned by the successor with 0 markers and the party period; post stays public; the leaver keeps the original
  - partial overlap (existing case): copy period = party period; the successor reading the saved copy as owner (`GET /plans/{copy}`) and a member reading `GET /parties/{uuid}/plan` see the same markers with the same dayNums (C-r1-03)
  - account withdrawal goes through the same `PartyPlanHandover`: a withdrawing host whose plan shares no day with the party leaves an empty copy owned by the successor, linked to party and post (C-r1-02)
- 수용 테스트 ID: AT-004
- 테스트
  - `party/PlanCopyTest`: 고침 — cut with a party that starts before the plan (plan after party), assert the date identity on the copy and that re-cutting the copy's response with the same party yields the same dayNums
  - `party/PartyExitIntegrationTest` "…일부만 겹치면": 고침 (adds copy period = party period, and owner read of the copy vs member read of the party plan: same dayNums); "…겹치지 않으면": 고침 (empty copy linked, successor owns 1 plan, post public, period = party period)
  - `user/WithdrawalPartyExitIntegrationTest`: new leaf "겹치지 않는 계획서를 가진 파티장이 탈퇴하면" — every existing withdrawal fixture's plan overlaps its party (`Mix`: plan 10/30~11/5, party 11/1~11/3), so no existing leaf can show the no-overlap outcome on this path. Existing leaves, including the 1-vs-2-party query-count comparison (both sides still create copies through the batch `saveAll`), 그대로

### REQ-005 Docs

- 요구사항: `.claude/rules/post-plan.md` (cut rule: party's itinerary, day 1 = party's first KST day, start/finish = party, no overlap → empty plan; hand-over "or are unlinked" removed), `.claude/rules/party.md` (hand-over "no overlap → both unlinked" → empty copy), `PartyController` party-plan operation description, `PlanPartyWindow`, `PlanCopy`, `PartyPlanHandover` KDoc
- 수용 기준 (intent 성공 기준 7): the texts describe the new behavior; no text still says the window is the shared days or that a hand-over unlinks
- 수용 테스트 ID: AT-005
- 테스트: none (documentation); checked in self-review and verification

### REQ-007 Frontend summary in `result.md`

- 요구사항: `result.md` lists what the frontend shared doc must now say about FE-34 (C-r1-04)
- 수용 기준 (intent 포함 범위): it states every HTTP-visible change in "확정 인터페이스": non-owner plan period = party itinerary, day 1 = party's first KST day, `GET /parties/{uuid}/plan` 404 → 200 empty for no shared day, post `plan` and party detail `planSnapshot` no longer `null` for that reason, hand-over with no shared day links an empty copy owned by the new host
- 수용 테스트 ID: AT-007
- 테스트: none (document); checked in self-review

### REQ-006 Gate

- 수용 기준 (intent 성공 기준 8): `agent-pipeline gate` passes
- 수용 테스트 ID: AT-006

## 확정 인터페이스

### API 시그니처·DTO

- `PlanPartyWindow.cut(plan: GetPlanResponse, partyStart: Instant, partyFinish: Instant): GetPlanResponse` (was nullable)
- `PlanPartyWindow.forViewer(...): GetPlanResponse` (was nullable)
- HTTP: `GET /parties/{uuid}/plan` no longer returns 404 for a plan sharing no day with the party (200 empty markers). Post `plan` and party detail `planSnapshot` are no longer `null` for that reason. `itinStart`/`itinFinish` of non-owner responses = party itinerary. Response shapes unchanged

### DB 스키마

- 없음 (no migration)

## 마일스톤

1. REQ-001 code + `PlanPartyWindowTest`
2. REQ-002~004 callers + tests
3. REQ-005 docs
4. gate, verification

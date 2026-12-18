### C-r1-01 Read-path decision order is stated but no test pins it

- **Defect:** REQ-003 sets an order: missing party → 404, then no plan → 404, then a caller who is not a JOINED member → 403. It says this matches `PartyService.getPartyPlan` (intent R5: "읽기의 판정 순서는 파티 계획서 조회와 같게 함"). No test checks the step where the two answers compete: a non-member reading a plan-less party. AT-005 adds only "계획서가 없으면 404", and its caller is a member ("adds "계획서가 없으면 404" (the only new case…)"). AT-003's new given "계획서가 없는 파티" covers only "host PUT → 404 `PLAN_NOT_FOUND`, member GET → 404".
- **Impact:** The implementation could check membership before plan existence. A non-member would then get 403 instead of 404 on a plan-less party, and every listed test would still pass. That breaks R5's ordering requirement without anything noticing.
- **Also unverified:** The spec does not show that `getPartyPlan` really checks plan existence before access. It also admits plan-public post viewers, so its access step differs from this route's.
- **Suggested fix:** Add a case to AT-005 (and optionally AT-003): a non-member calls GET on a plan-less party and expects whichever status the confirmed order gives. Before fixing the expected value, the main designer should confirm `getPartyPlan`'s actual order.

### C-r1-02 REQ-004 "no notice-specific code" requirement has no verification

- **Defect:** REQ-004 says: "no notice-specific code in plan unlink, replace, keep, handover or plan writes". Intent R3 passed exactly this check to the spec stage: "'공지를 지우는 코드가 따로 없어야 함' 검사는 구현 방식이라 명세 단계로 넘김". The spec restates it as a requirement, but AT-007..AT-009 only test behavior. Those tests would also pass if the implementation added explicit clearing code, for example nulling the notice in `applyPlanChange`.
- **Impact:** A requirement nobody can verify. Intent R3 said behavior tests alone can't tell the structural design from a rule-based one (option B), and REQ-004 leaves that gap open.
- **Suggested fix:** Name a concrete check. Options: a verification-round review step that greps `src/main` and allows the notice field to be written only in `PartyPlanNoticeService` and `PartyPlan`; or a Konsist rule; or drop the sentence and say the structural property follows from REQ-001 plus AT-001. The choice is for the main designer.

### C-r1-03 Module rule updates cover only the notice line, so the other party-plan rule text goes stale

- **Defect:** REQ-006 changes `.claude/rules/party.md` in two places only: it rewrites the notice line and adds the unmapped-column line. Three other rule passages list the party plan's writers and lock users by name, and none of them will include the new route:
  - `.claude/rules/post-plan.md`: "Only the current host writes it, through `PUT /parties/{uuid}/plan` (title, destination, centre) and `PUT /parties/{uuid}/plan/markers` (`PartyPlanService`; `PartyPlanWriteLock` …)".
  - `party.md`'s COMPLETED paragraph: "The party plan routes (`PUT /parties/{uuid}/plan`, `/plan/markers`) are blocked like every party write".
  - `party.md`'s "Locked today" list: "the party plan's content and markers (`PartyPlanWriteLock` …)".
- **Impact:** The intent's scope says the module rules are aligned to the new path ("모듈 규칙(`.claude/rules/party.md`)… 새 경로에 맞춤"). After this brick, the rules would still say only two routes write the party plan, and that only content and markers sit under `PartyPlanWriteLock`. Agents load these rules as the source of truth for lock users and blocked routes.
- **Suggested fix:** Extend REQ-006 to add `PUT /parties/{uuid}/plan/notice` and `PartyPlanNoticeService` to those three places.

### C-r1-04 REQ-007(c) widens the backend issue beyond the intent and the human decision

- **Defect:** The human decision recorded in decisions.md covers one thing: tracking the removal of the old `party.notice` column with a GitHub issue plus a rules line ("옛 `party.notice` 칸(매핑만 끊고 남김) 삭제는 GitHub 이슈와 `.claude/rules/party.md` 한 줄로 기록"). REQ-007(c) widens it in three ways:
  - It adds the V60 leftover columns `party.plan_id`, `post.plan_id` and `party.plan_snapshot` to the same contract-migration issue.
  - It links the issue to "Notion task 268", which neither the intent nor decisions.md mentions.
  - Its body tells the reader to delete "the matching `.claude/rules` lines", which covers `post-plan.md`'s V60 line as well.
- **Impact:** This is an external write whose content goes beyond the approved scope. It folds a separate brick's contract step into this one's tracking issue. The "shown to the human before writing" step lowers the risk but is not an approved scope.
- **Suggested fix:** Limit (c) to `party.notice` as decided. Alternatively, record a human decision outside the table that approves the wider issue and the Notion 268 link.

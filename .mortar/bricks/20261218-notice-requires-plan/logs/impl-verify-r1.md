No defects found.

## Follow-ups

- `.claude/rules/party.md` still says `tracking issue: TBD` in the line about the unmapped `party.notice` column. Once the REQ-007(c) backend issue exists, that placeholder should be replaced with the issue number, so the rule file and the issue point at each other as the human decision in `decisions.md` requires.
- REQ-007 (the Notion team-decision item, the iOS repo issue and the backend contract-migration issue) and AT-012 (`result.md` listing their links and numbers) come after verification under milestone 4, so they are not part of this diff. Intent success criterion 9 stays open until they are done.
- C-r1-02 needs the self-review grep result written into `result.md`. In the checkout at this commit, only `PartyPlanNoticeService.updateNotice` assigns `PartyPlan.notice` in `src/main`.

### C-r1-01 No path-level test checks that the response now ends at the party's finish

- **Defect:** Intent success criterion 4 asks for tests showing that all three read paths (party plan read, post response plan, party detail snapshot) follow criteria 1 to 3. Criterion 2 says `itinFinish` must be the party's finish time. The spec's path-level acceptance criteria only check the start date and dayNums. REQ-002 says "snapshot response starts at the party start, dayNums counted from it". REQ-002's integration test checks "10/25~11/3". REQ-003 has only the no-overlap case.
- **Grounds:** Every path-level fixture with markers has the plan ending on or after the party's last day: plan 11/1~11/30 with party a 10/25~11/3, and the snapshot party 10/30~11/17. In those cases the old rule (earlier of the two finish dates) gives the same finish as the new rule. The behavior the human explicitly chose ("12/24까지 자동으로 만들어져야 해": a plan ending before the party still shows through the party's last day) is only exercised in `PlanPartyWindowTest`.
- **Impact:** If a caller kept or re-applied the plan's own finish, every path test would still pass. Criterion 4 would then be unverified for the finish half of criterion 2.
- **Suggested fix:** On at least one path-level test per path, use a plan that ends before the party's finish and assert `itinFinish` = party finish. The no-overlap leaves could also assert the exact period, which they partly do already.

### C-r1-02 The withdrawal hand-over path isn't covered, though it shares the changed code

- **Defect:** REQ-004 changes `PartyPlanHandover.handOver` so that a no-overlap hand-over now creates and links an empty copy instead of unlinking. The only tests it lists are `PlanCopyTest` and `PartyExitIntegrationTest`, which covers the leave API over HTTP.
- **Grounds:** `.claude/rules/party.md` says "the leave API (`leaveParty`) and account withdrawal (`exitAllParties`) share the set-based `PartyExitProcessor`", and the hand-over goes through `PartyPlanHandover`. It also says `WithdrawalPartyExitIntegrationTest` "pins equal counts for 1 vs 2 parties of each kind". The spec does not say whether that test or `WithdrawalPartyExitFreshReadDockerTest` has a no-overlap hand-over fixture that expects the old unlink, or whether creating the copy in a case where nothing was created before changes the query-count pin.
- **Impact:** The withdrawal path changes behavior with no test stating the new outcome. Existing withdrawal tests may fail at the gate, or may keep passing without checking the new contract. If plan copies aren't inserted in one batch, the fixed-query-count rule could also break.
- **Suggested fix:** Add withdrawal to REQ-004. State the expected result when the leaving host's plan shares no day with the party (an empty copy owned by the successor, linked to party and post). List which withdrawal tests change or stay the same, including the 1-vs-2-party query-count leaf, and add a no-overlap case to it if none exists.

### C-r1-03 The hand-over test never checks the saved copy against what members see

- **Defect:** Intent success criterion 5 requires that after hand-over, the new host (full owner read) and members (cut read) see the same markers with the same dayNums. REQ-004 checks this only in `PlanCopyTest`, by re-cutting the copy's in-memory response. `PartyExitIntegrationTest` "…일부만 겹치면" only adds "copy period = party period".
- **Grounds:** REQ-004 tests: "re-cutting the copy's response with the same party yields the same dayNums" (unit, before saving) versus "adds copy period = party period" (integration).
- **Impact:** Nothing confirms that the saved copy, read back as its owner, carries the dayNums members get from the party plan read. If saving or the owner read handles markers differently, the copy could diverge and the tests would still pass.
- **Suggested fix:** In `PartyExitIntegrationTest`'s partial-overlap leaf, also assert that the successor's saved copy, read as owner (marker dates and dayNums), matches the members' `GET /parties/{uuid}/plan` dayNums for the same markers.

### C-r1-04 The in-scope `result.md` summary for the frontend has no requirement

- **Defect:** The intent's included scope lists "`result.md` 에 프론트 공유 문서가 이제 써야 할 동작 정리". That is a summary of the behavior the frontend shared doc must now describe. No REQ in the spec carries it. REQ-005 covers only the rules files, the `PartyController` description and KDoc.
- **Grounds:** intent.md "포함 범위", last bullet. spec.md REQ-005 "요구사항" list.
- **Impact:** The FE-34 change (period = party period, day 1 = party's first KST day, no-overlap 404/`null` → 200 empty plan, hand-over now links an empty copy) can ship without the summary the main session needs to update the frontend shared doc. The response contract changes in ways the app sees.
- **Suggested fix:** Add the `result.md` frontend summary to REQ-005 or a new REQ. List the HTTP-visible changes the spec already records under "확정 인터페이스", with its own acceptance criterion.

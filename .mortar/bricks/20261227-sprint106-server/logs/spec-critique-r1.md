### C-r1-01 Removing the marker constants leaves `.claude/rules/post-plan.md` pointing at names that no longer exist
- **Defect:** REQ-003 says "`CreateMarkerRequest.MAX_PLACE_LENGTH` and `MAX_MEMO_LENGTH` are removed, not kept as aliases" (spec.md:47). REQ-004 updates only `docs/spec/feature-gap.md` and `.claude/rules/party.md` (spec.md:56).
- **Grounds:** the supplied `.claude/rules/post-plan.md` says "Input limits of markers and plans live in constants (`CreateMarkerRequest.MAX_MARKERS`, `MAX_PLACE_LENGTH`, `MAX_MEMO_LENGTH`; `TravelDestination.NAME_MAX_LENGTH`), and the request limit equals the column length. Plan title and memo are still literals (#399)."
- **Impact:** after this brick, that sentence is wrong in three ways:
  - Two of the named constants are gone.
  - "Still literals (#399)" is false.
  - "The request limit equals the column length" needs the post title exception (input 20, column 50).

  The file loads whenever `post/` or `plan/` is touched, so later agents would follow it. No planned test catches this: `LineReferenceConventionTest` checks line-number references, not symbol names.
- **Suggested fix:** add `.claude/rules/post-plan.md` to REQ-004. Name the new constants (`PlanFields.TITLE_MAX_LENGTH`, `Plan.MEMO_MAX_LENGTH`, `MarkerFields.PLACE_MAX_LENGTH`, `Marker.MEMO_MAX_LENGTH`), drop the #399 remark, and record why the post title has two constants.

### C-r1-02 Single read on a COMPLETED companion is neither specified nor tested
- **Defect:** REQ-002 lists the outcomes for read, pending, hidden, left and banned rows (spec.md:18-25). It never says what happens when the companion is COMPLETED, and no acceptance case covers it.
- **Grounds:** the supplied `.claude/rules/party.md` says:
  - "Completing a party rejects its pending requests in the same transaction", so an unread rejection on a completed companion is a normal case for this endpoint.
  - "COMPLETED parties refuse writes, with the exceptions listed below", where the exceptions include "notification center read" and are "listed for the client in `ApiErrorDocs`".
  - "`CompletedPartyWriteIntegrationTest` classifies every party and post write route as blocked or allowed: a new route fails it until it is classified".
- **Impact:** an implementer who follows the general rule could add `requireNotCompleted()`. Auto-rejected applicants could then never clear their result one at a time, and AC6 to AC14, AC20 and AC21 would all still pass. The new route may also fail `CompletedPartyWriteIntegrationTest`, which the plan does not list as a changed test. I did not open that test (it is outside the input documents), so whether it covers `/notification-center` routes is unconfirmed.
- **Suggested fix:** state in REQ-002 that the single read is allowed on a COMPLETED companion, as the caller's own read state. Add a test where completion auto-rejects a pending application and the single read then returns 204 and marks it read. Check whether `CompletedPartyWriteIntegrationTest` and `ApiErrorDocs` need an entry, and list them as changed if so.

### C-r1-03 AC19 relies on a docker test that the plan never schedules
- **Defect:** REQ-003 proves the "no narrower column" half of AC19 with "existing `D/schema/EntityColumnWidthDockerTest.kt` as it is" (spec.md:52). Neither the test line nor the milestones (spec.md:74-79) include a step that runs it.
- **Grounds:** the gate in Project context is `./gradlew test build`. `CLAUDE.md` lists `./gradlew dockerTest` as a separate command that "needs a running Docker daemon". Nothing in the input documents says that `build` includes it.
- **Impact:** this brick adds or changes `@Column(length)` on several entities, and this test is the only named check that compares them with the Flyway schema. A green gate could be reported as proof of AC19 without the comparison having run. H2 cannot stand in for it, because its schema is generated from the same annotations.
- **Suggested fix:** add an explicit verification step to REQ-003 or the milestones: run `./gradlew dockerTest`, at least for `EntityColumnWidthDockerTest`, after the constants milestone and record the output as AC19 evidence. If CI already runs it on the PR, name that job as the evidence instead.

### C-r1-04 The required issue end state has no step in the plan
- **Defect:** the intent's success scene requires "이슈 #399와 #405가 닫히고, #406은 재신청 제한이 남아 열려 있음 (사람 답)" (intent.md:29). The spec covers only the gap document (REQ-004) and never mentions closing or keeping issues.
- **Grounds:** spec.md:54-59 and the milestones at spec.md:74-79 contain no issue handling, and none of #399, #405 or #406 appears anywhere in spec.md.
- **Impact:** this is a human-stated outcome with no owner or check. #399 and #405 could stay open after the merge, or a closing keyword on #406 could close it while the re-application limit is still undecided.
- **Suggested fix:** add to REQ-004 or the last milestone that the PR body carries `Closes #399` and `Closes #405`, and mentions #406 without a closing keyword, saying that the re-application limit remains. Confirm the three issue states after the merge.

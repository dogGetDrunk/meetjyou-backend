### C-r1-01 The delete lock sequence breaks the companion lock rules it claims to follow

- **Grounds:** REQ-004 step 2 reads the caller's membership with a plain read ("current host (`CompanionMember.isCurrentHost` by plain read)"). Step 4 then batch-locks the same rows with `lockAllByPartyUuidInAndMemberStatus`. The spec says this is the "Same lock order as the leave API (post → JOINED memberships → pending applications)". `.claude/rules/party.md` contradicts both parts:
  - It gives the leave order as "Lock order post → application → membership". It also notes that locking memberships first "leaves a gap lock that parks approve's membership insert".
  - It says the batch locks "take no refresh, so they must be the transaction's first read of those rows".
- **Impact:** The membership rows the gate decides on (other JOINED members, which leads to 409 `COMPANION_HAS_MEMBERS`) can be the managed entities from the earlier plain read rather than the locked rows. This is the stale-read pattern the rules forbid. The lock order also differs from the one `CompanionExitProcessor` was proven deadlock-free under (`WithdrawalApproveRaceDockerTest`). The stated equivalence with leave cannot be verified from the spec.
- **Fix:** Make the delete follow the leave API's real sequence: post lock, then pending applications, then JOINED memberships. Take the host check and the "other JOINED member" check from the locked membership rows, with no plain membership read before the batch lock. Correct the sentence that names the order, and record the order in REQ-010's rule update.

### C-r1-02 Responses of the reused new routes are undefined, and no test checks G7 on them

- **Grounds:**
  - In the REQ-002 table, `POST /join-requests` calls `requestJoinParty` but returns a new `JoinCompanionResponse(postUuid, status)`. No sibling method is named, unlike `getCompanionJoinRequests (new sibling)`. The spec's own rule is "the service gains a sibling method for the new DTO", and ConventionTest forbids `.of()` in controllers.
  - approve, reject, ban, leave and complete return "same as old". The spec never says what those old DTOs contain.
  - The intent success scene says "새 경로의 응답에 파티 이름과 파티 이미지가 없고", and REQ-002 says new DTOs "carry no party name, party image, legacy party uuid". The REQ-002 test compares only "status, error code and the resulting rows and notifications" between old and new routes, never the response body.
- **Impact:** If an old response reused on a new route carries `partyName`, a party image or `partyUuid`, G7 is broken and no test catches it. How the join response is built is also left open.
- **Fix:**
  - Name the service method that returns `JoinCompanionResponse`.
  - For each "same as old" row, list the old DTO's fields, or give it a new DTO.
  - Add a check to `CompanionRouteIntegrationTest` that each new route's response JSON has no `partyName`, party image or `partyUuid` key.

### C-r1-03 The one-request create leaves out any notification that companion creation sends today

- **Grounds:** REQ-008 rewords `PartyCreatedTemplate.kt` (`[새 동행 생성]`, "{제목} 동행이 생성되었어요."), so a creation push exists on some current path. REQ-003's step list for `createCompanionPost` (key, plan, post, plan copy, member, room, `followPlan`, spec, key record) has no notification step. `CompanionCreator` is described as building only "the post, plan copy, member and room". G4 requires the same side effects as the old create (mission table row 1).
- **Impact:** The new create may silently drop, or duplicate, a side effect the old two-step create has. AC1 would not notice either way.
- **Fix:** For the main designer: state which current step (`createParty` or the publish in `createPost`) sends the created notification, and whether the one-request path sends it exactly once. Add the expectation to the AC1 test.

### C-r1-04 Part of AC28 (the new companion list) has no test

- **Grounds:** AC28 expects a status change to show "새 동행 목록과 옛 파티 응답의 모집 상태도 같이 바뀜". REQ-009 covers AC28 only with the existing `UpdatePostStatusServiceTest` and `PostPartySyncIntegrationTest`, plus "no code change". The new lists (REQ-006) do not exist yet, so no existing test can read them. `CompanionListIntegrationTest` (REQ-006) lists no status-change case.
- **Impact:** The `recruitmentStatus` derivation in `CompanionSummaryResponse`/`MyCompanionResponse` goes unverified for AC28.
- **Fix:** Add an AC28 case to `CompanionListIntegrationTest`: after `PATCH /posts/{uuid}/status`, the new list shows the changed `recruitmentStatus`.

### C-r1-05 Locked data-move acceptance tests will fail, and the planned way to resolve it doesn't apply

- **Grounds:**
  - REQ-004 says the locked `HiddenPostAcceptanceTest` "pins DELETE as hiding: raised as a dispute after the tester's first run". The dispute table in decisions.md (`## 수용 테스트 이의`) is for tests this brick's tester locked (`logs/acceptance-tests-rN.md`). This test belongs to brick `20261222-companion-data-move`.
  - REQ-008 finds tests with changed wording by `grep '파티' src/test` only. Any locked data-move acceptance test that asserts push text (for example `CompanionNotificationAcceptanceTest`, named as locked in REQ-008) or the leave close reason would also go red. `src/dockerTest` is not searched at all.
  - CLAUDE.md: "구현 에이전트의 수용 테스트 수정 금지, 오류 의심 시 escalation". The gate (`./gradlew test build`) fails while any of these is red.
- **Impact:** Implementation will hit a red gate on tests it may not edit, with no valid path to clear it. AC24 expects exactly these expected-value changes, so the conflict is known in advance.
- **Fix:** For the main designer:
  - List now every locked data-move test that AC24's allowed changes break (DELETE meaning, push wording, close reason), searching both `src/test` and `src/dockerTest`.
  - Settle how they get updated (human escalation citing AC24) before implementation, rather than after the tester's first run.

### C-r1-06 The MySQL race tests and the dockerTest suite fall outside the gate

- **Grounds:** AC9 (`D/companion/CompanionRouteRaceDockerTest`) and AC15 (`D/companion/CompanionDeleteApproveRaceDockerTest`) live in `src/dockerTest`. REQ-009 makes AC24 depend on "the full `./gradlew test` and `dockerTest` suites". The supplied gate is only `./gradlew test build`, and CLAUDE.md says `dockerTest` "needs a running Docker daemon".
- **Impact:** The gate can pass while AC9, AC15 and the dockerTest half of AC24 have never run.
- **Fix:** Add a verification step that runs `./gradlew dockerTest` and records its output in result, or name the CI job that runs it. If neither is possible, mark AC9 and AC15 unverified.

### C-r1-07 The spec doesn't analyze writes that race the new hard delete of a visible post

- **Grounds:** Before this brick, `DELETE /posts` only hid the row. After REQ-004, a visible post row is deleted. post-plan.md says a view writes `post_view_logs` and upserts the count: "the log check and the upsert are not atomic". party.md says the view tables have FKs to `post` (ON DELETE CASCADE). A view insert racing the delete waits on the post row lock, then fails its FK check once the delete commits. That is a `DataIntegrityViolationException`, not the `PessimisticLockingFailureException` that CLAUDE.md maps to 409. AC15 covers only approve.
- **Impact:** A viewer's `GET /posts/{uuid}` can fail with an unmapped error (likely a 500 and an alert) during a delete. Previously that could not happen, because hidden posts were never viewable.
- **Fix:** For the main designer: either accept this explicitly and record it in REQ-010, or define how the view write handles a missing post. Also check the other writers to a visible post's child tables that skip the post lock.

### C-r1-08 API docs aren't planned for the changed `POST /posts` and `PUT /posts` contracts

- **Grounds:** The intent's 포함 범위 includes "API 문서(`ApiErrorDocs`, Swagger)". REQ-002 updates docs for the new routes and REQ-004 for `DELETE /posts/{postUuid}`. REQ-003 and REQ-005 change the body and error set of `POST /posts` (exactly-one 400, plan 403/404, start-in-past 400) and `PUT /posts/{postUuid}` (409 `PARTY_CAPACITY_BELOW_JOINED`, 409 `PARTY_COMPLETED`, plan 403/404, partial `companion` 400). Neither mentions `ApiErrorDocs` or `@Operation` updates.
- **Impact:** The two routes the new app relies on most would document only their old behavior.
- **Fix:** Add `ApiErrorDocs` and `@Operation` updates to REQ-003 and REQ-005, listing the new errors.

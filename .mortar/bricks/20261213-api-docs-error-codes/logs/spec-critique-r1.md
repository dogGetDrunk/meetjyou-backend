### C-r1-01 Existing MySQL race tests on the changed paths are missing from the verification plan

**Defect.** REQ-008 runs only AT-005 and `PartyAggregateDeadlockDockerTest` locally. It says the rest of dockerTest runs in "CI merge_group". REQ-003, however, changes two paths that existing MySQL-only race tests pin:

- **Join request.** REQ-003 adds `requireNotCompleted()` right after the party lock, ahead of `validateJoinable`.
- **Cancel.** REQ-003 adds a new party lock as the first read in `cancelJoinRequest`.

The project rules list these tests on those paths: `CompletionJoinRaceDockerTest` (join request vs completion), `JoinRequestRaceDockerTest`, `PartyApplicationLockFreshReadDockerTest` and `WithdrawalApproveRaceDockerTest` (`.claude/rules/party.md`). `CompletionJoinRaceDockerTest` covers the exact race the intent uses as its motivating example (intent.md line 11: apply just before completion → `PARTY_RECRUITMENT_CLOSED`). With the join-request change, the loser of that race should now get 409 `PARTY_COMPLETED`.

**Impact.** The gate is `./gradlew test build`, which does not run `src/dockerTest`. Suppose one of these tests asserts the old error code, or the new cancel party lock collides with a race test's lock choreography. The failure then only shows up after the PR is in the merge queue. The intent's own example race also never gets an assertion on its new response.

**Suggested fix.**

- Add these tests to the local `./gradlew dockerTest --tests` list in REQ-008.
- In REQ-003, state the expected outcome of the join-vs-complete race: 409 `PARTY_COMPLETED`, no PENDING row.
- Say whether `CompletionJoinRaceDockerTest` is the place that pins it. If that test asserts the old code, the change to it is intended and should be named.

### C-r1-02 "Create post: the completion check comes first" is asserted with no grounds and no code change

**Defect.** REQ-004 classifies `POST /api/v1/posts` as blocked, with the note "새 키, 이미 모집글이 있는 파티라도 종료 검사가 먼저". AT-003/AT-004 build the completed party through the HTTP flow "파티 생성, 모집글 작성, … 종료", so that party already has a post.

Per the post rules, `createPost` locks the party and then enforces one post per party (`uk_post_party` → 409 `PARTY_POST_ALREADY_EXISTS`, "also checked under the party row lock"). Neither the intent premises (P1 to P3) nor the spec shows where `requireNotCompleted()` sits relative to that check. REQ-003 lists no change to `PostService.createPost`.

**Impact.** Suppose the one-post check runs first today. AT-004 then gets `PARTY_POST_ALREADY_EXISTS`, and the implementer is left to choose between two options:

- **Reorder `createPost`.** That is a fourth app-visible response change. Intent (위험, line 41; 포함 범위, line 95) names only three changed paths, and only those three go into the Notion note.
- **Use a completed party without a post.** That is a different fixture from the one the spec prescribes.

This is a design choice the spec leaves open.

**Suggested fix.** The main designer should record the current check order in `createPost` with grounds. If it is not completion-first, they should choose between:

- adding the reorder to REQ-003 and REQ-007, or
- changing the AT-004 fixture for this row.

### C-r1-03 The documented "same `Idempotency-Key` create-post retry is allowed" has no test

**Defect.** REQ-002 documents four retries as succeeding on a completed party. AT-003 verifies three of them: reject retry, complete recall, and JOINED-member approve retry. The fourth, a create-post retry with the same `Idempotency-Key`, is never exercised.

Whether it succeeds depends on whether `resolveExisting` runs before or after the completion check inside `createPost`. Neither the intent nor the spec establishes that order. Intent 반박 7 added this retry to the allowed list but did not verify it.

**Impact.** The intent exists because the one-line "completed party → 409" doc was wrong. If the completion check precedes the key lookup, the Swagger section ships a false statement again, and nothing catches it.

**Suggested fix.** Add an AT-003 case: on a completed party, the host repeats the original create-post request with the same key and body, and gets the original success response. Alternatively, ground the order in the code and state it in the spec. This interacts with C-r1-02.

### C-r1-04 REQ-005 breaks the stated `isPlanPublic` invariant, and the post-response read path is unverified

**Defect, part 1: the rule text.** `.claude/rules/post-plan.md` states that the post "only sets `isPlanPublic` (null while the party has no plan)". After REQ-005, a completed party's post has `plan = null` and `party.plan = null` (the party detach runs first), but keeps a non-null `isPlanPublic`. REQ-006 updates only the detach sentence, so the invariant sentence becomes false.

**Defect, part 2: the read path.** The intent verified that the snapshot gate is `PartyService.canViewPartyPlan` (P3 correction). Nobody verified that the post response (`PostService.resolvePlanView`) and the party plan endpoint read only `isPlanPublic` plus the snapshot. If either short-circuits on `post.plan == null` or `party.plan == null`, the query change alone will not satisfy SC6, and a read-path change outside the spec's listed interfaces becomes necessary.

**Impact.**

- The rule file would contradict the code.
- AT-005 may fail for a reason the spec does not anticipate, forcing an unplanned edit to a read path.

**Suggested fix.**

- In REQ-006, amend the invariant sentence ("except a completed party's post after its plan was deleted").
- In REQ-005, either state with grounds that all three SC6 read paths gate only on membership/`isPlanPublic` and the snapshot, or list the read-path change.

### C-r1-05 Approve on a completed party for an accepted-then-left or banned member is a changed response with no acceptance case

**Defect.** Party rules say: "An ACCEPTED application is an approve retry (success) only while its member is still JOINED; left or banned → not found". Leaving is allowed on completed parties, so this state is reachable there. Under REQ-003's "그 밖에는 `requireNotCompleted()` 를 먼저", that response changes from 404 `PARTY_JOIN_REQUEST_NOT_FOUND` to 409 `PARTY_COMPLETED`.

Intent 반박 5 named "나간 멤버" as a case to list. Neither SC4 nor REQ-003's acceptance list includes it.

**Impact.** A behavior change the intent explicitly raised is left unpinned. A later refactor could route it back to 404, and no test would fail.

**Suggested fix.** Add an AT-003 case: the host approves a member who left the completed party (latest application ACCEPTED, membership LEFT) → 409 `PARTY_COMPLETED`.

### C-r1-06 AT-004 does not fix the target for host-called blocked APIs that take a target user

**Defect.** REQ-004 says each blocked API is called "by the person who can normally call it (role and request body)" and must return 409 `PARTY_COMPLETED`. For 수락 (approve) and 강퇴 (ban), the result also depends on the target applicant/member. Approving a JOINED member must return 204 (REQ-003), so the wrong target choice turns a correct implementation into a failing classification test, or one that passes vacuously. The spec does not name the targets.

**Impact.** AT-004's assertion is not fully determined by the spec, so two implementers could write contradictory fixtures.

**Suggested fix.** Name the target per API in REQ-004. For example:

- **Approve:** the auto-rejected applicant (the same as AT-003).
- **Ban:** a JOINED non-host member.
- **Any other API with a path or body target:** the equivalent concrete choice.

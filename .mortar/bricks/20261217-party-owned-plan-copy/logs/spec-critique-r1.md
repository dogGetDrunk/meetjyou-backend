### C-r1-01 V60 drops three columns in the same release that stops using them, and the spec has no rollback plan

- **Defect:** REQ-001 and the DB schema section drop `party.plan_id`, `post.plan_id` and `party.plan_snapshot` in `V60__party_owned_plan.sql`, the same migration that ships the new code. The spec says nothing about rolling the image back or about the deploy window.
- **Grounds:** the project keeps an expand/contract split so an image rollback keeps working:
  - `user.md`: "`user.auth_provider` / `user.external_id` are still written at sign-up (V37 expand step, keeps an image rollback working)".
  - `terms.md`: phase 1/phase 2 for `status`. The one time a rollback break was knowingly shipped (V54), it was recorded as an accepted risk with a recovery path ("Image rollback after V54 (accepted risk …) Recover with a forward deploy, or `ALTER TABLE …`").
- **Impact:** with `ddl-auto: none`, a rolled-back image still maps `Party.plan`, `Party.planSnapshot` and `Post.plan`. Every query that loads a party or post entity would select a missing column and fail. That breaks every party, post, chat-connect and withdrawal path, not just plans. The same happens in any window where the old container still serves after Flyway has run. This is close to irreversible: restoring the columns brings back no data.
- **Suggested fix:** the main designer decides one of these, and the choice needs a human decision since it affects reversibility:
  - (a) V60 only adds `party_plan` and `party_plan_marker`, the code stops reading and writing the old columns, and a follow-up contract migration drops them (same pattern as V37 and terms phase 2).
  - (b) Keep the drop, record "rollback = forward-fix only" as an accepted risk with the recovery SQL, and add it to `party.md` or `post-plan.md` like the V54 note.

### C-r1-02 How reading and marker replace work on a party plan that has no period is undefined, and the intent default "hidden markers are not deleted" has no acceptance criterion or test

- **Defect:** REQ-001 gives `party_plan` no period ("No period (the party's itinerary is the period)"). REQ-004 still says "always `PlanPartyWindow.cut`". Per `post-plan.md`, today's cut keeps "markers only on the KST dates both the plan and the party cover" and derives day 1 from the party's first KST day. The spec does not define:
  - what "the plan's dates" means for a `PartyPlan`;
  - whether the stored `day_num` (counted from the party's first day at copy time, REQ-002) or the marker `date` decides the shown day after `itinStart` changes while the plan is kept ("the current party plan's uuid → keep it");
  - what `PUT /parties/{partyUuid}/plan/markers` does with markers whose `date` lies outside the party's dates, or whose `date` and `dayNum` disagree. The personal route accepts both, since "markers are client-written and can lie outside their plan's period".
- **Intent conflict:** intent's agreed default says "연결 뒤 파티 날짜가 바뀌면 지금처럼 읽을 때 파티 기간으로 잘라 보여준다. 기간 밖 마커는 숨길 뿐 지우지 않는다". SC9 says even the current host only ever sees the cut view. Marker replace deletes every marker and saves only the request body ("build, delete, save", REQ-003). So after the party's dates shrink, the host's next marker edit silently deletes the hidden markers they could not see. That contradicts "숨길 뿐 지우지 않는다" unless the replace keeps out-of-window rows.
- **Missing coverage:** no acceptance criterion or test covers "dates change after linking → outside markers hidden, not deleted, shown again when the dates widen".
- **Impact:** the implementer has to invent the read rule for a new entity, and the result may differ between `GET /parties/{uuid}/plan` and post responses. Hidden-marker loss would ship untested.
- **Suggested fix:** the main designer defines:
  - the cut input for `PartyPlan` (for example, the period equals the party's current itinerary, and day comes from `date`);
  - the replace rule for out-of-window markers (reject with 400, or keep hidden rows on replace).

  Then add an acceptance criterion to REQ-004 or REQ-003 plus a case in `PartyOwnedPlanIntegrationTest`: link, shrink the dates, replace markers, widen the dates, and assert what survives.

### C-r1-03 SC3 ("nobody, the linking user included, can reach the copy through `/plans`") has no test that can fail

- **Defect:** AT-001's only check of "A party plan's uuid on any `/plans` route → 404" is "`plan/PlanServiceTest.kt` changed: the existing not-found case of get is reused with a party plan uuid (no new test)". `PlanServiceTest` mocks the repository, so it returns not-found for any uuid and cannot tell a party plan uuid from a random one. The test passes whatever the implementation does.
- **What else is unchecked:** no listed test covers the update, delete or marker routes (`/plans/{uuid}`, `/plans/{uuid}/markers`) with the copy's uuid as the linking user, or `GET /users/me/plans` excluding the copy. Intent SC3 names all of them explicitly.
- **Impact:** an intent success criterion is unverified. A future change, such as a shared repository over `PlanFields`, could expose party plans on `/plans` with no red test.
- **Suggested fix:** add to `PartyOwnedPlanIntegrationTest`, with real repositories:
  - the linking user calls GET, PUT and DELETE on `/plans/{partyPlanUuid}` and GET and PUT on its markers, and each returns 404;
  - `GET /users/me/plans` after linking lists only the source.

### C-r1-04 `PostService.updatePost` also needs "does the party have a plan", but the spec only rewires `createPost`

- **Defect:** REQ-002 replaces `Post.followPartyPlan` with `onPartyPlanChanged(hasPlan, requested)` and says "`PostService.createPost` passes whether the party has a plan". Per `post-plan.md`, `updatePost` also changes `isPlanPublic` ("`updatePost` changes only title, content, `isInstant`, companion spec and `isPlanPublic`"). The post's visibility rule is "null while the party has no plan".
- **Gap:** today that check reads `party.plan` (or `post.plan`), and REQ-001 removes both. Neither the requirement nor the tests say how `updatePost` learns whether a party plan exists.
- **Impact:** a post on a party without a plan could store `isPlanPublic = true`. When a plan is linked later, the "kept while a plan stays" rule may then expose the copy publicly without the host choosing to. The alternative failure is that `updatePost` stops compiling and gets patched ad hoc.
- **Suggested fix:** name `updatePost`, and every other current caller of `followPartyPlan`, in REQ-002 with the `PartyPlanRepository` existence lookup. Add a case such as "updatePost with `isPlanPublic = true` on a party without a plan → stays null" to the post update test that the spec names.

### C-r1-05 The admin route `GET /parties/plan/{planUuid}` changes its query but has no acceptance test

- **Defect:** REQ-004 says the admin route "finds the party of a party plan uuid (empty for a personal plan uuid)". Its lookup today follows `party.plan_id`, which V60 drops, so it must be rewritten through `party_plan`. No test in REQ-001 through REQ-005 covers it.
- **Grounds:** intent scope, "관리자 `GET /parties/plan/{planUuid}` 는 그대로 둠(사본 uuid로 찾으면 그 파티가 나옴, 개인 계획서 uuid로는 비어 나옴)", is a stated behavior that a changed query has to keep.
- **Impact:** a broken or N+1 rewrite of an admin route ships unverified.
- **Suggested fix:** add an acceptance criterion and a case to `PartyOwnedPlanIntegrationTest` or the existing admin party test: a party plan uuid returns its party, a personal plan uuid returns empty.

### C-r1-06 `ApiErrorDocs` would keep telling the client that plan writes are allowed on a completed party

- **Defect:** `party.md` says `ApiErrorDocs` lists, as still allowed on a completed party, "plan edit, marker replace and plan delete (a completed party shows its snapshot)". REQ-003 only adds the two new party plan routes ("`ApiErrorDocs` lists them"). REQ-006 covers only the three rule files.
- **Gap:** nothing removes or rewrites that client-facing "allowed" entry. After this change it describes personal-plan routes that no longer touch any party, and it contradicts the new rule that a completed party blocks party plan writes with 409.
- **Grounds:** intent scope includes "API 문서(`ApiErrorDocs`, 완료 파티 쓰기 분류 테스트) 갱신". SC4 and SC6 make party plan writes blocked after completion.
- **Impact:** the iOS team, which has to rework its plan flow per the intent's accepted risk, reads contradictory docs about whether a completed party's plan is editable.
- **Suggested fix:** in REQ-003 or REQ-006, require removing the snapshot-era "plan edit, marker replace, plan delete allowed" entry from `ApiErrorDocs`, and state the new blocked routes. If `ApiErrorDocsIntegrationTest` pins that list, mark it as changed rather than "as it is".

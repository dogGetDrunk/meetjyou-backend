No defects found.

## Follow-ups

- `result.md` is stale after the fix diff. Line 14 still names `V51__add_party_notice.sql`, but the checkout has `V52__add_party_notice.sql` because party-first-creation took `V51`. Lines 42-44 record dockerTest runs only for commits `17e65e7` and `0be5703`. The `V52` file now sits on top of the new `V51__drop_post_party_duplicates.sql`, and no recorded `./gradlew dockerTest` run covers that order at `b528f23`, as REQ-005 (C-r1-02) requires. Line 60 says this task re-runs dockerTest if the other task merges first, and it did.
- The fix diff only fits this task's tests to the party-first model:
  - `PartyNoticeIntegrationTest` now creates parties through `POST /parties`.
  - `PlanPartyWindowIntegrationTest` creates the party first, then its post.
  - The `PartyService` constructors in `GetPartyNoticeTest` and `UpdatePartyNoticeTest` no longer pass `PlanRepository`.
  - The notice service methods (`PartyService.kt:437-468`) and the notice and memo lines in `.claude/rules/party.md` and `.claude/rules/post-plan.md` survived the merge unchanged.

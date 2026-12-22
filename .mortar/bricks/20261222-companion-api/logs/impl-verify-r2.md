## Closure

- V-r1-01: closed — `.claude/rules/party.md:21` now states the delete gate (403, 409 `PARTY_COMPLETED`, 409 `COMPANION_HAS_MEMBERS`) and the lock order (post, then JOINED memberships with no plain read first, then pending applications), matching `CompanionExitService.deleteCompanion` at `src/main/java/com/dogGetDrunk/meetjyou/companion/CompanionExitService.kt:64`. The rest of REQ-010 is also in the live rules: hidden = draft only (`.claude/rules/party.md:11`), the new route family and its resolver (`.claude/rules/party.md:12`), hard delete through leave, withdrawal or DELETE (`.claude/rules/party.md:37`), the DELETE meaning (`.claude/rules/post-plan.md:24`), the `companion` object in `updatePost` (`.claude/rules/post-plan.md:25`), and the `COMPANION_DELETED` close reason (`.claude/rules/chat.md:25`). A search of `.claude` finds none of `Post.hide`, `hides it again`, `only hides the listing`, `deletePost` or `hidden meanwhile`. This is a documentation defect, so there is no reproducing test to check; `decisions.md` records that.

No defects found.

## Follow-ups

- The KDoc of `PostRowLock.lockVisibleByUuid` (`src/main/java/com/dogGetDrunk/meetjyou/post/PostRowLock.kt:14`) still says the result is null when the post "was hidden meanwhile". A visible post can no longer turn hidden, and the matching sentence in `party.md` was corrected to "a hidden draft is a 404". This line is outside the fix diff and does not affect behavior.

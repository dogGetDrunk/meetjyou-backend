## Closure

- V-r1-01: closed — `src/main/java/com/dogGetDrunk/meetjyou/post/PostService.kt:350` now says that anyone other than the owner sees the post's party's itinerary, with day 1 = the party's first day, and an empty plan when the plan and the party share no day. This matches the `PlanPartyWindow.forViewer` call at `src/main/java/com/dogGetDrunk/meetjyou/post/PostService.kt:358`. No text in `src/` still calls the non-owner window "the shared days". The one remaining "only shared days count" text, at `src/main/java/com/dogGetDrunk/meetjyou/plan/PlanPartyWindow.kt:34`, is about which markers are kept, and that matches the new rule.

No defects found.

## Follow-ups

- `result.md` in the task folder is still the empty template. REQ-007 (AT-007) needs it to carry the frontend summary for FE-34 before the PR is opened.

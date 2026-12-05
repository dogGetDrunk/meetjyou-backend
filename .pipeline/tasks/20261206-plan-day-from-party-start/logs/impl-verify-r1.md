### V-r1-01 The `PostService.resolvePlanView` doc comment still describes the old shared-days window

- **Kind:** an acceptance criterion not met (REQ-005).
- **Grounds:** `src/main/java/com/dogGetDrunk/meetjyou/post/PostService.kt:350-351` still reads: "A public plan as this viewer may see it: the owner gets it whole, anyone else only the days it shares with the post's party." The diff does not touch this comment. The code below it now calls `PlanPartyWindow.forViewer`. Under REQ-001, that call returns the party's whole itinerary, numbers days from the party's first KST day, and returns an empty plan when the plan shares no day with the party.
- **Decision it breaks:** REQ-005's acceptance criterion: "the texts describe the new behavior; no text still says the window is the shared days or that a hand-over unlinks" (intent success criterion 7). REQ-005 lists the post-response path's KDoc among the places that explain the cut. `PostService.resolvePlanView` is one of the three read paths named in `.claude/rules/post-plan.md` ("post responses (`PostService.resolvePlanView`, the post's party)").
- **Impact:** This is the only text left in the checkout that still describes the old rule. The other two read paths and the rules files were updated. A reader of the post path gets the window wrong: it now covers the party's whole itinerary, not only the days the plan and party share. This is the stale-reference drift that REQ-005 exists to remove.

## Follow-ups

- `result.md` in the task folder is still the empty template, so REQ-007 (AT-007) is not met yet. Before the PR it must list the frontend summary for FE-34: the non-owner plan period is the party's itinerary, and day 1 is the party's first KST day. `GET /parties/{uuid}/plan` changes from 404 to 200 with an empty plan when the plan shares no day with the party. Post `plan` and party detail `planSnapshot` are no longer `null` for that reason. A hand-over with no shared day links an empty copy owned by the new host.

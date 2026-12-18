## Closure
- V-r1-01: closed — `src/test/java/com/dogGetDrunk/meetjyou/post/PostPartySyncIntegrationTest.kt:229` sends `UpdatePostRequest(..., isPlanPublic = true)` through `service.updatePost` on a seeded party that has no party plan (seed at `PostPartySyncIntegrationTest.kt:108-118` saves only party, HOST membership and post) and asserts `post.isPlanPublic shouldBe null` (`PostPartySyncIntegrationTest.kt:233`), covering the code path at `src/main/java/com/dogGetDrunk/meetjyou/post/PostService.kt:223-224`
- V-r1-02: closed — `src/main/java/com/dogGetDrunk/meetjyou/party/plan/PartyPlan.kt:23` declares `@Check(name = "chk_party_plan_single_place", ...)` and `src/main/java/com/dogGetDrunk/meetjyou/party/plan/PartyPlanMarker.kt:15` declares `@Check(name = "chk_party_plan_marker_single_place", ...)`, both with the same rule as V60, and `PartyOwnedPlanIntegrationTest` now checks that the H2 schema contains both CHECK names
- V-r1-03: closed — `.mortar/bricks/20261217-party-owned-plan-copy/spec.md:120` now says the fixed interface takes `ReplaceMarkersRequest { markers: List<CreateMarkerRequest> }`. That matches REQ-003 (`spec.md:61`), the controller's `ReplaceMarkersRequest` body and the changelog row for 2026-12-18 (`spec-changelog.md:13`)

No defects found.

## Follow-ups
- The new update-post test starts from a post whose `isPlanPublic` is already null. It catches an `updatePost` that forwards the request's `true`. It would not catch one that keeps the stored value whatever the party's plan state.
- Per `decisions.md` (V-r1-02 row), the personal plan, party and marker entities (V49, V50, V58) still lack `@Check` declarations for their CHECK constraints. This was deferred as outside this brick's decisions.

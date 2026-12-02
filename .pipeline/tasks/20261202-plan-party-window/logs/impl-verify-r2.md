## Closure
- V-r1-01: closed — `src/test/java/com/dogGetDrunk/meetjyou/plan/PlanPartyWindowIntegrationTest.kt:193` now compares the SQL statement count of `GET /posts` (`PlanPartyWindowIntegrationTest.kt:188`) for a page of 2 and a page of 6 plan-public posts. Each page is asserted to hold exactly that many rows, every one with the cut plan (`PlanPartyWindowIntegrationTest.kt:189-190`). The route is `PostController.kt:86` → `PostService.kt:188` `findAllWithAuthor` (`PostRepository.kt:35` fetch-joins `p.party`), which is the query C-r1-02 and REQ-006 name. The default sort is `createdAt` DESC (`PostController.kt:88`), so the 6 posts the test has just created fill both pages.

No defects found.

## Follow-ups
- The new `GET /posts` comparison changes the page size (2 against 6) over one shared dataset. REQ-006 describes the same SQL count with 2 posts and with 6 posts. Changing the page size gives that comparison here, because every row on both pages is a plan-public post.

### V-r1-01 AT-006 counts SQL statements on `GET /posts/author/{uuid}`, not on `GET /posts` as the criterion and C-r1-02 require

- **Kind:** an acceptance criterion not met as written, and an accepted critique item implemented differently.
- **Grounds:**
  - The spec says in REQ-006, `spec.md:83`: "다른 사용자가 `GET /posts?size=20` 을 계획 공개 모집글 2건일 때와 6건일 때 호출해도 SQL 문 수가 같음".
  - The accepted item C-r1-02 says in `decisions.md:9`: "AT-006에서 `GET /posts` SQL 문 수를 2건과 6건으로 비교".
  - REQ-004 says in `spec.md:62` that both list queries must fetch-join `party`: `findAllWithAuthor` for `getAllPosts` and `findAllByAuthorUuidWithAuthor` for `getPostByAuthorUuid`.
  - The integration test calls only `/posts/author/${few.uuid}?size=20` and `/posts/author/${many.uuid}?size=20`. See `PlanPartyWindowIntegrationTest.kt` (diff lines 1007-1014). That route is `PostController.kt:109` → `findAllByAuthorUuidWithAuthor`.
  - `GET /posts` (`PostController.kt:85` → `PostService.kt:188` `findAllWithAuthor`) is never counted. The mock test `GetAllPostsPlanResolutionTest` cannot see lazy loads. That is the premise of C-r1-02.
- **Decision it breaks:** C-r1-02, AT-006 (REQ-006), and the intent success criterion "목록 경로에서 반복문 안 쿼리가 늘지 않음".
- **Impact:** The new per-row read `post.party.itinStart`/`itinFinish` in `resolvePlanView` is pinned against lazy loading on one list query only. If the `party` fetch join were dropped from `findAllWithAuthor`, `GET /posts` would run one more SQL statement per post and no test would fail. `GET /posts` is the main list path and the one the criterion names.

## Follow-ups

- A stale comment at `PostService.kt:365` still says the plan is "made world-readable via PlanAccessGuard". That class is deleted, and the matching test comment in `PostPlanOwnershipTest` was updated. This line was not.

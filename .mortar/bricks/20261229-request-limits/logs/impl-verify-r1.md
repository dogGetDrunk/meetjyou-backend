No defects found.

## Follow-ups
- The five committed acceptance test files match `logs/acceptance-tests-r1.md` in every case, input, and assertion, with only compilation, line-length, and helper-extraction adjustments (`object : SocialVerifier` in `AuthRateLimitHttpAcceptanceTest.kt` because `SocialVerifier` is not a `fun interface`, `FilterHarness` in `AuthRateLimitFilterAcceptanceTest.kt`, `SortListCatalog`/seed helpers in `SortAllowlistAcceptanceTest.kt`, and line wrapping in `PageSizeLimitAcceptanceTest.kt` and `ServerDefaultSortErrorAcceptanceTest.kt`).
- `SortAllowlistAcceptanceTest.kt` checks exact UUID lists for `GET /posts` (AC7, AC10) and `GET /notices` (AC8) without a scoping filter; it is isolated today by its `@MockBean` `discordAlertService` context, but would become sensitive if another test sharing that context seeded posts or notices.

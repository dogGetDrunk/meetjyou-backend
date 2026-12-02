### C-r1-01 Two conflicting rules for the migration version number

- **Defect:** REQ-005 gives two rules for the migration version that disagree with each other. It names the file `V52__add_party_notice.sql` because "party-first-creation이 `V51` 사용 중". It also says the number is "머지 직전 `origin/main` 최신 번호 + 1로 다시 맞춤". The same two rules appear in 확정 인터페이스 / DB 스키마 ("Flyway `V52`, 번호는 머지 직전 재조정").
- **Where they disagree:** If party-first-creation has not merged yet, `origin/main` max + 1 is `V51`. That collides with the in-flight branch.
- **Impact:** If this task merges second with `V51`, Flyway fails on the duplicate version. If it merges first as `V52` and party-first-creation later lands `V51`, Flyway validation on a DB that already applied `V52` rejects the out-of-order `V51` (`outOfOrder` is off by default). That breaks startup on the next deploy. Neither the intent nor the spec says which branch renumbers.
- **Suggested fix (main designer decides):** State one rule. For example, "max(`origin/main`, open in-flight branches) + 1, and whichever task merges second renumbers and reruns dockerTest". Or "`origin/main` + 1 only, and the second merger renumbers". Record which task owns the renumbering.

### C-r1-02 The `party.notice` migration is never checked against MySQL

- **Defect:** REQ-005 lists "수용 테스트 ID: AT-005 … 마이그레이션은 dockerTest(Flyway)에서 실행". But AT-005, AT-006 and AT-007 are all H2 tests. Per the spec's own fact list, H2 builds the schema from the entity with Flyway off (`application-test.yml`, `ddl-auto: create-drop`).
- **Why nothing catches a bad migration:** No dockerTest is named that reads or writes `party.notice`. The gate in the project context is `./gradlew test build`, which does not run `dockerTest`.
- **Impact:** A missing, misnamed or mistyped `ALTER TABLE` (for example the wrong column name or a `VARCHAR` with a smaller limit) passes every gated test. Production runs `ddl-auto: none`, so the first notice read or write fails at runtime. Criterion 9 passes, but criteria 4 to 8 are not verified against the real schema.
- **Suggested fix:**
  1. Name a MySQL dockerTest that, after Flyway runs, saves and reloads a `Party` with a `notice` of `NOTICE_MAX_LENGTH` characters including multibyte text. Either an existing schema test that is extended, or a new one.
  2. Require running `./gradlew dockerTest` before finishing, since the gate does not.

### C-r1-03 No acceptance criterion when the plan and party share no days

- **Defect:** The REQ-001 criterion is limited to "`cut` 결과의 `memo` 는 항상 `null`(겹치는 날이 있을 때)". The spec does not say what `cut` returns when the plan and the party itinerary share no days. It also adds no test for that case.
- **Impact:** If the no-overlap branch returns a `GetPlanResponse` (for example with an empty day list) built by copying the source, the memo still reaches non-owners on that branch. That violates G8, "소유자 외 누구에게도", and success criterion 1. The current wording would let that implementation pass.
- **Suggested fix:**
  1. State the no-overlap result explicitly: either `cut` returns `null`/404, or it returns a response with `memo == null`.
  2. Add a `PlanPartyWindowTest` case with a non-empty input `memo` and a party window that shares no days with the plan, asserting that outcome.

### C-r1-04 No test for the owner seeing their memo on the recruitment-post list

- **Defect:** Success criterion 3 says "소유자는 같은 경로에서 메모를 그대로 받음", and the paths in criterion 1 include "모집글 단건과 목록의 `plan`". REQ-003 adds an owner check only to "작성자 단건". Its acceptance criterion also covers the owner on the single post only. Neither AT-003 nor AT-004 covers the post list as seen by the author.
- **Impact:** If the list path cuts the plan without checking the viewer (for example, a batch path that skips `forViewer` for the current user), the author loses their own memo in the list. Criterion 3 fails, and no test notices.
- **Suggested fix:** Add an "작성자 목록" case to `post/GetAllPostsPlanResolutionTest.kt` asserting `plan.memo == "private memo"` for the owner. Add the matching line to REQ-003's acceptance criterion.

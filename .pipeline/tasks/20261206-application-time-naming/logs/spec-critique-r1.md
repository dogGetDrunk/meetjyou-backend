### C-r1-01 The push data time and the stored row time may differ below the microsecond, so the exact-equality check can fail on Linux CI

- **Defect:** REQ-003 has the push data write `membership.joinedAt.toString()`. That value is the managed entity's in-memory `Instant`, taken in the same transaction as `pending()` (or row creation) and never re-read from the DB. AT-001 then compares it with `storedApplicationTime(...)` "by exact `Instant` equality" (spec REQ-003, Test line). The spec never says what precision `joinedAt` holds when it is assigned.
- **Why it matters:** on Linux with JDK 15 or later, `Instant.now()` carries nanoseconds. A MySQL `DATETIME(6)` column (or H2 `TIMESTAMP`) keeps at most microseconds, and MySQL rounds the fraction by default.
  - The REST surfaces read the stored value, but the push carries the unrounded in-memory one. That breaks intent criterion 3 ("그 신청 행의 신청 시각과 같음") and the "same value everywhere" premise in production.
  - AT-001 can pass on macOS, where `Instant.now()` only has microseconds, and fail on Linux CI.
  - The input documents don't show whether `pending()` or the creation path already truncates. If they do, this item is moot, and the spec should say so as the reason exact equality holds.
- **Impact:** the acceptance test depends on the OS clock, and the push and API values can differ in production.
- **Suggested fix:** the main designer decides where the value gets fixed. Options are truncating at assignment, or making the push data use a value guaranteed equal to the persisted one. The spec should state that choice, and REQ-005 should be adjusted if it needs an edit to `UserParty.kt`, because REQ-005 currently forbids any diff in that file. That is stricter than intent, which excludes only renaming the entity field and column. AT-001 should then pin equality in a way that cannot pass by clock-resolution luck.

### C-r1-02 The members and my-parties check cannot tell application time apart from approval time

- **Defect:** REQ-001 (c) approves the re-applicant with entity `approve()` and then checks that `appliedAt` equals the stored row time on the members list and my parties. The spec justifies the scene with "the scene with a moved application time is exactly what makes a wrong source visible". On these two surfaces the plausible wrong source is the approval time (`statusChangedAt`), not the old application time. Per the party rules, re-application through `pending()` sets `joinedAt` and `statusChangedAt` to the same instant. The `approve()` call then follows immediately, so the approval time differs from the application time only by the gap between two clock reads in the test. After DB precision rounding that gap may be zero.
- **Why it matters:** intent's motivating bug is exactly this mix-up. Its example is a member who applied 12/1 and was accepted 12/3, whose `joinedAt` shows 12/1. AT-001 as specified may not detect an implementation that sources `appliedAt` from the approval time on surfaces 5 and 6, so criterion 1 is not reliably pinned there.
- **Suggested fix:** in the scene, make the approval time clearly later than the stored application time, for example a stored `statusChangedAt` or approval clock hours after the re-application. Then assert that `appliedAt` (and the old `joinedAt`) equal the application time and not the approval time.

### C-r1-03 The required `result.md` contents have no requirement or acceptance check

- **Defect:** intent's 포함 범위 requires `result.md` to tell the frontend four things:
  - the new key
  - that the old keys stay for now and will be removed
  - the meaning of the host row's value (party creation time)
  - the pending-list order

  The spec covers this only as milestone 2, "result (with the frontend-doc wording and the old-key removal follow-up)". There is no REQ, no list of the four items, and no check. The host-row meaning appears only as KDoc in "Fixed interfaces".
- **Impact:** an in-scope deliverable that the main session relies on for the frontend doc can ship incomplete, and nothing in the plan flags it.
- **Suggested fix:** add a requirement listing the four `result.md` contents, with acceptance by review of `result.md` against that list.

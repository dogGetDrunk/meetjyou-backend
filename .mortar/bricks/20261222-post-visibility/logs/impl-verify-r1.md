### V-r1-01 Lounge list sorted by an old status name in descending order now returns equal-status posts in the opposite order

- **Kind:** silent reversal, and an acceptance criterion not met (AC23, REQ-004).
- **Grounds, decision text:**
  - `spec.md` REQ-004: "Old sort names keep working and keep today's order: `recruitmentStatus` and `progressStatus` through `LegacyPartySort` ... and the direct post-list properties `status` and `progressStatus` in `ofPostList`, which already serves the default id query, the criteria search and the posts-by-host query."
  - `intent.md` AC23: "오류 없이 지금과 같은 순서".
  - The later agent decision in `decisions.md` ("옛 상태 이름으로 정렬할 때만 마지막 기준으로 id를 더함") and the matching `spec-changelog.md` row add an id as the last order to fix rows whose order was undefined between pages. Neither names a direction, and neither says that a list with an existing id tie-break changes its order.
- **Grounds, code:**
  - `GET /posts` already had a defined tie-break before this change. `src/main/java/com/dogGetDrunk/meetjyou/post/PostListPages.kt:41-45` (`withIdTieBreak`) appends `id` in the direction of the last requested order. The diff changes only a comment in that file.
  - `PostListPages.find` calls `LegacyPartySort.ofPostList` first (`PostListPages.kt:21`), then `withIdTieBreak` (`PostListPages.kt:24`).
  - The new `withTieBreak` in `src/main/java/com/dogGetDrunk/meetjyou/companion/LegacyPartySort.kt:72-75` always appends `Sort.Order.asc(id)` when a status order is present. `withIdTieBreak` then finds an `id` order and returns without adding its own.
  - Result for `GET /posts`, plain and searched:

    | Request | Before | Now |
    |---|---|---|
    | `sort=status,desc` | status desc, id desc | `recruitmentOrder` desc, id asc |
    | `sort=progressStatus,desc` (also `party.progressStatus,desc`) | id desc within a group | id asc within a group |
    | `sort=party.recruitmentStatus,asc` (translated to a descending order) | id desc within a group | id asc within a group |

  - The same flip happens when a status order is followed by another descending order and both values are equal.
- **Grounds, tests:** no test exercises this part of AC23.
  - `OldStatusSortAcceptanceTest` and the AC23 part of `PostVisibilityAcceptanceDockerTest` always add the start date, ascending, as a second order, and every start date differs. The id order is never reached.
  - `StatusSortPagingAcceptanceTest` checks only that each post appears exactly once.
  - `LegacyPartySortTest` pins the new ascending id for `ofPostList`.
- **Decision it breaks:** REQ-004 (accepted critique item C-r1-03) and AC23. It also touches AC24, since these are requests the current app may already send.
- **Impact:** most posts share a status, so nearly the whole order within each group is decided by the id. A client that sorts the lounge by one of these names in the affected direction now gets the oldest posts of each group first instead of the newest, so its first page holds different posts than today. Lists that had no tie-break before (posts by host, companion lists) are not affected by this item.

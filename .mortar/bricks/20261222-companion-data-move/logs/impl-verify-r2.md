## Closure

- V-r1-01: closed — `src/main/java/com/dogGetDrunk/meetjyou/companion/CompanionBulkDeleter.kt:21` now gives the delete order as chat data, chat rooms, companion preferences, view counts and view logs, applications, memberships, plan markers, plans, then posts. That matches `deleteAll` (`src/main/java/com/dogGetDrunk/meetjyou/companion/CompanionBulkDeleter.kt:50-61`), and the KDoc no longer mentions a party table.
- V-r1-02: closed — `.claude/rules/party.md:9` now names `CompanionPackageAcceptanceTest` as the guard, and that file exists at `src/test/java/com/dogGetDrunk/meetjyou/acceptance/convention/CompanionPackageAcceptanceTest.kt:1`.

No defects found.

## Follow-ups

- The fix diff's other comment and rule edits match the code. comp_preference and the view tables do cascade (`V14__AddConstraints.sql`, `V16__add_post_view_tables.sql`), the `chk_companion_plan*` CHECKs are in `V62__companion_on_post.sql`, the orphan sweep removes every party image (`OrphanImageSweepScheduler` with `SweepOwner(... PARTY_*) { emptyList() }`), and `place.name` is the association sort path that `PostListQueries` names.

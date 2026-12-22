### V-r1-01 `CompanionBulkDeleter` KDoc still describes the old party delete chain, which contradicts the code

- **Kind:** the spec requires a fix that was not made. REQ-009 asks for `src/main` comments that describe the party row to be corrected now that the row is the post. This comment documents an order REQ-006 rules out.
- **Grounds:** `src/main/java/com/dogGetDrunk/meetjyou/companion/CompanionBulkDeleter.kt:21-28` says "Deletes whole parties … because no FK to party cascades: chat data → chat rooms → post children → posts → memberships → party plan markers → party plans → parties". The code below it (`deleteAll`, lines 53-61) deletes in this order: comp_preference, view counts, view logs, applications, members, plan markers, plans, then posts last. No party table is left to delete.
- **Decision broken:** REQ-009: "Comments in `src/main` that say 'party row' are corrected where the row is now the post". REQ-006 fixes the order as "chat data → rooms → `comp_preference`, view counts, view logs → applications → members → plan markers → plans → posts".
- **Impact:** this is the only code allowed to hard-delete a companion. A maintainer who follows the comment would delete posts before their members and plans, which fails on the non-cascading foreign keys.

### V-r1-02 Companion rule file says `ConventionTest` guards "no party entity, repository or table", but it does not

- **Kind:** an acceptance criterion is not met. AC23 requires that the rule files contain no wrong sentences after the move.
- **Grounds:** the new `.claude/rules/party.md` (in the diff, and the same as the brick's `rules/party.md`) has this first bullet: "There is no party entity, repository or table (`ConventionTest`, `V62`)". `src/test/java/com/dogGetDrunk/meetjyou/convention/ConventionTest.kt` has no rule that mentions party or companion (a grep for `party|companion` finds nothing). The check actually lives in the locked `src/test/java/com/dogGetDrunk/meetjyou/acceptance/convention/CompanionPackageAcceptanceTest.kt`. REQ-002 had planned it as "AC4 new check in `T/convention/ConventionTest.kt`". The criterion itself is covered by the acceptance test, so the only defect is the wrong reference in the rule file.
- **Decision broken:** AC23 ("규칙 파일과 루트 `CLAUDE.md` 의 내용: 이관 뒤 틀린 문장이 없음").
- **Impact:** a reader looking for the guard opens `ConventionTest` and finds nothing. Someone editing that file may assume a guard exists there that does not.

## Follow-ups

- REQ-006 says `PartyLockFreshReadDockerTest` and `PostLockFreshReadDockerTest` would be merged. Both files are still separate under `src/dockerTest/.../companion/`. No assertion was lost; the spec's test plan and the actual layout just differ.
- REQ-002 names a `Post.hidden(...)` factory. `CompanionInfoService.createParty` uses the constructor and relies on `hidden` defaulting to `true`. Behaviour is the same.
- Possible gap in `PostService.createPost` / `buildCreatePostResponse`: a `CREATE_POST` key recorded before the post was hidden still points at the old uuid. Replaying that key after a hide, or after a re-publish, looks it up with `findVisibleByUuid` and returns 404 `PostNotFoundException` instead of a replay. No decision covers this input.

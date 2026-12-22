No defects found.

## Follow-ups

- When a second delete of the same post passes `CompanionRouteResolver` and then waits behind the first one, it answers 404 with `PartyNotFoundException`'s code instead of the post one (`src/main/java/com/dogGetDrunk/meetjyou/companion/CompanionExitService.kt:68`). The status is still 404 and the spec's REQ-004 step 1 names this exception, so this is not a deviation. The other new `/posts/{postUuid}` routes translate the uuid the same way.
- Still open from round 2: the KDoc of `PostRowLock.lockVisibleByUuid` says the result is null when the post "was hidden meanwhile" (`src/main/java/com/dogGetDrunk/meetjyou/post/PostRowLock.kt:14`), but a visible post can no longer turn hidden. This line is outside the fix diff and does not affect behavior.
- This run was read-only, so no test was executed here. The MySQL result for the lock change (10 cases of `CompanionRouteRaceAcceptanceDockerTest` and 3 of `PostUpdatePartyCompleteDeadlockDockerTest` passing) is taken from `spec-changelog.md:24`.

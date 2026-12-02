## Closure
- V-r1-01: closed — `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyRequestValidationTest.kt:142` rejects a blank name and `:143` rejects a 21-char name for AT-001-4. AT-003-7 is now checked on `UpdatePartyInfoRequest`: capacity 0 and over max are rejected at `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyRequestValidationTest.kt:167`, and finish before start at `src/test/java/com/dogGetDrunk/meetjyou/party/CreatePartyRequestValidationTest.kt:176`. These match the DTO constraints at `src/main/java/com/dogGetDrunk/meetjyou/party/dto/UpdatePartyInfoRequest.kt:18` and `:34`.
- V-r1-02: closed — `src/test/java/com/dogGetDrunk/meetjyou/common/exception/UniqueConstraintConflictsTest.kt:35` maps `post.uk_post_party` to `PARTY_POST_ALREADY_EXISTS`. `src/dockerTest/java/com/dogGetDrunk/meetjyou/common/UniqueConstraintConflictsDockerTest.kt:158` sends a real MySQL duplicate insert through `UniqueConstraintConflicts.errorCodeFor`, and `:197` adds `uk_post_party` to the schema-existence list (mapping at `src/main/java/com/dogGetDrunk/meetjyou/common/exception/UniqueConstraintConflicts.kt:30`).
- V-r1-03: closed — `src/test/java/com/dogGetDrunk/meetjyou/place/TravelDestinationApiIntegrationTest.kt:250` checks the post detail response after a `PUT /parties/{uuid}`. It covers capacity, itinStart, itinFinish, location and region code. The same check runs on the full list (`:251`), the host's list (`:253`) and the `PUT /posts/{uuid}` update response (`:257`).

No defects found.

## Follow-ups
- spec.md:61 assigns AT-003-1 and AT-003-3 to `PostPartySyncIntegrationTest`, but the new test is in `TravelDestinationApiIntegrationTest`. It covers the criterion as written, so only the location differs from the assignment.
- `statementCount` now runs each block twice and keeps the smaller count. Every current caller only does GETs on lists (`TravelDestinationApiIntegrationTest.kt:294-317`, `PlanPartyWindowIntegrationTest.kt:187-200`), so running twice is safe. A future caller whose block writes data or bumps view counts would break that comment's assumption.
- AT-007-1 (gate `./gradlew test build` and `dockerTest`) was not re-run in this read-only session.

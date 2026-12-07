No defects found.

## Follow-ups

- The fix diff only changes `src/dockerTest/java/com/dogGetDrunk/meetjyou/chat/ReadCursorMonotonicDockerTest.kt`. That test now calls `ChatReadService.markMessageAsReadForMembers` with the reader's membership id, so it runs the same locked cursor path (`advanceReadCursors` → `ChatReadCursorStore.lockCursors`) that SEND uses. Its assertions are the same as before: the cursor stays at the newer id and exactly one read event is sent.
- This run did not execute `./gradlew dockerTest` because the verifier is read-only. The test was only compared statically with the signature at `ChatReadService.kt:307`.

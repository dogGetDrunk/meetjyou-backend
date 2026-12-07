## Closure

- V-r1-01: closed — `.pipeline/tasks/20261207-loadtest-round-1/result.md:43` records the median of 8.86 flows/s (stage 2.5) and the 45.8% spread. The rest of what REQ-003 asks for is also there: the per-repetition limit, flows/s, rps and first-FAIL APIs (`result.md:35-41`), the p95 margin (`result.md:47-57`), DB steal and resources per stage (`result.md:59-72`), PAR counts (`result.md:74-76`), server and tool commits (`result.md:29-30`), cleanup and accepted residue (`result.md:78-82`), the v1 reference (`result.md:84-92`), the stop-rule judgment with the human decisions (`result.md:94-103`), and G2 "two data scales" marked not met (`result.md:20`).
- V-r1-02: closed — `src/test/java/com/dogGetDrunk/meetjyou/chat/connection/ChatStompInterceptorConnectTest.kt:199` makes the access row report a LEFT membership and asserts `ChatRoomAccessDeniedException` with no room entry (`ChatStompInterceptorConnectTest.kt:193-204`). The same rejection is also checked against the real access query in `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompQueryCountIntegrationTest.kt:149`, for both LEFT and BANNED (`ChatStompQueryCountIntegrationTest.kt:143-152`).
- V-r1-03: closed — `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatServiceTest.kt:157` makes `lockByUuid` return null and asserts `ChatRoomNotFoundException` with nothing saved. That matches the only guard left in the code, at `src/main/java/com/dogGetDrunk/meetjyou/chat/ChatService.kt:49`. The integration test at `src/test/java/com/dogGetDrunk/meetjyou/chat/ChatStompQueryCountIntegrationTest.kt:176` checks the same rejection.

No defects found.

## Follow-ups

- The CONNECT integration test for a LEFT member still passes if `ChatRoomAccess.from` lets LEFT through, because the later entry step rechecks membership and rejects it. `result.md` says so itself. Only the unit test at `ChatStompInterceptorConnectTest.kt:193-204` would catch that change to the access check itself.

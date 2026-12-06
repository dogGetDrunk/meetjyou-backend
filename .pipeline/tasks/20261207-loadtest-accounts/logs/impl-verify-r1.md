### V-r1-01 Isolation test does not check that the batch leaves existing accounts' nicknames unchanged

- **Kind:** an acceptance criterion not met. Part of AT-004 has no test that exercises it as written.
- **Grounds:** spec.md REQ-003 Acceptance says: "with a real-shaped user (KAKAO, numeric external id) and the `loadtest-synthetic` user present, a batch issue returns neither uuid and leaves both rows (nickname, preferences) unchanged". The case "묶음 발급은 둘 중 누구에게도 토큰을 주지 않고 둘 다 그대로 둔다" in `src/test/java/com/dogGetDrunk/meetjyou/user/LoadTestTokenBatchIntegrationTest.kt` (diff lines 782-797) checks four things:
  - The issued uuids exclude both users.
  - Both users' preferences are unchanged.
  - The real user's social row is unchanged.
  - It never re-reads either user's `nickname` after the batch call.
- **No other test covers the nickname part.** No other test in the diff or the checkout asserts the nickname half of "leaves both rows unchanged" for the real user or the `loadtest-synthetic` user.
- **Decision broken:** REQ-003 / AT-004 (intent success criterion 4, namespace isolation).
- **Impact:** low. A regression that renamed an existing non-numbered account, for example a nickname lookup reaching outside the `lt-` namespace, would pass this test. Today's code never writes another account's nickname, so the gap is in the test only. Behavior is not affected.

## Follow-ups

- The AT-007 social-row count uses `external_id LIKE 'loadtest-0%'` instead of the spec's `loadtest-0______`. It is equivalent on the spec's own fresh database but broader in general.

### V-r1-01 The host-row note on the new `appliedAt` properties is a line comment, not the KDoc the spec requires

- **Kind:** a fixed interface that differs from the code.
- **Grounds:** the spec's "Fixed interfaces" section says: "KDoc on the new `appliedAt` properties of the members and my-parties DTOs: for the host row this is the party creation time (the host never applied)". Both DTOs put that text in a `//` line comment instead, so it is not KDoc:
  - `src/main/java/com/dogGetDrunk/meetjyou/party/dto/GetPartyMembersResponse.kt:16` (diff line 202): `// Latest application time; on the host's own row the party creation time, since the host never applied.`
  - `src/main/java/com/dogGetDrunk/meetjyou/party/dto/GetMyPartyResponse.kt:29` (diff line 161): the same comment.
- **Decision it breaks:** spec "Fixed interfaces / API signatures and DTOs" (the KDoc line). This supports REQ-006 item (3) and the intent's out-of-scope line "파티장 행 값의 의미 변경 … 값은 그대로 두고 문서에만 적음".
- **Impact:** the host-row meaning does not show in IDE or KDoc documentation for these properties. The value and the JSON keys are correct, and the test results are unaffected.

## Follow-ups

- `ReapplicationTimeIntegrationTest.joinRequestOutboxData` reads `notificationOutboxRepository.findAll().single { it.type == PARTY_JOIN_REQUEST }` across the whole table. If another integration test in the same Spring context leaves a `PARTY_JOIN_REQUEST` outbox row behind, `single` fails. Filtering by the scene's party uuid or host would make the test independent of order.
- `result.md` is still the empty template. REQ-006 (the four frontend notes, the under-one-second difference between push and list values, follow-up #344) and the old-key removal follow-up are due in milestone 2, before the PR.
- `config/detekt/baseline.xml` rewrites the existing `LongParameterList:NotificationOutbox` entry to match the new `@Column(length = DATA_JSON_SCHEMA_LENGTH)` signature. It is the same finding, not a new one, but the project rule says "don't add to it". Worth confirming this rewrite is acceptable.

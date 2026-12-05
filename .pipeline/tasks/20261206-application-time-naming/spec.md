# Spec

## Requirements

### REQ-001 — one key `appliedAt` on every application-time surface (intent criterion 1)

- Requirement: the seven surfaces expose the row's application time (`UserParty.joinedAt`) under the JSON key `appliedAt`:
  1. per-party pending list `GET /parties/{partyUuid}/join-requests` → `PendingJoinRequest.appliedAt`
  2. notification center received applications → `ReceivedApplicationItem.appliedAt`
  3. notification center sent applications → `SentApplicationItem.appliedAt` (already named so; pin only)
  4. `/users/me/applications` → `MyApplicationResponse.appliedAt` (already named so; pin only)
  5. party members list → `PartyMemberResponse.appliedAt`
  6. my parties list `/users/me/parties` → `GetMyPartyResponse.appliedAt`
  7. join-request push data (`NotificationPayload.data` of `PARTY_JOIN_REQUEST`) → key `appliedAt`
- Acceptance: serialising each response with the application's Spring `ObjectMapper` (integration context) yields a node `appliedAt` whose value equals the stored row time. The push data stored in the outbox `dataJson` of the re-application has an `appliedAt` key within one second of the stored row time (the push carries the in-memory value, the column keeps whole seconds; exact equality of the source is REQ-003).
- Acceptance test ID: AT-001
- Test: changed `ReapplicationTimeIntegrationTest` (existing scene: rejected applicant re-applies 24h later, another applicant pending). It already proves surfaces 1–4 carry the re-application time through the Kotlin properties; it is changed to (a) serialise surfaces 1–4 with the autowired `ObjectMapper` and read `appliedAt`, (b) read the outbox row of the re-application and check that `appliedAt` exists and lies within one second of the stored row time, (c) after the host's approval of the re-applicant (entity `approve()` plus a `ChatRoom` seeded in the scene, with the stored approval time `statusChangedAt` set hours after the re-application) serialise the members list and the re-applicant's my-parties list and check that `appliedAt` and the old `joinedAt` equal the application time and differ from the approval time. No existing test covers the members list, my parties or the push data through JSON with the real `ObjectMapper`, and the scene with a moved application time is exactly what makes a wrong source visible, so extending this test beats a new one.

### REQ-002 — old keys stay with the same value (intent criterion 2)

- Requirement: during the app transition the old keys keep being sent with the same value: `requestedAt` on surfaces 1, 2, 7; `joinedAt` on surfaces 5, 6. They are marked deprecated (Kotlin `@Deprecated` on a getter-only property delegating to `appliedAt`, and `@get:Schema(deprecated = true)` for the API docs). Surfaces 3, 4 have no old key.
- Acceptance: in the same serialised nodes as AT-001 (outbox push data included), the old key exists and its text equals the `appliedAt` text.
- Acceptance test ID: AT-001 (same assertions, same test)
- Test: the AT-001 change above asserts both keys per node.

### REQ-003 — push data time is the row's application time (intent criterion 3)

- Requirement: `PartyService.notifyHostOfJoinRequest` writes `membership.joinedAt.toString()` for `appliedAt` and `requestedAt` instead of a fresh `Instant.now()`.
- Acceptance: when the published event is built for a membership whose `joinedAt` is a fixed past instant (a resubmitted PENDING request, which keeps its row time), the event data `appliedAt` and `requestedAt` equal that instant's `toString()` exactly.
- Acceptance test ID: AT-003
- Test: changed `RequestJoinPartyTest` case "이미 PENDING 상태인 신청을 다시 제출하면(응답 유실 재시도)": it already fixes `joinedAt` to `EARLIER_APPLICATION` and resubmits; it is extended to capture the published `NotificationEvent` and assert both keys equal `EARLIER_APPLICATION.toString()`. On the old code the value is a fresh `Instant.now()`, so it fails. The fixed past instant makes the check independent of clock and column precision (critique C-r1-01). Stored-vs-pushed sub-second difference in production is accepted (decisions.md C-r1-01).

### REQ-004 — per-party pending list order (intent criterion 4)

- Requirement: `PartyService.getPendingJoinRequests` orders requests by application time ascending, ties by `UserParty.id` ascending. The order is applied in the service on the result of `findAllWithUserByPartyUuidAndMemberStatus`; the shared query is not changed, so chat (`ChatService`) and the other `PartyService` callers keep their order.
- Acceptance: given PENDING rows returned in an arbitrary order with two rows sharing one instant, the response lists them oldest first and the tied pair by id.
- Acceptance test ID: AT-002
- Test: new case in `GetPendingJoinRequestsTest` (unit, mocked repository). No existing test feeds the pending list rows out of order or with equal times; the existing cases check one row or check by `associateBy`, which is order-blind. The integration scene of AT-001 also checks the list as `[other (48h ago), reapplicant (now)]`, i.e. ascending on real stored data.

### REQ-005 — entity, column and `sort=joinedAt` unchanged (intent criterion 5)

- Requirement: no change to `UserParty.joinedAt`, the `joined_at` column, the repository queries, the controllers' `@PageableDefault(sort = ["joinedAt"])`, and no Flyway migration.
- Acceptance: the received-applications page in AT-001 still sorts with `Sort.by(DESC, "joinedAt")` and puts the re-applicant first; the diff touches no file under `db/migration/`, `UserParty.kt` or `UserPartyRepository.kt`.
- Acceptance test ID: AT-001 (existing sort assertion kept as is) plus diff review
- Test: the existing received-order assertion of `ReapplicationTimeIntegrationTest`, used as is.

### REQ-006 — frontend notes in result.md (intent scope, last item)

- Requirement: `result.md` states for the frontend doc: (1) the new key `appliedAt` on the seven surfaces, (2) the old keys (`requestedAt` on pending list, received applications, push data; `joinedAt` on members list and my parties) stay with the same value for now and will be removed after the app moves (follow-up), (3) on the host's own row (members list, my parties) the value is the party creation time, since the host never applied, (4) the per-party pending list is ordered oldest application first, ties by row id. It also notes that the push value can differ from the list value below one second (DB keeps whole seconds) and the follow-up issue #344 (separate application entity).
- Acceptance: review of `result.md` against this list before the PR.
- Acceptance test ID: none (document review)

## Fixed interfaces

### API signatures and DTOs

- `PendingJoinRequest(…, applicationNote, appliedAt: Instant)` + deprecated `requestedAt: Instant get() = appliedAt`
- `ReceivedApplicationItem(…, applicationNote, appliedAt: Instant, read)` + deprecated `requestedAt`
- `PartyMemberResponse(…, role, appliedAt: Instant)` + deprecated `joinedAt`
- `GetMyPartyResponse(…, role, appliedAt: Instant, createdAt, …)` + deprecated `joinedAt`
- `SentApplicationItem`, `MyApplicationResponse`: unchanged
- Push data map for `PARTY_JOIN_REQUEST`: adds `"appliedAt"`, keeps `"requestedAt"`, both `membership.joinedAt.toString()`
- KDoc on the new `appliedAt` properties of the members and my-parties DTOs: for the host row this is the party creation time (the host never applied)
- Endpoints, paths, query parameters, sort keys: unchanged

### DB schema

- None.

## Milestones

1. DTOs, push data and pending order in one commit with the AT-001/AT-002 test changes
2. Gate, verification, result (with the frontend-doc wording and the old-key removal follow-up)

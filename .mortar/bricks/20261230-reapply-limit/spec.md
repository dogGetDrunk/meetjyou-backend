# Spec

> Public repository: this file describes the behaviour after the change only.

## Background facts (checked 2026-12-30)

- `AC` ids are those of `intent.md`.
- `companion_application.status` is `VARCHAR(10)` without a check constraint (`V62__companion_on_post.sql`), so the new value `CANCELLED` (9 characters) needs no migration. H2 builds its schema from the enum.
- Readers that take the latest application of a pair whatever its status: `CompanionService.resolveApplication`, `CompanionService.lockLatestApplication` (cancel, approve, reject), `CompanionExitService.rejectNonMemberLeave`, `CompanionApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn` (`myApplicationStatus`), `ApplicationInboxRepository.SHOWN_SENT` (sent lists, counts, single read).
- Every other reader filters by `PENDING` or `ACCEPTED`, so a cancelled row never reaches it: host pending lists and counts, completion and exit locks, accepted application times, withdrawal's own pending rows.
- `CompanionBulkDeleter` deletes applications by post and `WithdrawnUserActivityPurger` by applicant, whatever the status.
- `requestJoinParty` and `requestJoinCompanion` share `submitJoinRequest`; both route families share cancel, approve and reject.

## 요구사항

### REQ-001 A cancelled application stays as a row

- 요구사항: `ApplicationStatus.CANCELLED` and `CompanionApplication.cancel(now)`: sets `status` and `statusChangedAt`, changes nothing else (note, `appliedAt`, both read flags stay). `CompanionService.cancelJoinRequest` calls it on the locked row in place of the delete. Lock order is unchanged: post, then application. Withdrawal still deletes the account's own pending applications.
- 수용 기준: AC13, AC17.
- 수용 테스트 ID: AT-001
- 테스트: changed `CancelJoinRequestTest` (the delete call becomes a status check) and `CompanionApplicationTest` (the transition). New acceptance tests: no existing test cancels through the API and then reads the stored row or deletes the post or the account.

### REQ-002 The re-application decision

- 요구사항: under the post lock, after the existing checks (completed, recruiting, capacity, membership), `resolveApplication` reads all applications of the pair with one plain read and decides in this order:
  1. one is `PENDING`: return it (same row, same notification key)
  2. two or more are `REJECTED`: `PARTY_JOIN_REAPPLY_EXHAUSTED`
  3. the latest rejection is less than 3 days old: `PARTY_JOIN_REJECTED_COOLDOWN`, also when a cancelled application is newer
  4. the latest cancellation is less than 30 minutes old: `PARTY_JOIN_CANCELLED_COOLDOWN`
  5. otherwise a new row
- Age is `now - statusChangedAt`; an age equal to the limit is allowed. A refusal writes no row and publishes no notification. A rejection counts whoever made it; automatic rejection happens only on completion, after which nobody can apply.
- The rule is a pure function of the history and `now` (`ReapplicationRule`), so `CompanionService` only maps its answer to an exception. The read stays a plain read: a locking read that matches no row gap-locks the applicant index.
- 수용 기준: AC1 to AC8, AC14, AC15, AC18, AC22.
- 수용 테스트 ID: AT-002
- 테스트: changed `RequestJoinPartyTest`, `ReapplicationTimeIntegrationTest`, `CompletionAutoRejectIntegrationTest` (25 hours becomes more than 3 days, the other checks stay). New unit spec for `ReapplicationRule` (boundary values and overlap order need a fixed `now`, which no existing test controls). Acceptance: `JoinRequestRouteAcceptanceTest` and `SentApplicationReadAcceptanceTest` hold the old 25 hour value and are changed by the tester; the other cases are new.

### REQ-003 A cancelled application is invisible everywhere else

- 요구사항: "latest application" outside REQ-002 means the latest one that is not `CANCELLED`:
  - `findFirstByPostLegacyPartyUuidAndApplicantUuidOrderByIdDesc` is replaced by `findLatestNotCancelled(partyUuid, applicantUuid)`
  - the `max(id)` subqueries of `findLatestByApplicantUuidAndPartyUuidIn` and `SHOWN_SENT` skip cancelled rows, so the row before a cancelled one shows again
  - `lockLatestApplication` answers null when the row it locked turned out `CANCELLED` (a concurrent cancel won), as it did for a deleted row. So approve and reject that lose the race answer 404 `PARTY_JOIN_REQUEST_NOT_FOUND`, also for a pair with an earlier rejection; a request that starts after the cancel follows AC20
  - `PostApplicationStatus.of` maps `CANCELLED` to null
- No response DTO, status string or list shape changes: `CANCELLED` never appears in a response.
- 수용 기준: AC9, AC10, AC11, AC12, AC16, AC20, AC21.
- 수용 테스트 ID: AT-003
- 테스트: changed: the unit tests that mock the replaced lookup, `PostApplicationStatusTest`, `CompanionMemberLostUpdateIntegrationTest` (cancel leaves a cancelled row instead of none). New acceptance tests on H2 for the reads, on MySQL (`dockerTest`) for AC16 and AC21: no existing test races a cancel on MySQL.

### REQ-004 Error codes

- 요구사항: `PARTY_JOIN_CANCELLED_COOLDOWN` and `PARTY_JOIN_REAPPLY_EXHAUSTED` are new, both 409. `PARTY_JOIN_REJECTED_COOLDOWN` keeps its name and status; messages:
  - `PARTY_JOIN_CANCELLED_COOLDOWN`: "Cannot rejoin within 30 minutes of cancelling a request"
  - `PARTY_JOIN_REJECTED_COOLDOWN`: "Cannot rejoin within 3 days of rejection"
  - `PARTY_JOIN_REAPPLY_EXHAUSTED`: "Cannot rejoin after two rejections"
- One exception class per code, as for the existing one; its own message states the same limit.
- 수용 기준: AC1, AC4, AC6, AC18.
- 수용 테스트 ID: AT-002
- 테스트: changed `ErrorCodeStatusTest` (two rows added to its table).

### REQ-005 Documents

- 요구사항: `docs/spec/feature-gap.md` 1-1 is removed as a gap and appendix A states the implemented rule and that it replaces the 7 days of the definition; API descriptions on both route families:
  - join: names the three 409 codes, each with its rule (30 minutes after a cancel, 3 days after a rejection, one more application after a rejection)
  - cancel: applying again is possible after 30 minutes
  - reject: the applicant can apply once more after 3 days, and not at all after a second rejection
  - no 24 hour or 7 day re-application wording is left. `ApiErrorDocs` lists only the completed-companion errors shared by all writes, not per-route join errors, so it does not change
- Rule document: `.claude/rules/party.md` (re-apply rule, cancelled rows kept and read only by that rule, no row deletion on cancel, cancelling an already cancelled application is 404 as an exception to retry idempotency, the lock text). Comments in code that describe the old behaviour change with it.
- 수용 기준: AC19 (human check).
- 테스트: none; prose. `party.md` is changed through `mortar request add --kind rule-docs`.

## 확정 인터페이스

### API 시그니처·DTO

- Routes, request bodies and response bodies are unchanged. Apply: `POST /posts/{postUuid}/join-requests` and `POST /parties/{partyUuid}/join-requests` (201). Cancel: `DELETE .../join-requests/me` (204). Approve and reject: `POST .../join-requests/{applicantUuid}/approve` and `/reject` (204).
- Refusals are 409 with the error codes above as strings.
- Tests reach the new names as strings only (`"CANCELLED"` in SQL, error code names in JSON), so they compile before the code exists. They move time by updating `companion_application.status_changed_at` (and `applied_at`), never through a clock: production code reads `Instant.now()`.
- Internal names that may change and are not for acceptance tests: `ReapplicationRule`, the repository methods, `CompanionApplication.cancel`, the exception classes.

### DB 스키마

- No migration. `companion_application.status` gains the value `CANCELLED`; `status_changed_at` holds the cancellation time.
- A rollback to the previous version cannot read `CANCELLED`: the rows are deleted first (`delete from companion_application where status = 'CANCELLED'`), written in `result.md`, run by a human.

## 마일스톤

1. Acceptance tests written and locked (red on H2). AC16 and AC21 keep an existing guarantee, so they may already pass on the old code; `dockerTest` cannot run in this session (no Docker socket)
2. REQ-001 to REQ-004 with their unit and integration tests. A unit test proves the branch AC16 and AC21 depend on: a locked row that turns out `CANCELLED` is answered as not found
3. REQ-005, then `mortar gate`. The gate runs `test` and `build` only, not `dockerTest`
4. `./gradlew build dockerTest` of the committed code in CI (`.github/workflows/ci.yml`), read from its log that the AC16 and AC21 specs ran and passed. Until then both count as unverified, never as passed; the brick does not merge without it
5. Post-implementation verification, final gate, PR

# Spec

Scope: split join applications out of `user_party` into a new `party_application` table (one row per application), keep `user_party` for memberships only, and keep every app-visible response identical (intent: "앱이 보는 API 키와 값, 동작은 바꾸지 않음"). Human decisions that shape this spec are recorded in `decisions.md` (direction C, one row per application, member-list order by real join time).

Terms used below:
- application = `PartyApplication` row (`party_application`): `party`, `applicant` (User), `status` (`PENDING | ACCEPTED | REJECTED`), `note`, `appliedAt`, `statusChangedAt`, `hostRead`, `applicantRead`
- membership = `UserParty` row (`user_party`): `memberStatus` (`JOINED | LEFT | BANNED`), `joinedAt` = time the member joined (approval time; host = party creation)
- latest application of a pair = the application with the greatest id for (party, applicant)

## Requirements

### REQ-001 — schema and entities (intent criteria 1, 2)

- Requirement:
  - New entity `PartyApplication` in package `com.dogGetDrunk.meetjyou.partyapplication` with `PartyApplicationRepository` and a row-lock fragment `PartyApplicationRowLock` (same pattern as `UserPartyRowLock`: lock query + `PESSIMISTIC_WRITE` refresh for single-row reads, no refresh for batch locks). The single-row lock locks by primary key (`lockById`: record lock only, no gap lock; the caller finds the latest application's id with a plain read first, and gets null if it was deleted meanwhile). `@DynamicUpdate` (read flags are written without a lock while status changes under one, same reason as `UserParty` #222). State changes only via `accept()`, `reject()`; creation via a factory that sets `PENDING`, `appliedAt = statusChangedAt = now`, `hostRead = false`. `markHostRead()`, `markApplicantRead()`, `isPending()`
  - `UserParty`: drop `applicationNote`, `hostRead`, `applicantRead`, `pending()`, `approve()`, `reject()`; `joinedAt` keeps its column, now set once at construction (= join time). A member row is built by a factory/constructor for an accepted applicant (role MEMBER, JOINED, `joinedAt = statusChangedAt =` the acceptance instant)
  - `MemberStatus` = `JOINED, LEFT, BANNED`
- Acceptance: the entity and repository exist; `UserParty` no longer has application fields; `MemberStatus` has three values; H2 context starts; `EntityColumnWidthDockerTest` passes against the migrated MySQL schema.
- Acceptance test ID: AT-001
- Test: changed `UserPartyTest` (drop the pending/reject cases, keep approve-as-construction, ban, leave); new `PartyApplicationTest` (unit: factory state, `accept`/`reject` reset `statusChangedAt` and `applicantRead`, `markHostRead`). New because no existing test covers a new entity. `EntityColumnWidthDockerTest` as it is (it compares every entity column with MySQL).

### REQ-002 — one row per application, history kept (intent criterion 1)

- Requirement: `PartyService.requestJoinParty` inserts a new PENDING application when allowed; it never rewrites an older application. A rejected applicant re-applying after the cooldown gets a second row; the first keeps its note, `REJECTED`, `appliedAt`, `statusChangedAt`.
- Acceptance: after apply → reject → (rejection 25h in the past) → re-apply with a different note, the pair has two rows: [REJECTED, first note, first time] and [PENDING, second note, new time].
- Acceptance test ID: AT-002
- Test: changed `ReapplicationTimeIntegrationTest` (existing scene: rejected applicant re-applies after 24h, another applicant pending). It already builds the re-application scene; it is changed to seed/read applications instead of membership rows and to assert both rows exist with their own values, while its existing response assertions (REQ-008) stay.

### REQ-003 — membership created at approval (intent criterion 2)

- Requirement: `approveJoinRequest` sets the application to ACCEPTED and inserts a JOINED MEMBER membership whose `joinedAt` is the approval instant; `party.joined++` as now. `user_party` never holds PENDING/REJECTED rows (the enum cannot express them). Party creation keeps the host row with `joinedAt` = creation time.
- Acceptance: after approval, the membership exists with `joinedAt` ≥ the application's `appliedAt` and equal (to the second) to the application's `statusChangedAt`; before approval no membership exists for the applicant.
- Acceptance test ID: AT-003
- Test: changed `UserPartyLostUpdateIntegrationTest` (it already drives approve/reject/cancel on H2 through the service; extended to assert the membership is created only by approve with the approval time). Changed `ApproveJoinRequestTest` to stub the application lock and capture the saved membership.

### REQ-004 — at most one PENDING application per pair, also under concurrency (intent criterion 3)

- Requirement: the request path takes the party row lock (`partyRepository.lockByUuid`, unchanged) as the transaction's first read, then reads the pair's latest application with a plain (non-locking) read and inserts. Because the party lock is the first read, the REPEATABLE READ snapshot is taken after it, so a second request of the same pair (waiting on the party row) sees the first's committed PENDING row and returns it as the same application. No locking read of `party_application` in this path: a `FOR UPDATE` that matches no row takes a gap lock on the `(applicant_id, party_id)` index, and two first applications to different parties landing in the same gap would deadlock on their inserts (critique C-r1-01). No DB-level partial unique index (see Decisions D-3). The "party lock is the first read" precondition is written in the method's comment and in `.claude/rules/party.md`
- Acceptance: on MySQL, (a) two concurrent `requestJoinParty` calls by the same user for the same party both succeed and leave exactly one PENDING row; (b) two concurrent first applications to two different parties — by the same user, and by two users with no application rows between them — both succeed with no 409 and no deadlock.
- Acceptance test ID: AT-004
- Test: new `JoinRequestRaceDockerTest` (MySQL, two threads, `SqlPausePoint`/latch pattern of the existing race tests) with cases (a) and (b). New because no existing test sends two requests concurrently; the old code relied on `uk_user_party`, which no longer covers applications.

### REQ-005 — request, cancel, approve, reject rules unchanged (intent criterion 4)

- Requirement (decisions on the membership first, then the latest application):
  - request: membership JOINED → `PartyJoinAlreadyMemberException`; BANNED → `PartyJoinBannedException`; LEFT → `PartyJoinNotAllowedException`; latest application PENDING → returned as is (no new row, no time change); latest REJECTED with `statusChangedAt` within 24h → `PartyJoinRejectedCooldownException`; otherwise (none, REJECTED older than 24h) → new PENDING row. OPEN/capacity checks as now (`validateJoinable`)
  - cancel: locked latest application; none → `PartyJoinRequestNotFoundException`; not PENDING → `PartyJoinCancelNotAllowedException`; PENDING → delete that application row
  - approve: host check, party lock, locked latest application; ACCEPTED and the applicant's membership JOINED → success (retry); ACCEPTED and membership LEFT/BANNED → `PartyJoinRequestNotFoundException` (today the row is LEFT/BANNED → `else` branch → the same exception, `PartyService.approveJoinRequest`); PENDING → proceed; none/REJECTED → `PartyJoinRequestNotFoundException`; then capacity → `PartyFullException`
  - reject: host check, locked latest application only; REJECTED → success (retry); PENDING → reject; none/ACCEPTED (whatever the membership) → `PartyJoinRequestNotFoundException` (today JOINED/LEFT/BANNED → same exception)
- Acceptance: each branch above returns the same exception/success as today.
- Acceptance test ID: AT-005
- Test: changed `RequestJoinPartyTest`, `RejectJoinRequestTest`, `ApproveJoinRequestTest`, `CancelJoinRequestTest` (stubs move from `UserPartyRepository` to `PartyApplicationRepository`/row lock; branches and expectations unchanged). `ApproveJoinRequestTest` and `RejectJoinRequestTest` gain cases for an ACCEPTED application whose member LEFT or was BANNED (→ `PartyJoinRequestNotFoundException`), which fail on a naive "ACCEPTED → success" mapping. `GetPostApplicationStatusTest` changed for the post status source (REQ-008).

### REQ-006 — lock order and races (intent criterion 5)

- Requirement — lock orders:
  - request: party → pair's applications (locking read) → insert
  - approve: party → latest application of the pair (`lockById`) → insert membership (the insert's FK check takes a shared lock on the applicant's `user` row)
  - reject, cancel: latest application of the pair only (plain read of its id, then `lockById`)
  - request ↔ request: party lock only (same party serializes; different parties never lock `party_application`, C-r1-01)
  - completion: party → `lockAllByPartyUuidAndStatus(PENDING)` applications (batch, no refresh, first read of those rows) → reject each, notify (`PARTY_JOIN_AUTO_REJECTED`)
  - leave/withdrawal processor (`PartyExitProcessor`): parties → JOINED memberships → PENDING applications of deleted/delegated parties (`lockAllByPartyUuidInAndStatus`, batch) → posts
  - withdrawal (`PartyExitService.exitAllParties`): JOINED party ids (plain scalar) → lock those parties → lock own PENDING applications (`lockAllByApplicantIdAndStatus`) and delete them → lock own JOINED memberships → existing "membership in an unlocked party → 409" check → processor. Applications are locked before memberships so the order matches approve (party → application → membership); an approve racing the withdrawal then commits first and the withdrawal's existing check returns 409 (retry), instead of a deadlock between the approve's membership insert and the withdrawal's membership gap locks
  - withdrawal's own `user` row write comes after its application and membership locks: approve's membership insert FK-checks the applicant's `user` row (shared lock) while holding the application lock, so a withdrawal that had already written (flushed) its user row and then waited for that application lock would close a cycle (critique C-r1-02). `UserService.withdrawUser` calls `exitAllParties` before `user.withdraw(now)`, unless reading the code shows `exitAllParties` needs the withdrawn state, in which case `exitAllParties` takes its locks before the first flush (no `flushAutomatically` delete before the locks) — the choice and its reason go in `spec-changelog.md`
- Acceptance: on MySQL, (a) approve and reject of the same application overlapping → one wins, state and `party.joined` agree; (b) approve and cancel overlapping → either JOINED with membership or deleted application with no membership; (c) completion and a new request overlapping → no PENDING application on a completed party (existing); (d) locked reads return committed state after a preload (existing freshness test); (e) withdrawal and an approve of the withdrawing user overlapping → no deadlock: either the approve waits and the withdrawal finishes, or the withdrawal returns 409; covered in both interleavings — approve holds the application lock first, and withdrawal holds its locks first.
- Acceptance test ID: AT-006
- Test: changed `UserPartyLockFreshReadDockerTest` (→ application lock freshness; same scenarios, the locked object becomes the application), changed `CompletionJoinRaceDockerTest` (request inserts an application), changed `UserPartyLostUpdateIntegrationTest` (H2 approve/reject/cancel interleavings), changed `WithdrawalPartyExitFreshReadDockerTest` (adds the approve-during-withdrawal case (e); it already has the "approved after snapshot → 409" machinery). `PartyAggregateDeadlockDockerTest` as it is.

### REQ-007 — host succession by join time (intent criterion 6)

- Requirement: `HostSuccession.pick` = min `joinedAt`, tie → min membership id.
- Acceptance: with members whose `statusChangedAt` and `joinedAt` disagree, the one with the earliest `joinedAt` is picked.
- Acceptance test ID: AT-007
- Test: changed `HostSuccessionTest` so `joinedAt` and `statusChangedAt` order the members differently, which fails on the old `statusChangedAt` rule. `PartyExitSeeder` sets `joinedAt` for seeded members.

### REQ-008 — app responses unchanged (intent criterion 7)

- Requirement, per surface (keys and values identical to today):
  1. per-party pending list `GET /parties/{uuid}/join-requests`: PENDING applications, oldest `appliedAt` first, tie → application id; `applicationNote` = `note`, `appliedAt`, old key `requestedAt`
  2. notification center received: PENDING applications of parties where the viewer is current host (HOST + JOINED); `read` = `hostRead`; unread count = `hostRead = false`; mark-read sets `hostRead`
  3. notification center sent and 4. `/users/me/applications`: one item per party = the latest application of the pair, shown only when it is PENDING, REJECTED, or ACCEPTED while the viewer's membership is JOINED (today a JOINED row shows as ACCEPTED and disappears once LEFT/BANNED). `statusChangedAt`, `appliedAt`, `applicationNote` from that application; `read` as today (`applicantRead` for ACCEPTED/REJECTED, true for PENDING); `pendingCount` and `changedCount` computed over the same set; mark-read marks those items. Older applications of the pair never appear (history is out of scope)
  5. members list and 6. my parties: `appliedAt` (and old `joinedAt`) = the member's ACCEPTED application `appliedAt`, batch-loaded once per call (`findAllByPartyIdInAndApplicantIdInAndStatus` or equivalent); a membership without one (the host, or rows migrated without an application) falls back to `UserParty.joinedAt`, which for the host is the party creation time as today. Order of both lists by `UserParty.joinedAt` = real join time (human decision, decisions.md)
  7. join-request push data: `appliedAt` and `requestedAt` = the application's `appliedAt`
  8. post responses `myApplicationStatus`: same strings as today (`PENDING`, `JOINED`, `REJECTED`, `LEFT`, `BANNED`, or null). New enum `PostApplicationStatus` with those five values replaces the `MemberStatus` type in `GetPostResponse`; value = membership status when a membership exists, else the latest application status (PENDING/REJECTED), else null. List paths batch-load the viewer's latest applications over the page's parties (one query)
  - Sort keys: received list default/explicit `sort=joinedAt` → sorts by application `appliedAt`; sent list and `/users/me/applications` `sort=statusChangedAt` as today; any request `sort=joinedAt` on an application list is translated to `appliedAt` in one helper (`ApplicationSort`), other properties pass through unchanged (unknown → existing 400 behaviour)
  - Admin `GET /parties/user/{userUuid}` ("유저가 참여 중인 파티", `@PreAuthorize ADMIN`) lists memberships only after the split. Not an app surface, so outside intent criterion 7; no feature in the feature spec (마이페이지) lists another user's parties. Recorded in decisions.md (C-r1-07) and pinned by a case in the integration scene: a user with a PENDING and a REJECTED application and one JOINED membership → the admin list holds only the JOINED party
- Acceptance: integration scene with pending, rejected-then-reapplied, accepted, accepted-then-left applicants produces, for every surface, the same JSON keys and values the old code produced for the equivalent rows. Exception (human decision): the array order of surfaces 5 and 6 follows `UserParty.joinedAt`; in a scene where A applied before B but B was accepted (joined) first, each list orders them by `UserParty.joinedAt` in its own sort direction (members list ascending: B before A; my parties default `joinedAt` DESC: A before B), while each item's `appliedAt` stays its application time.
- Acceptance test ID: AT-008
- Test: changed `ReapplicationTimeIntegrationTest` (already serializes surfaces 1–7 with the real `ObjectMapper`; seeds move to applications), changed `NotificationCenterServiceTest` + `NotificationCenterFixtures`, changed `GetPendingJoinRequestsTest`, changed `GetPostApplicationStatusTest`. New case in `NotificationCenterServiceTest` for "rejected then re-applied shows once, as PENDING" and "accepted then left disappears", because history did not exist before and no test can cover it. `ReapplicationTimeIntegrationTest` also gets the A-applied-first/B-accepted-first members for the order exception.

### REQ-009 — notification dedup (intent criterion 8)

- Requirement: `join_request` dedupKey = `join_request:<party>:<applicant>:<application id>`; `join_rejected` dedupKey = `join_rejected:<party>:<applicant>:<application id>` (manual and bulk rejection share it); `join_accepted` unchanged. A resubmitted PENDING request returns the same application → same key → no second push; a re-application or a re-rejection is a new application id → new push. Keys stay under `dedup_key VARCHAR(100)`.
- Acceptance: unit: resubmission yields the same key as the original event; re-application yields a different key; two rejections of two applications of one pair yield different keys.
- Acceptance test ID: AT-009
- Test: changed `RequestJoinPartyTest` (existing "이미 PENDING 상태인 신청을 다시 제출하면" case asserts on dedupKey), changed `RejectJoinRequestTest` and `CompletePartyAutoRejectTest` (dedupKey format).

### REQ-010 — delete paths (intent criterion 9)

- Requirement:
  - `PartyBulkDeleter.deleteAll`: delete applications of the parties (`deleteAllByPartyIdIn`) before `user_party` and `party`; delete order in `.claude/rules/party.md` updated
  - `WithdrawnUserActivityPurger`: delete applications of the purged users (`deleteAllByApplicantIdIn`) together with their memberships
  - withdrawal deletes own PENDING applications (REQ-006 order); REJECTED/ACCEPTED applications stay until the purge (same as today's REJECTED rows)
  - every step is one batch query whatever the party count
- Requirement (moved behaviours, intent scope): on host hand-over every PENDING application of the delegated party gets `hostRead = false`; on a lone host's leave or withdrawal the deleted party's PENDING applicants each get one `PARTY_DELETED` event, read from `party_application`.
- Acceptance: hand-over → the party's PENDING applications have `hostRead = false` (they were true before); lone-host deletion → exactly one `PARTY_DELETED` event per PENDING applicant and none for REJECTED applicants; lone-host leave and withdrawal of a user with pending, rejected and accepted applications finish without FK errors; `WithdrawalPartyExitIntegrationTest`'s equal-query-count check for 1 vs 2 parties holds; purge removes the user's applications.
- Acceptance test ID: AT-010
- Test: changed `PartyExitIntegrationTest` (hand-over `hostRead` and `PARTY_DELETED` assertions, which it already makes on membership rows, move to applications), `WithdrawalPartyExitIntegrationTest` (same for withdrawal), `WithdrawnUserPurgeIntegrationTest`, `PartyExitServiceTest`, `PartyExitSeeder` (seeds applications; each test adds an applicant with pending + rejected applications so a missing delete fails on the FK).

### REQ-011 — migration (intent criterion 10)

- Requirement: one Flyway migration `V55__split_party_application.sql` (renumber at merge if #181 lands first). Every step can run again after a partial failure (MySQL DDL commits implicitly; after `flyway repair` the whole file reruns, critique C-r1-08):
  1. `CREATE TABLE IF NOT EXISTS party_application` (`id BIGINT AUTO_INCREMENT PK`, `party_id INT NOT NULL FK party`, `applicant_id INT NOT NULL FK user`, `status VARCHAR(10) NOT NULL`, `note VARCHAR(500) NULL`, `applied_at TIMESTAMP NOT NULL`, `status_changed_at TIMESTAMP NOT NULL`, `host_read BOOLEAN NOT NULL`, `applicant_read BOOLEAN NOT NULL`, index `(party_id, status)`, index `(applicant_id, party_id)`); named FK constraints
  2. copy `user_party` rows with `member_status IN ('PENDING','REJECTED')` into it (status, note, `joined_at` → `applied_at`, `status_changed_at`, read flags), guarded by `NOT EXISTS` on (party, applicant, status)
  3. copy `user_party` rows with `role = 'MEMBER'` and `member_status IN ('JOINED','LEFT','BANNED')` as ACCEPTED applications (`applied_at` = old `joined_at`, `status_changed_at`, `note` = `application_note`, `host_read` true, `applicant_read` as stored), guarded by `NOT EXISTS` on (party, applicant, 'ACCEPTED'), so migrated members keep their sent-list item and `appliedAt` (critique C-r1-04)
  4. `UPDATE user_party SET joined_at = status_changed_at WHERE member_status = 'JOINED' AND role = 'MEMBER'` (approximate join time; accuracy not guaranteed, intent; idempotent)
  5. delete `user_party` rows with `member_status IN ('PENDING','REJECTED')` (only after step 2, so a rerun finds them already copied)
  6. one `ALTER TABLE user_party DROP COLUMN application_note, DROP COLUMN host_read, DROP COLUMN applicant_read` (single atomic DDL, last)
  - Recovery after a failure: `flyway repair`, then redeploy; steps 1–5 are no-ops or finish their work on rerun
- Acceptance: on MySQL migrated to V54 with PENDING, REJECTED, JOINED (member + host), LEFT rows, applying V55 succeeds; pending/rejected rows now live in `party_application` with their values; MEMBER rows have an ACCEPTED application; `user_party` keeps only JOINED/LEFT rows; dropped columns are gone. Rerun: executing the V55 statements 1–5 a second time on the migrated database changes no row count.
- Acceptance test ID: AT-011
- Test: new `PartyApplicationMigrationDockerTest` following `UserSocialAccountMigrationDockerTest` (migrate to V54, insert rows by JDBC, migrate to V55, assert). New because no existing test covers this migration.

### REQ-012 — documentation and gate (intent criterion 11)

- Requirement: `.claude/rules/party.md` updated (membership decision locks, request/approve/reject/cancel rules, completion auto-reject, pending list ordering, dedupKey, delete order, testing list); `UniqueConstraintConflicts` comment for `uk_user_party` updated (now the approve insert). Konsist/detekt clean without baseline additions.
- Acceptance: `agent-pipeline gate` passes (build + test + dockerTest per `.pipeline/project.yaml`).
- Acceptance test ID: AT-012
- Test: gate.

## Decisions (for the critic)

- D-1: package `partyapplication` beside `userparty` rather than inside `party/` — mirrors the membership module; both are read by party, notificationcenter, post, chat-adjacent code
- D-2: cancel deletes the application row (intent out-of-scope: cancel history)
- D-3: one-PENDING guarantee by the party lock as the first read + a plain read of the pair's latest application, pinned by a MySQL race test (a locking read was dropped for its gap locks, C-r1-01). Rejected: MySQL unique index over a generated column `CASE WHEN status='PENDING' THEN 1 END` — exists only in Flyway (H2 builds from entities, so unit/integration tests would not see it), and the request path already needs the party lock for the completion race
- D-4: sent lists show only the latest application per pair, and ACCEPTED only while JOINED — the only reading under which today's values stay identical with history stored
- D-5: dedupKey by application id instead of time — removes the whole-second precision dependency and the "24h apart" argument
- D-6: `PostApplicationStatus` enum keeps the JSON strings of `myApplicationStatus` while `MemberStatus` loses PENDING/REJECTED

## 확정 인터페이스

### API 시그니처·DTO

- No HTTP path, request or response key changes. `GetPostResponse.myApplicationStatus` type changes from `MemberStatus` to `PostApplicationStatus` with the same serialized values
- New repository methods (names indicative): `PartyApplicationRepository.findAllPendingForHost(hostUuid, pageable)`, `countUnreadPendingForHost`, `findLatestSentByApplicantUuid(applicantUuid, pageable)` (+ count queries), `findAllByPartyIdInAndApplicantIdInAndStatus`, `findLatestByPartyUuidInAndApplicantUuid`, `deleteAllByPartyIdIn`, `deleteAllByApplicantIdIn`; row lock: `lockById` (refresh, null if gone), `lockAllByPartyUuidAndStatus`, `lockAllByPartyUuidInAndStatus`, `lockAllByApplicantIdAndStatus`

### DB 스키마

- `party_application` as in REQ-011; `user_party` loses `application_note`, `host_read`, `applicant_read`

## 마일스톤

1. Migration + entities + repositories + row lock (REQ-001, REQ-011)
2. PartyService request/cancel/approve/reject/complete/pending list (REQ-002–006, REQ-009)
3. Exit processor, withdrawal, bulk delete, purge, host succession (REQ-006, REQ-007, REQ-010)
4. Notification center, my applications, members/my parties, post status, sort helper (REQ-008)
5. Tests, rules doc, gate (REQ-012)

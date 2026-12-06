### C-r1-01 The new gap-locking pair read in the request path can deadlock unrelated requests

- **Defect:** REQ-004 and REQ-006 say the request path takes the party row lock, then runs `PartyApplicationRowLock.lockAllByPartyUuidAndApplicantUuid` (`FOR UPDATE`), then inserts. For a first application this locking read matches no rows. Under REPEATABLE READ, InnoDB then takes a gap lock on the `(applicant_id, party_id)` index (REQ-011 step 1) over the gap where `(U, P)` would go. Gap locks don't conflict with each other, but each one blocks other transactions' insert intention into that gap. So two requests in different parties both pass their own party lock, both gap-lock the same gap, and then each insert waits on the other's gap lock. InnoDB kills one of them, which the app maps to 409 `CONCURRENT_REQUEST_CONFLICT`. The two requests only need to sit in the same gap: the same user applying to two parties, or two users with no `party_application` rows between them in the index. On a sparse table that can be most users. The party lock only serializes requests to the same party.
- **Impact:** This is a new deadlock on the busiest write path, and normal traffic can hit it, not just odd request overlaps. The old code inserted against the unique key `uk_user_party` without a gap-locking pre-read, so it didn't have this deadlock. The spec doesn't mention the risk, and REQ-006's list of lock orders doesn't include it. The project's concurrency rule ("handle after the fact") covers rare races from unnatural overlaps, not this case. No planned test covers it: AT-004 only races the same pair, which the party lock already serializes.
- **Suggested fix:** Have the main designer choose how the pair lookup avoids an empty-match gap lock. Options:
  - a plain read made after the party lock, with the party lock as the transaction's first read so the snapshot is taken after it
  - another read that doesn't take gap locks

  Then add a MySQL test: two concurrent first applications to two different parties, by the same user and by two different users with no rows between them. Expect both to succeed with no 409. Also list the request ↔ request case in REQ-006.

### C-r1-02 The approve-vs-withdrawal analysis misses the new FK lock on the applicant's user row

- **Defect:** REQ-006 argues that locking the withdrawing user's PENDING applications before their memberships makes an overlapping approve either "wait" or end in a 409, with no deadlock. But REQ-003 changes approve from updating a row to inserting a `user_party` row. That insert FK-checks `user`, which takes a shared lock on the applicant's user row. Withdrawal writes that same row (`user.withdraw(now)`). Here is the interleaving:
  1. Approve holds the party row lock and the application row lock.
  2. Withdrawal has already flushed `user.withdraw` and now waits on the application lock.
  3. Approve's membership insert waits on the user row.

  That is a cycle. Whether it happens depends on when Hibernate flushes the user update relative to the application locking read, and the spec doesn't fix that order.
- **Impact:** AT-006 (e) says "no deadlock". It can pass or fail depending on flush timing, or deadlock in prod when the test doesn't happen to cover the flush order.
- **Suggested fix:** Pin in REQ-006 where the user-row write happens relative to the application lock. For example, lock and delete applications before `user.withdraw` is flushed, or state that the user-row update is the last write. Make the (e) test cover the interleaving where the withdrawal has already written the user row when approve inserts.

### C-r1-03 The approve/reject result for an ACCEPTED application whose member has left or been banned isn't stated

- **Defect:** REQ-005 maps the latest application's status alone:
  - approve: "ACCEPTED → success (retry)"
  - reject: "none/ACCEPTED → `PartyJoinRequestNotFoundException`"

  Today, approve and reject read one row, and that row is JOINED, LEFT or BANNED. In the new model, a member who joined and then left still has an ACCEPTED latest application. So an approve call for a LEFT/BANNED member now returns success, whatever it returned before. The spec doesn't say what today's code returns for a LEFT/BANNED row, yet it claims "each branch above returns the same exception/success as today".
- **Impact:** Intent criterion 4 and REQ-005's "same as today" can't be checked for this case. It may be a silent behaviour change: approving a banned user would answer success.
- **Suggested fix:** Have the main designer state today's results for approve and reject when the row is LEFT or BANNED. Then make ACCEPTED branch on the membership status: success only while it is JOINED, today's error otherwise. Add those cases to the approve/reject unit specs.

### C-r1-04 Sent lists drop migrated members, contradicting "REQ-008 fallback covers them"

- **Defect:** REQ-011 says "No ACCEPTED rows are synthesized for existing members (REQ-008 fallback covers them)". The `UserParty.joinedAt` fallback is defined only for surfaces 5 and 6 (members list, my parties). Surfaces 3 and 4 (notification center sent list, `/users/me/applications`) show ACCEPTED only from an ACCEPTED application. Migrated JOINED members have none, so their item, which today shows as ACCEPTED, disappears.
- **Impact:** The spec contradicts itself, and AT-011 doesn't check sent-list output after migration. The intent waives migrated-value accuracy, but the spec claims coverage that doesn't exist.
- **Suggested fix:** Pick one:
  - copy JOINED MEMBER rows into ACCEPTED applications in the migration (`applied_at` = old `joined_at`, `status_changed_at`)
  - correct the REQ-011 sentence to say surfaces 3 and 4 lose migrated members, as accepted migration inaccuracy

### C-r1-05 The member-order decision conflicts with REQ-008's "same values" acceptance and has no test

- **Defect:** There is a human decision (decisions.md, 2026-12-06): members list and my parties are ordered by `UserParty.joinedAt`, the real join time. REQ-008's acceptance requires "the same JSON keys and values the old code produced" for every surface, the old order included. No test listed under REQ-008 seeds members whose application `appliedAt` order differs from their `joinedAt` order.
- **Impact:** Either the acceptance test fails because the order changed on purpose, or the new order is never pinned and could regress unnoticed.
- **Suggested fix:** Exempt the array order of surfaces 5 and 6 from REQ-008's "identical" criterion. Add a case where the order by `appliedAt` and the order by `joinedAt` differ, and assert the `joinedAt` order.

### C-r1-06 Host hand-over unread reset and PARTY_DELETED notice have no requirement or acceptance test

- **Defect:** The intent's scope lists two behaviours:
  - "파티장 위임 시 대기 신청을 새 파티장 미읽음으로 전환" (on host hand-over, pending applications become unread for the new host)
  - "파티장 단독 탈퇴로 파티 삭제 시 대기 신청자 알림" (when a lone host leaves and the party is deleted, pending applicants are notified)

  REQ-006 only names the lock taken for them (`lockAllByPartyUuidInAndStatus`). No requirement states that the delegated party's PENDING applications get `hostRead = false`, or that deleted-party applicants get `PARTY_DELETED` from the application table. REQ-010's changed tests are tied to FK errors and query counts only.
- **Impact:** Moving these two behaviours to the new table has no acceptance criterion. A dropped flag reset or a dropped notice would pass the gate.
- **Suggested fix:** Add both as acceptance items, under REQ-006 or REQ-010. Name the assertions in `PartyExitIntegrationTest` / `WithdrawalPartyExitIntegrationTest`: `hostRead = false` on the moved applications, and one `PARTY_DELETED` event per PENDING applicant.

### C-r1-07 The admin endpoint change cites a decisions.md entry that doesn't exist and has no test

- **Defect:** REQ-008 says admin `GET /parties/user/{userUuid}` "lists memberships only after the split; not an app surface (see decisions.md)". decisions.md holds only two human decisions (direction C, member-list order). The only record is the designer's own line in spec-changelog.md. The intent's invariant is "앱이 보는 API 키와 값, 동작은 바꾸지 않음" (app-facing API keys, values and behaviour don't change), and this changes what an existing endpoint returns. No test pins the new output.
- **Impact:** A behaviour change to an existing API rests on a missing reference, with no human approval recorded and no test.
- **Suggested fix:** Either record the human's approval in decisions.md and add a test case (PENDING/REJECTED applicants are absent from the admin list), or keep today's output by merging in applications.

### C-r1-08 A V55 failure midway can't be resumed

- **Defect:** REQ-011 puts five steps in one file: CREATE TABLE, INSERT…SELECT, UPDATE, DELETE and ALTER DROP COLUMN. MySQL DDL commits implicitly. If a later step fails, the earlier ones stay applied, Flyway records V55 as failed, and a retry after `flyway repair` fails at once on `CREATE TABLE` (table exists). The repo's existing migrations avoid this by giving each ALTER its own migration so `repair` + redeploy can resume (place rules, V48–V51). Intent "배포 주의" says merge = production Flyway run.
- **Impact:** A partial failure leaves prod unable to boot until someone writes manual SQL. The spec has no recovery step. AT-011 tests only the success path.
- **Suggested fix:** Make each step safe to re-run within the one migration the intent allows:
  - `CREATE TABLE IF NOT EXISTS`
  - the copy guarded by `NOT EXISTS`
  - the delete limited to rows already copied
  - all column drops in one final `ALTER`

  Or document the manual recovery SQL in the spec.

### C-r1-09 Several test references are conditional, so coverage can't be checked

- **Defect:**
  - REQ-003's test is "approve cases in `RejectJoinRequestTest` neighbour specs, `ApproveJoinRequest*` if present".
  - REQ-007's test is "existing `HostSuccession` unit spec if present, else the succession case in `PartyExitServiceTest`/`PartyExitIntegrationTest`".
  - REQ-005 points to "the approve/cancel unit specs in `party/`" without naming them.
- **Impact:** The approve branches (REQ-005) and host succession by `joinedAt` (REQ-007) may have no named test at all. The critic and the verifier can't confirm that the acceptance criteria are covered.
- **Suggested fix:** Name the exact existing spec files for approve, cancel and host succession. If one doesn't exist, commit to a new test with its name.

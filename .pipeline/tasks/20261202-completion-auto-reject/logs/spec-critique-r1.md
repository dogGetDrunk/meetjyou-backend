### C-r1-01 AT-002 integration cases for REQ-004 will collide on the epoch-second key because the test shifts the stored time, not the clock
- Grounds: spec.md:49 says "수동 거절 → (거절 시각을 25시간 앞으로 옮겨) 재신청 → 수동 거절이면 두 번째 `PARTY_JOIN_REJECTED` outbox 행이 생김. 수동 거절 → 재신청 → 파티 완료면 `PARTY_JOIN_AUTO_REJECTED` 행이 생김". spec.md:44-45 builds the key from the post-`reject()` `statusChangedAt` in epoch seconds. It justifies second precision with "같은 신청자의 두 거절 사이에는 재신청 대기 24시간이 있어".
- Defect: the first reject's key is computed from the real "now" (T1) and written to the outbox before the test moves `statusChangedAt` back 25h. The re-apply (`pending()`) and the second reject, manual or auto, then stamp the real "now" again (T2). In a fast H2 test T2 usually falls in the same second as T1. That gives an identical `dedupKey`, so the handler blocks the second row. The 24h gap the precision argument relies on is bypassed by the test's own setup.
- Impact: AT-002's dedup cases fail, or pass only by timing luck. That is a flaky acceptance test for success criterion 5.
- Suggested fix: make the two rejections land in different seconds by the test's own control. Options: drive `statusChangedAt` from a controllable `Clock` advanced by 25h, or seed the first rejection's outbox row with a key built from an old timestamp. Never rely on wall-clock elapsed time. State the chosen mechanism in the spec. If `UserParty.reject()`/`pending()` read the system clock directly, say how the test controls it.

### C-r1-02 The REQ-003 statement-count criterion measures the whole request, which grows with the number of applicants by design
- Grounds: spec.md:37 says "통합: 대기 신청 1건 파티와 3건 파티의 완료 요청 SQL 문 수가 같음 (Hibernate `prepareStatementCount`)". Success criterion 4 (intent.md:54) only requires "대기 행 조회는 파티당 쿼리 1회(신청자 수와 무관)".
- Defect: a whole-request count includes three things that scale with the applicant count:
  - one `UPDATE user_party` per rejected row (separate prepares unless JDBC batching is configured; the spec doesn't say it is)
  - the per-event `@TransactionalEventListener(AFTER_COMMIT)` + `REQUIRES_NEW` outbox handler (preference check, dedup lookup, insert; notification.md). It runs on the request thread after commit and is counted by the SessionFactory-wide statistics.
- Impact: 1-pending and 3-pending counts will differ even with a correct implementation. AT-002 either fails or gets weakened during implementation, which breaks the "acceptance tests are not modified" rule.
- Suggested fix: assert only what criterion 4 states. For example, count the SELECTs against `user_party` (and the single `user` batch load) in the completion transaction using a statement inspector or SQL filter. Or scope the count to the transaction before commit and exclude DML. Write the exact measured quantity into the acceptance criterion.

### C-r1-03 AT-002 assumes outbox rows hold rendered title and body, which the project rules don't support
- Grounds: spec.md:16 says "outbox에 ... `PARTY_JOIN_AUTO_REJECTED` 행이 생기고 제목과 본문이 템플릿대로임". spec.md:72 says "AT-002에서 outbox 행의 제목과 본문이 위 문구". `.claude/rules/notification.md` lists the outbox row as `type`, `data_json`, `dedup_key`, `status`, `attempts`, `delivered_token_ids`, with no title or body column.
- Defect: if rendering happens in `NotificationDispatcher` at send time, the outbox row carries no title or body to check. If it happens in the handler, the text sits inside `data_json`. The spec doesn't say which.
- Impact: REQ-006's only verification (spec.md:74, "템플릿 단위 테스트는 기존에도 없고 AT-002로 충분") may be unimplementable as written. The template wording would then go untested.
- Suggested fix: name where the rendered text is observable (a `data_json` field, or the dispatcher's FCM message via a mocked sender). Otherwise add a direct `NotificationTemplateFactory` assertion for the new type.

### C-r1-04 Helper visibility vs success criterion 7 and host-auto-delegation reuse is decided on an unstated premise
- Grounds: intent.md:27 says the helper should be callable as-is by "파티 삭제, 파티장 탈퇴(host-auto-delegation)". intent.md:57 (criterion 7) says it is "`completeParty` 밖에서 호출할 수 있음". spec.md:11 and :89 make it `private` in `PartyService` with the premise "host-auto-delegation이 `PartyService` 안에서 다른 알림 종류로 그대로 호출할 수 있는 형태". The helper also carries an unchecked precondition: the caller already holds the party lock.
- Defect: the spec gives no grounds that host-auto-delegation (a user-withdrawal flow, likely in the `user/` module) will run inside `PartyService`. If it doesn't, a private helper can't be called and the reuse goal of criterion 7 fails. Making it non-private, on the other hand, exposes a method whose lock precondition is not enforced. No test covers criterion 7 beyond the `completeParty` path.
- Impact: the next task may have to change visibility and lock handling, which is exactly the rewrite the intent wanted to avoid.
- Suggested fix: this is a design choice for the main designer. Either state where host-auto-delegation will call from (with grounds), or choose a visibility and say how the party-lock precondition is guaranteed for outside callers (for example, the helper takes the lock itself, or it takes a party uuid and locks).

### C-r1-05 Success criterion 5's retry clause has no test mapping
- Grounds: intent.md:55 says "같은 거절의 재시도(이미 `REJECTED` 인 행)는 알림을 다시 발행하지 않음". spec.md:46 says "이미 `REJECTED` 인 행의 수동 재시도는 지금처럼 이벤트를 발행하지 않음". REQ-004's acceptance criteria and AT-003 (spec.md:48-53) only check the key format and the second rejection after re-apply. No existing or new test is named for the retry case.
- Impact: the clause is unverified. A shared key helper that publishes on every `reject` call would slip through.
- Suggested fix: cite the existing `RejectJoinRequestTest` case that pins "already REJECTED → success, no event", or add one to AT-003.

### C-r1-06 Criterion 8's dockerTest has no execution step while the gate only runs `test build`
- Grounds: intent.md:58 says "`dockerTest` 통과". AT-005 is a dockerTest (spec.md:65). The engine gate is `./gradlew test build`, and CLAUDE.md says `dockerTest` needs a running Docker daemon and is a separate task. The spec milestones (spec.md:97-102) never say `./gradlew dockerTest` is run or that its output is recorded.
- Impact: AT-005, the only check for success criterion 6 and the G11 race, can pass the gate without ever running.
- Suggested fix: add an explicit `./gradlew dockerTest` run, with its output recorded in the result, to milestone 4. Also state what happens if Docker isn't available in the run environment.

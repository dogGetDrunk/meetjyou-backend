### V-r1-01 Unapproved change to `.claude/rules/notification.md`

- **Kind:** rule-document change with no approved request
- **Grounds:**
  - `.claude/rules/notification.md` lines 20, 28–35, and 38 in the checkout (diff lines 1–29): rewrites the outbox status bullet (`no active token → SENT; an expired chat row → FAILED`; `past validity → DEAD`), adds the 7-bullet `## Push service outage and validity` section, and rewrites the resend rule under `## Notice and terms broadcasts`.
  - Engine verification notice: `- .claude/rules/notification.md: no approved request for its present text`.
  - `decisions.md` records no approved rule-change request covering this text.
  - `spec.md` Milestone 5 states: "`.claude/rules/notification.md`: the attempt counting exception, the expiry rules, the resend rule, `FAILED` now used for expired chat. This session cannot write `.claude/`; a human applies the prepared file with `mortar lock-write`."
- **Decision broken:** Rule-document change approval requirement (`## Rule documents this brick changed`: a change that has no approved request).
- **Impact:** Protected module rules governing future changes in `notification/`, `notice/`, `terms/`, and scheduled jobs were modified in the verified commit without an approved request for the present text.

### V-r1-02 AC6 failed-result-write case has no test verifying outage run tracking

- **Kind:** an acceptance criterion not met (no test exercises the criterion as written)
- **Grounds:**
  - `intent.md` AC6: "푸시 내용을 못 읽거나 결과 저장에 실패함 | 연속 실패에 세지도 끊지도 않음. 지금처럼 재시도 | 테스트".
  - `spec.md` REQ-001: "else none (only ignored results, no targets, a server-side error outside `send`, or a failed result write)."
  - `decisions.md` (`에이전트 결정: acceptance-tests-r2 Q1`): "결과 저장에 실패한 건은 연속 실패에 세지도 끊지도 않음. 승인된 intent의 AC6이 그렇게 정했고 spec의 REQ-001 문장이 빠뜨린 것이라 spec을 맞춤. 구현은 이미 저장이 성공한 뒤에만 셈(`NotificationDispatcher.dispatchRow`)".
  - `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushDispatcherOutageAcceptanceTest.kt` lines 482–506 (`given("AC6 server-side errors outside send")`) only tests corrupt `dataJson` (content-read failure); it contains no test where `outboxRepository.updateResult` throws.
  - `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushExpiryAndDeadAlertAcceptanceTest.kt` tests a failed `updateResult` only for AC13 (excluded from the permanent-failure alert count), and `src/test/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcherRecordFailureTest.kt` tests only that the batch continues and other items are marked `SENT`; neither verifies that a failed result write neither increments nor resets the consecutive `UNAVAILABLE` run (and does not trigger an outage).
  - `src/test/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcherOutageTest.kt` and `src/test/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcherTest.kt` contain no failed-result-write outage tracking tests either.
- **Decision broken:** `intent.md` AC6, `spec.md` REQ-001, and `decisions.md` (`acceptance-tests-r2 Q1`).
- **Impact:** Although `NotificationDispatcher.dispatchRow` (`src/main/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcher.kt` lines 101–107) currently skips `track(...)` when `rows.record(...)` throws, no test catches a regression that moves `track(...)` before `rows.record(...)` or treats a caught write failure as `UNAVAILABLE`/`RESPONDED`. Note: `PushDispatcherOutageAcceptanceTest.kt` lives under `src/test/.../acceptance/`; if it is a locked acceptance test, record a dispute row in `decisions.md` for the tester to judge (or cover the missing case in a non-locked dispatcher unit test).

## Follow-ups

- In `src/main/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcher.kt` (`dispatchRow`), if `rows.record(item, outcome, batch)` throws after `rows.send` returned `tokenInvalid` ids, `batch.invalidTokenIds` is never updated for that row and those tokens are not deactivated in that batch.
- In `src/main/java/com/dogGetDrunk/meetjyou/notification/dispatcher/NotificationDispatcher.kt` (`dispatchRow`), if `rows.record` throws on a `SENT`/`DEAD` write (e.g., transient DB error), the `catch` block calls `rows.retry`, which increments `attempts` and attempts another `updateResult` that can turn a `SENT`/`DEAD` outcome into a `PENDING` retry if the second write succeeds.

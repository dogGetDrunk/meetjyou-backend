### C-r1-01 Missing `available_at` reset when returning rows to `PENDING` on outage start or failed probe

- **Defect:** `spec.md` (REQ-001) does not specify what `available_at` is set to when refunded, unsent, or probed rows are returned to `PENDING`.
- **Grounds:**
  - `.claude/rules/notification.md`: "`available_at` has two meanings: retry time for `PENDING`, lease expiry for `SENDING`. ... The claim sets the lease with the DB clock (`NOW()`) and counts the attempt up front".
  - `spec.md` (REQ-001): "every row of the current batch that failed in this run goes back to `PENDING` with the attempts it had before the claim ... and the rows not yet sent are released the same way." and "`UNAVAILABLE`: the probe row and the rest go back to `PENDING`, attempts unchanged."
  - `spec.md` (확정 인터페이스): "`clock` drives backoff times, expiry and outage timing. Claim eligibility stays on the database clock (`available_at <= NOW()`)."
- **Impact:** If the claim's 10-minute `SENDING` lease remains on `available_at`, or if a backoff delay or skewed JVM `clock` timestamp is written instead of the DB clock, those rows will not be claimable for the 1-minute probe (AC8) or immediately after recovery (AC9).
- **Suggested fix:** State explicitly in REQ-001 that every row returned to `PENDING` on outage start or a failed probe resets `available_at` using the DB clock (e.g. `NOW()`), not the lease expiry or a retry backoff.

### C-r1-02 Contradiction on no-target row status (`SENT` vs `DEAD`)

- **Defect:** The supplied rule doc describes no-deliverable-token rows as `DEAD`, while `spec.md` assumes no-target rows stay `SENT` and `intent.md` treats them as already sent.
- **Grounds:**
  - `.claude/rules/notification.md`: "`status` (`PENDING → SENDING → SENT`; transient failure → back to `PENDING` with backoff on `available_at`; retries exhausted or no deliverable token → `DEAD`; `FAILED` is unused)".
  - `spec.md` (REQ-002): "Checked when the row is processed, after the no-target rule (no targets stays `SENT`)."
  - `spec.md` (REQ-003): "when at least one row newly ended `DEAD` (retries exhausted, permanent rejection of every device, reclaimed past the limit, or expired)".
  - `intent.md` (제외 범위): "토큰이 없어 발송 없이 끝난 사람에게 재발송: 지금처럼 보낸 것으로 봄".
  - `spec.md` (마일스톤 5): lists updating `.claude/rules/notification.md` for "the attempt counting exception, the expiry rules, the resend rule, `FAILED` now used for expired chat", without addressing "no deliverable token → `DEAD`".
- **Impact:** If existing code writes `DEAD` for no-token rows, REQ-002's assumption is wrong, REQ-003 leaves unclear whether those `DEAD` rows trigger permanent-failure alerts, and REQ-004 ("has a `DEAD` row with nothing delivered") would resend to token-less recipients contrary to `intent.md`. If existing code writes `SENT`, `.claude/rules/notification.md` is stale and Milestone 5 misses updating it.
- **Suggested fix:** Verify what status existing code writes when there are no deliverable tokens; align REQ-002, REQ-003, REQ-004, and Milestone 5 accordingly (if it writes `DEAD`, explicitly exclude those rows from resend and define whether they count toward the permanent-failure alert).

### C-r1-03 `dedup_key` uniqueness and multi-row semantics unspecified for broadcast resend

- **Defect:** `spec.md` (REQ-004) keeps old outbox rows and inserts new resend rows with "No DB migration", matching on "the same dedup key", without stating whether `notification_outbox.dedup_key` allows duplicate values or what `dedup_key` value is written on resend rows.
- **Grounds:**
  - `spec.md` intro: "No DB migration, no new endpoint, no change to `ErrorResponse` or `ErrorCode`."
  - `spec.md` (REQ-004): "it queues only current recipients who have a `DEAD` row with nothing delivered and no row of the same dedup key that is not `DEAD` or has a delivery; if none, `BroadcastAlreadySentException` (409). Old rows stay."
  - `intent.md` (AC14, AC16): "옛 기록은 지우지 않음", "다시 영구 실패했으면 그 사람에게만 다시 쌓임".
- **Impact:** If `notification_outbox.dedup_key` has a unique constraint, keeping old rows while inserting a resend row with the same key fails on insert. If existing lookups assume at most one row per `dedup_key`, duplicates can fail at runtime. Conversely, if a resend row uses a different key without changing the REQ-004 eligibility query, a second resend (AC16) will not see the prior resend's `SENT`/`PENDING`/`SENDING`/partial-delivery row and can duplicate pushes.
- **Suggested fix:** Confirm in REQ-004 that `notification_outbox.dedup_key` has no unique index and that no existing lookup expects a single row per key, and explicitly state the `dedup_key` written for resend rows (or specify the key-matching rule if a distinct key is used).

### C-r1-04 Ordering between poison guard and expiry check is unspecified

- **Defect:** `spec.md` (REQ-002) specifies expiry check order relative to the no-target rule, but not relative to the poison-guard check for rows reclaimed at the attempt limit.
- **Grounds:**
  - `.claude/rules/notification.md`: "a row reclaimed at the attempt limit goes `DEAD` without sending (poison guard)".
  - `spec.md` (REQ-002): "Checked when the row is processed, after the no-target rule (no targets stays `SENT`)."
  - `spec.md` (REQ-003): "when at least one row newly ended `DEAD` (retries exhausted, permanent rejection of every device, reclaimed past the limit, or expired)".
- **Impact:** If the poison guard runs before the expiry check, an expired `CHAT_MESSAGE` row reclaimed at the attempt limit closes as `DEAD` and triggers the permanent-failure alert (violating AC11), and an expired row with `delivered_token_ids` non-empty closes as `DEAD` and triggers the alert instead of `SENT` (violating AC28).
- **Suggested fix:** Specify the exact precedence order among no-target, expiry, and poison guard in REQ-002.

### C-r1-05 Outage probe rotation leaves `lastProbedId` initialization, sort order, and empty-probe behavior unspecified

- **Defect:** `spec.md` (REQ-001) does not specify (a) whether outage start initializes `lastProbedId` to the triggering failure's row id, (b) whether "first with id greater than the last probed id, else the first by id" sorts sendable rows by ascending `id`, or (c) whether `lastProbeAt` advances when a claimed probe batch contains only expired/token-less rows (no sendable row).
- **Grounds:**
  - `spec.md` (REQ-001): "During an outage: nothing is claimed until `outageProbeIntervalSeconds` after the last probe (the start counts as a probe). Then one batch is claimed; expired and token-less rows are closed as usual; the first sendable row is the probe, chosen as the first with id greater than the last probed id, else the first by id."
  - `intent.md` (AC8, AC10): "시험하는 푸시는 같은 것에 묶이지 않음", "다른 푸시가 들어오면 2분 안에 그 성공으로 장애 상태가 끝남".
- **Impact:** If `lastProbedId` is left unset on outage start, the first probe after 60s re-selects the lowest-id row (the failing row that triggered the outage), delaying the healthy row until the second probe (~120–122s on a 2s scheduler) and risking AC10's 2-minute bound. Without explicit ascending `id` ordering, selection depends on claim query order. Unspecified `lastProbeAt` handling on a zero-sendable batch leaves probe cadence ambiguous.
- **Suggested fix:** Specify in REQ-001 that outage start sets `lastProbedId` to the triggering row's id, probe selection picks the minimum `id` greater than `lastProbedId` (else the minimum `id`) among sendable rows, and define whether a batch with no sendable rows updates `lastProbeAt`.

### C-r1-06 Outage alert `pending` count timing is unspecified

- **Defect:** `spec.md` does not specify whether `pending=<PENDING rows>` in the outage operational alert is counted before or after the current batch's failed and unsent rows are returned to `PENDING`.
- **Grounds:**
  - `spec.md` (확정 인터페이스): "outage: `source` starts with `PushDispatch:outage:`, `summary` contains `pending=<PENDING rows>` and `error=<SendResult.error of the last failure>`".
- **Impact:** Counting before returning the current batch's rows undercounts the backlog by the entire claimed batch (e.g., reporting `pending=0` when all pending rows were claimed into the batch that triggered the outage).
- **Suggested fix:** State explicitly that `pending` is counted after the current batch's refunded and unsent rows are returned to `PENDING` (and after any rows closed earlier in that batch).

### C-r1-07 Tie-break direction for `PushToken` cap (`then id`) is ambiguous

- **Defect:** `spec.md` (REQ-005) does not specify whether the tie-breaking `id` sort is descending or ascending.
- **Grounds:**
  - `spec.md` (REQ-005): "the others are kept newest first by (`lastRegisteredAt`, else `createdAt`), then id."
  - `intent.md` (AC24): "여러 토큰의 등록 시각이 같은 초 | 방금 등록한 것은 켜져 있고, 나머지는 먼저 만든 것부터 꺼짐".
- **Impact:** If implemented as `id ASC`, the older-created token is kept and the newer one is deactivated when timestamps fall in the same second, violating AC24.
- **Suggested fix:** Write `then id descending` (keep larger `id`, deactivate smaller `id` first).

### C-r1-08 Discrepancy between `intent.md` AC2 and `spec.md` REQ-001 on refunding non-triggering failures in the same batch

- **Defect:** When the duration rule (b) triggers mid-batch, `spec.md` refunds every row in the current batch that failed in the run, whereas `intent.md` AC2 states attempts stop increasing starting from the failure that triggered the outage judgment.
- **Grounds:**
  - `intent.md` (AC2): "판정을 일으킨 실패부터 시도 횟수가 늘지 않음."
  - `spec.md` (REQ-001): "On start: every row of the current batch that failed in this run goes back to `PENDING` with the attempts it had before the claim (also a row that had just reached the attempt limit), and the rows not yet sent are released the same way. Rows failed in earlier batches keep their counted attempts."
- **Impact:** In a batch where row A failed in an earlier batch and both row B and row C fail in the current batch (with row C reaching `outageMinFailures` after `outageMinDurationSeconds`), `spec.md` refunds row B while AC2's literal wording counts row B's attempt. An acceptance test following AC2 literally would disagree with an implementation following REQ-001.
- **Suggested fix:** Reconcile REQ-001 and AC2 by deciding whether rule (b) refunds all current-batch failures in the run or only from the triggering failure onward, and reflect that choice clearly in the spec.

### C-r1-09 `NotificationDispatcherRecordFailureTest` omitted from impacted test list

- **Defect:** `spec.md` changes `NotificationDispatcher`'s constructor by adding required `discordAlertService` and `properties` parameters and updates `NotificationDispatcherTest`, but does not list `NotificationDispatcherRecordFailureTest`.
- **Grounds:**
  - `intent.md` (확인한 전제 #1): "`NotificationDispatcherTest` 17건, `NotificationDispatcherRecordFailureTest` 3건, `NoticeBroadcastApiIntegrationTest` 2건, `PushTokenServiceTest` 3건 통과(2026-12-29)."
  - `spec.md` (확정 인터페이스): `NotificationDispatcher` adds required parameters `discordAlertService: DiscordAlertService` and `properties: PushDeliveryProperties`.
  - `spec.md` (REQ-001/002/003): lists only `NotificationDispatcherTest` and `FcmNotificationSenderTest`.
- **Impact:** If `NotificationDispatcherRecordFailureTest` constructs `NotificationDispatcher` directly, it will fail to compile or need adjustment when the constructor changes.
- **Suggested fix:** Confirm whether `NotificationDispatcherRecordFailureTest` constructs `NotificationDispatcher` directly and include it in the spec's test change list if needed.

# Spec

Push delivery during a provider outage, delivery validity periods, broadcast resend and the per-user token cap. Case ids (AC) are those of `intent.md`. No DB migration, no new endpoint, no change to `ErrorResponse` or `ErrorCode`. Base package: `com.dogGetDrunk.meetjyou`.

## 요구사항

### REQ-001 Outage detection and pause (AC1-AC10)

- 요구사항:
  - A claimed row has one outcome for outage tracking: `RESPONDED` when any target answered for the device (success or a rejection of that device), else `UNAVAILABLE` when any target failed because the service did not answer, else none (only ignored results, no targets, a server-side error outside `send`, or a failed result write).
  - `RESPONDED` resets the run and ends an outage. `UNAVAILABLE` extends the run. No outcome neither extends nor resets it.
  - An outage starts when either rule holds: (a) `outageBatchFailures` consecutive `UNAVAILABLE` rows inside the current batch, or (b) at least `outageMinFailures` consecutive `UNAVAILABLE` rows, counted across batches, and at least `outageMinDurationSeconds` since the first of the run. (b) applies whatever the number of pending rows.
  - On start by rule (a): every row of the current batch that failed in this run goes back to `PENDING` with the attempts it had before the claim. On start by rule (b) only: just the row whose failure started the outage does (AC2: attempts stop increasing from that failure). When one failure satisfies both rules, (a) applies. A refunded row that had just reached the attempt limit is `PENDING`, not `DEAD`. The rows not yet sent are released the same way. Rows failed in earlier batches keep their counted attempts.
  - A refunded, released or failed-probe row is written with the attempts and the `available_at` it had when read by the claim query (so it is due on the database clock), never the lease expiry or a backoff time. Invalid token ids collected before the release are still deactivated.
  - During an outage: nothing is claimed until `outageProbeIntervalSeconds` after the last probe (the start counts as a probe). Then one batch is claimed; expired and token-less rows are closed as usual; the probe is the sendable row with the smallest id greater than the last probed id, else the smallest id. The start sets the last probed id to the id of the row whose failure started the outage. A claimed batch with no sendable row does not count as a probe. `UNAVAILABLE`: the probe row and the rest go back to `PENDING`, attempts unchanged. `RESPONDED`: the outage ends and the rest of the batch is sent. No outcome: the row is recorded as usual and the next one is tried.
  - One operational alert when an outage starts, none while it lasts. Its pending count is read after the batch's refunded and released rows are back in `PENDING`.
- 수용 기준: AC1-AC10.
- 수용 테스트 ID: AT-001
- 테스트: change `NotificationDispatcherRecordFailureTest` (new constructor only) and `NotificationDispatcherTest` (new constructor; cases for both rules, refund, probe, rotation, recovery, ignored and server-side errors); change `FcmNotificationSenderTest` (signal mapping).

### REQ-002 Delivery validity period (AC11, AC12, AC27, AC28)

- 요구사항: age is `clock` now minus `createdAt`, in whole seconds; a row is expired when age > TTL. TTL: `CHAT_MESSAGE` = `chatTtlSeconds`, `TERMS_RECONSENT` = none, every other type = `defaultTtlSeconds`. A claimed row is judged in this order: (1) expired: the table below, except that an expired non-chat row with nothing delivered and no active token is `SENT`; (2) reclaimed at the attempt limit: `DEAD` without sending, as today; (3) no active token: `SENT`, as today; (4) send. Expired rows are never sent:

  | Expired row | Status | Counted in the permanent-failure alert |
  |---|---|---|
  | `delivered_token_ids` not empty | `SENT` | no |
  | chat, nothing delivered | `FAILED` | no |
  | other, nothing delivered | `DEAD` | yes |

- 수용 기준: AC11, AC12, AC27, AC28.
- 수용 테스트 ID: AT-002
- 테스트: change `NotificationDispatcherTest`. New MySQL check in `src/dockerTest` that a just-saved row is not expired (no existing test reads `created_at` back from MySQL).

### REQ-003 Permanent-failure alert (AC13)

- 요구사항: at the end of a batch, when at least one row newly ended `DEAD` (retries exhausted, permanent rejection of every device, reclaimed past the limit, or expired), send one operational alert with that count. Refunded rows and failed result writes are not counted. The alert source is unique per batch so the 60-second Discord dedup cannot drop a later batch.
- 수용 기준: AC13.
- 수용 테스트 ID: AT-003
- 테스트: change `NotificationDispatcherTest`.

### REQ-004 Broadcast resend (AC14-AC20)

- 요구사항: an admin resend (`NoticeBroadcaster.resend`, `TermsReconsentBroadcaster.resend`) keeps the row lock as the first read. With no row for the dedup prefix, it queues every current recipient, as today. `notification_outbox.dedup_key` has a plain, non-unique index (V43) and no lookup expects one row per key; a resend row carries the same `dedup_key` as the first send. With rows, it queues only current recipients who have a `DEAD` row with nothing delivered and no row of the same dedup key that is not `DEAD` or has a delivery; if none, `BroadcastAlreadySentException` (409). Old rows stay. The automatic paths (`NoticeBroadcaster.broadcast` from the event handler, `broadcastOnPublish`) are unchanged. The terms eligibility check of `resend` is unchanged. `NoticeService.resendBroadcast` calls `resend` with the request's `critical`.
- 수용 기준: AC14-AC20.
- 수용 테스트 ID: AT-004
- 테스트: change `NoticeBroadcastApiIntegrationTest`, `TermsReconsentBroadcastApiIntegrationTest`, `BroadcastConcurrencyDockerTest`; `BroadcastAlreadySentTest` as it is for the automatic paths.

### REQ-005 Token cap and device name (AC21-AC26)

- 요구사항: `PushTokenService.register` first locks the registering user's row (`UserRepository.findByUuidForUpdate`), before any other read of the transaction, so that concurrent registrations of one user run in turn and see each other's rows. It stamps `lastRegisteredAt` on a new or re-registered token, then deactivates that user's active tokens beyond `maxActiveTokensPerUser`: the registered token always stays, the others are kept newest first by (`lastRegisteredAt`, else `createdAt`), then by id descending, so among equal times the one created first (smallest id) is deactivated first. `deviceModel` is cut to 64 UTF-16 code units without splitting a surrogate pair (so it fits the MySQL `VARCHAR(64)` and the H2 schema).
- 수용 기준: AC21-AC26.
- 수용 테스트 ID: AT-005
- 테스트: change `PushTokenServiceTest`. New MySQL concurrency check in `src/dockerTest` (H2 does not show the stale-snapshot failure this guards against; no existing test registers tokens concurrently).

## 확정 인터페이스

### API 시그니처·DTO

No HTTP change. Kotlin signatures the tests may rely on:

```kotlin
// notification/sender
enum class OutageSignal { RESPONDED, UNAVAILABLE, IGNORED }

data class SendResult(
    val ok: Boolean,
    val permanent: Boolean = false,
    val tokenInvalid: Boolean = false,
    val messageId: String? = null,
    val error: String? = null,
    val outageSignal: OutageSignal =
        if (ok || permanent || tokenInvalid) OutageSignal.RESPONDED else OutageSignal.UNAVAILABLE,
)
```

`FcmNotificationSender` mapping of `messagingErrorCode`: `UNREGISTERED`, `INVALID_ARGUMENT`, `SENDER_ID_MISMATCH` -> `RESPONDED`; `THIRD_PARTY_AUTH_ERROR` -> `IGNORED`; `QUOTA_EXCEEDED`, `UNAVAILABLE`, `INTERNAL` -> `UNAVAILABLE`; no messaging code -> `RESPONDED` for platform `INVALID_ARGUMENT`, else `UNAVAILABLE`; a non-Firebase exception -> `UNAVAILABLE`. `permanent` and `tokenInvalid` keep their current values, so row verdicts do not change (`SENDER_ID_MISMATCH` still retries).

```kotlin
// notification
@ConfigurationProperties("notification.push")
data class PushDeliveryProperties(
    val outageBatchFailures: Int = 20,
    val outageMinFailures: Int = 3,
    val outageMinDurationSeconds: Long = 60,
    val outageProbeIntervalSeconds: Long = 60,
    val chatTtlSeconds: Long = 3600,
    val defaultTtlSeconds: Long = 86400,
    val maxActiveTokensPerUser: Int = 10,
)

// notification/dispatcher
class NotificationDispatcher(
    outboxRepository, targetResolver, pushTokenRepository, sender, objectMapper, transactionTemplate,
    discordAlertService: DiscordAlertService,
    properties: PushDeliveryProperties,
    clock: Clock = Clock.systemUTC(),
) { fun dispatchBatch(limit: Int) }

// notification/broadcast
NoticeBroadcaster.resend(noticeUuid: UUID, critical: Boolean): Int
TermsReconsentBroadcaster.resend(termsUuid: UUID): Int   // signature unchanged

// notification/push: PushTokenService also takes PushDeliveryProperties and clock: Clock = Clock.systemUTC()
```

- Outage state lives in the dispatcher instance. A test that needs a clean state constructs its own dispatcher.
- `clock` drives backoff times, expiry and outage timing. Claim eligibility stays on the database clock (`available_at <= NOW()`).
- Alerts go through `DiscordAlertService.sendOperationalAlert(source, exceptionClass, summary, detail)`:
  - outage: `source` starts with `PushDispatch:outage:`, `summary` contains `pending=<PENDING rows>` and `error=<SendResult.error of the last failure>`
  - permanent failures: `source` starts with `PushDispatch:dead:`, `summary` contains `count=<rows>`

### DB 스키마

No migration. `PushToken` maps the existing columns: `lastRegisteredAt: Instant?` -> `last_updated_at`, `createdAt: Instant` -> `created_at`; `deviceModel` gets `@Column(length = 64)`.

## 마일스톤

1. Sender signal and properties.
2. Dispatcher: outage state, expiry, alerts.
3. Broadcast resend.
4. Token cap and device name.
5. `.claude/rules/notification.md`: the attempt counting exception, the expiry rules, the resend rule, `FAILED` now used for expired chat. This session cannot write `.claude/`; a human applies the prepared file with `mortar lock-write`.

## Technique tables

### Equivalence partitioning

| Area | Input / State / Config | Valid partitions | Invalid / special partitions | Cases |
|---|---|---|---|---|
| FCM send outcome | `FirebaseMessagingException.messagingErrorCode` / base `ErrorCode` / exception | `UNREGISTERED` (`RESPONDED`, permanent, tokenInvalid); `INVALID_ARGUMENT` messaging code (`RESPONDED`, permanent); `SENDER_ID_MISMATCH` (`RESPONDED`, retryable); `THIRD_PARTY_AUTH_ERROR` (`IGNORED`); `QUOTA_EXCEEDED`, `UNAVAILABLE`, `INTERNAL` (`UNAVAILABLE`); no messaging code + base `INVALID_ARGUMENT` (`RESPONDED`) | No messaging code + non-`INVALID_ARGUMENT` base code (`UNAVAILABLE`); non-Firebase exception (`UNAVAILABLE`) | AC4, AC5, AC7 |
| Outbox row outage outcome | Combined `SendResult.outageSignal` values across a row's targets | Any `RESPONDED` (wins over `UNAVAILABLE`/`IGNORED`); no `RESPONDED` and any `UNAVAILABLE` | Only `IGNORED`; no active tokens; exception outside `send` (corrupt `dataJson` or `updateResult` failure) — none (neither extends nor resets) | AC1, AC5, AC6 |
| Notification type TTL | `NotificationOutbox.type` | `CHAT_MESSAGE` (`chatTtlSeconds`); `TERMS_RECONSENT` (no TTL); other types e.g. `NOTICE`, `PARTY_JOIN_REQUEST`, `PARTY_HOST_DELEGATED`, `PARTY_DELETED` (`defaultTtlSeconds`) | — | AC11, AC12, AC27 |
| Expired row delivery state | `(type, deliveredTokenIds, hasActiveTokens)` | Non-empty `deliveredTokenIds` (`SENT`, not alerted); `CHAT_MESSAGE` with nothing delivered (`FAILED`, not alerted); non-chat/non-terms with nothing delivered and active tokens (`DEAD`, alerted); non-chat/non-terms with nothing delivered and no active tokens (`SENT`, not alerted) | — | AC11, AC12, AC28 |
| Permanent-failure batch alert | New `DEAD` rows in batch | `>= 1` newly `DEAD` (exhausted, all-permanent, reclaimed past limit, expired non-chat) | `0` newly `DEAD` (including pre-existing `DEAD` rows, expired chat `FAILED`, partial expired `SENT`, refunded outage rows, failed `updateResult` write on `DEAD`) | AC13 |
| Broadcast resend target state | Per-user existing outbox rows + current eligibility | No rows at all (all current recipients); `DEAD` with `deliveredTokenIds = null` and currently eligible | `SENT`; `PENDING`; `SENDING`; `DEAD` with non-empty `deliveredTokenIds`; `DEAD` but withdrawn / `notified = false` / preference disabled (with `critical = false` for notice) / consent withdrawn (for terms); joined after initial broadcast | AC14, AC15, AC16, AC17, AC18, AC28 |
| Notice resend `critical` flag | `ResendNoticeBroadcastRequest.critical` | `true` (includes `NOTICE` preference-disabled users, still respects `notified` and `NORMAL` status); `false` (excludes preference-disabled users) | — | AC14, AC15 |
| Broadcast trigger path | Entry point | Admin resend (`POST /api/v1/notices/{uuid}/broadcast`, `POST /api/v1/terms/{uuid}/reconsent-broadcast`) | Automatic event handler (`NoticeBroadcastEventHandler`, `TermsReconsentEventHandler`) when `DEAD` rows already exist | AC14, AC19 |
| Push token registration kind | Existing row state for `(token, owner)` | New token below cap; new token at/above cap; re-registration of caller's inactive token; re-registration of caller's already-active token; re-registration of another user's token | Legacy user row with `last_updated_at = NULL` (falls back to `created_at`) | AC21, AC22, AC23 |
| Device name (`deviceModel`) | Length and UTF-16 code units | `<= 64` ASCII; `<= 64` BMP (Korean); `62` ASCII + emoji (`64` UTF-16 code units) | `> 64` ASCII; `> 64` BMP (Korean); `63` ASCII + emoji (`65` UTF-16 code units, surrogate pair straddling limit) | AC26 |
| `PushDeliveryProperties` | Defaults | `outageBatchFailures=20`, `outageMinFailures=3`, `outageMinDurationSeconds=60`, `outageProbeIntervalSeconds=60`, `chatTtlSeconds=3600`, `defaultTtlSeconds=86400`, `maxActiveTokensPerUser=10` | Unspecified validation for `<= 0` (see Questions) | AC1, AC2, AC8, AC11, AC12, AC21 |

### Boundary value analysis

| Quantity | Below minimum / boundary | At boundary | Above boundary | Cases |
|---|---|---|---|---|
| Consecutive `UNAVAILABLE` in one batch (rule a) | `19` followed by `RESPONDED` (no outage) | `20` (outage starts, all 20 refunded + rest released) | `20` + unsent rows `21..25` (unsent not sent, released) | AC1, AC3 |
| Consecutive `UNAVAILABLE` across batches (rule b) | `2` failures at `0s` and `120s` (no outage) | `3` failures (with duration `>= 60s`: outage starts) | `4+` (already in outage / probed) | AC2 |
| Elapsed duration from first `UNAVAILABLE` (rule b) | `59s` with `3` failures (no outage) | `60s` with `3` failures (outage starts) | `75s` with single retried item (3rd attempt: outage starts, attempt refunded) | AC2 |
| Probe wait interval during outage | `59s` since last probe (no claim) | `60s` since last probe (claims batch, probes 1 sendable row) | `61s` after empty-sendable batch (still claims because `lastProbeAt` did not advance) | AC8 |
| `CHAT_MESSAGE` age (whole seconds) | `3599s` (sent) | `3600s` and `3600.9s` (sent) | `3601s` (not sent, `FAILED`, not alerted) | AC11 |
| Non-chat, non-terms age (whole seconds) | `86399s` (sent) | `86400s` (sent) | `86401s` (not sent, `DEAD`, alerted if active tokens exist) | AC12 |
| `TERMS_RECONSENT` age | `86400s` (sent) | `90000s` / 25h after outage recovery (sent) | — | AC27 |
| Permanent-failure alert dedup gap | Two consecutive batches with new `DEAD` rows inside `60s` (both alerted with distinct `source`) | — | — | AC13 |
| Active push tokens per user before register | `9` active + `1` new (`10` active, none deactivated) | `10` active + `1` new (`10` active, oldest `1` deactivated) | `12` active + `1` new (`10` active, oldest `3` deactivated) | AC21, AC22 |
| Concurrent registrations for one user | — | `15` concurrent registrations (all `200`, `10` active) | — | AC25 |
| Token registration timestamp tie | Older `lastRegisteredAt` deactivated first | Equal `created_at` & `last_updated_at` (same second): smallest `id` deactivated first | Re-registered token gets newer `lastRegisteredAt` and stays | AC23, AC24 |
| `deviceModel` UTF-16 length | `62` ASCII + emoji (`64` units, kept intact) | `64` ASCII / `64` Korean (kept unchanged) | `65` ASCII / `65` Korean (cut to `64`); `63` ASCII + emoji (`65` units, cut to `63` without lone surrogate) | AC26 |

### Decision table testing

#### Dispatcher claimed row processing order (REQ-002)

| Expired? | `deliveredTokenIds` non-empty? | Type | Reclaimed at attempt limit? | Active tokens? | Status | Sent? | Dead alert? |
|---|---|---|---|---|---|---|---|
| Yes | Yes | Any | Any | Any | `SENT` | No | No |
| Yes | No | `CHAT_MESSAGE` | Any | Any | `FAILED` | No | No |
| Yes | No | Other (non-terms) | Any | Yes | `DEAD` | No | Yes |
| Yes | No | Other (non-terms) | Any | No | `SENT` | No | No |
| No (or `TERMS_RECONSENT`) | Any | Any | Yes (`>= 5`) | Any | `DEAD` | No | Yes |
| No (or `TERMS_RECONSENT`) | Any | Any | No | No | `SENT` | No | No |
| No (or `TERMS_RECONSENT`) | Any | Any | No | Yes | Send remaining targets | Yes | Only if ends `DEAD` |

#### Outage start refund scope (REQ-001)

| Rule(a) met? | Rule(b) met? | Earlier-batch failure | Current-batch non-trigger failure | Triggering failure | Unsent rows after trigger |
|---|---|---|---|---|---|
| Yes | No | Kept | Refunded (`PENDING`, pre-claim `attempts` & `availableAt`) | Refunded | Released (`PENDING`, pre-claim `attempts` & `availableAt`) |
| No | Yes | Kept | Kept (incremented with backoff) | Refunded | Released |
| Yes | Yes | Kept | Refunded (rule (a) wins) | Refunded | Released |

#### Broadcast resend eligibility per user (REQ-004)

| Any row for broadcast? | User has `DEAD` with nothing delivered? | User has any non-`DEAD` or delivered row for same key? | User currently eligible? | Queued on resend? | Overall when no user queued |
|---|---|---|---|---|---|
| No | N/A | N/A | Yes | Yes | N/A (or 0 rows if no eligible users) |
| No | N/A | N/A | No | No | N/A |
| Yes | No (no rows — joined later) | No | Yes | No | `409 BROADCAST_ALREADY_SENT` |
| Yes | Yes | No | Yes | Yes (old row kept, same `dedup_key`) | — |
| Yes | Yes | No | No | No | `409 BROADCAST_ALREADY_SENT` |
| Yes | Yes | Yes (`SENT`, `PENDING`, `SENDING`, or partial delivery) | Yes | No | `409 BROADCAST_ALREADY_SENT` |
| Yes | No (only `SENT`/`PENDING`/`SENDING`/`DEAD` partial) | Yes | Yes | No | `409 BROADCAST_ALREADY_SENT` |

### State transition testing

#### Dispatcher outage state machine

| Current state | Event | Next state | Side effects | Illegal / must-not-happen transition |
|---|---|---|---|---|
| `NORMAL` | `RESPONDED` row | `NORMAL` | Run count and start time reset | Must not start outage or emit outage alert |
| `NORMAL` | `IGNORED` / no-token / outside-`send` error | `NORMAL` | Run count and start time unchanged | Must not reset or extend run |
| `NORMAL` | `UNAVAILABLE` below both rules | `NORMAL` | Run count incremented; row retried with backoff | Must not refund or pause claims |
| `NORMAL` | `UNAVAILABLE` meeting rule (a) or (b) | `OUTAGE` | Refund per rule table, release unsent with claim `availableAt`, deactivate collected invalid tokens, set `lastProbedId` = triggering row id and `lastProbeAt` = now, count `PENDING` after return, emit 1 alert | Must not mark refunded limit-hit row `DEAD`; must not send remaining rows |
| `OUTAGE` | Tick before `lastProbeAt + outageProbeIntervalSeconds` | `OUTAGE` | Do not call `lockNextClaimable` | Must not claim or send |
| `OUTAGE` | Probe batch with no sendable rows (only expired / token-less) | `OUTAGE` | Close expired/token-less rows; do not update `lastProbeAt` | Must not emit outage alert; must not treat as failed probe |
| `OUTAGE` | Probe row returns `IGNORED` | `OUTAGE` | Record row as usual; try next sendable row in batch | Must not stop batch after `IGNORED` |
| `OUTAGE` | Probe row returns `UNAVAILABLE` | `OUTAGE` | Return probe row + remaining rows to `PENDING` with pre-claim `attempts` & `availableAt`; advance `lastProbedId` (ascending, wrapping) and `lastProbeAt` | Must not probe more than 1 sendable row; must not emit extra outage alert; must not increment attempts |
| `OUTAGE` | Probe row returns `RESPONDED` | `NORMAL` | Reset run; send remaining sendable rows (skipping `deliveredTokenIds`) | Must not re-send already-delivered tokens; must not delay next claim by 60s |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushOutageSignalAcceptanceTest.kt`
Cases: AC4, AC5, AC7

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.sender.FcmNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.google.firebase.ErrorCode
import com.google.firebase.FirebaseException
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic

class PushOutageSignalAcceptanceTest : BehaviorSpec() {
    private val messaging = mockk<FirebaseMessaging>()
    private val sut = FcmNotificationSender()

    private fun fcmException(base: ErrorCode, messagingCode: MessagingErrorCode?): FirebaseMessagingException {
        val factory = FirebaseMessagingException::class.java.getDeclaredMethod(
            FACTORY_METHOD,
            FirebaseException::class.java,
            MessagingErrorCode::class.java,
        )
        factory.isAccessible = true
        return factory.invoke(null, FirebaseException(base, ERROR_MESSAGE, null), messagingCode)
            as FirebaseMessagingException
    }

    private fun send(): SendResult = sut.send(TOKEN, TITLE, BODY, emptyMap())

    private fun assertResult(
        result: SendResult,
        permanent: Boolean,
        tokenInvalid: Boolean,
        signal: OutageSignal,
    ) {
        result.ok shouldBe false
        result.permanent shouldBe permanent
        result.tokenInvalid shouldBe tokenInvalid
        result.outageSignal shouldBe signal
    }

    init {
        beforeSpec {
            mockkStatic(FirebaseMessaging::class)
            every { FirebaseMessaging.getInstance() } returns messaging
        }
        afterSpec { unmockkStatic(FirebaseMessaging::class) }

        given("AC4 device-level rejections from FCM") {
            `when`("UNREGISTERED is returned") {
                then("maps to RESPONDED with permanent and tokenInvalid true") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.NOT_FOUND, MessagingErrorCode.UNREGISTERED)
                    assertResult(send(), permanent = true, tokenInvalid = true, signal = OutageSignal.RESPONDED)
                }
            }
            `when`("INVALID_ARGUMENT messaging error is returned") {
                then("maps to RESPONDED with permanent true and tokenInvalid false") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.INVALID_ARGUMENT, MessagingErrorCode.INVALID_ARGUMENT)
                    assertResult(send(), permanent = true, tokenInvalid = false, signal = OutageSignal.RESPONDED)
                }
            }
            `when`("SENDER_ID_MISMATCH is returned") {
                then("maps to RESPONDED while staying retryable") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.PERMISSION_DENIED, MessagingErrorCode.SENDER_ID_MISMATCH)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.RESPONDED)
                }
            }
            `when`("platform INVALID_ARGUMENT without messaging code is returned") {
                then("maps to RESPONDED with permanent true and tokenInvalid false") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.INVALID_ARGUMENT, null)
                    assertResult(send(), permanent = true, tokenInvalid = false, signal = OutageSignal.RESPONDED)
                }
            }
        }

        given("AC5 platform-specific auth errors from FCM") {
            `when`("THIRD_PARTY_AUTH_ERROR is returned") {
                then("maps to IGNORED without marking permanent or tokenInvalid") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.UNAUTHENTICATED, MessagingErrorCode.THIRD_PARTY_AUTH_ERROR)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.IGNORED)
                }
            }
        }

        given("AC7 transient and quota errors from FCM") {
            `when`("QUOTA_EXCEEDED is returned") {
                then("maps to UNAVAILABLE and stays retryable") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.RESOURCE_EXHAUSTED, MessagingErrorCode.QUOTA_EXCEEDED)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("UNAVAILABLE is returned") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.UNAVAILABLE, MessagingErrorCode.UNAVAILABLE)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("INTERNAL is returned") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.INTERNAL, MessagingErrorCode.INTERNAL)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("no messaging code with non-INVALID_ARGUMENT base error is returned") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws
                        fcmException(ErrorCode.NOT_FOUND, null)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
            `when`("a non-Firebase exception is thrown") {
                then("maps to UNAVAILABLE") {
                    every { messaging.send(any<Message>()) } throws IllegalStateException(BOOM)
                    assertResult(send(), permanent = false, tokenInvalid = false, signal = OutageSignal.UNAVAILABLE)
                }
            }
        }

        given("SendResult defaults and PushDeliveryProperties defaults") {
            `when`("SendResult omits outageSignal") {
                then("derives RESPONDED for ok, permanent, or tokenInvalid and UNAVAILABLE otherwise") {
                    SendResult(ok = true).outageSignal shouldBe OutageSignal.RESPONDED
                    SendResult(ok = false, permanent = true).outageSignal shouldBe OutageSignal.RESPONDED
                    SendResult(ok = false, tokenInvalid = true).outageSignal shouldBe OutageSignal.RESPONDED
                    SendResult(ok = false).outageSignal shouldBe OutageSignal.UNAVAILABLE
                }
            }
            `when`("PushDeliveryProperties uses default values") {
                then("matches the settled configuration defaults") {
                    val props = PushDeliveryProperties()
                    props.outageBatchFailures shouldBe DEFAULT_BATCH_FAILURES
                    props.outageMinFailures shouldBe DEFAULT_MIN_FAILURES
                    props.outageMinDurationSeconds shouldBe DEFAULT_MIN_DURATION_SECONDS
                    props.outageProbeIntervalSeconds shouldBe DEFAULT_PROBE_INTERVAL_SECONDS
                    props.chatTtlSeconds shouldBe DEFAULT_CHAT_TTL_SECONDS
                    props.defaultTtlSeconds shouldBe DEFAULT_TTL_SECONDS
                    props.maxActiveTokensPerUser shouldBe DEFAULT_MAX_TOKENS
                }
            }
        }
    }

    private companion object {
        const val TOKEN = "token-abcdefghij"
        const val TITLE = "title"
        const val BODY = "body"
        const val ERROR_MESSAGE = "fcm error"
        const val BOOM = "boom"
        const val FACTORY_METHOD = "withMessagingErrorCode"
        const val DEFAULT_BATCH_FAILURES = 20
        const val DEFAULT_MIN_FAILURES = 3
        const val DEFAULT_MIN_DURATION_SECONDS = 60L
        const val DEFAULT_PROBE_INTERVAL_SECONDS = 60L
        const val DEFAULT_CHAT_TTL_SECONDS = 3600L
        const val DEFAULT_TTL_SECONDS = 86400L
        const val DEFAULT_MAX_TOKENS = 10
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushDispatcherOutageAcceptanceTest.kt`
Cases: AC1, AC2, AC3, AC4, AC5, AC6, AC7, AC8, AC9, AC10

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class PushDispatcherOutageAcceptanceTest : BehaviorSpec() {
    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }
    }

    private val outboxRepository = mockk<NotificationOutboxRepository>(relaxed = true)
    private val targetResolver = mockk<NotificationTargetResolver>()
    private val pushTokenRepository = mockk<PushTokenRepository>(relaxed = true)
    private val sender = mockk<PushNotificationSender>()
    private val discordAlertService = mockk<DiscordAlertService>(relaxed = true)
    private val clock = MutableClock(BASE_NOW)
    private val properties = PushDeliveryProperties()
    private val transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true))
    private val sut = NotificationDispatcher(
        outboxRepository = outboxRepository,
        targetResolver = targetResolver,
        pushTokenRepository = pushTokenRepository,
        sender = sender,
        objectMapper = ObjectMapper(),
        transactionTemplate = transactionTemplate,
        discordAlertService = discordAlertService,
        properties = properties,
        clock = clock,
    )

    private fun setField(target: Any, name: String, value: Any) {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            val field = type.declaredFields.firstOrNull { it.name == name }
            if (field != null) {
                field.isAccessible = true
                field.set(target, value)
                return
            }
            type = type.superclass
        }
        error("Field $name not found on ${target.javaClass}")
    }

    private fun outbox(
        id: Long,
        attempts: Int = 0,
        type: NotificationType = NotificationType.CHAT_MESSAGE,
        dataJson: String = VALID_JSON,
    ): NotificationOutbox {
        val user = UserFixtures.user(email = "u$id@test.com", nickname = "u$id", externalId = "ext-$id")
        setField(user, "id", id)
        val item = NotificationOutbox(
            user = user,
            type = type,
            dataJson = dataJson,
            attempts = attempts,
            availableAt = CLAIM_AVAILABLE_AT,
        )
        setField(item, "id", id)
        setField(item, "createdAt", clock.instant())
        return item
    }

    private fun tokenFor(id: Long) = PushTarget(TOKEN_ID_BASE + id, "tok-$id")

    private fun stubClaim(items: List<NotificationOutbox>) {
        every { outboxRepository.lockNextClaimable(any()) } returns items
        every { targetResolver.resolveUserTargets(any()) } returns
            items.associate { it.user.id to listOf(tokenFor(it.id)) }
    }

    private fun unavailableResult(error: String = ERR_UNAVAILABLE) = SendResult(
        ok = false,
        permanent = false,
        tokenInvalid = false,
        error = error,
        outageSignal = OutageSignal.UNAVAILABLE,
    )

    private fun ignoredResult(error: String = ERR_THIRD_PARTY) = SendResult(
        ok = false,
        permanent = false,
        tokenInvalid = false,
        error = error,
        outageSignal = OutageSignal.IGNORED,
    )

    private fun unregisteredResult() = SendResult(
        ok = false,
        permanent = true,
        tokenInvalid = true,
        error = ERR_UNREGISTERED,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun invalidArgResult() = SendResult(
        ok = false,
        permanent = true,
        tokenInvalid = false,
        error = ERR_INVALID_ARGUMENT,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun mismatchResult() = SendResult(
        ok = false,
        permanent = false,
        tokenInvalid = false,
        error = ERR_SENDER_MISMATCH,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun verifyOutageAlert(expectedPending: Long, expectedError: String, times: Int = 1) {
        verify(exactly = times) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                match { it.contains("pending=$expectedPending") && it.contains("error=$expectedError") },
                any(),
            )
        }
    }

    private fun verifyReturnedPending(item: NotificationOutbox, expectedAttempts: Int) {
        verify(exactly = 1) {
            outboxRepository.updateResult(
                item.id,
                DeliveryStatus.PENDING,
                expectedAttempts,
                CLAIM_AVAILABLE_AT,
                item.deliveredTokenIds,
            )
        }
    }

    private fun triggerOutageWithSingleRow(row: NotificationOutbox) {
        stubClaim(listOf(row))
        every { sender.send(tokenFor(row.id).token, any(), any(), any()) } returns unavailableResult()
        every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns 1L
        sut.dispatchBatch(LIMIT_ONE)
        clock.advanceSeconds(FIRST_BACKOFF_SECONDS)
        sut.dispatchBatch(LIMIT_ONE)
        clock.advanceSeconds(SECOND_BACKOFF_SECONDS)
        sut.dispatchBatch(LIMIT_ONE)
    }

    init {
        given("AC1 batch rule (a) consecutive UNAVAILABLE rows") {
            `when`("20 consecutive UNAVAILABLE rows fail in a batch with unsent rows after them") {
                then("stops sending, refunds all 20 and releases unsent rows, deactivates invalid tokens, alerts once after refund") {
                    val invalidRow = outbox(id = 1L)
                    val failingRows = (2L..21L).map { idx ->
                        outbox(id = idx, attempts = if (idx == 21L) LIMIT_HIT_ATTEMPTS else 0)
                    }
                    val unsentRows = (22L..24L).map { outbox(id = it) }
                    stubClaim(listOf(invalidRow) + failingRows + unsentRows)
                    every { sender.send(tokenFor(invalidRow.id).token, any(), any(), any()) } returns unregisteredResult()
                    failingRows.forEach { every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult() }
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns PENDING_AFTER_REFUND

                    sut.dispatchBatch(BATCH_LIMIT)

                    unsentRows.forEach { verify(exactly = 0) { sender.send(tokenFor(it.id).token, any(), any(), any()) } }
                    failingRows.forEach { verifyReturnedPending(it, it.attempts) }
                    unsentRows.forEach { verifyReturnedPending(it, it.attempts) }
                    verify(exactly = 1) {
                        pushTokenRepository.deactivateAllByIdIn(match { tokenFor(invalidRow.id).tokenId in it })
                    }
                    verifyOrder {
                        outboxRepository.updateResult(unsentRows.last().id, DeliveryStatus.PENDING, 0, CLAIM_AVAILABLE_AT, null)
                        outboxRepository.countByStatus(DeliveryStatus.PENDING)
                        discordAlertService.sendOperationalAlert(match { it.startsWith(OUTAGE_ALERT_PREFIX) }, any(), any(), any())
                    }
                    verifyOutageAlert(PENDING_AFTER_REFUND, ERR_UNAVAILABLE)
                }
            }
            `when`("an earlier UNAVAILABLE row is separated by a RESPONDED row before 20 UNAVAILABLE rows") {
                then("keeps the earlier failed attempt and refunds only the 20-row run") {
                    val beforeReset = outbox(id = 1L)
                    val responder = outbox(id = 2L)
                    val runRows = (3L..22L).map { outbox(id = it) }
                    stubClaim(listOf(beforeReset, responder) + runRows)
                    every { sender.send(tokenFor(beforeReset.id).token, any(), any(), any()) } returns unavailableResult()
                    every { sender.send(tokenFor(responder.id).token, any(), any(), any()) } returns SendResult(ok = true)
                    runRows.forEach { every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult() }
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns TWENTY_COUNT

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) {
                        outboxRepository.updateResult(beforeReset.id, DeliveryStatus.PENDING, 1, match { it.isAfter(CLAIM_AVAILABLE_AT) }, null)
                    }
                    runRows.forEach { verifyReturnedPending(it, 0) }
                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
            `when`("a multi-token row receives both UNAVAILABLE and RESPONDED") {
                then("counts the row as RESPONDED and does not start an outage") {
                    val rows = (1L..BATCH_FAILURES_LONG).map { outbox(id = it) }
                    val tokenA = PushTarget(MULTI_TOKEN_A, "ma")
                    val tokenB = PushTarget(MULTI_TOKEN_B, "mb")
                    every { outboxRepository.lockNextClaimable(any()) } returns rows
                    every { targetResolver.resolveUserTargets(any()) } returns rows.associate { it.user.id to listOf(tokenA, tokenB) }
                    every { sender.send(tokenA.token, any(), any(), any()) } returns unavailableResult()
                    every { sender.send(tokenB.token, any(), any(), any()) } returns invalidArgResult()

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC2 duration rule (b) across batches") {
            `when`("a single row fails 3 times over 75 seconds") {
                then("starts outage on the 3rd failure, refunds that attempt, and sends one alert") {
                    val item = outbox(id = 10L)
                    stubClaim(listOf(item))
                    every { sender.send(tokenFor(item.id).token, any(), any(), any()) } returns unavailableResult()
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns 1L

                    sut.dispatchBatch(LIMIT_ONE)
                    verify(exactly = 1) { outboxRepository.updateResult(item.id, DeliveryStatus.PENDING, 1, any(), null) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }

                    clock.advanceSeconds(FIRST_BACKOFF_SECONDS)
                    val secondClaim = outbox(id = 10L, attempts = 1)
                    stubClaim(listOf(secondClaim))
                    sut.dispatchBatch(LIMIT_ONE)
                    verify(exactly = 1) { outboxRepository.updateResult(item.id, DeliveryStatus.PENDING, 2, any(), null) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }

                    clock.advanceSeconds(SECOND_BACKOFF_SECONDS)
                    val thirdClaim = outbox(id = 10L, attempts = 2)
                    stubClaim(listOf(thirdClaim))
                    sut.dispatchBatch(LIMIT_ONE)
                    verifyReturnedPending(thirdClaim, 2)
                    verifyOutageAlert(1L, ERR_UNAVAILABLE)
                }
            }
            `when`("only 2 consecutive UNAVAILABLE rows occur even after 120 seconds") {
                then("does not start an outage") {
                    val row = outbox(id = 1L)
                    stubClaim(listOf(row))
                    every { sender.send(tokenFor(row.id).token, any(), any(), any()) } returns unavailableResult()

                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(TWO_MINUTES_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)

                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
            `when`("3 consecutive UNAVAILABLE rows occur at 0s, 30s, and 59s") {
                then("does not start an outage before 60 seconds") {
                    val row = outbox(id = 1L)
                    stubClaim(listOf(row))
                    every { sender.send(tokenFor(row.id).token, any(), any(), any()) } returns unavailableResult()

                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(HALF_MINUTE_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(TWENTY_NINE_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)

                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
            `when`("3 consecutive UNAVAILABLE rows occur with elapsed time equal to 60 seconds") {
                then("starts outage and refunds only the triggering row and unsent rows in that batch") {
                    val rowA = outbox(id = 1L)
                    stubClaim(listOf(rowA))
                    every { sender.send(tokenFor(rowA.id).token, any(), any(), any()) } returns unavailableResult()
                    sut.dispatchBatch(LIMIT_ONE)

                    clock.advanceSeconds(MIN_DURATION_SECONDS)
                    val rowB = outbox(id = 2L)
                    val rowC = outbox(id = 3L)
                    val rowD = outbox(id = 4L)
                    stubClaim(listOf(rowB, rowC, rowD))
                    every { sender.send(tokenFor(rowB.id).token, any(), any(), any()) } returns unavailableResult()
                    every { sender.send(tokenFor(rowC.id).token, any(), any(), any()) } returns unavailableResult()
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns THREE_COUNT

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) {
                        outboxRepository.updateResult(rowB.id, DeliveryStatus.PENDING, 1, match { it.isAfter(CLAIM_AVAILABLE_AT) }, null)
                    }
                    verifyReturnedPending(rowC, 0)
                    verifyReturnedPending(rowD, 0)
                    verify(exactly = 0) { sender.send(tokenFor(rowD.id).token, any(), any(), any()) }
                    verifyOutageAlert(THREE_COUNT, ERR_UNAVAILABLE)
                }
            }
            `when`("a single failure satisfies both rule (a) and rule (b)") {
                then("applies rule (a) and refunds every failure of the run in that batch") {
                    val batch1 = outbox(id = 1L)
                    stubClaim(listOf(batch1))
                    every { sender.send(tokenFor(batch1.id).token, any(), any(), any()) } returns unavailableResult()
                    sut.dispatchBatch(LIMIT_ONE)

                    clock.advanceSeconds(MIN_DURATION_SECONDS)
                    val batch2 = (2L..21L).map { outbox(id = it) }
                    stubClaim(batch2)
                    batch2.forEach { every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult() }
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns TWENTY_COUNT

                    sut.dispatchBatch(BATCH_LIMIT)

                    batch2.forEach { verifyReturnedPending(it, 0) }
                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC3 recovery before batch threshold and within 1 minute") {
            `when`("19 UNAVAILABLE rows are followed by RESPONDED and then 19 more UNAVAILABLE rows") {
                then("does not start an outage and retries the failed rows normally") {
                    val firstRun = (1L..19L).map { outbox(id = it) }
                    val resetRow = outbox(id = 20L)
                    val secondRun = (21L..39L).map { outbox(id = it) }
                    stubClaim(firstRun + resetRow + secondRun)
                    (firstRun + secondRun).forEach {
                        every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult()
                    }
                    every { sender.send(tokenFor(resetRow.id).token, any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    (firstRun + secondRun).forEach {
                        verify(exactly = 1) {
                            outboxRepository.updateResult(it.id, DeliveryStatus.PENDING, 1, match { at -> at.isAfter(CLAIM_AVAILABLE_AT) }, null)
                        }
                    }
                    verify(exactly = 1) {
                        outboxRepository.updateResult(resetRow.id, DeliveryStatus.SENT, 1, any(), any())
                    }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC4 20 consecutive device-level rejections") {
            `when`("UNREGISTERED, INVALID_ARGUMENT, and SENDER_ID_MISMATCH repeat 21 times") {
                then("never starts an outage and preserves normal per-row verdicts") {
                    val rows = (1L..21L).map { outbox(id = it) }
                    stubClaim(rows)
                    rows.forEachIndexed { idx, row ->
                        val result = when (idx % THREE_INT) {
                            0 -> unregisteredResult()
                            1 -> invalidArgResult()
                            else -> mismatchResult()
                        }
                        every { sender.send(tokenFor(row.id).token, any(), any(), any()) } returns result
                    }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) {
                        discordAlertService.sendOperationalAlert(match { it.startsWith(OUTAGE_ALERT_PREFIX) }, any(), any(), any())
                    }
                    verify(exactly = 1) { outboxRepository.updateResult(rows[0].id, DeliveryStatus.DEAD, 1, any(), null) }
                    verify(exactly = 1) { outboxRepository.updateResult(rows[1].id, DeliveryStatus.DEAD, 1, any(), null) }
                    verify(exactly = 1) { outboxRepository.updateResult(rows[2].id, DeliveryStatus.PENDING, 1, any(), null) }
                }
            }
        }

        given("AC5 IGNORED errors (THIRD_PARTY_AUTH_ERROR)") {
            `when`("20 consecutive IGNORED rows occur") {
                then("never starts an outage and records normal retries") {
                    val rows = (1L..20L).map { outbox(id = it) }
                    stubClaim(rows)
                    rows.forEach { every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns ignoredResult() }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                    rows.forEach {
                        verify(exactly = 1) { outboxRepository.updateResult(it.id, DeliveryStatus.PENDING, 1, any(), null) }
                    }
                }
            }
            `when`("an IGNORED row sits between 19 UNAVAILABLE rows and the 20th UNAVAILABLE row") {
                then("does not reset the run and triggers outage on the 20th UNAVAILABLE row") {
                    val firstRun = (1L..19L).map { outbox(id = it) }
                    val ignoredRow = outbox(id = 20L)
                    val twentieth = outbox(id = 21L)
                    stubClaim(firstRun + ignoredRow + twentieth)
                    (firstRun + twentieth).forEach {
                        every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult()
                    }
                    every { sender.send(tokenFor(ignoredRow.id).token, any(), any(), any()) } returns ignoredResult()
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns TWENTY_COUNT

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC6 server-side errors outside send") {
            `when`("corrupt dataJson rows repeat 20 times") {
                then("never starts an outage and schedules normal retries") {
                    val rows = (1L..20L).map { outbox(id = it, dataJson = CORRUPT_JSON) }
                    stubClaim(rows)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                    rows.forEach {
                        verify(exactly = 1) { outboxRepository.updateResult(it.id, DeliveryStatus.PENDING, 1, any(), null) }
                    }
                }
            }
            `when`("a corrupt dataJson row sits between 19 UNAVAILABLE rows and the 20th UNAVAILABLE row") {
                then("neither extends nor resets the run so outage starts on the 20th UNAVAILABLE row") {
                    val firstRun = (1L..19L).map { outbox(id = it) }
                    val corrupt = outbox(id = 20L, dataJson = CORRUPT_JSON)
                    val twentieth = outbox(id = 21L)
                    stubClaim(firstRun + corrupt + twentieth)
                    (firstRun + twentieth).forEach {
                        every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult()
                    }
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns TWENTY_COUNT

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC7 QUOTA_EXCEEDED errors counted as UNAVAILABLE") {
            `when`("20 consecutive QUOTA_EXCEEDED failures occur in one batch") {
                then("starts outage and includes RESOURCE_EXHAUSTED in the alert") {
                    val rows = (1L..20L).map { outbox(id = it) }
                    stubClaim(rows)
                    rows.forEach {
                        every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult(ERR_QUOTA)
                    }
                    every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns TWENTY_COUNT

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_QUOTA)
                }
            }
        }

        given("AC8 outage probe cadence and rotation") {
            `when`("59 seconds pass after outage start") {
                then("claims nothing before probe interval elapses") {
                    val trigger = outbox(id = 10L)
                    triggerOutageWithSingleRow(trigger)

                    clock.advanceSeconds(FIFTY_NINE_SECONDS)
                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = THREE_INT) { outboxRepository.lockNextClaimable(any()) }
                }
            }
            `when`("probes keep failing at 60-second intervals with rows 10, 20, and 30") {
                then("rotates probe id 20 -> 30 -> 10, sends 1 per probe, keeps attempts unchanged, sends no extra alert") {
                    val r10 = outbox(id = 10L)
                    val r20 = outbox(id = 20L)
                    val r30 = outbox(id = 30L)
                    triggerOutageWithSingleRow(r10)
                    stubClaim(listOf(r10, r20, r30))
                    listOf(r10, r20, r30).forEach {
                        every { sender.send(tokenFor(it.id).token, any(), any(), any()) } returns unavailableResult()
                    }

                    val expectedOrder = listOf(r20, r30, r10)
                    expectedOrder.forEach { target ->
                        clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                        sut.dispatchBatch(BATCH_LIMIT)
                        verify(exactly = 1) { sender.send(tokenFor(target.id).token, any(), any(), any()) }
                    }
                    verifyOutageAlert(1L, ERR_UNAVAILABLE, times = 1)
                }
            }
            `when`("a probe batch has no sendable rows") {
                then("does not advance lastProbeAt so the next call claims immediately") {
                    triggerOutageWithSingleRow(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val tokenless = outbox(id = 11L)
                    every { outboxRepository.lockNextClaimable(any()) } returns listOf(tokenless)
                    every { targetResolver.resolveUserTargets(any()) } returns emptyMap()
                    sut.dispatchBatch(BATCH_LIMIT)

                    clock.advanceSeconds(1L)
                    val sendable = outbox(id = 12L)
                    stubClaim(listOf(sendable))
                    every { sender.send(tokenFor(sendable.id).token, any(), any(), any()) } returns SendResult(ok = true)
                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) { outboxRepository.updateResult(tokenless.id, DeliveryStatus.SENT, 1, any(), null) }
                    verify(exactly = 1) { sender.send(tokenFor(sendable.id).token, any(), any(), any()) }
                }
            }
            `when`("the first probe row returns IGNORED") {
                then("records it and tries the next sendable row in the same batch") {
                    triggerOutageWithSingleRow(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val ignoredProbe = outbox(id = 20L)
                    val nextProbe = outbox(id = 30L)
                    stubClaim(listOf(ignoredProbe, nextProbe))
                    every { sender.send(tokenFor(ignoredProbe.id).token, any(), any(), any()) } returns ignoredResult()
                    every { sender.send(tokenFor(nextProbe.id).token, any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) { outboxRepository.updateResult(ignoredProbe.id, DeliveryStatus.PENDING, 1, any(), null) }
                    verify(exactly = 1) { outboxRepository.updateResult(nextProbe.id, DeliveryStatus.SENT, 1, any(), any()) }
                }
            }
        }

        given("AC9 recovery on RESPONDED probe") {
            `when`("the probe succeeds and another row already delivered to token 1") {
                then("ends outage, sends remaining rows without re-sending delivered token, and claims next tick immediately") {
                    triggerOutageWithSingleRow(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val probe = outbox(id = 20L)
                    val partial = outbox(id = 30L).also { it.deliveredTokenIds = "[1]" }
                    val tokenAlready = PushTarget(1L, "already-sent")
                    val tokenPending = PushTarget(2L, "pending-send")
                    every { outboxRepository.lockNextClaimable(any()) } returns listOf(probe, partial)
                    every { targetResolver.resolveUserTargets(any()) } returns mapOf(
                        probe.user.id to listOf(tokenFor(probe.id)),
                        partial.user.id to listOf(tokenAlready, tokenPending),
                    )
                    every { sender.send(tokenFor(probe.id).token, any(), any(), any()) } returns SendResult(ok = true)
                    every { sender.send(tokenPending.token, any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { sender.send(tokenAlready.token, any(), any(), any()) }
                    verify(exactly = 1) { sender.send(tokenPending.token, any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(partial.id, DeliveryStatus.SENT, 1, any(), "[1,2]") }

                    clock.advanceSeconds(TWO_SECONDS)
                    val nextRow = outbox(id = 40L)
                    stubClaim(listOf(nextRow))
                    every { sender.send(tokenFor(nextRow.id).token, any(), any(), any()) } returns SendResult(ok = true)
                    sut.dispatchBatch(BATCH_LIMIT)
                    verify(exactly = 1) { sender.send(tokenFor(nextRow.id).token, any(), any(), any()) }
                }
            }
        }

        given("AC10 single poison push alongside healthy pushes") {
            `when`("a healthy push arrives after the poison push started an outage") {
                then("recovers within 2 minutes on the next probe") {
                    triggerOutageWithSingleRow(outbox(id = 1L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val poison = outbox(id = 1L)
                    val healthy = outbox(id = 2L)
                    stubClaim(listOf(poison, healthy))
                    every { sender.send(tokenFor(healthy.id).token, any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) { outboxRepository.updateResult(healthy.id, DeliveryStatus.SENT, 1, any(), any()) }
                }
            }
            `when`("healthy pushes succeed between every attempt of a poison push") {
                then("counts each attempt until the poison push ends DEAD on the 5th attempt") {
                    val poison = outbox(id = 1L, attempts = 0)
                    val healthy = outbox(id = 2L)
                    every { sender.send(tokenFor(poison.id).token, any(), any(), any()) } returns unavailableResult()
                    every { sender.send(tokenFor(healthy.id).token, any(), any(), any()) } returns SendResult(ok = true)

                    repeat(FOUR_INT) { attempt ->
                        val attemptRow = outbox(id = 1L, attempts = attempt)
                        stubClaim(listOf(attemptRow, healthy))
                        sut.dispatchBatch(BATCH_LIMIT)
                        clock.advanceSeconds(MINUTE_SECONDS)
                    }
                    val finalRow = outbox(id = 1L, attempts = FOUR_INT)
                    stubClaim(listOf(finalRow))
                    sut.dispatchBatch(LIMIT_ONE)

                    verify(exactly = 1) { outboxRepository.updateResult(finalRow.id, DeliveryStatus.DEAD, LIMIT_HIT_ATTEMPTS, any(), null) }
                    verify(exactly = 0) {
                        discordAlertService.sendOperationalAlert(match { it.startsWith(OUTAGE_ALERT_PREFIX) }, any(), any(), any())
                    }
                }
            }
        }
    }

    private companion object {
        val BASE_NOW: Instant = Instant.parse("2026-06-01T00:00:00Z")
        val CLAIM_AVAILABLE_AT: Instant = Instant.parse("2026-05-31T23:59:00Z")
        const val VALID_JSON = "{}"
        const val CORRUPT_JSON = "{not-json"
        const val OUTAGE_ALERT_PREFIX = "PushDispatch:outage:"
        const val ERR_UNAVAILABLE = "UNAVAILABLE"
        const val ERR_QUOTA = "RESOURCE_EXHAUSTED"
        const val ERR_THIRD_PARTY = "UNAUTHENTICATED"
        const val ERR_UNREGISTERED = "NOT_FOUND"
        const val ERR_INVALID_ARGUMENT = "INVALID_ARGUMENT"
        const val ERR_SENDER_MISMATCH = "PERMISSION_DENIED"
        const val TOKEN_ID_BASE = 100L
        const val MULTI_TOKEN_A = 900L
        const val MULTI_TOKEN_B = 901L
        const val BATCH_LIMIT = 50
        const val LIMIT_ONE = 1
        const val LIMIT_HIT_ATTEMPTS = 5
        const val BATCH_FAILURES_LONG = 20L
        const val PENDING_AFTER_REFUND = 23L
        const val TWENTY_COUNT = 20L
        const val THREE_COUNT = 3L
        const val THREE_INT = 3
        const val FOUR_INT = 4
        const val TWO_SECONDS = 2L
        const val FIRST_BACKOFF_SECONDS = 15L
        const val SECOND_BACKOFF_SECONDS = 60L
        const val HALF_MINUTE_SECONDS = 30L
        const val TWENTY_NINE_SECONDS = 29L
        const val FIFTY_NINE_SECONDS = 59L
        const val MIN_DURATION_SECONDS = 60L
        const val PROBE_INTERVAL_SECONDS = 60L
        const val MINUTE_SECONDS = 60L
        const val TWO_MINUTES_SECONDS = 120L
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushExpiryAndDeadAlertAcceptanceTest.kt`
Cases: AC11, AC12, AC13, AC27, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class PushExpiryAndDeadAlertAcceptanceTest : BehaviorSpec() {
    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }
    }

    private val outboxRepository = mockk<NotificationOutboxRepository>(relaxed = true)
    private val targetResolver = mockk<NotificationTargetResolver>()
    private val pushTokenRepository = mockk<PushTokenRepository>(relaxed = true)
    private val sender = mockk<PushNotificationSender>()
    private val discordAlertService = mockk<DiscordAlertService>(relaxed = true)
    private val clock = MutableClock(BASE_NOW)
    private val sut = NotificationDispatcher(
        outboxRepository = outboxRepository,
        targetResolver = targetResolver,
        pushTokenRepository = pushTokenRepository,
        sender = sender,
        objectMapper = ObjectMapper(),
        transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
        discordAlertService = discordAlertService,
        properties = PushDeliveryProperties(),
        clock = clock,
    )

    private fun setField(target: Any, name: String, value: Any) {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            val field = type.declaredFields.firstOrNull { it.name == name }
            if (field != null) {
                field.isAccessible = true
                field.set(target, value)
                return
            }
            type = type.superclass
        }
        error("Field $name not found on ${target.javaClass}")
    }

    private fun outbox(
        id: Long,
        type: NotificationType,
        createdAt: Instant,
        attempts: Int = 0,
        deliveredTokenIds: String? = null,
    ): NotificationOutbox {
        val user = UserFixtures.user(email = "u$id@test.com", nickname = "u$id", externalId = "ext-$id")
        setField(user, "id", id)
        val item = NotificationOutbox(
            user = user,
            type = type,
            dataJson = VALID_JSON,
            attempts = attempts,
            availableAt = CLAIM_AVAILABLE_AT,
        )
        item.deliveredTokenIds = deliveredTokenIds
        setField(item, "id", id)
        setField(item, "createdAt", createdAt)
        return item
    }

    private fun tokenFor(id: Long) = PushTarget(id, "tok-$id")

    private fun stubClaim(items: List<NotificationOutbox>, tokensFor: (NotificationOutbox) -> List<PushTarget>) {
        every { outboxRepository.lockNextClaimable(any()) } returns items
        every { targetResolver.resolveUserTargets(any()) } returns items.associate { it.user.id to tokensFor(it) }
    }

    private fun startOutage() {
        val trigger = outbox(id = 1L, type = NotificationType.NOTICE, createdAt = clock.instant())
        stubClaim(listOf(trigger)) { listOf(tokenFor(it.id)) }
        every { sender.send(tokenFor(trigger.id).token, any(), any(), any()) } returns
            SendResult(ok = false, outageSignal = OutageSignal.UNAVAILABLE, error = ERR_UNAVAILABLE)
        sut.dispatchBatch(1)
        clock.advanceSeconds(FIRST_RETRY_SECONDS)
        sut.dispatchBatch(1)
        clock.advanceSeconds(MINUTE_SECONDS)
        sut.dispatchBatch(1)
    }

    init {
        given("AC11 CHAT_MESSAGE validity period") {
            `when`("age is 3600 seconds or 3600.9 seconds") {
                then("sends normally and marks SENT") {
                    val exact = outbox(id = 10L, type = NotificationType.CHAT_MESSAGE, createdAt = clock.instant().minusSeconds(CHAT_TTL_SECONDS))
                    val fractional = outbox(
                        id = 11L,
                        type = NotificationType.CHAT_MESSAGE,
                        createdAt = clock.instant().minusSeconds(CHAT_TTL_SECONDS).minusMillis(NINE_HUNDRED_MS),
                    )
                    stubClaim(listOf(exact, fractional)) { listOf(tokenFor(it.id)) }
                    every { sender.send(any(), any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) { sender.send(tokenFor(exact.id).token, any(), any(), any()) }
                    verify(exactly = 1) { sender.send(tokenFor(fractional.id).token, any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(exact.id, DeliveryStatus.SENT, 1, any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(fractional.id, DeliveryStatus.SENT, 1, any(), any()) }
                }
            }
            `when`("age is 3601 seconds") {
                then("does not send, closes FAILED, and emits no dead alert") {
                    val expired = outbox(id = 10L, type = NotificationType.CHAT_MESSAGE, createdAt = clock.instant().minusSeconds(CHAT_EXPIRED_SECONDS))
                    stubClaim(listOf(expired)) { listOf(tokenFor(it.id)) }

                    sut.dispatchBatch(1)

                    verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(expired.id, DeliveryStatus.FAILED, any(), any(), null) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
            `when`("an expired CHAT_MESSAGE is reclaimed at attempt limit or has no active token") {
                then("still closes FAILED instead of DEAD or SENT without alerting") {
                    val limitHit = outbox(
                        id = 10L,
                        type = NotificationType.CHAT_MESSAGE,
                        createdAt = clock.instant().minusSeconds(CHAT_EXPIRED_SECONDS),
                        attempts = ATTEMPT_LIMIT,
                    )
                    val tokenless = outbox(
                        id = 11L,
                        type = NotificationType.CHAT_MESSAGE,
                        createdAt = clock.instant().minusSeconds(CHAT_EXPIRED_SECONDS),
                    )
                    stubClaim(listOf(limitHit, tokenless)) { item -> if (item.id == 10L) listOf(tokenFor(10L)) else emptyList() }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(limitHit.id, DeliveryStatus.FAILED, any(), any(), null) }
                    verify(exactly = 1) { outboxRepository.updateResult(tokenless.id, DeliveryStatus.FAILED, any(), any(), null) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
            `when`("an expired CHAT_MESSAGE is claimed during an outage probe") {
                then("closes FAILED without sending or alerting") {
                    startOutage()
                    clock.advanceSeconds(MINUTE_SECONDS)
                    val expired = outbox(id = 20L, type = NotificationType.CHAT_MESSAGE, createdAt = clock.instant().minusSeconds(CHAT_EXPIRED_SECONDS))
                    stubClaim(listOf(expired)) { listOf(tokenFor(it.id)) }

                    sut.dispatchBatch(1)

                    verify(exactly = 1) { outboxRepository.updateResult(expired.id, DeliveryStatus.FAILED, any(), any(), null) }
                    verify(exactly = 0) {
                        discordAlertService.sendOperationalAlert(match { it.startsWith(DEAD_ALERT_PREFIX) }, any(), any(), any())
                    }
                }
            }
        }

        given("AC12 non-chat, non-terms validity period") {
            `when`("age is 86400 seconds") {
                then("sends normally and marks SENT") {
                    val notice = outbox(id = 10L, type = NotificationType.NOTICE, createdAt = clock.instant().minusSeconds(DEFAULT_TTL_SECONDS))
                    stubClaim(listOf(notice)) { listOf(tokenFor(it.id)) }
                    every { sender.send(any(), any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(1)

                    verify(exactly = 1) { sender.send(tokenFor(notice.id).token, any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(notice.id, DeliveryStatus.SENT, 1, any(), any()) }
                }
            }
            `when`("age is 86401 seconds with active tokens and nothing delivered") {
                then("closes DEAD without sending and counts in the dead alert for NOTICE and party types") {
                    val types = listOf(
                        NotificationType.NOTICE,
                        NotificationType.PARTY_MEMBER_JOINED,
                        NotificationType.PARTY_HOST_DELEGATED,
                        NotificationType.PARTY_DELETED,
                    )
                    val rows = types.mapIndexed { idx, type ->
                        outbox(id = (idx + 1).toLong(), type = type, createdAt = clock.instant().minusSeconds(DEFAULT_EXPIRED_SECONDS))
                    }
                    stubClaim(rows) { listOf(tokenFor(it.id)) }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
                    rows.forEach { verify(exactly = 1) { outboxRepository.updateResult(it.id, DeliveryStatus.DEAD, any(), any(), null) } }
                    verify(exactly = 1) {
                        discordAlertService.sendOperationalAlert(
                            match { it.startsWith(DEAD_ALERT_PREFIX) },
                            any(),
                            match { it.contains("count=${rows.size}") },
                            any(),
                        )
                    }
                }
            }
            `when`("age is 86401 seconds with nothing delivered and no active token") {
                then("closes SENT instead of DEAD and emits no dead alert") {
                    val tokenless = outbox(id = 10L, type = NotificationType.NOTICE, createdAt = clock.instant().minusSeconds(DEFAULT_EXPIRED_SECONDS))
                    stubClaim(listOf(tokenless)) { emptyList() }

                    sut.dispatchBatch(1)

                    verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(tokenless.id, DeliveryStatus.SENT, any(), any(), null) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC27 TERMS_RECONSENT has no expiry") {
            `when`("outage recovers after 25 hours") {
                then("sends the TERMS_RECONSENT notification and marks SENT") {
                    startOutage()
                    val termsRow = outbox(id = 20L, type = NotificationType.TERMS_RECONSENT, createdAt = clock.instant().minusSeconds(TWENTY_FIVE_HOURS_SECONDS))
                    stubClaim(listOf(termsRow)) { listOf(tokenFor(it.id)) }
                    every { sender.send(tokenFor(termsRow.id).token, any(), any(), any()) } returns SendResult(ok = true)

                    clock.advanceSeconds(MINUTE_SECONDS)
                    sut.dispatchBatch(1)

                    verify(exactly = 1) { sender.send(tokenFor(termsRow.id).token, any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(termsRow.id, DeliveryStatus.SENT, 1, any(), any()) }
                }
            }
        }

        given("AC28 partially delivered rows past validity period") {
            `when`("CHAT_MESSAGE and NOTICE with deliveredTokenIds are expired (including reclaimed at attempt limit)") {
                then("closes SENT without sending remaining tokens and emits no dead alert") {
                    val chat = outbox(
                        id = 10L,
                        type = NotificationType.CHAT_MESSAGE,
                        createdAt = clock.instant().minusSeconds(CHAT_EXPIRED_SECONDS),
                        deliveredTokenIds = "[1]",
                    )
                    val notice = outbox(
                        id = 11L,
                        type = NotificationType.NOTICE,
                        createdAt = clock.instant().minusSeconds(DEFAULT_EXPIRED_SECONDS),
                        attempts = ATTEMPT_LIMIT,
                        deliveredTokenIds = "[1]",
                    )
                    stubClaim(listOf(chat, notice)) { listOf(PushTarget(1L, "sent"), PushTarget(2L, "unsent")) }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
                    verify(exactly = 1) { outboxRepository.updateResult(chat.id, DeliveryStatus.SENT, any(), any(), "[1]") }
                    verify(exactly = 1) { outboxRepository.updateResult(notice.id, DeliveryStatus.SENT, any(), any(), "[1]") }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC13 permanent-failure operational alert per batch") {
            `when`("a batch produces 4 new DEAD rows alongside excluded outcomes") {
                then("sends exactly one alert with count=4") {
                    val exhausted = outbox(id = 1L, type = NotificationType.NOTICE, createdAt = clock.instant(), attempts = FOUR_ATTEMPTS)
                    val permanent = outbox(id = 2L, type = NotificationType.NOTICE, createdAt = clock.instant())
                    val reclaimed = outbox(id = 3L, type = NotificationType.NOTICE, createdAt = clock.instant(), attempts = ATTEMPT_LIMIT)
                    val expiredNotice = outbox(id = 4L, type = NotificationType.NOTICE, createdAt = clock.instant().minusSeconds(DEFAULT_EXPIRED_SECONDS))
                    val expiredChat = outbox(id = 5L, type = NotificationType.CHAT_MESSAGE, createdAt = clock.instant().minusSeconds(CHAT_EXPIRED_SECONDS))
                    val expiredPartial = outbox(id = 6L, type = NotificationType.NOTICE, createdAt = clock.instant().minusSeconds(DEFAULT_EXPIRED_SECONDS), deliveredTokenIds = "[1]")
                    val failedWrite = outbox(id = 7L, type = NotificationType.NOTICE, createdAt = clock.instant(), attempts = ATTEMPT_LIMIT)
                    stubClaim(listOf(exhausted, permanent, reclaimed, expiredNotice, expiredChat, expiredPartial, failedWrite)) { listOf(tokenFor(it.id)) }
                    every { sender.send(tokenFor(exhausted.id).token, any(), any(), any()) } returns SendResult(ok = false, outageSignal = OutageSignal.UNAVAILABLE)
                    every { sender.send(tokenFor(permanent.id).token, any(), any(), any()) } returns SendResult(ok = false, permanent = true, tokenInvalid = true)
                    every { outboxRepository.updateResult(failedWrite.id, DeliveryStatus.DEAD, any(), any(), any()) } throws RuntimeException(WRITE_FAILED)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) {
                        discordAlertService.sendOperationalAlert(
                            match { it.startsWith(DEAD_ALERT_PREFIX) },
                            any(),
                            match { it.contains("count=$EXPECTED_DEAD_COUNT") },
                            any(),
                        )
                    }
                }
            }
            `when`("two batches within one minute each create new DEAD rows") {
                then("emits two alerts with distinct sources so Discord dedup cannot drop the second") {
                    val sources = mutableListOf<String>()
                    every { discordAlertService.sendOperationalAlert(capture(sources), any(), any(), any()) } returns Unit
                    val first = outbox(id = 1L, type = NotificationType.NOTICE, createdAt = clock.instant(), attempts = ATTEMPT_LIMIT)
                    stubClaim(listOf(first)) { listOf(tokenFor(it.id)) }
                    sut.dispatchBatch(1)

                    clock.advanceSeconds(TEN_SECONDS)
                    val second = outbox(id = 2L, type = NotificationType.NOTICE, createdAt = clock.instant(), attempts = ATTEMPT_LIMIT)
                    stubClaim(listOf(second)) { listOf(tokenFor(it.id)) }
                    sut.dispatchBatch(1)

                    sources.shouldHaveSize(2)
                    sources.all { it.startsWith(DEAD_ALERT_PREFIX) } shouldBe true
                    sources.toSet().shouldHaveSize(2)
                }
            }
            `when`("no row newly ends DEAD even though old DEAD rows remain") {
                then("sends no alert") {
                    val healthy = outbox(id = 1L, type = NotificationType.NOTICE, createdAt = clock.instant())
                    every { outboxRepository.countByStatus(DeliveryStatus.DEAD) } returns OLD_DEAD_COUNT
                    stubClaim(listOf(healthy)) { listOf(tokenFor(it.id)) }
                    every { sender.send(tokenFor(healthy.id).token, any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(1)

                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }
    }

    private companion object {
        val BASE_NOW: Instant = Instant.parse("2026-06-01T00:00:00Z")
        val CLAIM_AVAILABLE_AT: Instant = Instant.parse("2026-05-31T23:59:00Z")
        const val VALID_JSON = "{}"
        const val DEAD_ALERT_PREFIX = "PushDispatch:dead:"
        const val ERR_UNAVAILABLE = "UNAVAILABLE"
        const val WRITE_FAILED = "write failed"
        const val BATCH_LIMIT = 20
        const val ATTEMPT_LIMIT = 5
        const val FOUR_ATTEMPTS = 4
        const val EXPECTED_DEAD_COUNT = 4
        const val OLD_DEAD_COUNT = 99L
        const val CHAT_TTL_SECONDS = 3600L
        const val CHAT_EXPIRED_SECONDS = 3601L
        const val DEFAULT_TTL_SECONDS = 86400L
        const val DEFAULT_EXPIRED_SECONDS = 86401L
        const val TWENTY_FIVE_HOURS_SECONDS = 90000L
        const val NINE_HUNDRED_MS = 900L
        const val FIRST_RETRY_SECONDS = 15L
        const val MINUTE_SECONDS = 60L
        const val TEN_SECONDS = 10L
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendAcceptanceIntegrationTest.kt`
Cases: AC14, AC15, AC16, AC17, AC18, AC19, AC28

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEvent
import com.dogGetDrunk.meetjyou.notification.event.NoticeBroadcastEventHandler
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEvent
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEventHandler
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreference
import com.dogGetDrunk.meetjyou.notification.preference.UserNotificationPreferenceRepository
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsAgreementAction
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.terms.UserTerms
import com.dogGetDrunk.meetjyou.terms.UserTermsRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class BroadcastResendAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var notices: NoticeRepository
    @Autowired private lateinit var termsRepo: TermsRepository
    @Autowired private lateinit var userTermsRepo: UserTermsRepository
    @Autowired private lateinit var preferences: UserNotificationPreferenceRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository
    @Autowired private lateinit var noticeEventHandler: NoticeBroadcastEventHandler
    @Autowired private lateinit var termsEventHandler: TermsReconsentEventHandler

    private fun newUser(role: Role = Role.USER, notified: Boolean = true): User {
        val tag = UUID.randomUUID().toString()
        val user = User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag, role)
        user.notified = notified
        return users.saveAndFlush(user)
    }

    private fun saveRow(
        user: User,
        type: NotificationType,
        key: String,
        status: DeliveryStatus,
        delivered: String? = null,
    ): NotificationOutbox {
        val row = NotificationOutbox(user = user, type = type, title = "t", body = "b", dataJson = "{}", dedupKey = key, status = status)
        row.deliveredTokenIds = delivered
        return outbox.saveAndFlush(row)
    }

    private fun rowsFor(prefix: String): List<NotificationOutbox> =
        outbox.findAll().filter { it.dedupKey?.startsWith(prefix) == true }.sortedBy { it.id }

    private fun post(path: String, admin: User, body: String = "{}"): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(admin.uuid, admin.role))
        return rest.postForEntity(path, HttpEntity(body, headers), String::class.java)
    }

    private fun assertConflict(response: ResponseEntity<String>) {
        response.statusCode shouldBe HttpStatus.CONFLICT
        mapper.readTree(response.body).path("errorCode").asText() shouldBe ERROR_ALREADY_SENT
    }

    private fun publishPair(): Terms {
        termsRepo.saveAndFlush(
            Terms(TermsType.TERMS_OF_SERVICE, UUID.randomUUID().toString().take(VERSION_LEN), "old", true, "k1", "h1", TermsStatus.INACTIVE, Instant.now().minusSeconds(TWO_HOURS)),
        )
        return termsRepo.saveAndFlush(
            Terms(TermsType.TERMS_OF_SERVICE, UUID.randomUUID().toString().take(VERSION_LEN), "new", true, "k2", "h2", TermsStatus.ACTIVE, Instant.now().minusSeconds(ONE_HOUR)),
        )
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM user_terms")
            jdbc.update("DELETE FROM user_notification_preference")
            jdbc.update("DELETE FROM notice")
            jdbc.update("DELETE FROM terms")
            jdbc.update("UPDATE user SET notified = false")
        }

        given("AC14 and AC28 notice broadcast resend with partial permanent failures") {
            `when`("admin resends with critical=false and critical=true") {
                then("queues only eligible undelivered DEAD recipients, resets created_at, keeps old rows and same dedupKey") {
                    val admin = newUser(Role.ADMIN, notified = false)
                    val notice = notices.saveAndFlush(Notice("title", "body"))
                    val prefix = "notice:${notice.uuid}:"
                    val sent = newUser()
                    val deadEligible = newUser()
                    val deadPartial = newUser()
                    val deadPrefOff = newUser()
                    val deadGlobalOff = newUser(notified = false)
                    val deadWithdrawn = newUser().also { it.withdraw(Instant.now()); users.saveAndFlush(it) }
                    val pending = newUser()
                    val sending = newUser()
                    preferences.saveAndFlush(UserNotificationPreference(deadPrefOff, NotificationType.NOTICE, false))

                    saveRow(sent, NotificationType.NOTICE, "$prefix${sent.uuid}", DeliveryStatus.SENT)
                    val expiredRow = saveRow(deadEligible, NotificationType.NOTICE, "$prefix${deadEligible.uuid}", DeliveryStatus.DEAD)
                    jdbc.update("UPDATE notification_outbox SET created_at = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(EXPIRED_AGE)), expiredRow.id)
                    saveRow(deadPartial, NotificationType.NOTICE, "$prefix${deadPartial.uuid}", DeliveryStatus.DEAD, delivered = "[1]")
                    saveRow(deadPrefOff, NotificationType.NOTICE, "$prefix${deadPrefOff.uuid}", DeliveryStatus.DEAD)
                    saveRow(deadGlobalOff, NotificationType.NOTICE, "$prefix${deadGlobalOff.uuid}", DeliveryStatus.DEAD)
                    saveRow(deadWithdrawn, NotificationType.NOTICE, "$prefix${deadWithdrawn.uuid}", DeliveryStatus.DEAD)
                    saveRow(pending, NotificationType.NOTICE, "$prefix${pending.uuid}", DeliveryStatus.PENDING)
                    saveRow(sending, NotificationType.NOTICE, "$prefix${sending.uuid}", DeliveryStatus.SENDING)
                    val before = rowsFor(prefix).size
                    val resendStart = Instant.now().minusSeconds(CLOCK_LEEWAY)

                    val nonCritical = post("/api/v1/notices/${notice.uuid}/broadcast", admin, """{"critical":false}""")
                    nonCritical.statusCode shouldBe HttpStatus.OK
                    mapper.readTree(nonCritical.body).path("recipientCount").asInt() shouldBe 1
                    val afterFirst = rowsFor(prefix)
                    afterFirst.size shouldBe before + 1
                    val newRow = afterFirst.last()
                    newRow.dedupKey shouldBe "$prefix${deadEligible.uuid}"
                    newRow.status shouldBe DeliveryStatus.PENDING
                    newRow.attempts shouldBe 0
                    newRow.createdAt shouldBeGreaterThanOrEqualTo resendStart

                    val critical = post("/api/v1/notices/${notice.uuid}/broadcast", admin, """{"critical":true}""")
                    critical.statusCode shouldBe HttpStatus.OK
                    mapper.readTree(critical.body).path("recipientCount").asInt() shouldBe 1
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${deadPrefOff.uuid}"
                }
            }
        }

        given("AC14 and AC28 terms reconsent resend with partial permanent failures") {
            `when`("admin resends terms reconsent") {
                then("queues only currently eligible undelivered DEAD recipients and preserves old rows") {
                    val admin = newUser(Role.ADMIN, notified = false)
                    val current = publishPair()
                    val prefix = "terms_reconsent:${current.uuid}:"
                    val eligible = newUser()
                    val partial = newUser()
                    val consentOff = newUser()
                    val prefOff = newUser()
                    listOf(eligible, partial, prefOff).forEach { userTermsRepo.saveAndFlush(UserTerms(current, it, TermsAgreementAction.AGREED)) }
                    userTermsRepo.saveAndFlush(UserTerms(current, consentOff, TermsAgreementAction.WITHDRAWN))
                    preferences.saveAndFlush(UserNotificationPreference(prefOff, NotificationType.TERMS_RECONSENT, false))
                    saveRow(eligible, NotificationType.TERMS_RECONSENT, "$prefix${eligible.uuid}", DeliveryStatus.DEAD)
                    saveRow(partial, NotificationType.TERMS_RECONSENT, "$prefix${partial.uuid}", DeliveryStatus.DEAD, delivered = "[1]")
                    saveRow(consentOff, NotificationType.TERMS_RECONSENT, "$prefix${consentOff.uuid}", DeliveryStatus.DEAD)
                    saveRow(prefOff, NotificationType.TERMS_RECONSENT, "$prefix${prefOff.uuid}", DeliveryStatus.DEAD)

                    val response = post("/api/v1/terms/${current.uuid}/reconsent-broadcast", admin)
                    response.statusCode shouldBe HttpStatus.OK
                    mapper.readTree(response.body).path("recipientCount").asInt() shouldBe 1
                    val rows = rowsFor(prefix)
                    rows.size shouldBe FIVE_ROWS
                    rows.last().dedupKey shouldBe "$prefix${eligible.uuid}"
                }
            }
        }

        given("AC15 resend with no eligible recipients") {
            `when`("only SENT, PENDING, SENDING, partial DEAD, or ineligible DEAD rows exist") {
                then("returns 409 BROADCAST_ALREADY_SENT without changing the outbox") {
                    val admin = newUser(Role.ADMIN, notified = false)
                    val notice = notices.saveAndFlush(Notice("t", "b"))
                    val prefix = "notice:${notice.uuid}:"
                    val u1 = newUser()
                    val u2 = newUser()
                    val u3 = newUser()
                    val u4 = newUser(notified = false)
                    saveRow(u1, NotificationType.NOTICE, "$prefix${u1.uuid}", DeliveryStatus.SENT)
                    saveRow(u2, NotificationType.NOTICE, "$prefix${u2.uuid}", DeliveryStatus.PENDING)
                    saveRow(u3, NotificationType.NOTICE, "$prefix${u3.uuid}", DeliveryStatus.DEAD, delivered = "[1]")
                    saveRow(u4, NotificationType.NOTICE, "$prefix${u4.uuid}", DeliveryStatus.DEAD)
                    val before = rowsFor(prefix).map { it.id }

                    assertConflict(post("/api/v1/notices/${notice.uuid}/broadcast", admin))
                    rowsFor(prefix).map { it.id } shouldBe before
                }
            }
        }

        given("AC16 repeated resend after a first resend") {
            `when`("first resend succeeded for one user and failed DEAD again for another") {
                then("second resend queues only the user whose resend ended DEAD, then rejects once queued") {
                    val admin = newUser(Role.ADMIN, notified = false)
                    val notice = notices.saveAndFlush(Notice("t", "b"))
                    val prefix = "notice:${notice.uuid}:"
                    val userA = newUser()
                    val userB = newUser()
                    saveRow(userA, NotificationType.NOTICE, "$prefix${userA.uuid}", DeliveryStatus.DEAD)
                    saveRow(userB, NotificationType.NOTICE, "$prefix${userB.uuid}", DeliveryStatus.DEAD)

                    post("/api/v1/notices/${notice.uuid}/broadcast", admin).statusCode shouldBe HttpStatus.OK
                    val resent = rowsFor(prefix).drop(2)
                    val resentA = resent.first { it.dedupKey == "$prefix${userA.uuid}" }
                    val resentB = resent.first { it.dedupKey == "$prefix${userB.uuid}" }
                    resentA.status = DeliveryStatus.SENT
                    resentB.status = DeliveryStatus.DEAD
                    outbox.saveAllAndFlush(listOf(resentA, resentB))

                    val second = post("/api/v1/notices/${notice.uuid}/broadcast", admin)
                    second.statusCode shouldBe HttpStatus.OK
                    mapper.readTree(second.body).path("recipientCount").asInt() shouldBe 1
                    rowsFor(prefix).last().dedupKey shouldBe "$prefix${userB.uuid}"

                    assertConflict(post("/api/v1/notices/${notice.uuid}/broadcast", admin))
                }
            }
        }

        given("AC17 user who joined after the initial broadcast") {
            `when`("only SENT rows exist for earlier users and a new user exists") {
                then("does not queue the new user and returns 409") {
                    val admin = newUser(Role.ADMIN, notified = false)
                    val notice = notices.saveAndFlush(Notice("t", "b"))
                    val prefix = "notice:${notice.uuid}:"
                    val oldUser = newUser()
                    newUser()
                    saveRow(oldUser, NotificationType.NOTICE, "$prefix${oldUser.uuid}", DeliveryStatus.SENT)

                    assertConflict(post("/api/v1/notices/${notice.uuid}/broadcast", admin))
                    rowsFor(prefix).size shouldBe 1
                }
            }
        }

        given("AC18 broadcast with no existing outbox rows") {
            `when`("admin resends a notice with zero rows") {
                then("queues every current eligible recipient") {
                    val admin = newUser(Role.ADMIN, notified = false)
                    val notice = notices.saveAndFlush(Notice("t", "b"))
                    val u1 = newUser()
                    val u2 = newUser()

                    val response = post("/api/v1/notices/${notice.uuid}/broadcast", admin)
                    response.statusCode shouldBe HttpStatus.OK
                    mapper.readTree(response.body).path("recipientCount").asInt() shouldBe 2
                    rowsFor("notice:${notice.uuid}:").map { it.dedupKey } shouldContainExactlyInAnyOrder
                        listOf("notice:${notice.uuid}:${u1.uuid}", "notice:${notice.uuid}:${u2.uuid}")
                }
            }
        }

        given("AC19 automatic broadcast events when DEAD rows exist") {
            `when`("NoticeBroadcastEvent and TermsReconsentEvent arrive again") {
                then("skips without inserting any new outbox row") {
                    val notice = notices.saveAndFlush(Notice("t", "b"))
                    val current = publishPair()
                    val user = newUser()
                    userTermsRepo.saveAndFlush(UserTerms(current, user))
                    val noticePrefix = "notice:${notice.uuid}:"
                    val termsPrefix = "terms_reconsent:${current.uuid}:"
                    saveRow(user, NotificationType.NOTICE, "$noticePrefix${user.uuid}", DeliveryStatus.DEAD)
                    saveRow(user, NotificationType.TERMS_RECONSENT, "$termsPrefix${user.uuid}", DeliveryStatus.DEAD)

                    noticeEventHandler.on(NoticeBroadcastEvent(notice.uuid, notice.title, notice.body, false))
                    termsEventHandler.on(TermsReconsentEvent(current.uuid, current.type, current.displayText))

                    rowsFor(noticePrefix).size shouldBe 1
                    rowsFor(termsPrefix).size shouldBe 1
                }
            }
        }
    }

    private companion object {
        const val ERROR_ALREADY_SENT = "BROADCAST_ALREADY_SENT"
        const val NICK_LEN = 10
        const val VERSION_LEN = 20
        const val ONE_HOUR = 3600L
        const val TWO_HOURS = 7200L
        const val EXPIRED_AGE = 90000L
        const val CLOCK_LEEWAY = 5L
        const val FIVE_ROWS = 5
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/PushTokenAcceptanceIntegrationTest.kt`
Cases: AC21, AC22, AC23, AC24, AC26

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class PushTokenAcceptanceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var appVersions: AppVersionRepository
    @Autowired private lateinit var pushTokens: PushTokenRepository

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString()
        return users.saveAndFlush(User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag))
    }

    private fun androidVersion(): AppVersion =
        appVersions.findByVersionAndPlatform(APP_VERSION, Platform.ANDROID)
            ?: appVersions.saveAndFlush(AppVersion(Platform.ANDROID, APP_VERSION, false))

    private fun seedToken(user: User, token: String, createdAt: Instant, lastUpdatedAt: Instant?, active: Boolean = true): PushToken {
        val saved = pushTokens.saveAndFlush(
            PushToken(token = token, platform = PushToken.PushPlatform.ANDROID, deviceModel = "seed", active = active, user = user, appVersion = androidVersion()),
        )
        jdbc.update(
            "UPDATE push_token SET created_at = ?, last_updated_at = ? WHERE id = ?",
            Timestamp.from(createdAt),
            lastUpdatedAt?.let(Timestamp::from),
            saved.id,
        )
        return saved
    }

    private fun register(user: User, token: String, deviceModel: String = DEFAULT_DEVICE) {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val body = mapOf(
            "token" to token,
            "platform" to "ANDROID",
            "appVersion" to APP_VERSION,
            "deviceModel" to deviceModel,
        )
        val response = rest.postForEntity("/api/v1/push-tokens", HttpEntity(body, headers), String::class.java)
        response.statusCode shouldBe HttpStatus.OK
    }

    private fun activeTokensOf(user: User): List<String> =
        pushTokens.findAllByUserIdInAndActiveTrue(listOf(user.id)).map { it.token }

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM push_token")
            androidVersion()
        }

        given("AC21 registering within the active token cap") {
            `when`("a user with 9 active tokens registers a 10th token") {
                then("keeps all 10 tokens active") {
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    val initial = (1..NINE).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }

                    register(user, "t-10")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial + "t-10")
                }
            }
        }

        given("AC22 active token cap overflow") {
            `when`("a user with 10 active tokens registers an 11th new token") {
                then("deactivates the oldest token and keeps 10 active including the new one") {
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    val initial = (1..TEN).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }

                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "t-11")
                }
            }
            `when`("a user with 12 active tokens registers a 13th new token") {
                then("deactivates the 3 oldest tokens and leaves 10 active") {
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    val initial = (1..TWELVE).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }

                    register(user, "t-13")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(THREE) + "t-13")
                }
            }
            `when`("a user with 10 active tokens re-registers an inactive token") {
                then("reactivates it and deactivates the oldest active token") {
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    val initial = (1..TEN).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }
                    seedToken(user, "t-old-off", base.minusSeconds(TEN_LONG), base.minusSeconds(TEN_LONG), active = false)

                    register(user, "t-old-off")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "t-old-off")
                }
            }
            `when`("a user with 10 active tokens registers a token previously owned by another user") {
                then("reassigns the token active and deactivates the caller's oldest active token") {
                    val other = newUser()
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    seedToken(other, "shared", base.minusSeconds(TEN_LONG), base.minusSeconds(TEN_LONG))
                    val initial = (1..TEN).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }

                    register(user, "shared")

                    pushTokens.findByToken("shared")?.user?.id shouldBe user.id
                    activeTokensOf(user) shouldContainExactlyInAnyOrder (initial.drop(1) + "shared")
                }
            }
        }

        given("AC23 re-registering updates recency and NULL last_updated_at falls back to created_at") {
            `when`("the oldest active token is re-registered before adding a new token") {
                then("keeps the re-registered token and deactivates the second-oldest") {
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    val initial = (1..TEN).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }

                    register(user, "t-1")
                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (listOf("t-1") + initial.drop(2) + "t-11")
                }
            }
            `when`("a legacy token has NULL last_updated_at and the oldest created_at") {
                then("treats its created_at as lastRegisteredAt and deactivates it first") {
                    val user = newUser()
                    val base = Instant.now().minusSeconds(HOUR_SECONDS)
                    seedToken(user, "legacy-oldest", base, null)
                    val newer = (2..TEN).map { i -> seedToken(user, "t-$i", base.plusSeconds(i.toLong()), base.plusSeconds(i.toLong())).token }

                    register(user, "t-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (newer + "t-11")
                }
            }
        }

        given("AC24 multiple tokens registered in the same second") {
            `when`("10 active tokens share the exact same created_at and last_updated_at") {
                then("deactivates the smallest id first and keeps the newly registered token") {
                    val user = newUser()
                    val sameSecond = Instant.now().minusSeconds(HOUR_SECONDS)
                    val seeded = (1..TEN).map { i -> seedToken(user, "same-$i", sameSecond, sameSecond) }.sortedBy { it.id }

                    register(user, "same-11")

                    activeTokensOf(user) shouldContainExactlyInAnyOrder (seeded.drop(1).map { it.token } + "same-11")
                }
            }
        }

        given("AC26 deviceModel length and UTF-16 surrogate pair boundary") {
            `when`("deviceModel is 64 ASCII, 65 ASCII, 62 ASCII + emoji, or 63 ASCII + emoji") {
                then("stores 64 unchanged, cuts 65 to 64, keeps emoji at 64, and cuts boundary emoji to 63 without lone surrogates") {
                    val user = newUser()
                    val ascii64 = "a".repeat(MAX_DEVICE_LEN)
                    val ascii65 = "b".repeat(OVER_DEVICE_LEN)
                    val emojiFits = "c".repeat(FIT_EMOJI_PREFIX) + EMOJI
                    val emojiStraddles = "d".repeat(STRADDLE_EMOJI_PREFIX) + EMOJI
                    val korean65 = "가".repeat(OVER_DEVICE_LEN)

                    register(user, "d-64", ascii64)
                    register(user, "d-65", ascii65)
                    register(user, "d-emoji-fit", emojiFits)
                    register(user, "d-emoji-cut", emojiStraddles)
                    register(user, "d-ko-65", korean65)
                    register(user, "d-64", ascii65)

                    pushTokens.findByToken("d-65")?.deviceModel shouldBe "b".repeat(MAX_DEVICE_LEN)
                    pushTokens.findByToken("d-emoji-fit")?.deviceModel shouldBe emojiFits
                    val cut = pushTokens.findByToken("d-emoji-cut")?.deviceModel
                    cut shouldBe "d".repeat(STRADDLE_EMOJI_PREFIX)
                    cut?.last()?.let { Character.isHighSurrogate(it) } shouldBe false
                    pushTokens.findByToken("d-ko-65")?.deviceModel shouldBe "가".repeat(MAX_DEVICE_LEN)
                    pushTokens.findByToken("d-64")?.deviceModel shouldBe "b".repeat(MAX_DEVICE_LEN)
                }
            }
        }
    }

    private companion object {
        const val APP_VERSION = "1.0.0"
        const val DEFAULT_DEVICE = "Pixel 9"
        const val EMOJI = "😀"
        const val NICK_LEN = 10
        const val HOUR_SECONDS = 3600L
        const val TEN_LONG = 10L
        const val THREE = 3
        const val NINE = 9
        const val TEN = 10
        const val TWELVE = 12
        const val MAX_DEVICE_LEN = 64
        const val OVER_DEVICE_LEN = 65
        const val FIT_EMOJI_PREFIX = 62
        const val STRADDLE_EMOJI_PREFIX = 63
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/BroadcastResendConcurrencyDockerTest.kt`
Cases: AC20

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.support.SqlPausePoint
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.terms.TermsRepository
import com.dogGetDrunk.meetjyou.terms.TermsStatus
import com.dogGetDrunk.meetjyou.terms.TermsType
import com.dogGetDrunk.meetjyou.terms.UserTerms
import com.dogGetDrunk.meetjyou.terms.UserTermsRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class BroadcastResendConcurrencyDockerTest : BehaviorSpec() {
    @Autowired private lateinit var mvc: MockMvc
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var transactionManager: PlatformTransactionManager
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var notices: NoticeRepository
    @Autowired private lateinit var termsRepo: TermsRepository
    @Autowired private lateinit var userTerms: UserTermsRepository
    @Autowired private lateinit var outbox: NotificationOutboxRepository

    private data class Response(val status: Int, val body: String)
    private data class Seed(val table: String, val prefix: String, val sourceId: Long, val uuid: UUID, val path: String)

    private val tx by lazy { TransactionTemplate(transactionManager) }

    private fun seedNoticeDead(): Seed = tx.execute {
        val tag = UUID.randomUUID().toString().take(TAG_LEN)
        val user = users.save(User("$tag@example.com", "u$tag", AuthProvider.KAKAO, tag))
        val notice = notices.save(Notice("title", "body"))
        val prefix = "notice:${notice.uuid}:"
        outbox.save(NotificationOutbox(user, NotificationType.NOTICE, "t", "b", "{}", "$prefix${user.uuid}", DeliveryStatus.DEAD))
        Seed("notice", prefix, notice.id, notice.uuid, "/api/v1/notices/${notice.uuid}/broadcast")
    } ?: error("Notice seed failed")

    private fun seedTermsDead(): Seed = tx.execute {
        val tag = UUID.randomUUID().toString().take(TAG_LEN)
        val user = users.save(User("$tag@example.com", "u$tag", AuthProvider.KAKAO, tag))
        val old = termsRepo.save(Terms(TermsType.TERMS_OF_SERVICE, "old-$tag", "old", true, "k1", "h1", TermsStatus.INACTIVE, Instant.now().minusSeconds(TWO_HOURS)))
        val current = termsRepo.save(Terms(TermsType.TERMS_OF_SERVICE, "new-$tag", "new", true, "k2", "h2", TermsStatus.ACTIVE, Instant.now().minusSeconds(ONE_HOUR)))
        userTerms.save(UserTerms(old, user))
        val prefix = "terms_reconsent:${current.uuid}:"
        outbox.save(NotificationOutbox(user, NotificationType.TERMS_RECONSENT, "t", "b", "{}", "$prefix${user.uuid}", DeliveryStatus.DEAD))
        Seed("terms", prefix, current.id, current.uuid, "/api/v1/terms/${current.uuid}/reconsent-broadcast")
    } ?: error("Terms seed failed")

    private fun call(path: String): Response {
        SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(
            "admin",
            "unused",
            listOf(SimpleGrantedAuthority("ADMIN")),
        )
        return try {
            val response = mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().response
            Response(response.status, response.contentAsString)
        } finally {
            SecurityContextHolder.clearContext()
        }
    }

    private fun awaitSourceWait(table: String, id: Long): Boolean =
        DriverManager.getConnection(mysql.jdbcUrl, "root", mysql.password).use connectionUse@{ connection ->
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
            val sql = """SELECT COUNT(*) FROM performance_schema.data_lock_waits w
                JOIN performance_schema.data_locks blocked ON blocked.ENGINE_LOCK_ID = w.REQUESTING_ENGINE_LOCK_ID
                JOIN performance_schema.data_locks held ON held.ENGINE_TRANSACTION_ID = w.BLOCKING_ENGINE_TRANSACTION_ID
                WHERE blocked.OBJECT_SCHEMA = DATABASE() AND blocked.OBJECT_NAME = ?
                  AND held.OBJECT_SCHEMA = DATABASE() AND held.OBJECT_NAME = blocked.OBJECT_NAME
                  AND held.INDEX_NAME = 'PRIMARY' AND held.LOCK_DATA = ?"""
            connection.prepareStatement(sql).use { stmt ->
                stmt.setString(1, table)
                stmt.setString(2, id.toString())
                while (System.nanoTime() < deadline) {
                    stmt.executeQuery().use { rs -> if (rs.next() && rs.getInt(1) > 0) return@connectionUse true }
                    Thread.sleep(POLL_MILLIS)
                }
                false
            }
        }

    private fun race(seed: Seed) {
        val point = SqlPausePoint.Point("insert into notification_outbox")
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<Response> {
                SqlPausePoint.arm(point)
                try {
                    call(seed.path)
                } finally {
                    SqlPausePoint.disarm()
                }
            }
            point.reached.await(TIMEOUT, TimeUnit.SECONDS) shouldBe true
            val second = executor.submit<Response> { call(seed.path) }
            awaitSourceWait(seed.table, seed.sourceId) shouldBe true
            point.release.countDown()

            val firstRes = first.get(TIMEOUT, TimeUnit.SECONDS)
            val secondRes = second.get(TIMEOUT, TimeUnit.SECONDS)
            firstRes.status shouldBe OK_STATUS
            mapper.readTree(firstRes.body).path("recipientCount").asInt() shouldBe 1
            secondRes.status shouldBe CONFLICT_STATUS
            val count = jdbc.queryForObject("SELECT COUNT(*) FROM notification_outbox WHERE dedup_key LIKE ?", Int::class.java, "${seed.prefix}%")
            count shouldBe 2
        } finally {
            point.release.countDown()
            executor.shutdownNow()
            executor.awaitTermination(TIMEOUT, TimeUnit.SECONDS) shouldBe true
        }
    }

    init {
        extensions(SpringExtension())
        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM user_terms")
            jdbc.update("DELETE FROM notice")
            jdbc.update("DELETE FROM terms")
            jdbc.update("UPDATE user SET notified = false")
        }
        given("AC20 simultaneous resend requests when a DEAD row exists") {
            `when`("two admin notice resends arrive concurrently") {
                then("inserts exactly one resend row and rejects the other with 409") {
                    race(seedNoticeDead())
                }
            }
            `when`("two admin terms reconsent resends arrive concurrently") {
                then("inserts exactly one resend row and rejects the other with 409") {
                    race(seedTermsDead())
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val TIMEOUT = 30L
        private const val WAIT_SECONDS = 10L
        private const val POLL_MILLIS = 50L
        private const val TAG_LEN = 8
        private const val ONE_HOUR = 3600L
        private const val TWO_HOURS = 7200L
        private const val OK_STATUS = 200
        private const val CONFLICT_STATUS = 409

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { 6 }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
            registry.add("spring.jpa.properties.hibernate.session_factory.statement_inspector") { SqlPausePoint::class.java.name }
        }
    }
}
```

### `src/dockerTest/java/com/dogGetDrunk/meetjyou/acceptance/PushDeliveryMySqlAcceptanceDockerTest.kt`
Cases: AC11, AC12, AC25, AC26, AC27

```kotlin
package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushToken
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.support.SharedMySql
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.version.AppVersion
import com.dogGetDrunk.meetjyou.version.AppVersionRepository
import com.dogGetDrunk.meetjyou.version.Platform
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.config.additional-location=file:./src/test/resources/",
        "spring.main.allow-bean-definition-overriding=true",
    ],
)
@ActiveProfiles("test")
@MockBean(FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class)
class PushDeliveryMySqlAcceptanceDockerTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var jdbc: JdbcTemplate
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var appVersions: AppVersionRepository
    @Autowired private lateinit var pushTokens: PushTokenRepository
    @Autowired private lateinit var outboxRepository: NotificationOutboxRepository
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    private fun newUser(): User {
        val tag = UUID.randomUUID().toString()
        return users.saveAndFlush(User(null, tag.take(NICK_LEN), AuthProvider.KAKAO, tag))
    }

    private fun ensureAndroidVersion(): AppVersion =
        appVersions.findByVersionAndPlatform(APP_VERSION, Platform.ANDROID)
            ?: appVersions.saveAndFlush(AppVersion(Platform.ANDROID, APP_VERSION, false))

    private fun register(user: User, token: String, deviceModel: String = DEFAULT_DEVICE): HttpStatus {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        val body = mapOf(
            "token" to token,
            "platform" to "ANDROID",
            "appVersion" to APP_VERSION,
            "deviceModel" to deviceModel,
        )
        return rest.postForEntity("/api/v1/push-tokens", HttpEntity(body, headers), String::class.java).statusCode as HttpStatus
    }

    init {
        extensions(SpringExtension())

        beforeEach {
            jdbc.update("DELETE FROM notification_outbox")
            jdbc.update("DELETE FROM push_token")
            ensureAndroidVersion()
        }

        given("AC25 concurrent push token registrations on MySQL") {
            `when`("15 distinct tokens are registered concurrently for the same user") {
                then("every request returns 200 and active tokens do not exceed 10") {
                    val user = newUser()
                    val gate = CountDownLatch(1)
                    val executor = Executors.newFixedThreadPool(CONCURRENT_REGISTRATIONS)
                    try {
                        val futures = (1..CONCURRENT_REGISTRATIONS).map { idx ->
                            executor.submit<HttpStatus> {
                                gate.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                                register(user, "mysql-tok-${user.id}-$idx")
                            }
                        }
                        gate.countDown()
                        val statuses = futures.map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
                        statuses.all { it == HttpStatus.OK } shouldBe true
                        val activeCount = pushTokens.findAllByUserIdInAndActiveTrue(listOf(user.id)).size
                        activeCount shouldBeLessThanOrEqual MAX_ACTIVE_TOKENS
                        activeCount shouldBe MAX_ACTIVE_TOKENS
                    } finally {
                        executor.shutdownNow()
                        executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true
                    }
                }
            }
        }

        given("AC26 deviceModel fits MySQL VARCHAR(64)") {
            `when`("64 ASCII, 65 ASCII, and boundary-emoji names are registered") {
                then("persists without truncation error or broken surrogate pair") {
                    val user = newUser()
                    register(user, "m-64", "a".repeat(MAX_DEVICE_LEN)) shouldBe HttpStatus.OK
                    register(user, "m-65", "b".repeat(OVER_DEVICE_LEN)) shouldBe HttpStatus.OK
                    register(user, "m-emoji", "c".repeat(STRADDLE_EMOJI_PREFIX) + EMOJI) shouldBe HttpStatus.OK

                    pushTokens.findByToken("m-64")?.deviceModel shouldBe "a".repeat(MAX_DEVICE_LEN)
                    pushTokens.findByToken("m-65")?.deviceModel shouldBe "b".repeat(MAX_DEVICE_LEN)
                    pushTokens.findByToken("m-emoji")?.deviceModel shouldBe "c".repeat(STRADDLE_EMOJI_PREFIX)
                }
            }
        }

        given("AC11, AC12, and AC27 MySQL created_at timestamp alignment") {
            `when`("just-saved CHAT_MESSAGE, NOTICE, and TERMS_RECONSENT rows are dispatched") {
                then("none is treated as expired and all are marked SENT") {
                    val user = newUser()
                    val token = pushTokens.saveAndFlush(
                        PushToken("t-mysql", PushToken.PushPlatform.ANDROID, "d", true, user, ensureAndroidVersion()),
                    )
                    val dueAt = Instant.now().minusSeconds(DUE_OFFSET_SECONDS)
                    val saved = outboxRepository.saveAllAndFlush(
                        listOf(
                            NotificationOutbox(user, NotificationType.CHAT_MESSAGE, "t", "b", "{}", availableAt = dueAt),
                            NotificationOutbox(user, NotificationType.NOTICE, "t", "b", "{}", availableAt = dueAt),
                            NotificationOutbox(user, NotificationType.TERMS_RECONSENT, "t", "b", "{}", availableAt = dueAt),
                        ),
                    )
                    val resolver = mockk<NotificationTargetResolver>()
                    every { resolver.resolveUserTargets(any()) } returns mapOf(user.id to listOf(PushTarget(token.id, token.token)))
                    val sender = mockk<PushNotificationSender>()
                    every { sender.send(token.token, any(), any(), any()) } returns SendResult(ok = true)
                    val dispatcher = NotificationDispatcher(
                        outboxRepository = outboxRepository,
                        targetResolver = resolver,
                        pushTokenRepository = pushTokens,
                        sender = sender,
                        objectMapper = objectMapper,
                        transactionTemplate = TransactionTemplate(transactionManager),
                        discordAlertService = mockk<DiscordAlertService>(relaxed = true),
                        properties = PushDeliveryProperties(),
                        clock = Clock.systemUTC(),
                    )

                    dispatcher.dispatchBatch(DISPATCH_LIMIT)

                    val reloaded = outboxRepository.findAllById(saved.map { it.id })
                    reloaded.all { it.status == DeliveryStatus.SENT } shouldBe true
                }
            }
        }
    }

    companion object {
        private val mysql = SharedMySql.newMigratedDatabase()
        private const val APP_VERSION = "1.0.0"
        private const val DEFAULT_DEVICE = "Pixel 9"
        private const val EMOJI = "😀"
        private const val NICK_LEN = 10
        private const val CONCURRENT_REGISTRATIONS = 15
        private const val MAX_ACTIVE_TOKENS = 10
        private const val MAX_DEVICE_LEN = 64
        private const val OVER_DEVICE_LEN = 65
        private const val STRADDLE_EMOJI_PREFIX = 63
        private const val DUE_OFFSET_SECONDS = 60L
        private const val DISPATCH_LIMIT = 10
        private const val TIMEOUT_SECONDS = 30L
        private const val POOL_SIZE = 20

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.driver-class-name") { "com.mysql.cj.jdbc.Driver" }
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.hikari.maximum-pool-size") { POOL_SIZE }
            registry.add("spring.jpa.database-platform") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "none" }
            registry.add("spring.flyway.enabled") { true }
        }
    }
}
```

## Questions

- Q1: In REQ-001, when a claimed batch during an outage contains sendable rows that all finish with no outage outcome (only `IGNORED` or server-side errors outside `send`) and neither `RESPONDED` nor `UNAVAILABLE`, should `lastProbeAt` advance by `outageProbeIntervalSeconds` or stay unchanged? The spec states only that a batch with no sendable row does not count as a probe.
- Q2: Should `PushDeliveryProperties` reject non-positive configuration values (such as `0` or negative counts/durations) at application startup? Neither `intent.md` nor `spec.md` specifies validation rules.
- Q3: `spec.md` states `PushTokenService.register` locks the user row via `UserRepository.findByUuidForUpdate`, while its interface note only mentions adding `PushDeliveryProperties` and `Clock` to `PushTokenService` (leaving `UserRepository` wiring unspecified). Please confirm the intended constructor contract for `PushTokenService` if unit tests are later expected to construct it directly.

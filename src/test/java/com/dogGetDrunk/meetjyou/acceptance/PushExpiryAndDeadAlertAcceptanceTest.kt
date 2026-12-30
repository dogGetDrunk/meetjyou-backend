package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.dispatcher.NotificationDispatcher
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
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
    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }
    }

    private lateinit var outboxRepository: NotificationOutboxRepository
    private lateinit var targetResolver: NotificationTargetResolver
    private lateinit var sender: PushNotificationSender
    private lateinit var discordAlertService: DiscordAlertService
    private lateinit var clock: MutableClock
    private lateinit var sut: NotificationDispatcher

    // The outage state lives in the dispatcher instance, so every test gets its own dispatcher,
    // clock and mocks, whatever the isolation mode of the spec does.
    private fun resetDispatcher() {
        outboxRepository = mockk(relaxed = true)
        targetResolver = mockk()
        sender = mockk()
        discordAlertService = mockk(relaxed = true)
        clock = MutableClock(BASE_NOW)
        sut = NotificationDispatcher(
            outboxRepository = outboxRepository,
            targetResolver = targetResolver,
            pushTokenRepository = mockk(relaxed = true),
            sender = sender,
            objectMapper = ObjectMapper(),
            transactionTemplate = TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
            discordAlertService = discordAlertService,
            properties = PushDeliveryProperties(),
            clock = clock,
        )
    }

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
        ageSeconds: Long = 0L,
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
        setField(item, "createdAt", clock.instant().minusSeconds(ageSeconds))
        return item
    }

    private fun tokenFor(id: Long) = PushTarget(id, "tok-$id")

    private fun stubClaim(
        items: List<NotificationOutbox>,
        tokensFor: (NotificationOutbox) -> List<PushTarget> = { listOf(tokenFor(it.id)) },
    ) {
        every { outboxRepository.lockNextClaimable(any()) } returns items
        every { targetResolver.resolveUserTargets(any()) } returns
            items.associate { it.user.id to tokensFor(it) }
    }

    private fun stubSend(row: NotificationOutbox, result: SendResult) {
        every { sender.send(tokenFor(row.id).token, any(), any(), any()) } returns result
    }

    private fun startOutage() {
        val trigger = outbox(id = 1L, type = NotificationType.NOTICE)
        stubClaim(listOf(trigger))
        stubSend(trigger, SendResult(ok = false, error = ERR_UNAVAILABLE, outageSignal = OutageSignal.UNAVAILABLE))
        listOf(0L, FIRST_RETRY_SECONDS, MINUTE_SECONDS).forEach { wait ->
            clock.advanceSeconds(wait)
            sut.dispatchBatch(1)
        }
    }

    private fun verifySends(row: NotificationOutbox, times: Int) {
        verify(exactly = times) { sender.send(tokenFor(row.id).token, any(), any(), any()) }
    }

    private fun verifyNothingSent() {
        verify(exactly = 0) { sender.send(any(), any(), any(), any()) }
    }

    private fun verifySentNow(row: NotificationOutbox) {
        verifySends(row, times = 1)
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, DeliveryStatus.SENT, 1, any(), any())
        }
    }

    private fun verifyClosed(row: NotificationOutbox, status: DeliveryStatus, delivered: String? = null) {
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, status, any(), any(), delivered)
        }
    }

    private fun verifyNoAlert() {
        verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
    }

    private fun verifyDeadAlert(count: Int) {
        verify(exactly = 1) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(DEAD_ALERT_PREFIX) },
                any(),
                match { it.contains("count=$count") },
                any(),
            )
        }
    }

    private fun verifyNoDeadAlert() {
        verify(exactly = 0) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(DEAD_ALERT_PREFIX) },
                any(),
                any(),
                any(),
            )
        }
    }

    init {
        beforeEach { resetDispatcher() }

        given("AC11 CHAT_MESSAGE validity period") {
            `when`("age is 3600 seconds or 3600.9 seconds") {
                then("sends normally and marks SENT") {
                    val exact = outbox(10L, NotificationType.CHAT_MESSAGE, CHAT_TTL_SECONDS)
                    val fractional = outbox(11L, NotificationType.CHAT_MESSAGE)
                    val fractionalCreatedAt =
                        clock.instant().minusSeconds(CHAT_TTL_SECONDS).minusMillis(NINE_HUNDRED_MS)
                    setField(fractional, "createdAt", fractionalCreatedAt)
                    stubClaim(listOf(exact, fractional))
                    every { sender.send(any(), any(), any(), any()) } returns SendResult(ok = true)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifySentNow(exact)
                    verifySentNow(fractional)
                }
            }
            `when`("age is 3601 seconds") {
                then("does not send, closes FAILED, and emits no dead alert") {
                    val expired = outbox(10L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    stubClaim(listOf(expired))

                    sut.dispatchBatch(1)

                    verifyNothingSent()
                    verifyClosed(expired, DeliveryStatus.FAILED)
                    verifyNoAlert()
                }
            }
            `when`("an expired CHAT_MESSAGE is reclaimed at attempt limit or has no active token") {
                then("still closes FAILED instead of DEAD or SENT without alerting") {
                    val limitHit =
                        outbox(10L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS, ATTEMPT_LIMIT)
                    val tokenless = outbox(11L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    stubClaim(listOf(limitHit, tokenless)) { item ->
                        if (item.id == limitHit.id) listOf(tokenFor(item.id)) else emptyList()
                    }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNothingSent()
                    verifyClosed(limitHit, DeliveryStatus.FAILED)
                    verifyClosed(tokenless, DeliveryStatus.FAILED)
                    verifyNoAlert()
                }
            }
            `when`("an expired CHAT_MESSAGE is claimed during an outage probe") {
                then("closes FAILED without sending or alerting") {
                    startOutage()
                    clock.advanceSeconds(MINUTE_SECONDS)
                    val expired = outbox(20L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    stubClaim(listOf(expired))

                    sut.dispatchBatch(1)

                    verifySends(expired, times = 0)
                    verifyClosed(expired, DeliveryStatus.FAILED)
                    verifyNoDeadAlert()
                }
            }
        }

        given("AC12 non-chat, non-terms validity period") {
            `when`("age is 86400 seconds") {
                then("sends normally and marks SENT") {
                    val notice = outbox(10L, NotificationType.NOTICE, DEFAULT_TTL_SECONDS)
                    stubClaim(listOf(notice))
                    stubSend(notice, SendResult(ok = true))

                    sut.dispatchBatch(1)

                    verifySentNow(notice)
                }
            }
            `when`("age is 86401 seconds with active tokens and nothing delivered") {
                then("closes DEAD without sending and counts every type in one dead alert") {
                    val types = listOf(
                        NotificationType.NOTICE,
                        NotificationType.PARTY_MEMBER_JOINED,
                        NotificationType.PARTY_HOST_DELEGATED,
                        NotificationType.PARTY_DELETED,
                    )
                    val rows = types.mapIndexed { idx, type ->
                        outbox(idx + 1L, type, DEFAULT_EXPIRED_SECONDS)
                    }
                    stubClaim(rows)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNothingSent()
                    rows.forEach { verifyClosed(it, DeliveryStatus.DEAD) }
                    verifyDeadAlert(count = rows.size)
                }
            }
            `when`("age is 86401 seconds with nothing delivered and no active token") {
                then("closes SENT instead of DEAD and emits no dead alert") {
                    val tokenless = outbox(10L, NotificationType.NOTICE, DEFAULT_EXPIRED_SECONDS)
                    stubClaim(listOf(tokenless)) { emptyList() }

                    sut.dispatchBatch(1)

                    verifyNothingSent()
                    verifyClosed(tokenless, DeliveryStatus.SENT)
                    verifyNoAlert()
                }
            }
        }

        given("AC27 TERMS_RECONSENT has no expiry") {
            `when`("outage recovers after 25 hours") {
                then("sends the TERMS_RECONSENT notification and marks SENT") {
                    startOutage()
                    val termsRow = outbox(20L, NotificationType.TERMS_RECONSENT, TWENTY_FIVE_HOURS_SECONDS)
                    stubClaim(listOf(termsRow))
                    stubSend(termsRow, SendResult(ok = true))

                    clock.advanceSeconds(MINUTE_SECONDS)
                    sut.dispatchBatch(1)

                    verifySentNow(termsRow)
                }
            }
        }

        given("AC28 partially delivered rows past validity period") {
            `when`("a CHAT_MESSAGE and a NOTICE at the attempt limit are expired after one delivery") {
                then("closes SENT without sending remaining tokens and emits no dead alert") {
                    val chat = outbox(
                        id = 10L,
                        type = NotificationType.CHAT_MESSAGE,
                        ageSeconds = CHAT_EXPIRED_SECONDS,
                        deliveredTokenIds = DELIVERED,
                    )
                    val notice = outbox(
                        id = 11L,
                        type = NotificationType.NOTICE,
                        ageSeconds = DEFAULT_EXPIRED_SECONDS,
                        attempts = ATTEMPT_LIMIT,
                        deliveredTokenIds = DELIVERED,
                    )
                    stubClaim(listOf(chat, notice)) {
                        listOf(PushTarget(1L, "sent"), PushTarget(2L, "unsent"))
                    }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNothingSent()
                    verifyClosed(chat, DeliveryStatus.SENT, DELIVERED)
                    verifyClosed(notice, DeliveryStatus.SENT, DELIVERED)
                    verifyNoAlert()
                }
            }
        }

        given("AC5 and AC13 platform credential error on the last attempt") {
            `when`("an IGNORED failure uses up the 5th attempt") {
                then("closes DEAD and sends the permanent-failure alert") {
                    val row = outbox(1L, NotificationType.NOTICE, attempts = LAST_CLAIM_ATTEMPTS)
                    stubClaim(listOf(row))
                    stubSend(row, SendResult(ok = false, outageSignal = OutageSignal.IGNORED))

                    sut.dispatchBatch(1)

                    verifyClosed(row, DeliveryStatus.DEAD)
                    verifyDeadAlert(count = 1)
                }
            }
        }

        given("AC13 permanent-failure operational alert per batch") {
            `when`("a batch produces 4 new DEAD rows alongside excluded outcomes") {
                then("sends exactly one alert with count=4") {
                    val exhausted = outbox(1L, NotificationType.NOTICE, attempts = LAST_CLAIM_ATTEMPTS)
                    val permanent = outbox(2L, NotificationType.NOTICE)
                    val reclaimed = outbox(3L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)
                    val expiredNotice = outbox(4L, NotificationType.NOTICE, DEFAULT_EXPIRED_SECONDS)
                    val expiredChat = outbox(5L, NotificationType.CHAT_MESSAGE, CHAT_EXPIRED_SECONDS)
                    val expiredPartial = outbox(
                        id = 6L,
                        type = NotificationType.NOTICE,
                        ageSeconds = DEFAULT_EXPIRED_SECONDS,
                        deliveredTokenIds = DELIVERED,
                    )
                    val failedWrite = outbox(7L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)
                    val newlyDead = listOf(exhausted, permanent, reclaimed, expiredNotice)
                    stubClaim(newlyDead + listOf(expiredChat, expiredPartial, failedWrite))
                    stubSend(exhausted, SendResult(ok = false, outageSignal = OutageSignal.UNAVAILABLE))
                    stubSend(permanent, SendResult(ok = false, permanent = true, tokenInvalid = true))
                    every {
                        outboxRepository.updateResult(failedWrite.id, DeliveryStatus.DEAD, any(), any(), any())
                    } throws RuntimeException(WRITE_FAILED)

                    sut.dispatchBatch(BATCH_LIMIT)

                    newlyDead.forEach { verifyClosed(it, DeliveryStatus.DEAD) }
                    verifyDeadAlert(count = newlyDead.size)
                }
            }
            `when`("two batches within one minute each create new DEAD rows") {
                then("emits two alerts with distinct sources so Discord dedup cannot drop the second") {
                    val sources = mutableListOf<String>()
                    every {
                        discordAlertService.sendOperationalAlert(capture(sources), any(), any(), any())
                    } returns Unit
                    stubClaim(listOf(outbox(1L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)))
                    sut.dispatchBatch(1)

                    clock.advanceSeconds(TEN_SECONDS)
                    stubClaim(listOf(outbox(2L, NotificationType.NOTICE, attempts = ATTEMPT_LIMIT)))
                    sut.dispatchBatch(1)

                    sources.shouldHaveSize(2)
                    sources.all { it.startsWith(DEAD_ALERT_PREFIX) } shouldBe true
                    sources.toSet().shouldHaveSize(2)
                }
            }
            `when`("no row newly ends DEAD even though old DEAD rows remain") {
                then("sends no alert") {
                    val healthy = outbox(1L, NotificationType.NOTICE)
                    every { outboxRepository.countByStatus(DeliveryStatus.DEAD) } returns OLD_DEAD_COUNT
                    stubClaim(listOf(healthy))
                    stubSend(healthy, SendResult(ok = true))

                    sut.dispatchBatch(1)

                    verifySentNow(healthy)
                    verifyNoAlert()
                }
            }
        }
    }

    private companion object {
        val BASE_NOW: Instant = Instant.parse("2026-06-01T00:00:00Z")
        val CLAIM_AVAILABLE_AT: Instant = Instant.parse("2026-05-31T23:59:00Z")
        const val VALID_JSON = "{}"
        const val DELIVERED = "[1]"
        const val DEAD_ALERT_PREFIX = "PushDispatch:dead:"
        const val ERR_UNAVAILABLE = "UNAVAILABLE"
        const val WRITE_FAILED = "write failed"
        const val BATCH_LIMIT = 20

        // Attempts read by the claim: 4 is sent as the fifth and last attempt, 5 is closed unsent.
        const val LAST_CLAIM_ATTEMPTS = 4
        const val ATTEMPT_LIMIT = 5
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

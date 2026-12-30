package com.dogGetDrunk.meetjyou.notification.dispatcher

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class NotificationDispatcherOutageTest : BehaviorSpec() {
    private val outboxRepository = mockk<NotificationOutboxRepository>(relaxed = true)
    private val targetResolver = mockk<NotificationTargetResolver>()
    private val sender = mockk<PushNotificationSender>()
    private val alerts = mockk<DiscordAlertService>(relaxed = true)
    // Rebuilt for every test: kotest can run several leaves on one spec instance, and the dispatcher keeps
    // the outage it saw.
    private lateinit var clock: MovableClock
    private lateinit var sut: NotificationDispatcher

    private val user = UserFixtures.user()

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    // Each row gets an id and its own token, so that sends and records can be told apart.
    private fun row(id: Long, attempts: Int = 0, type: NotificationType = NotificationType.CHAT_MESSAGE) =
        NotificationOutbox(user = user, type = type, dataJson = "{}", attempts = attempts, title = "$id")
            .also { setField(it, "id", id) }

    private fun setField(target: Any, name: String, value: Any) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    private fun claim(vararg items: NotificationOutbox) {
        every { outboxRepository.lockNextClaimable(any()) } returns items.toList()
        every { targetResolver.resolveUserTargets(any()) } returns mapOf(user.id to listOf(TARGET))
    }

    private fun answer(item: NotificationOutbox, result: SendResult) {
        every { sender.send(any(), item.title ?: "", any(), any()) } returns result
    }

    private fun verifyRecorded(item: NotificationOutbox, status: DeliveryStatus, attempts: Int) {
        verify { outboxRepository.updateResult(item.id, status, attempts, any(), any()) }
    }

    private fun verifySends(count: Int) {
        verify(exactly = count) { sender.send(any(), any(), any(), any()) }
    }

    private fun buildDispatcher() = NotificationDispatcher(
        outboxRepository, targetResolver, mockk<PushTokenRepository>(relaxed = true), sender, ObjectMapper(),
        TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)), alerts,
        PushDeliveryProperties(outageBatchFailures = BATCH_FAILURES), clock,
    )

    private fun failResultWrite(item: NotificationOutbox) {
        every { outboxRepository.updateResult(item.id, any(), any(), any(), any()) } throws IllegalStateException("db")
    }

    private fun startOutage(vararg items: NotificationOutbox) {
        claim(*items)
        items.forEach { answer(it, DOWN) }
        sut.dispatchBatch(items.size)
    }

    init {
        beforeEach {
            clearAllMocks()
            clock = MovableClock(Instant.now())
            sut = buildDispatcher()
        }

        given("an unreachable push service") {
            val first = row(1, attempts = 4)
            val second = row(2)
            val third = row(3)

            `when`("the batch rule is met") {
                then("the failed rows get their attempts back, the rest stays unsent and one alert goes out") {
                    startOutage(first, second, third)

                    verifySends(BATCH_FAILURES)
                    verifyRecorded(first, DeliveryStatus.PENDING, 4)
                    verifyRecorded(second, DeliveryStatus.PENDING, 0)
                    verifyRecorded(third, DeliveryStatus.PENDING, 0)
                    verify(exactly = 1) { alerts.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }

            `when`("a probe is due") {
                then("nothing is claimed before it, and it tries one other row") {
                    startOutage(first, second, third)
                    sut.dispatchBatch(3)
                    verify(exactly = 1) { outboxRepository.lockNextClaimable(any()) }

                    clock.advance(Duration.ofSeconds(PROBE_SECONDS))
                    sut.dispatchBatch(3)

                    verifySends(BATCH_FAILURES + 1)
                    verify(exactly = 1) { sender.send(any(), third.title ?: "", any(), any()) }
                }
            }

            `when`("the probe is answered") {
                then("the outage ends and the rest of the batch is sent") {
                    startOutage(first, second, third)
                    listOf(first, second, third).forEach { answer(it, SendResult(ok = true)) }

                    clock.advance(Duration.ofSeconds(PROBE_SECONDS))
                    sut.dispatchBatch(3)

                    verifySends(BATCH_FAILURES + 3)
                    verifyRecorded(first, DeliveryStatus.SENT, 5)
                }
            }

            `when`("a single row keeps failing for a minute") {
                then("the failure that starts the outage does not count") {
                    val only = row(1)
                    startOutage(only)
                    clock.advance(Duration.ofSeconds(PROBE_SECONDS / 2))
                    sut.dispatchBatch(1)
                    clock.advance(Duration.ofSeconds(PROBE_SECONDS))
                    sut.dispatchBatch(1)

                    verify(exactly = 1) { alerts.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("rows whose result cannot be saved") {
            val down = row(1)
            val unsavedDown = row(2)
            val unsavedSent = row(3)
            val nextDown = row(4)
            val rest = row(5)

            `when`("they sit between two failed rows") {
                then("they neither add to the run of failures nor end it") {
                    claim(down, unsavedDown, unsavedSent, nextDown, rest)
                    listOf(down, unsavedDown, nextDown).forEach { answer(it, DOWN) }
                    answer(unsavedSent, SendResult(ok = true))
                    listOf(unsavedDown, unsavedSent).forEach { failResultWrite(it) }

                    sut.dispatchBatch(5)

                    verifySends(4)
                    verifyRecorded(down, DeliveryStatus.PENDING, 0)
                    verifyRecorded(nextDown, DeliveryStatus.PENDING, 0)
                    verify(exactly = 1) { alerts.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("rows older than their validity period") {
            val chat = row(1)
            val notice = row(2, type = NotificationType.NOTICE)
            val terms = row(3, type = NotificationType.TERMS_RECONSENT)

            `when`("they are claimed a day and a second later") {
                then("chat ends FAILED, a notice ends DEAD with one alert, a terms request is still sent") {
                    claim(chat, notice, terms)
                    answer(terms, SendResult(ok = true))
                    clock.advance(Duration.ofDays(1).plusSeconds(PROBE_SECONDS))

                    sut.dispatchBatch(3)

                    verifySends(1)
                    verifyRecorded(chat, DeliveryStatus.FAILED, 1)
                    verifyRecorded(notice, DeliveryStatus.DEAD, 1)
                    verifyRecorded(terms, DeliveryStatus.SENT, 1)
                    verify(exactly = 1) {
                        alerts.sendOperationalAlert(any(), any(), match { it.contains("count=1") }, any())
                    }
                }
            }
        }
    }

    private class MovableClock(private var now: Instant) : Clock() {
        fun advance(duration: Duration) {
            now = now.plus(duration)
        }

        override fun instant(): Instant = now

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this
    }

    private companion object {
        const val BATCH_FAILURES = 2
        const val PROBE_SECONDS = 60L
        val TARGET = PushTarget(1L, "token")
        val DOWN = SendResult(ok = false, error = "UNAVAILABLE")
    }
}

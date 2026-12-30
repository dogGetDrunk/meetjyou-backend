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
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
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
    private lateinit var pushTokenRepository: PushTokenRepository
    private lateinit var sender: PushNotificationSender
    private lateinit var discordAlertService: DiscordAlertService
    private lateinit var clock: MutableClock
    private lateinit var sut: NotificationDispatcher

    // The outage state lives in the dispatcher instance, so every test gets its own dispatcher,
    // clock and mocks, whatever the isolation mode of the spec does.
    private fun resetDispatcher() {
        outboxRepository = mockk(relaxed = true)
        targetResolver = mockk()
        pushTokenRepository = mockk(relaxed = true)
        sender = mockk()
        discordAlertService = mockk(relaxed = true)
        clock = MutableClock(BASE_NOW)
        sut = NotificationDispatcher(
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

    private fun outbox(id: Long, attempts: Int = 0, dataJson: String = VALID_JSON): NotificationOutbox {
        val user = UserFixtures.user(email = "u$id@test.com", nickname = "u$id", externalId = "ext-$id")
        setField(user, "id", id)
        val item = NotificationOutbox(
            user = user,
            type = NotificationType.CHAT_MESSAGE,
            dataJson = dataJson,
            attempts = attempts,
            availableAt = CLAIM_AVAILABLE_AT,
        )
        setField(item, "id", id)
        setField(item, "createdAt", clock.instant())
        return item
    }

    private fun outboxes(ids: LongRange): List<NotificationOutbox> = ids.map { outbox(id = it) }

    private fun tokenFor(id: Long) = PushTarget(TOKEN_ID_BASE + id, "tok-$id")

    private fun stubClaim(items: List<NotificationOutbox>) {
        every { outboxRepository.lockNextClaimable(any()) } returns items
        every { targetResolver.resolveUserTargets(any()) } returns
            items.associate { it.user.id to listOf(tokenFor(it.id)) }
    }

    private fun stubSend(target: PushTarget, result: SendResult) {
        every { sender.send(target.token, any(), any(), any()) } returns result
    }

    private fun stubSends(rows: List<NotificationOutbox>, result: SendResult) {
        rows.forEach { stubSend(tokenFor(it.id), result) }
    }

    private fun stubPendingCount(count: Long) {
        every { outboxRepository.countByStatus(DeliveryStatus.PENDING) } returns count
    }

    private fun unavailableResult(error: String = ERR_UNAVAILABLE) = SendResult(
        ok = false,
        error = error,
        outageSignal = OutageSignal.UNAVAILABLE,
    )

    private fun ignoredResult() = SendResult(
        ok = false,
        error = ERR_THIRD_PARTY,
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
        error = ERR_INVALID_ARGUMENT,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun mismatchResult() = SendResult(
        ok = false,
        error = ERR_SENDER_MISMATCH,
        outageSignal = OutageSignal.RESPONDED,
    )

    private fun verifySends(target: PushTarget, times: Int) {
        verify(exactly = times) { sender.send(target.token, any(), any(), any()) }
    }

    private fun verifySent(row: NotificationOutbox) {
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, DeliveryStatus.SENT, 1, any(), any())
        }
    }

    private fun verifyDead(row: NotificationOutbox, attempts: Int) {
        verify(exactly = 1) {
            outboxRepository.updateResult(row.id, DeliveryStatus.DEAD, attempts, any(), null)
        }
    }

    /** A normal retry: the attempt is counted and the row waits for its backoff. */
    private fun verifyRetryScheduled(row: NotificationOutbox, attempts: Int) {
        verify(exactly = 1) {
            outboxRepository.updateResult(
                row.id,
                DeliveryStatus.PENDING,
                attempts,
                match { it.isAfter(CLAIM_AVAILABLE_AT) },
                null,
            )
        }
    }

    /** A refunded, released or failed-probe row: written with the values the claim query read. */
    private fun verifyReturnedPending(row: NotificationOutbox, attempts: Int, times: Int = 1) {
        verify(exactly = times) {
            outboxRepository.updateResult(
                row.id,
                DeliveryStatus.PENDING,
                attempts,
                CLAIM_AVAILABLE_AT,
                null,
            )
        }
    }

    private fun verifyReturnedBeforeOutageAlert(row: NotificationOutbox) {
        verifyOrder {
            outboxRepository.updateResult(row.id, DeliveryStatus.PENDING, any(), any(), any())
            outboxRepository.countByStatus(DeliveryStatus.PENDING)
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                any(),
                any(),
            )
        }
    }

    private fun verifyOutageAlert(expectedPending: Long, expectedError: String) {
        verify(exactly = 1) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                match { it.contains("pending=$expectedPending") && it.contains("error=$expectedError") },
                any(),
            )
        }
    }

    private fun verifyNoOutageAlert() {
        verify(exactly = 0) {
            discordAlertService.sendOperationalAlert(
                match { it.startsWith(OUTAGE_ALERT_PREFIX) },
                any(),
                any(),
                any(),
            )
        }
    }

    private fun verifyNoAlert() {
        verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
    }

    /** Three failures of one push at 0, 15 and 75 seconds start an outage. */
    private fun triggerOutage(row: NotificationOutbox) {
        stubClaim(listOf(row))
        stubSend(tokenFor(row.id), unavailableResult())
        stubPendingCount(1L)
        listOf(0L, FIRST_BACKOFF_SECONDS, SECOND_BACKOFF_SECONDS).forEach { wait ->
            clock.advanceSeconds(wait)
            sut.dispatchBatch(LIMIT_ONE)
        }
    }

    init {
        beforeEach { resetDispatcher() }

        given("AC1 batch rule (a) consecutive UNAVAILABLE rows") {
            `when`("20 consecutive UNAVAILABLE rows fail in a batch with unsent rows after them") {
                then("refunds the run, releases unsent rows, drops invalid tokens, and alerts once") {
                    val invalidRow = outbox(id = 1L)
                    val freshFailures = outboxes(2L..20L)
                    val lastTry = outbox(id = 21L, attempts = LAST_CLAIM_ATTEMPTS)
                    val unsentRows = outboxes(22L..24L)
                    stubClaim(listOf(invalidRow) + freshFailures + lastTry + unsentRows)
                    stubSend(tokenFor(invalidRow.id), unregisteredResult())
                    stubSends(freshFailures + lastTry, unavailableResult())
                    stubPendingCount(PENDING_AFTER_REFUND)

                    sut.dispatchBatch(BATCH_LIMIT)

                    unsentRows.forEach { verifySends(tokenFor(it.id), times = 0) }
                    (freshFailures + unsentRows).forEach { verifyReturnedPending(it, attempts = 0) }
                    verifyReturnedPending(lastTry, attempts = LAST_CLAIM_ATTEMPTS)
                    verify(exactly = 1) {
                        pushTokenRepository.deactivateAllByIdIn(match { tokenFor(invalidRow.id).tokenId in it })
                    }
                    (freshFailures + lastTry + unsentRows).forEach { verifyReturnedBeforeOutageAlert(it) }
                    verifyOutageAlert(PENDING_AFTER_REFUND, ERR_UNAVAILABLE)
                }
            }
            `when`("an earlier UNAVAILABLE row is separated by a RESPONDED row before 20 UNAVAILABLE rows") {
                then("keeps the earlier failed attempt and refunds only the 20-row run") {
                    val beforeReset = outbox(id = 1L)
                    val responder = outbox(id = 2L)
                    val runRows = outboxes(3L..22L)
                    stubClaim(listOf(beforeReset, responder) + runRows)
                    stubSend(tokenFor(beforeReset.id), unavailableResult())
                    stubSend(tokenFor(responder.id), SendResult(ok = true))
                    stubSends(runRows, unavailableResult())
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyRetryScheduled(beforeReset, attempts = 1)
                    runRows.forEach { verifyReturnedPending(it, attempts = 0) }
                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
            `when`("a multi-token row receives both UNAVAILABLE and RESPONDED") {
                then("counts the row as RESPONDED and does not start an outage") {
                    val rows = outboxes(1L..20L)
                    val tokenA = PushTarget(MULTI_TOKEN_A, "ma")
                    val tokenB = PushTarget(MULTI_TOKEN_B, "mb")
                    stubClaim(rows)
                    every { targetResolver.resolveUserTargets(any()) } returns
                        rows.associate { it.user.id to listOf(tokenA, tokenB) }
                    stubSend(tokenA, unavailableResult())
                    stubSend(tokenB, invalidArgResult())

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoAlert()
                }
            }
        }

        given("AC2 duration rule (b) across batches") {
            `when`("a single row fails 3 times over 75 seconds") {
                then("starts outage on the 3rd failure, refunds that attempt, and sends one alert") {
                    val firstClaim = outbox(id = 10L)
                    stubClaim(listOf(firstClaim))
                    stubSend(tokenFor(firstClaim.id), unavailableResult())
                    stubPendingCount(1L)

                    sut.dispatchBatch(LIMIT_ONE)
                    verifyRetryScheduled(firstClaim, attempts = 1)
                    verifyNoAlert()

                    clock.advanceSeconds(FIRST_BACKOFF_SECONDS)
                    val secondClaim = outbox(id = 10L, attempts = 1)
                    stubClaim(listOf(secondClaim))
                    sut.dispatchBatch(LIMIT_ONE)
                    verifyRetryScheduled(secondClaim, attempts = 2)
                    verifyNoAlert()

                    clock.advanceSeconds(SECOND_BACKOFF_SECONDS)
                    val thirdClaim = outbox(id = 10L, attempts = 2)
                    stubClaim(listOf(thirdClaim))
                    sut.dispatchBatch(LIMIT_ONE)
                    verifyReturnedPending(thirdClaim, attempts = 2)
                    verifyOutageAlert(1L, ERR_UNAVAILABLE)
                }
            }
            `when`("only 2 consecutive UNAVAILABLE rows occur even after 120 seconds") {
                then("does not start an outage") {
                    val row = outbox(id = 1L)
                    stubClaim(listOf(row))
                    stubSend(tokenFor(row.id), unavailableResult())

                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(TWO_MINUTES_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)

                    verifyNoAlert()
                }
            }
            `when`("3 consecutive UNAVAILABLE rows occur at 0s, 30s, and 59s") {
                then("does not start an outage before 60 seconds") {
                    val row = outbox(id = 1L)
                    stubClaim(listOf(row))
                    stubSend(tokenFor(row.id), unavailableResult())

                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(HALF_MINUTE_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)
                    clock.advanceSeconds(TWENTY_NINE_SECONDS)
                    sut.dispatchBatch(LIMIT_ONE)

                    verifyNoAlert()
                }
            }
            `when`("3 consecutive UNAVAILABLE rows occur with elapsed time equal to 60 seconds") {
                then("starts outage and refunds only the triggering row and unsent rows in that batch") {
                    val rowA = outbox(id = 1L)
                    stubClaim(listOf(rowA))
                    stubSend(tokenFor(rowA.id), unavailableResult())
                    sut.dispatchBatch(LIMIT_ONE)

                    clock.advanceSeconds(MIN_DURATION_SECONDS)
                    val rowB = outbox(id = 2L)
                    val rowC = outbox(id = 3L)
                    val rowD = outbox(id = 4L)
                    stubClaim(listOf(rowB, rowC, rowD))
                    stubSends(listOf(rowB, rowC), unavailableResult())
                    stubPendingCount(THREE_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyRetryScheduled(rowB, attempts = 1)
                    verifyReturnedPending(rowC, attempts = 0)
                    verifyReturnedPending(rowD, attempts = 0)
                    verifySends(tokenFor(rowD.id), times = 0)
                    verifyOutageAlert(THREE_COUNT, ERR_UNAVAILABLE)
                }
            }
            `when`("the 20th failure of a batch is also the first one 60 seconds after the run began") {
                then("applies rule (a) and refunds every failure of the run in that batch") {
                    val earlier = outbox(id = 1L)
                    stubClaim(listOf(earlier))
                    stubSend(tokenFor(earlier.id), unavailableResult())
                    sut.dispatchBatch(LIMIT_ONE)

                    val batch = outboxes(2L..21L)
                    val lastToken = tokenFor(batch.last().id).token
                    stubClaim(batch)
                    stubSends(batch, unavailableResult())
                    every { sender.send(lastToken, any(), any(), any()) } answers {
                        clock.advanceSeconds(MIN_DURATION_SECONDS)
                        unavailableResult()
                    }
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    batch.forEach { verifyReturnedPending(it, attempts = 0) }
                    verifyRetryScheduled(earlier, attempts = 1)
                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC3 recovery before batch threshold and within 1 minute") {
            `when`("19 UNAVAILABLE rows are followed by RESPONDED and then 19 more UNAVAILABLE rows") {
                then("does not start an outage and retries the failed rows normally") {
                    val firstRun = outboxes(1L..19L)
                    val resetRow = outbox(id = 20L)
                    val secondRun = outboxes(21L..39L)
                    stubClaim(firstRun + resetRow + secondRun)
                    stubSends(firstRun + secondRun, unavailableResult())
                    stubSend(tokenFor(resetRow.id), SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    (firstRun + secondRun).forEach { verifyRetryScheduled(it, attempts = 1) }
                    verifySent(resetRow)
                    verifyNoAlert()
                }
            }
        }

        given("AC4 20 consecutive device-level rejections") {
            `when`("UNREGISTERED, INVALID_ARGUMENT, and SENDER_ID_MISMATCH repeat 21 times") {
                then("never starts an outage and preserves normal per-row verdicts") {
                    val rows = outboxes(1L..21L)
                    val results = listOf(unregisteredResult(), invalidArgResult(), mismatchResult())
                    stubClaim(rows)
                    rows.forEachIndexed { idx, row -> stubSend(tokenFor(row.id), results[idx % results.size]) }

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoOutageAlert()
                    verifyDead(rows[0], attempts = 1)
                    verifyDead(rows[1], attempts = 1)
                    verifyRetryScheduled(rows[2], attempts = 1)
                }
            }
        }

        given("AC5 IGNORED errors (THIRD_PARTY_AUTH_ERROR)") {
            `when`("20 consecutive IGNORED rows occur") {
                then("never starts an outage and records normal retries") {
                    val rows = outboxes(1L..20L)
                    stubClaim(rows)
                    stubSends(rows, ignoredResult())

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyNoAlert()
                    rows.forEach { verifyRetryScheduled(it, attempts = 1) }
                }
            }
            `when`("an IGNORED row sits between 19 UNAVAILABLE rows and the 20th UNAVAILABLE row") {
                then("does not reset the run and triggers outage on the 20th UNAVAILABLE row") {
                    val firstRun = outboxes(1L..19L)
                    val ignoredRow = outbox(id = 20L)
                    val twentieth = outbox(id = 21L)
                    stubClaim(firstRun + ignoredRow + twentieth)
                    stubSends(firstRun + twentieth, unavailableResult())
                    stubSend(tokenFor(ignoredRow.id), ignoredResult())
                    stubPendingCount(TWENTY_COUNT)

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

                    verifyNoAlert()
                    rows.forEach { verifyRetryScheduled(it, attempts = 1) }
                }
            }
            `when`("a corrupt dataJson row sits between 19 UNAVAILABLE rows and the 20th UNAVAILABLE row") {
                then("neither extends nor resets the run so outage starts on the 20th UNAVAILABLE row") {
                    val firstRun = outboxes(1L..19L)
                    val corrupt = outbox(id = 20L, dataJson = CORRUPT_JSON)
                    val twentieth = outbox(id = 21L)
                    stubClaim(firstRun + corrupt + twentieth)
                    stubSends(firstRun + twentieth, unavailableResult())
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_UNAVAILABLE)
                }
            }
        }

        given("AC7 QUOTA_EXCEEDED errors counted as UNAVAILABLE") {
            `when`("20 consecutive QUOTA_EXCEEDED failures occur in one batch") {
                then("starts outage and includes RESOURCE_EXHAUSTED in the alert") {
                    val rows = outboxes(1L..20L)
                    stubClaim(rows)
                    stubSends(rows, unavailableResult(ERR_QUOTA))
                    stubPendingCount(TWENTY_COUNT)

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyOutageAlert(TWENTY_COUNT, ERR_QUOTA)
                }
            }
        }

        given("AC8 outage probe cadence and rotation") {
            `when`("59 seconds pass after outage start") {
                then("claims nothing before probe interval elapses") {
                    triggerOutage(outbox(id = 10L))

                    clock.advanceSeconds(FIFTY_NINE_SECONDS)
                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = TRIGGER_BATCHES) { outboxRepository.lockNextClaimable(any()) }
                }
            }
            `when`("probes keep failing at 60-second intervals with rows 10, 20, and 30") {
                then("probes 20, 30, then 10, one push each, with attempts unchanged and no extra alert") {
                    val rows = listOf(10L, 20L, 30L).map { outbox(id = it) }
                    triggerOutage(rows.first())
                    stubClaim(rows)
                    val probed = mutableListOf<String>()
                    every { sender.send(capture(probed), any(), any(), any()) } returns unavailableResult()

                    repeat(rows.size) { previousProbes ->
                        clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                        sut.dispatchBatch(BATCH_LIMIT)
                        probed.size shouldBe previousProbes + 1
                    }

                    probed shouldBe listOf(20L, 30L, 10L).map { tokenFor(it).token }
                    // The first row was also returned once when its failure started the outage.
                    verifyReturnedPending(rows.first(), attempts = 0, times = rows.size + 1)
                    rows.drop(1).forEach { verifyReturnedPending(it, attempts = 0, times = rows.size) }
                    verifyOutageAlert(1L, ERR_UNAVAILABLE)
                }
            }
            `when`("a probe batch has no sendable rows") {
                then("does not count as a probe so the next call claims immediately") {
                    triggerOutage(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val tokenless = outbox(id = 11L)
                    stubClaim(listOf(tokenless))
                    every { targetResolver.resolveUserTargets(any()) } returns emptyMap()
                    sut.dispatchBatch(BATCH_LIMIT)

                    clock.advanceSeconds(1L)
                    val sendable = outbox(id = 12L)
                    stubClaim(listOf(sendable))
                    stubSend(tokenFor(sendable.id), SendResult(ok = true))
                    sut.dispatchBatch(BATCH_LIMIT)

                    verify(exactly = 1) {
                        outboxRepository.updateResult(tokenless.id, DeliveryStatus.SENT, any(), any(), null)
                    }
                    verifySends(tokenFor(sendable.id), times = 1)
                }
            }
            `when`("the first probe row returns IGNORED") {
                then("records it and tries the next sendable row in the same batch") {
                    triggerOutage(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val ignoredProbe = outbox(id = 20L)
                    val nextProbe = outbox(id = 30L)
                    stubClaim(listOf(ignoredProbe, nextProbe))
                    stubSend(tokenFor(ignoredProbe.id), ignoredResult())
                    stubSend(tokenFor(nextProbe.id), SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifyRetryScheduled(ignoredProbe, attempts = 1)
                    verifySent(nextProbe)
                }
            }
        }

        given("AC9 recovery on RESPONDED probe") {
            `when`("the probe succeeds and another row already delivered to token 1") {
                then("sends the rest without the delivered token and claims again on the next tick") {
                    triggerOutage(outbox(id = 10L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val probe = outbox(id = 20L)
                    val partial = outbox(id = 30L)
                    partial.deliveredTokenIds = "[1]"
                    val tokenAlready = PushTarget(1L, "already-sent")
                    val tokenPending = PushTarget(2L, "pending-send")
                    stubClaim(listOf(probe, partial))
                    every { targetResolver.resolveUserTargets(any()) } returns mapOf(
                        probe.user.id to listOf(tokenFor(probe.id)),
                        partial.user.id to listOf(tokenAlready, tokenPending),
                    )
                    stubSend(tokenFor(probe.id), SendResult(ok = true))
                    stubSend(tokenPending, SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifySends(tokenAlready, times = 0)
                    verifySends(tokenPending, times = 1)
                    verify(exactly = 1) {
                        outboxRepository.updateResult(partial.id, DeliveryStatus.SENT, 1, any(), "[1,2]")
                    }

                    clock.advanceSeconds(TWO_SECONDS)
                    val nextRow = outbox(id = 40L)
                    stubClaim(listOf(nextRow))
                    stubSend(tokenFor(nextRow.id), SendResult(ok = true))
                    sut.dispatchBatch(BATCH_LIMIT)
                    verifySends(tokenFor(nextRow.id), times = 1)
                }
            }
        }

        given("AC10 single poison push alongside healthy pushes") {
            `when`("a healthy push arrives after the poison push started an outage") {
                then("recovers within 2 minutes on the next probe") {
                    triggerOutage(outbox(id = 1L))
                    clock.advanceSeconds(PROBE_INTERVAL_SECONDS)
                    val poison = outbox(id = 1L)
                    val healthy = outbox(id = 2L)
                    stubClaim(listOf(poison, healthy))
                    stubSend(tokenFor(healthy.id), SendResult(ok = true))

                    sut.dispatchBatch(BATCH_LIMIT)

                    verifySent(healthy)
                }
            }
            `when`("healthy pushes succeed between every attempt of a poison push") {
                then("counts each attempt until the poison push ends DEAD on the 5th attempt") {
                    val healthy = outbox(id = 2L)
                    stubSend(tokenFor(1L), unavailableResult())
                    stubSend(tokenFor(healthy.id), SendResult(ok = true))

                    repeat(LAST_CLAIM_ATTEMPTS) { attempts ->
                        val poison = outbox(id = 1L, attempts = attempts)
                        stubClaim(listOf(poison, healthy))
                        sut.dispatchBatch(BATCH_LIMIT)
                        verifyRetryScheduled(poison, attempts = attempts + 1)
                        clock.advanceSeconds(MINUTE_SECONDS)
                    }
                    val lastTry = outbox(id = 1L, attempts = LAST_CLAIM_ATTEMPTS)
                    stubClaim(listOf(lastTry))
                    sut.dispatchBatch(LIMIT_ONE)

                    verifyDead(lastTry, attempts = MAX_ATTEMPTS)
                    verifyNoOutageAlert()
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
        const val TRIGGER_BATCHES = 3

        // Attempts read by the claim: this claim makes it the fifth and last attempt.
        const val LAST_CLAIM_ATTEMPTS = 4
        const val MAX_ATTEMPTS = 5
        const val PENDING_AFTER_REFUND = 23L
        const val TWENTY_COUNT = 20L
        const val THREE_COUNT = 3L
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

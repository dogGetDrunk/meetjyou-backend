package com.dogGetDrunk.meetjyou.notification.dispatcher

import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.push.PushTokenRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.target.NotificationTargetResolver
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.util.UUID

@Service
// The constructor is the settled contract of the dispatcher.
@Suppress("LongParameterList")
class NotificationDispatcher(
    private val outboxRepository: NotificationOutboxRepository,
    private val targetResolver: NotificationTargetResolver,
    private val pushTokenRepository: PushTokenRepository,
    sender: PushNotificationSender,
    objectMapper: ObjectMapper,
    private val transactionTemplate: TransactionTemplate,
    private val discordAlertService: DiscordAlertService,
    properties: PushDeliveryProperties,
    clock: Clock = Clock.systemUTC(),
) {
    private val log = LoggerFactory.getLogger(NotificationDispatcher::class.java)
    private val outage = OutageTracker(properties, clock)
    private val rows = OutboxRowProcessor(outboxRepository, sender, objectMapper, properties, clock)

    @Scheduled(fixedDelay = 2000L)
    fun scheduledDispatch() {
        dispatchBatch(limit = 200)
    }

    // During a push service outage nothing is claimed between probes, and a probe sends one row.
    fun dispatchBatch(limit: Int) {
        if (!outage.isClaimDue()) return
        val claimed = claimBatch(limit)
        if (claimed.isEmpty()) return

        val userIds = claimed.map { it.user.id }.distinct()
        val batch = DispatchBatch(targetResolver.resolveUserTargets(userIds))
        outage.startBatch()
        val queue = ArrayDeque(if (outage.ongoing) probeOrder(claimed, batch) else claimed)
        while (queue.isNotEmpty()) {
            dispatchRow(queue.removeFirst(), queue, batch)
        }
        deactivateTokens(batch.invalidTokenIds)
        alertPermanentFailures(batch.deadIds.size)
    }

    // TransactionTemplate instead of @Transactional: this is called from scheduledDispatch in
    // the same bean, and a self-invocation would silently bypass the transactional proxy. The
    // SKIP LOCKED row locks and the SENDING status change must commit as one unit so another
    // worker cannot pick up the same rows; the FCM I/O afterwards stays outside the transaction.
    // The claim also sets a lease on available_at and counts the attempt up front, so a worker
    // that dies before recording a result neither strands the row nor retries it forever.
    private fun claimBatch(limit: Int): List<NotificationOutbox> {
        return transactionTemplate.execute {
            val items = outboxRepository.lockNextClaimable(limit)
            if (items.isNotEmpty()) {
                outboxRepository.markClaimed(items.map { it.id }, CLAIM_LEASE_SECONDS)
            }
            items
        } ?: emptyList()
    }

    // Rows that close without sending come first, then the sendable rows after the last probed one,
    // so that one row that keeps failing is not the only one ever tried.
    private fun probeOrder(claimed: List<NotificationOutbox>, batch: DispatchBatch): List<NotificationOutbox> =
        claimed.sortedWith(
            compareBy<NotificationOutbox> { rows.needsSend(it, batch) }
                .thenBy { it.id <= outage.lastProbedId }
                .thenBy { it.id },
        )

    // Takes the remaining queue so that an outage can put it back unsent.
    @Suppress("TooGenericExceptionCaught")
    private fun dispatchRow(item: NotificationOutbox, queue: ArrayDeque<NotificationOutbox>, batch: DispatchBatch) {
        // Kept outside the try: once the push went out, a failed result write must not lose who got it.
        var sent: SendOutcome? = null
        try {
            if (!rows.needsSend(item, batch)) {
                rows.close(item, batch)
                return
            }
            val outcome = rows.send(item, batch.targetsOf(item))
            sent = outcome
            batch.invalidTokenIds += outcome.invalidTokenIds
            val failedProbe = outage.ongoing && outcome.signal == OutageSignal.UNAVAILABLE
            if (failedProbe) {
                rows.release(item, batch)
                rows.releaseAll(queue, batch)
                outage.probed(item.id)
                return
            }
            rows.record(item, outcome, batch)
            track(item, outcome, queue, batch)
        } catch (e: Exception) {
            log.error("Failed to process outbox item id={}, scheduling retry", item.id, e)
            val deliveredJson = sent?.deliveredJson ?: item.deliveredTokenIds
            log.recordSafely(item.id) { rows.retry(item, deliveredJson, batch) }
        }
    }

    private fun track(
        item: NotificationOutbox,
        outcome: SendOutcome,
        queue: ArrayDeque<NotificationOutbox>,
        batch: DispatchBatch,
    ) {
        if (outcome.signal == OutageSignal.RESPONDED) {
            outage.responded()
            batch.failedRun.clear()
        }
        if (outcome.signal != OutageSignal.UNAVAILABLE) return

        batch.failedRun += item
        batch.lastError = outcome.error
        val start = outage.unavailable()
        if (start == OutageStart.NONE) return

        val refunded = if (start == OutageStart.BATCH_RULE) batch.failedRun else listOf(item)
        refunded.forEach { rows.release(it, batch) }
        rows.releaseAll(queue, batch)
        outage.probed(item.id)
        alertOutage(batch.lastError)
    }

    private fun alertOutage(error: String?) {
        val pending = outboxRepository.countByStatus(DeliveryStatus.PENDING)
        log.error("Push service outage started: pending={}, error={}", pending, error)
        discordAlertService.sendOperationalAlert(
            source = "PushDispatch:outage:${UUID.randomUUID()}",
            exceptionClass = "PushServiceOutage",
            summary = "Push service outage, sending paused: pending=$pending, error=$error",
        )
    }

    private fun alertPermanentFailures(count: Int) {
        if (count == 0) return
        // A source of its own per batch: the alert service drops a repeated source.
        discordAlertService.sendOperationalAlert(
            source = "PushDispatch:dead:${UUID.randomUUID()}",
            exceptionClass = "PushPermanentFailure",
            summary = "Notifications permanently failed: count=$count",
        )
    }

    @Scheduled(fixedDelay = 60_000L)
    fun reportDeadItems() {
        val count = outboxRepository.countByStatus(DeliveryStatus.DEAD)
        if (count > 0) {
            log.warn("Unresolved DEAD notification outbox items: count={}", count)
        }
    }

    private fun deactivateTokens(tokenIds: Set<Long>) {
        if (tokenIds.isEmpty()) return
        pushTokenRepository.deactivateAllByIdIn(tokenIds)
        log.info("Deactivated push tokens reported as unregistered: count={}", tokenIds.size)
    }

    private companion object {
        const val CLAIM_LEASE_SECONDS = 600L
    }
}

// Top-level to stay under detekt's per-class function threshold.
private fun OutboxRowProcessor.releaseAll(queue: ArrayDeque<NotificationOutbox>, batch: DispatchBatch) {
    queue.forEach { release(it, batch) }
    queue.clear()
}

package com.dogGetDrunk.meetjyou.notification.dispatcher

import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox.DeliveryStatus
import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutboxRepository
import com.dogGetDrunk.meetjyou.notification.sender.OutageSignal
import com.dogGetDrunk.meetjyou.notification.sender.PushNotificationSender
import com.dogGetDrunk.meetjyou.notification.sender.SendResult
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration

internal data class SendOutcome(
    val deliveredJson: String?,
    val delivered: Boolean,
    val invalidTokenIds: Set<Long>,
    val transientFailure: Boolean,
    val signal: OutageSignal,
    val error: String?,
)

// Judges, sends and records one claimed outbox row.
internal class OutboxRowProcessor(
    private val outboxRepository: NotificationOutboxRepository,
    private val sender: PushNotificationSender,
    private val objectMapper: ObjectMapper,
    private val properties: PushDeliveryProperties,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(OutboxRowProcessor::class.java)

    fun needsSend(item: NotificationOutbox, batch: DispatchBatch): Boolean =
        !isExpired(item) && item.attempts < BACKOFF_SECONDS.size && batch.targetsOf(item).isNotEmpty()

    // For a row that needsSend refused: expiry first, then the attempt limit, then no active token.
    fun close(item: NotificationOutbox, batch: DispatchBatch) {
        val status = when {
            isExpired(item) -> expiredStatus(item, batch.targetsOf(item))
            // A row only reaches the attempt limit without a recorded result when every claim died
            // mid-send; sending it again would repeat whatever keeps killing the worker.
            item.attempts >= BACKOFF_SECONDS.size -> DeliveryStatus.DEAD
            else -> DeliveryStatus.SENT
        }
        log.info("Close outbox row without sending. outboxId={}, status={}", item.id, status)
        mark(item, status, item.attempts + 1, item.deliveredTokenIds, batch)
    }

    fun send(item: NotificationOutbox, targets: List<PushTarget>): SendOutcome {
        val alreadyDelivered = readDeliveredTokenIds(item)
        val data = objectMapper.readValue(item.dataJson, object : TypeReference<Map<String, String>>() {})
        val results = targets.filterNot { it.tokenId in alreadyDelivered }.associate { target ->
            target.tokenId to sender.send(target.token, item.title ?: "", item.body ?: "", data)
        }
        val delivered = alreadyDelivered + results.filterValues { it.ok }.keys
        return SendOutcome(
            deliveredJson = if (delivered.isEmpty()) null else objectMapper.writeValueAsString(delivered.sorted()),
            delivered = delivered.isNotEmpty(),
            invalidTokenIds = results.filterValues { !it.ok && it.tokenInvalid }.keys,
            transientFailure = results.values.any { !it.ok && !it.tokenInvalid && !it.permanent },
            signal = signalOf(results.values),
            error = results.values.lastOrNull { it.outageSignal == OutageSignal.UNAVAILABLE }?.error,
        )
    }

    fun record(item: NotificationOutbox, outcome: SendOutcome, batch: DispatchBatch) {
        val nextAttempts = item.attempts + 1
        when {
            outcome.transientFailure -> retry(item, outcome.deliveredJson, batch)
            // Permanent failures are left out of the verdict: one dead device must not fail the others.
            outcome.delivered -> mark(item, DeliveryStatus.SENT, nextAttempts, outcome.deliveredJson, batch)
            else -> mark(item, DeliveryStatus.DEAD, nextAttempts, outcome.deliveredJson, batch)
        }
    }

    fun retry(item: NotificationOutbox, deliveredJson: String?, batch: DispatchBatch) {
        val nextAttempts = item.attempts + 1
        if (nextAttempts >= BACKOFF_SECONDS.size) {
            mark(item, DeliveryStatus.DEAD, nextAttempts, deliveredJson, batch)
            return
        }
        val nextAt = clock.instant().plusSeconds(BACKOFF_SECONDS[nextAttempts])
        outboxRepository.updateResult(item.id, DeliveryStatus.PENDING, nextAttempts, nextAt, deliveredJson)
    }

    // Puts a row back as the claim read it: an outage must not use up its attempts, and it is due at once.
    fun release(item: NotificationOutbox, batch: DispatchBatch) {
        log.recordSafely(item.id) {
            mark(item, DeliveryStatus.PENDING, item.attempts, item.deliveredTokenIds, batch)
        }
    }

    private fun mark(
        item: NotificationOutbox,
        status: DeliveryStatus,
        attempts: Int,
        deliveredJson: String?,
        batch: DispatchBatch,
    ) {
        outboxRepository.updateResult(item.id, status, attempts, item.availableAt, deliveredJson)
        if (status == DeliveryStatus.DEAD) batch.deadIds += item.id else batch.deadIds -= item.id
    }

    private fun isExpired(item: NotificationOutbox): Boolean {
        val ttlSeconds = when (item.type) {
            // A terms re-consent request stays relevant until the user answers it.
            NotificationType.TERMS_RECONSENT -> return false
            NotificationType.CHAT_MESSAGE -> properties.chatTtlSeconds
            else -> properties.defaultTtlSeconds
        }
        return Duration.between(item.createdAt, clock.instant()).seconds > ttlSeconds
    }

    private fun expiredStatus(item: NotificationOutbox, targets: List<PushTarget>): DeliveryStatus = when {
        readDeliveredTokenIds(item).isNotEmpty() -> DeliveryStatus.SENT
        // A late chat push has no value and is not a failure to act on.
        item.type == NotificationType.CHAT_MESSAGE -> DeliveryStatus.FAILED
        targets.isEmpty() -> DeliveryStatus.SENT
        else -> DeliveryStatus.DEAD
    }

    private fun readDeliveredTokenIds(item: NotificationOutbox): Set<Long> {
        val json = item.deliveredTokenIds ?: return emptySet()
        return objectMapper.readValue(json, object : TypeReference<Set<Long>>() {})
    }

    private companion object {
        val BACKOFF_SECONDS = listOf(5L, 15L, 60L, 180L, 600L)
    }
}

private fun signalOf(results: Collection<SendResult>): OutageSignal = when {
    results.any { it.outageSignal == OutageSignal.RESPONDED } -> OutageSignal.RESPONDED
    results.any { it.outageSignal == OutageSignal.UNAVAILABLE } -> OutageSignal.UNAVAILABLE
    else -> OutageSignal.IGNORED
}

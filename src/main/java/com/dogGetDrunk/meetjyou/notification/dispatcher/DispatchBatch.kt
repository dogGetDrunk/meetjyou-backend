package com.dogGetDrunk.meetjyou.notification.dispatcher

import com.dogGetDrunk.meetjyou.notification.outbox.NotificationOutbox
import com.dogGetDrunk.meetjyou.notification.target.PushTarget
import org.slf4j.Logger

// What one claimed batch has collected so far.
internal class DispatchBatch(private val targetsByUserId: Map<Long, List<PushTarget>>) {
    val invalidTokenIds = mutableSetOf<Long>()

    // Rows that ended DEAD in this batch, reported in one alert.
    val deadIds = mutableSetOf<Long>()

    // Rows of this batch that failed since the push service last answered.
    val failedRun = mutableListOf<NotificationOutbox>()
    var lastError: String? = null

    fun targetsOf(item: NotificationOutbox): List<PushTarget> = targetsByUserId[item.user.id] ?: emptyList()
}

// A failed result write leaves the row SENDING; the claim lease reclaims it later, so the rest
// of the batch and the token deactivation must not be cut by one write failure.
@Suppress("TooGenericExceptionCaught")
internal inline fun Logger.recordSafely(outboxId: Long, record: () -> Unit) {
    try {
        record()
    } catch (e: Exception) {
        error("Failed to record outbox result, left for lease reclaim. outboxId={}", outboxId, e)
    }
}

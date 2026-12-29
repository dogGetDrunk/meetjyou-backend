package com.dogGetDrunk.meetjyou.notification.dispatcher

import com.dogGetDrunk.meetjyou.notification.PushDeliveryProperties
import java.time.Clock
import java.time.Duration
import java.time.Instant

internal enum class OutageStart { NONE, BATCH_RULE, DURATION_RULE }

// Outage state of the push service, kept in memory: the dispatch job is its only caller and never overlaps itself.
internal class OutageTracker(
    private val properties: PushDeliveryProperties,
    private val clock: Clock,
) {
    private var runLength = 0
    private var batchRunLength = 0
    private var runStartedAt: Instant? = null
    private var lastProbeAt: Instant? = null

    var lastProbedId = 0L
        private set

    val ongoing: Boolean
        get() = lastProbeAt != null

    fun isClaimDue(): Boolean {
        val probedAt = lastProbeAt ?: return true
        return !clock.instant().isBefore(probedAt.plusSeconds(properties.outageProbeIntervalSeconds))
    }

    fun startBatch() {
        batchRunLength = 0
    }

    fun responded() {
        runLength = 0
        batchRunLength = 0
        runStartedAt = null
        lastProbeAt = null
    }

    fun unavailable(): OutageStart {
        val now = clock.instant()
        val startedAt = runStartedAt ?: now
        runStartedAt = startedAt
        runLength++
        batchRunLength++
        return when {
            batchRunLength >= properties.outageBatchFailures -> OutageStart.BATCH_RULE
            isLongRun(Duration.between(startedAt, now)) -> OutageStart.DURATION_RULE
            else -> OutageStart.NONE
        }
    }

    // Also starts an outage: the row that started it counts as the first probe.
    fun probed(outboxId: Long) {
        lastProbeAt = clock.instant()
        lastProbedId = outboxId
    }

    private fun isLongRun(duration: Duration): Boolean =
        runLength >= properties.outageMinFailures && duration.seconds >= properties.outageMinDurationSeconds
}

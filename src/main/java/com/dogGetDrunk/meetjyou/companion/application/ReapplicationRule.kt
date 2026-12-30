package com.dogGetDrunk.meetjyou.companion.application

import java.time.Duration
import java.time.Instant

/** Why a person may not apply to the same companion again. */
enum class ReapplicationBlock {
    EXHAUSTED,
    REJECTED_COOLDOWN,
    CANCELLED_COOLDOWN,
}

/**
 * Whether a person may apply to the same companion again, from all their earlier applications to it.
 * A rejection allows one more application; a cancellation never uses it up.
 */
object ReapplicationRule {
    private const val CANCEL_COOLDOWN_MINUTES = 30L
    private const val REJECTION_COOLDOWN_DAYS = 3L
    private const val MAX_REJECTIONS = 2
    private val CANCEL_COOLDOWN: Duration = Duration.ofMinutes(CANCEL_COOLDOWN_MINUTES)
    private val REJECTION_COOLDOWN: Duration = Duration.ofDays(REJECTION_COOLDOWN_DAYS)

    /**
     * Null when a new application is allowed. The longest-lasting block wins. The whole history is read,
     * not only the latest row: a cancelled re-application must not hide the rejection before it.
     */
    fun blockOf(history: List<CompanionApplication>, now: Instant): ReapplicationBlock? = when {
        history.count { it.status == ApplicationStatus.REJECTED } >= MAX_REJECTIONS -> ReapplicationBlock.EXHAUSTED
        history.changedWithin(ApplicationStatus.REJECTED, REJECTION_COOLDOWN, now) ->
            ReapplicationBlock.REJECTED_COOLDOWN
        history.changedWithin(ApplicationStatus.CANCELLED, CANCEL_COOLDOWN, now) ->
            ReapplicationBlock.CANCELLED_COOLDOWN
        else -> null
    }

    private fun List<CompanionApplication>.changedWithin(
        status: ApplicationStatus,
        cooldown: Duration,
        now: Instant,
    ): Boolean = any { it.status == status && it.statusChangedAt.isAfter(now.minus(cooldown)) }
}

package com.dogGetDrunk.meetjyou.notificationcenter.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

data class ReceivedApplicationItem(
    val userUuid: UUID,
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
    val partyUuid: UUID,
    val partyName: String,
    val postUuid: UUID?,
    val applicationNote: String?,
    val appliedAt: Instant,
    val read: Boolean,
) {
    // Old name kept for the app's transition; same value as appliedAt.
    @Deprecated("Use appliedAt")
    @get:Schema(deprecated = true, description = "Same value as appliedAt")
    val requestedAt: Instant
        get() = appliedAt
}

data class ReceivedApplicationsSectionResponse(
    val unreadCount: Int,
    val totalCount: Long,
    val applications: List<ReceivedApplicationItem>,
)

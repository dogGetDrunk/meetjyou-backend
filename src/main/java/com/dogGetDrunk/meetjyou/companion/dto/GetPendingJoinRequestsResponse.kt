package com.dogGetDrunk.meetjyou.companion.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

data class PendingJoinRequest(
    val userUuid: UUID,
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
    val applicationNote: String?,
    val appliedAt: Instant,
) {
    // Old name kept for the app's transition; same value as appliedAt.
    @Deprecated("Use appliedAt")
    @get:Schema(deprecated = true, description = "Same value as appliedAt")
    val requestedAt: Instant
        get() = appliedAt
}

data class GetPendingJoinRequestsResponse(
    val partyUuid: UUID,
    val postUuid: UUID?,
    val requests: List<PendingJoinRequest>,
)

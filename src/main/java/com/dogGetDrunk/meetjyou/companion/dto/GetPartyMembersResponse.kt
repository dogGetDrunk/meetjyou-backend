package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

data class PartyMemberResponse(
    val userUuid: UUID,
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
    val role: CompanionRole,
    /** Time of the application that made this user a member; the party creation time for a host who never applied. */
    val appliedAt: Instant,
) {
    // Old name kept for the app's transition; same value as appliedAt.
    @Deprecated("Use appliedAt")
    @get:Schema(deprecated = true, description = "Same value as appliedAt")
    val joinedAt: Instant
        get() = appliedAt

    companion object {
        /** [appliedAt]: the member's accepted application time, or the host's own joinedAt. */
        fun of(companionMember: CompanionMember, appliedAt: Instant): PartyMemberResponse {
            val display = UserDisplay.of(companionMember.user)
            return PartyMemberResponse(
                userUuid = companionMember.user.uuid,
                nickname = display.nickname,
                hasProfileImage = display.hasProfileImage,
                isWithdrawn = display.isWithdrawn,
                role = companionMember.role,
                appliedAt = appliedAt,
            )
        }
    }
}

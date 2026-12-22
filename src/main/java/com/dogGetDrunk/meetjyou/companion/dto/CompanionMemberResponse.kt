package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import java.time.Instant
import java.util.UUID

data class CompanionMemberResponse(
    val userUuid: UUID,
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
    val role: CompanionRole,
    /** Time of the application that made this user a member; the creation time for a host who never applied. */
    val appliedAt: Instant,
) {
    companion object {
        /** [appliedAt]: the member's accepted application time, or the host's own joinedAt. */
        fun of(companionMember: CompanionMember, appliedAt: Instant): CompanionMemberResponse {
            val display = UserDisplay.of(companionMember.user)
            return CompanionMemberResponse(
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

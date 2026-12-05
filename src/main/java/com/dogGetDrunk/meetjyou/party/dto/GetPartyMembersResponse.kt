package com.dogGetDrunk.meetjyou.party.dto

import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

data class PartyMemberResponse(
    val userUuid: UUID,
    val nickname: String,
    val hasProfileImage: Boolean,
    val isWithdrawn: Boolean,
    val role: PartyRole,
    /** Latest application time; on the host's own row the party creation time, since the host never applied. */
    val appliedAt: Instant,
) {
    // Old name kept for the app's transition; same value as appliedAt.
    @Deprecated("Use appliedAt")
    @get:Schema(deprecated = true, description = "Same value as appliedAt")
    val joinedAt: Instant
        get() = appliedAt

    companion object {
        fun of(userParty: UserParty): PartyMemberResponse {
            val display = UserDisplay.of(userParty.user)
            return PartyMemberResponse(
                userUuid = userParty.user.uuid,
                nickname = display.nickname,
                hasProfileImage = display.hasProfileImage,
                isWithdrawn = display.isWithdrawn,
                role = userParty.role,
                appliedAt = userParty.joinedAt,
            )
        }
    }
}

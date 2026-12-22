package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.dto.PartyRecruitmentStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

data class GetMyPartyResponse(
    val partyUuid: UUID,
    val roomUuid: UUID,
    val name: String,
    val destination: String,
    val region: RegionResponse,
    val place: PlaceSummaryResponse?,
    val tourContentId: String?,
    val itinStart: Instant,
    val itinFinish: Instant,
    val joined: Int,
    val capacity: Int,
    val progressStatus: CompanionProgressStatus,
    val recruitmentStatus: PartyRecruitmentStatus,
    val role: CompanionRole,
    /** Time of the application that made this user a member; the party creation time for a host who never applied. */
    val appliedAt: Instant,
    val createdAt: Instant,
    val lastEditedAt: Instant,
    val planUuid: UUID?,
) {
    // Old name kept for the app's transition; same value as appliedAt.
    @Deprecated("Use appliedAt")
    @get:Schema(deprecated = true, description = "Same value as appliedAt")
    val joinedAt: Instant
        get() = appliedAt

    companion object {
        /** [appliedAt]: the member's accepted application time, or the host's own joinedAt. */
        fun of(
            companionMember: CompanionMember,
            region: RegionResponse,
            chatRoom: ChatRoom,
            appliedAt: Instant,
            planUuid: UUID?,
        ): GetMyPartyResponse {
            val post = companionMember.post
            return GetMyPartyResponse(
                partyUuid = post.legacyPartyUuid,
                roomUuid = chatRoom.uuid,
                name = post.title,
                destination = post.destination,
                region = region,
                place = post.place?.let { PlaceSummaryResponse.of(it) },
                tourContentId = post.tourContentId,
                itinStart = post.itinStart,
                itinFinish = post.itinFinish,
                joined = post.joined,
                capacity = post.capacity,
                progressStatus = post.progressStatus,
                recruitmentStatus = PartyRecruitmentStatus.of(post.status),
                role = companionMember.role,
                appliedAt = appliedAt,
                createdAt = post.createdAt,
                lastEditedAt = post.lastEditedAt,
                planUuid = planUuid,
            )
        }
    }
}

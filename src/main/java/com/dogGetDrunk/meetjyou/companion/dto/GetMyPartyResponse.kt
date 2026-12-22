package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.PartyRecruitmentStatus
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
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
            val party = companionMember.party
            return GetMyPartyResponse(
                partyUuid = party.uuid,
                roomUuid = chatRoom.uuid,
                name = party.name,
                destination = party.destination,
                region = region,
                place = party.place?.let { PlaceSummaryResponse.of(it) },
                tourContentId = party.tourContentId,
                itinStart = party.itinStart,
                itinFinish = party.itinFinish,
                joined = party.joined,
                capacity = party.capacity,
                progressStatus = party.progressStatus,
                recruitmentStatus = party.recruitmentStatus,
                role = companionMember.role,
                appliedAt = appliedAt,
                createdAt = party.createdAt,
                lastEditedAt = party.lastEditedAt,
                planUuid = planUuid,
            )
        }
    }
}

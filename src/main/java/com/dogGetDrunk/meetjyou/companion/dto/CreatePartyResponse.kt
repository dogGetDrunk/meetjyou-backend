package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.dto.ChatRoomResponse
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.PartyRecruitmentStatus
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import java.time.Instant
import java.util.UUID

data class CreatePartyResponse(
    val uuid: UUID,
    val name: String,
    val itinStart: Instant,
    val itinFinish: Instant,
    val destination: String,
    val region: RegionResponse,
    val place: PlaceSummaryResponse?,
    val tourContentId: String?,
    val joined: Int,
    val capacity: Int,
    val createdAt: Instant,
    val progressStatus: CompanionProgressStatus,
    val recruitmentStatus: PartyRecruitmentStatus,
    val planUuid: UUID?,
    val chatRoom: ChatRoomResponse,
) {
    companion object {
        fun of(party: Party, region: RegionResponse, chatRoom: ChatRoom, planUuid: UUID?) = CreatePartyResponse(
            uuid = party.uuid,
            name = party.name,
            itinStart = party.itinStart,
            itinFinish = party.itinFinish,
            destination = party.destination,
            region = region,
            place = party.place?.let { PlaceSummaryResponse.of(it) },
            tourContentId = party.tourContentId,
            joined = party.joined,
            capacity = party.capacity,
            createdAt = party.createdAt,
            progressStatus = party.progressStatus,
            recruitmentStatus = party.recruitmentStatus,
            planUuid = planUuid,
            chatRoom = ChatRoomResponse.of(chatRoom),
        )
    }
}

package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.dto.ChatRoomResponse
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.dto.PartyRecruitmentStatus
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.post.Post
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
        fun of(post: Post, region: RegionResponse, chatRoom: ChatRoom, planUuid: UUID?) = CreatePartyResponse(
            uuid = post.legacyPartyUuid,
            name = post.title,
            itinStart = post.itinStart,
            itinFinish = post.itinFinish,
            destination = post.destination,
            region = region,
            place = post.place?.let { PlaceSummaryResponse.of(it) },
            tourContentId = post.tourContentId,
            joined = post.joined,
            capacity = post.capacity,
            createdAt = post.createdAt,
            progressStatus = post.progressStatus,
            recruitmentStatus = PartyRecruitmentStatus.of(post.status),
            planUuid = planUuid,
            chatRoom = ChatRoomResponse.of(chatRoom),
        )
    }
}

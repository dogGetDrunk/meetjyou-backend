package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.post.PostStatus
import java.time.Instant
import java.util.UUID

data class MyCompanionResponse(
    val postUuid: UUID,
    val title: String,
    val itinStart: Instant,
    val itinFinish: Instant,
    val destination: String,
    val region: RegionResponse,
    val place: PlaceSummaryResponse?,
    val tourContentId: String?,
    val joined: Int,
    val capacity: Int,
    val isPublic: Boolean,
    val status: PostStatus,
    val progressStatus: CompanionProgressStatus,
    val recruitmentStatus: PartyRecruitmentStatus,
    val createdAt: Instant,
    val lastEditedAt: Instant,
    /** The companion's own plan copy, read through `GET /posts/{postUuid}/plan`. */
    val planUuid: UUID?,
    val roomUuid: UUID,
    val role: CompanionRole,
    /** Time of the application that made this user a member; the creation time for a host who never applied. */
    val appliedAt: Instant,
) {
    companion object {
        /** [appliedAt]: the member's accepted application time, or the host's own joinedAt. */
        fun of(
            companionMember: CompanionMember,
            region: RegionResponse,
            chatRoom: ChatRoom,
            appliedAt: Instant,
            planUuid: UUID?,
        ): MyCompanionResponse {
            val post = companionMember.post
            return MyCompanionResponse(
                postUuid = post.uuid,
                title = post.title,
                itinStart = post.itinStart,
                itinFinish = post.itinFinish,
                destination = post.destination,
                region = region,
                place = post.place?.let { PlaceSummaryResponse.of(it) },
                tourContentId = post.tourContentId,
                joined = post.joined,
                capacity = post.capacity,
                isPublic = post.isPublic,
                status = post.status,
                progressStatus = post.progressStatus,
                recruitmentStatus = PartyRecruitmentStatus.of(post.status),
                createdAt = post.createdAt,
                lastEditedAt = post.lastEditedAt,
                planUuid = planUuid,
                roomUuid = chatRoom.uuid,
                role = companionMember.role,
                appliedAt = appliedAt,
            )
        }
    }
}

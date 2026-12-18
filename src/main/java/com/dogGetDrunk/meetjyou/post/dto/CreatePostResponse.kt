package com.dogGetDrunk.meetjyou.post.dto

import com.dogGetDrunk.meetjyou.chat.room.dto.ChatRoomResponse
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.user.User
import java.time.Instant
import java.util.UUID

data class CreatePostResponse(
    val uuid: UUID,
    val title: String,
    val content: String,
    val createdAt: Instant,
    val lastEditedAt: Instant,
    val postStatus: PostStatus,
    val authorUuid: UUID,
    val isInstant: Boolean,
    val itinStart: Instant,
    val itinFinish: Instant,
    val location: String,
    val region: RegionResponse,
    val place: PlaceSummaryResponse?,
    val tourContentId: String?,
    val capacity: Int,
    val joined: Int,
    val companionSpec: CompanionSpec?,
    // Same label the read responses carry: the app names a post by its party, not a person.
    val partyName: String,
    val planUuid: UUID?,
    val isPlanPublic: Boolean?,
    val chatRoom: ChatRoomResponse,
) {
    companion object {
        @Suppress("LongParameterList")
        fun of(
            post: Post,
            host: User,
            region: RegionResponse,
            companionSpec: CompanionSpec?,
            chatRoom: ChatRoomResponse,
            planUuid: UUID?,
        ): CreatePostResponse {
            return CreatePostResponse(
                uuid = post.uuid,
                title = post.title,
                content = post.content,
                createdAt = post.createdAt,
                lastEditedAt = post.lastEditedAt,
                postStatus = post.status,
                authorUuid = host.uuid,
                isInstant = post.isInstant,
                itinStart = post.party.itinStart,
                itinFinish = post.party.itinFinish,
                location = post.party.destination,
                region = region,
                place = post.party.place?.let { PlaceSummaryResponse.of(it) },
                tourContentId = post.party.tourContentId,
                capacity = post.party.capacity,
                joined = post.party.joined,
                companionSpec = companionSpec,
                partyName = post.party.name,
                planUuid = planUuid,
                isPlanPublic = post.isPlanPublic,
                chatRoom = chatRoom,
            )
        }
    }
}

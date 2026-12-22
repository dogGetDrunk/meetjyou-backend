package com.dogGetDrunk.meetjyou.post.dto

import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.companion.application.PostApplicationStatus
import java.time.Instant
import java.util.UUID

data class GetPostResponse(
    val uuid: UUID,
    val title: String,
    val content: String,
    val createdAt: Instant,
    val lastEditedAt: Instant,
    val postStatus: PostStatus,
    val views: Long,
    // Null when the party has no current host (a completed party whose host left): a post has no
    // representative of its own, so its first writer is never shown in that place.
    val authorUuid: UUID?,
    val author: PostAuthorSummary?,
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
    val partyUuid: UUID,
    // The post belongs to the party, so the app labels it by the party name rather than a person
    // (the host can change on delegation; the party name does not).
    val partyName: String,
    val planUuid: UUID?,
    val isPlanPublic: Boolean?,
    val plan: GetPlanResponse?,
    val myApplicationStatus: PostApplicationStatus?,
) {
    companion object {
        // One argument per independently loaded part (list paths batch-load each separately).
        @Suppress("LongParameterList")
        fun of(
            post: Post, host: User?, region: RegionResponse,
            companionSpec: CompanionSpec?,
            views: Long = 0L,
            planUuid: UUID? = null,
            plan: GetPlanResponse? = null,
            myApplicationStatus: PostApplicationStatus? = null,
        ): GetPostResponse {
            return GetPostResponse(
                uuid = post.uuid,
                title = post.title,
                content = post.content,
                createdAt = post.createdAt,
                lastEditedAt = post.lastEditedAt,
                postStatus = post.status,
                views = views,
                authorUuid = host?.uuid,
                author = host?.let { PostAuthorSummary.of(it) },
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
                partyUuid = post.party.uuid,
                partyName = post.party.name,
                planUuid = planUuid,
                isPlanPublic = post.isPlanPublic,
                plan = plan,
                myApplicationStatus = myApplicationStatus,
            )
        }
    }
}

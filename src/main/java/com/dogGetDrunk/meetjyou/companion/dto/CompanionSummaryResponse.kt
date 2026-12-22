package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.post.Post
import java.time.Instant
import java.util.UUID

data class CompanionSummaryResponse(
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
    val progressStatus: CompanionProgressStatus,
    val recruitmentStatus: PartyRecruitmentStatus,
    val createdAt: Instant,
    val lastEditedAt: Instant,
    /** The companion's own plan copy, read through `GET /posts/{postUuid}/plan`. */
    val planUuid: UUID?,
) {
    companion object {
        fun of(post: Post, region: RegionResponse, planUuid: UUID?): CompanionSummaryResponse =
            CompanionSummaryResponse(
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
                progressStatus = post.progressStatus,
                recruitmentStatus = PartyRecruitmentStatus.of(post.status),
                createdAt = post.createdAt,
                lastEditedAt = post.lastEditedAt,
                planUuid = planUuid,
            )
    }
}

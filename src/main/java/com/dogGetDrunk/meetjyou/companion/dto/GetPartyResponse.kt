package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.dto.PartyImageState
import com.dogGetDrunk.meetjyou.companion.dto.PartyRecruitmentStatus
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.post.Post
import java.time.Instant
import java.util.UUID

data class GetPartyResponse(
    val uuid: UUID,
    val itinStart: Instant,
    val itinFinish: Instant,
    val destination: String,
    val region: RegionResponse,
    val place: PlaceSummaryResponse?,
    val tourContentId: String?,
    val joined: Int,
    val capacity: Int,
    val name: String,
    val createdAt: Instant,
    val lastEditedAt: Instant,
    val progressStatus: CompanionProgressStatus,
    val recruitmentStatus: PartyRecruitmentStatus,
    // The party's own plan (its copy), read through GET /parties/{uuid}/plan.
    val planUuid: UUID?,
    val imageState: PartyImageState,
) {
    companion object {
        fun of(post: Post, region: RegionResponse, planUuid: UUID?): GetPartyResponse {
            return GetPartyResponse(
                uuid = post.legacyPartyUuid,
                itinStart = post.itinStart,
                itinFinish = post.itinFinish,
                destination = post.destination,
                region = region,
                place = post.place?.let { PlaceSummaryResponse.of(it) },
                tourContentId = post.tourContentId,
                joined = post.joined,
                capacity = post.capacity,
                name = post.title,
                createdAt = post.createdAt,
                lastEditedAt = post.lastEditedAt,
                progressStatus = post.progressStatus,
                recruitmentStatus = PartyRecruitmentStatus.of(post.status),
                planUuid = planUuid,
                imageState = PartyImageState.INHERITED,
            )
        }
    }
}

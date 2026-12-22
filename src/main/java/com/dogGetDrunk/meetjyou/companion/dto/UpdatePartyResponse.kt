package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.companion.PartyRecruitmentStatus
import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import java.time.Instant
import java.util.UUID

data class UpdatePartyResponse(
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
    val planUuid: UUID?
) {
    companion object {
        fun of(party: Party, region: RegionResponse, planUuid: UUID?): UpdatePartyResponse {
            return UpdatePartyResponse(
                uuid = party.uuid,
                itinStart = party.itinStart,
                itinFinish = party.itinFinish,
                destination = party.destination,
                region = region,
                place = party.place?.let { PlaceSummaryResponse.of(it) },
                tourContentId = party.tourContentId,
                joined = party.joined,
                capacity = party.capacity,
                name = party.name,
                createdAt = party.createdAt,
                lastEditedAt = party.lastEditedAt,
                progressStatus = party.progressStatus,
                recruitmentStatus = party.recruitmentStatus,
                planUuid = planUuid,
            )
        }
    }
}


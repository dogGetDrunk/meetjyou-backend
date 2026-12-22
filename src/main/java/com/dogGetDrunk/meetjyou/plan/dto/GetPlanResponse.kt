package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.place.dto.RegionResponse
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.plan.MarkerFields
import com.dogGetDrunk.meetjyou.plan.Plan
import java.time.Instant
import java.util.UUID

data class GetPlanResponse(
    val uuid: UUID,
    val title: String,
    val itinStart: Instant,
    val itinFinish: Instant,
    val destination: String,
    val centerLat: Double,
    val centerLng: Double,
    val memo: String?,
    val favorite: Boolean,
    // The owner of a personal plan; null for a party's plan, which belongs to no user.
    val userUuid: UUID?,
    val markers: List<MarkerResponse>,
    // Nullable with defaults so a plan without a destination reads the same in every response.
    val region: RegionResponse? = null,
    val place: PlaceSummaryResponse? = null,
    val tourContentId: String? = null,
) {
    companion object {
        fun of(plan: Plan, markers: List<MarkerFields>, region: RegionResponse?) = GetPlanResponse(
            uuid = plan.uuid,
            title = plan.title,
            itinStart = plan.itinStart,
            itinFinish = plan.itinFinish,
            destination = plan.destination,
            centerLat = plan.centerLat,
            centerLng = plan.centerLng,
            memo = plan.memo,
            favorite = plan.favorite,
            userUuid = plan.owner.uuid,
            markers = markers.map { MarkerResponse.of(it) },
            region = region,
            place = plan.place?.let { PlaceSummaryResponse.of(it) },
            tourContentId = plan.tourContentId,
        )

        /** A party's plan: its period is the party's itinerary, and it has no owner, memo or favorite. */
        fun ofParty(
            plan: CompanionPlan,
            party: Party,
            markers: List<MarkerFields>,
            region: RegionResponse?,
        ) = GetPlanResponse(
            uuid = plan.uuid,
            title = plan.title,
            itinStart = party.itinStart,
            itinFinish = party.itinFinish,
            destination = plan.destination,
            centerLat = plan.centerLat,
            centerLng = plan.centerLng,
            memo = null,
            favorite = false,
            userUuid = null,
            markers = markers.map { MarkerResponse.of(it) },
            region = region,
            place = plan.place?.let { PlaceSummaryResponse.of(it) },
            tourContentId = plan.tourContentId,
        )
    }
}

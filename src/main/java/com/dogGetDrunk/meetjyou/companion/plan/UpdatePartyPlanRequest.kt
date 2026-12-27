package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.plan.PlanFields
import com.dogGetDrunk.meetjyou.plan.dto.CreateMarkerRequest
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/**
 * The header of a party's plan. No period, memo or favorite: the period is always the party's
 * itinerary, and memo and favorite belong to a person's own plan.
 */
data class UpdatePartyPlanRequest(
    @field:NotBlank
    @field:Size(max = PlanFields.TITLE_MAX_LENGTH)
    val title: String,
    @field:NotBlank
    @field:Size(max = TravelDestination.NAME_MAX_LENGTH)
    val location: String,
    @field:DecimalMin(CreateMarkerRequest.MIN_LAT)
    @field:DecimalMax(CreateMarkerRequest.MAX_LAT)
    val centerLat: Double,
    @field:DecimalMin(CreateMarkerRequest.MIN_LNG)
    @field:DecimalMax(CreateMarkerRequest.MAX_LNG)
    val centerLng: Double,
    @field:Size(max = Region.CODE_MAX_LENGTH)
    val regionCode: String? = null,
    val placeId: Long? = null,
    // 관광공사 contentid (digits). Exclusive with placeId; shape-checked only (TravelDestinationResolver).
    val tourContentId: String? = null,
)

package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanFields
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class CreatePlanRequest(
    @field:NotBlank
    @field:Size(max = PlanFields.TITLE_MAX_LENGTH)
    val title: String,
    val itinStart: Instant,
    val itinFinish: Instant,
    @field:NotBlank
    @field:Size(max = TravelDestination.NAME_MAX_LENGTH)
    val location: String,
    @field:DecimalMin(CreateMarkerRequest.MIN_LAT)
    @field:DecimalMax(CreateMarkerRequest.MAX_LAT)
    val centerLat: Double,
    @field:DecimalMin(CreateMarkerRequest.MIN_LNG)
    @field:DecimalMax(CreateMarkerRequest.MAX_LNG)
    val centerLng: Double,
    @field:Size(max = Plan.MEMO_MAX_LENGTH)
    val memo: String?,
    @field:Valid
    @field:Size(max = CreateMarkerRequest.MAX_MARKERS)
    val markers: List<CreateMarkerRequest> = emptyList(),
    // Optional while the app still sends only `location`: none → 미지정 region (see TravelDestinationResolver).
    @field:Size(max = Region.CODE_MAX_LENGTH)
    val regionCode: String? = null,
    val placeId: Long? = null,
    // 관광공사 contentid (digits). Exclusive with placeId; shape-checked only (TravelDestinationResolver).
    val tourContentId: String? = null,
) {
    // See CreatePostRequest.isItinStartAfterNow for why @JsonIgnore is required on
    // is-prefixed validator methods, not just @Schema(hidden=true).
    @AssertTrue(message = "일정 종료 시각은 일정 시작 시각 이후여야 합니다.")
    @JsonIgnore
    fun isItinFinishAfterItinStart(): Boolean = itinFinish.isAfter(itinStart)
}

package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerFields
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class CreateMarkerRequest(
    @field:DecimalMin(MIN_LAT)
    @field:DecimalMax(MAX_LAT)
    val lat: Double,
    @field:DecimalMin(MIN_LNG)
    @field:DecimalMax(MAX_LNG)
    val lng: Double,
    val date: Instant,
    @field:Min(MIN_DAY_NUM)
    val dayNum: Int,
    @field:Min(MIN_IDX)
    val idx: Int,
    @field:NotBlank
    @field:Size(max = MarkerFields.PLACE_MAX_LENGTH)
    val place: String,
    @field:Size(max = Marker.MEMO_MAX_LENGTH)
    val memo: String?,
    @field:Schema(description = "가게를 고른 경우 장소 검색 결과의 places[].id. tourContentId와 동시 불가, 둘 다 없으면 자유 입력 이름만")
    val placeId: Long? = null,
    @field:Schema(description = "관광지를 고른 경우 장소 검색 결과의 tourPlaces[].contentId(숫자 1~20자리). placeId와 동시 불가")
    val tourContentId: String? = null,
) {
    companion object {
        // Markers per plan; shared by CreatePlanRequest and ReplaceMarkersRequest.
        const val MAX_MARKERS = 200
        // Coordinate bounds; also used for the plan's map center (CreatePlanRequest, UpdatePlanRequest).
        const val MIN_LAT = "-90.0"
        const val MAX_LAT = "90.0"
        const val MIN_LNG = "-180.0"
        const val MAX_LNG = "180.0"
        const val MIN_DAY_NUM = 1L
        const val MIN_IDX = 0L
    }
}

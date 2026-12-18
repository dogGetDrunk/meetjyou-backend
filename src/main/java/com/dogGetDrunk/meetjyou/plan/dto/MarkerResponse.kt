package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerFields
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

data class MarkerResponse(
    val uuid: UUID,
    val lat: Double,
    val lng: Double,
    val date: Instant,
    val dayNum: Int,
    val idx: Int,
    @field:Schema(description = "자유 입력 장소 이름(전환 기간 동안 필수)")
    val place: String,
    val memo: String?,
    val planUuid: UUID,
    // Nullable with defaults: a marker that points at no store or 관광지 leaves both out.
    @field:Schema(description = "마커가 가리키는 가게(도로명 주소, 영업 여부 active 포함). 가게가 아니면 null")
    val placeDetail: PlaceSummaryResponse? = null,
    @field:Schema(description = "마커가 가리키는 관광지 id. 관광지 주소는 주지 않음(ADR-0004)")
    val tourContentId: String? = null,
) {
    companion object {
        fun of(marker: MarkerFields) = MarkerResponse(
            uuid = marker.uuid,
            lat = marker.lat,
            lng = marker.lng,
            date = marker.date,
            dayNum = marker.dayNum,
            idx = marker.idx,
            place = marker.place,
            // Only a personal plan's marker has a memo (owner-private); a party plan's never does.
            memo = (marker as? Marker)?.memo,
            planUuid = marker.planUuid(),
            placeDetail = marker.placeRef?.let { PlaceSummaryResponse.of(it) },
            tourContentId = marker.tourContentId,
        )
    }
}

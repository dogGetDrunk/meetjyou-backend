package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.place.dto.PlaceSummaryResponse
import com.dogGetDrunk.meetjyou.plan.Marker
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
    // Nullable with defaults: party.planSnapshot stores markers as JSON, and snapshots written before
    // markers referenced places lack these fields.
    @field:Schema(description = "마커가 가리키는 가게(도로명 주소, 영업 여부 active 포함). 가게가 아니면 null")
    val placeDetail: PlaceSummaryResponse? = null,
    @field:Schema(description = "마커가 가리키는 관광지 id. 관광지 주소는 주지 않음(ADR-0004)")
    val tourContentId: String? = null,
) {
    companion object {
        fun of(marker: Marker) = MarkerResponse(
            uuid = marker.uuid,
            lat = marker.lat,
            lng = marker.lng,
            date = marker.date,
            dayNum = marker.dayNum,
            idx = marker.idx,
            place = marker.place,
            memo = marker.memo,
            planUuid = marker.plan.uuid,
            placeDetail = marker.placeRef?.let { PlaceSummaryResponse.of(it) },
            tourContentId = marker.tourContentId,
        )
    }
}

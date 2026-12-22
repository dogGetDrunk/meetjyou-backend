package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.CompanionInfo
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.fasterxml.jackson.annotation.JsonIgnore
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

/**
 * The companion part of a post create or edit: always the whole set, so a partial object is refused
 * instead of leaving some values as they were. "Start not in the past" is checked by the service, since
 * an edit may re-send the start of a trip that already began.
 */
data class CompanionInfoRequest(
    @field:Min(1)
    @field:Max(PartyInfoLimits.MAX_CAPACITY)
    val capacity: Int,
    val itinStart: Instant,
    val itinFinish: Instant,
    @field:NotBlank
    @field:Size(max = TravelDestination.NAME_MAX_LENGTH)
    val location: String,
    @field:Size(max = Region.CODE_MAX_LENGTH)
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
    val planUuid: UUID? = null,
) {
    @AssertTrue(message = "일정 종료 시각은 일정 시작 시각 이후여야 합니다.")
    @Schema(hidden = true)
    @JsonIgnore
    fun isItinFinishAfterItinStart(): Boolean = itinFinish.isAfter(itinStart)

    fun toInfo() = CompanionInfo(
        capacity, itinStart, itinFinish, location, regionCode, placeId, tourContentId, planUuid,
    )

    companion object {
        val FIELD_NAMES: Set<String> = setOf(
            CompanionInfoRequest::capacity.name,
            CompanionInfoRequest::itinStart.name,
            CompanionInfoRequest::itinFinish.name,
            CompanionInfoRequest::location.name,
            CompanionInfoRequest::regionCode.name,
            CompanionInfoRequest::placeId.name,
            CompanionInfoRequest::tourContentId.name,
            CompanionInfoRequest::planUuid.name,
        )
    }
}

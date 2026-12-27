package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.CompanionInfo
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.post.Post
import com.fasterxml.jackson.annotation.JsonIgnore
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

data class CreatePartyRequest(
    @field:Size(max = Post.TITLE_MAX_LENGTH)
    @field:NotBlank
    val name: String,
    @field:Min(1)
    @field:Max(PartyInfoLimits.MAX_CAPACITY)
    val capacity: Int,
    val itinStart: Instant,
    val itinFinish: Instant,
    @field:NotBlank
    @field:Size(max = TravelDestination.NAME_MAX_LENGTH)
    val location: String,
    // Optional while the app still sends only `location`: none → 미지정 region (see TravelDestinationResolver).
    @field:Size(max = Region.CODE_MAX_LENGTH)
    val regionCode: String? = null,
    val placeId: Long? = null,
    // 관광공사 contentid (digits). Exclusive with placeId; shape-checked only (TravelDestinationResolver).
    val tourContentId: String? = null,
    val planUuid: UUID? = null,
) {

    // @JsonIgnore keeps these out of the Idempotency-Key request hash (see CreatePostRequest history:
    // an Instant.now()-dependent property made byte-identical retries hash differently).
    @AssertTrue(message = "일정 시작 시각은 현재 시각 이후여야 합니다. (Buffer = 2 min)")
    @Schema(hidden = true)
    @JsonIgnore
    fun isItinStartAfterNow(): Boolean = !PartyInfoLimits.isStartInPast(itinStart)

    @AssertTrue(message = "일정 종료 시각은 일정 시작 시각 이후여야 합니다.")
    @Schema(hidden = true)
    @JsonIgnore
    fun isItinFinishAfterItinStart(): Boolean = itinFinish.isAfter(itinStart)

    fun toInfo() = CompanionInfo(
        capacity, itinStart, itinFinish, location, regionCode, placeId, tourContentId, planUuid,
    )
}

object PartyInfoLimits {
    const val MAX_CAPACITY = 10L
    private const val START_BUFFER_MINUTES = 2L

    fun isStartInPast(itinStart: Instant): Boolean =
        itinStart.truncatedTo(ChronoUnit.MINUTES)
            .isBefore(Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(START_BUFFER_MINUTES, ChronoUnit.MINUTES))
}

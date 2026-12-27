package com.dogGetDrunk.meetjyou.post.dto

import com.dogGetDrunk.meetjyou.companion.dto.CompanionInfoRequest
import com.dogGetDrunk.meetjyou.post.Post
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonInclude
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID

/**
 * Exactly one of two shapes. [companion]: the post and its companion are made together. [partyUuid]: the
 * old app's second step, which publishes the companion `POST /parties` made; its capacity, itinerary,
 * destination and plan are already there, and the post only chooses whether the plan is shown publicly.
 */
data class CreatePostRequest(
    val partyUuid: UUID? = null,
    @field:Size(max = Post.TITLE_MAX_LENGTH)
    @field:NotBlank
    val title: String,
    @field:Size(max = Post.CONTENT_MAX_LENGTH)
    @field:NotBlank
    val content: String,
    val isInstant: Boolean,
    @field:Valid
    val companionSpec: CompanionSpec?,
    // Absent means public. Left out of the request hash while absent, for the same reason as companion.
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    val isPublic: Boolean? = null,
    val isPlanPublic: Boolean? = null,
    // Left out of the Idempotency-Key request hash while absent, so an old-shape body keeps its hash and a
    // retry of a create recorded before this field existed still matches.
    @field:Valid
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    val companion: CompanionInfoRequest? = null,
) {
    @AssertTrue(message = "partyUuid와 companion 중 정확히 하나를 보내야 합니다.")
    @Schema(hidden = true)
    @JsonIgnore
    fun isExactlyOneTarget(): Boolean = (partyUuid == null) != (companion == null)
}

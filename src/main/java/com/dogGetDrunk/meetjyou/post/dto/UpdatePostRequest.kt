package com.dogGetDrunk.meetjyou.post.dto

import com.dogGetDrunk.meetjyou.companion.dto.CompanionInfoRequest
import com.dogGetDrunk.meetjyou.post.Post
import com.fasterxml.jackson.annotation.JsonAnySetter
import com.fasterxml.jackson.annotation.JsonIgnore
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** [companion] replaces the companion's info as a whole; without it only the post's own fields change. */
data class UpdatePostRequest(
    @field:Size(max = Post.TITLE_MAX_LENGTH)
    @field:NotBlank
    val title: String,
    @field:Size(max = Post.CONTENT_MAX_LENGTH)
    @field:NotBlank
    val content: String,
    val isInstant: Boolean,
    @field:Valid
    val companionSpec: CompanionSpec?,
    // Absent keeps the stored value: an app that does not know it must not publish a private post.
    val isPublic: Boolean? = null,
    val isPlanPublic: Boolean? = null,
    @field:Valid
    val companion: CompanionInfoRequest? = null,
) {
    private val misplacedFields = mutableSetOf<String>()

    // Unknown keys are ignored everywhere, but a companion field next to the title would then answer 200
    // with nothing changed, so those names are remembered and refused.
    @JsonAnySetter
    fun rememberMisplaced(name: String, @Suppress("UNUSED_PARAMETER") value: Any?) {
        if (name in CompanionInfoRequest.FIELD_NAMES) misplacedFields += name
    }

    @AssertTrue(message = "정원, 일정, 여행지, 계획서는 companion 객체 안에 보내야 합니다.")
    @Schema(hidden = true)
    @JsonIgnore
    fun isCompanionInfoNested(): Boolean = misplacedFields.isEmpty()
}

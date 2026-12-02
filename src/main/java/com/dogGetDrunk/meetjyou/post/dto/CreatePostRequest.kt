package com.dogGetDrunk.meetjyou.post.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID

// A post is attached to an existing party by its current host. Capacity, itinerary, destination and
// plan come from the party; the post only chooses whether the party's plan is shown publicly.
data class CreatePostRequest(
    val partyUuid: UUID,
    @field:Size(max = 20)
    @field:NotBlank
    val title: String,
    @field:Size(max = 500)
    @field:NotBlank
    val content: String,
    val isInstant: Boolean,
    @field:Valid
    val companionSpec: CompanionSpec?,
    val isPlanPublic: Boolean? = null,
)

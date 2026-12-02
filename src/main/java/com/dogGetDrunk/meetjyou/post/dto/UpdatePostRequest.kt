package com.dogGetDrunk.meetjyou.post.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

// Party values (capacity, itinerary, destination, plan) change only through the party-info update.
data class UpdatePostRequest(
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

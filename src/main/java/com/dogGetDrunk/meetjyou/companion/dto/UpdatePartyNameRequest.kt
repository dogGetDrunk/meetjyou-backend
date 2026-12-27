package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.post.Post
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UpdatePartyNameRequest(
    @field:Size(max = Post.TITLE_MAX_LENGTH)
    @field:NotBlank
    val name: String,
)

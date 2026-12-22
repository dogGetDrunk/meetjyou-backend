package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.Party
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UpdatePartyNameRequest(
    @field:Size(max = Party.NAME_MAX_LENGTH)
    @field:NotBlank
    val name: String,
)

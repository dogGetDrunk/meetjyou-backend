package com.dogGetDrunk.meetjyou.companion.dto

import jakarta.validation.constraints.Size

data class JoinPartyRequest(
    @field:Size(max = 500) val applicationNote: String? = null,
)

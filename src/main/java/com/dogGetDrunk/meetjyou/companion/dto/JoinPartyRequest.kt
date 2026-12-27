package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import jakarta.validation.constraints.Size

data class JoinPartyRequest(
    @field:Size(max = CompanionApplication.NOTE_MAX_LENGTH) val applicationNote: String? = null,
)

package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import jakarta.validation.constraints.Size

/** Overwrites the party plan's notice; null, empty or blank clears it. */
data class UpdatePartyNoticeRequest(
    @field:Size(max = CompanionPlan.NOTICE_MAX_LENGTH)
    val content: String?,
)

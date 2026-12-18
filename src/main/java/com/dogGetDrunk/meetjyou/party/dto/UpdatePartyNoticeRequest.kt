package com.dogGetDrunk.meetjyou.party.dto

import com.dogGetDrunk.meetjyou.party.plan.PartyPlan
import jakarta.validation.constraints.Size

/** Overwrites the party plan's notice; null, empty or blank clears it. */
data class UpdatePartyNoticeRequest(
    @field:Size(max = PartyPlan.NOTICE_MAX_LENGTH)
    val content: String?,
)

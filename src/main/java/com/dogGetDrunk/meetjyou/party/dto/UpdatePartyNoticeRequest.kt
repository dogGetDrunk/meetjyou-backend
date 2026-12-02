package com.dogGetDrunk.meetjyou.party.dto

import com.dogGetDrunk.meetjyou.party.Party
import jakarta.validation.constraints.Size

/** Overwrites the party notice; null, empty or blank clears it. */
data class UpdatePartyNoticeRequest(
    @field:Size(max = Party.NOTICE_MAX_LENGTH)
    val content: String?,
)

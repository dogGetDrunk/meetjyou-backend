package com.dogGetDrunk.meetjyou.companion.dto

import java.util.UUID

data class JoinPartyResponse(
    val partyUuid: UUID,
    val status: String,
)

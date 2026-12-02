package com.dogGetDrunk.meetjyou.party.dto

import com.dogGetDrunk.meetjyou.party.Party
import java.util.UUID

data class PartyNoticeResponse(
    val partyUuid: UUID,
    val content: String?,
) {
    companion object {
        fun of(party: Party) = PartyNoticeResponse(partyUuid = party.uuid, content = party.notice)
    }
}

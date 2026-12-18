package com.dogGetDrunk.meetjyou.party.dto

import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.plan.PartyPlan
import java.util.UUID

data class PartyNoticeResponse(
    val partyUuid: UUID,
    val content: String?,
) {
    companion object {
        fun of(party: Party, partyPlan: PartyPlan) =
            PartyNoticeResponse(partyUuid = party.uuid, content = partyPlan.notice)
    }
}

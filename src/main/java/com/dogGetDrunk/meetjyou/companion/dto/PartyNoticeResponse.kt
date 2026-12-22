package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import java.util.UUID

data class PartyNoticeResponse(
    val partyUuid: UUID,
    val content: String?,
) {
    companion object {
        fun of(party: Party, companionPlan: CompanionPlan) =
            PartyNoticeResponse(partyUuid = party.uuid, content = companionPlan.notice)
    }
}

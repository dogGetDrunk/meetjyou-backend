package com.dogGetDrunk.meetjyou.companion.dto

import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.post.Post
import java.util.UUID

data class PartyNoticeResponse(
    val partyUuid: UUID,
    val content: String?,
) {
    companion object {
        fun of(post: Post, companionPlan: CompanionPlan) =
            PartyNoticeResponse(partyUuid = post.legacyPartyUuid, content = companionPlan.notice)
    }
}

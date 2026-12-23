package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.post.Post
import java.util.UUID

/** Who reads the plan copy and its notice: a JOINED member, or anyone while the post shows its plan. */
fun CompanionMemberRepository.canViewPlan(post: Post, viewerUuid: UUID): Boolean =
    post.showsPlan ||
        findByPostLegacyPartyUuidAndUserUuid(post.legacyPartyUuid, viewerUuid)?.isActiveMember() == true

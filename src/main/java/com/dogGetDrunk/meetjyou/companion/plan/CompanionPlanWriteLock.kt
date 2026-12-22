package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Takes the locks a party plan write needs, inside the caller's transaction. The post row first, as
 * every party write does (completion takes the same lock, so no write lands on a completed party), then
 * the party plan row: writes queue in the order post → party plan.
 */
@Component
class CompanionPlanWriteLock(
    private val postRepository: PostRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val companionPlanRepository: CompanionPlanRepository,
    private val currentUserProvider: CurrentUserProvider,
) {
    // Non-host 403 before completed 409, like the other party writes.
    fun acquire(partyUuid: UUID): Pair<Post, CompanionPlan> {
        val post = lockAsCurrentHost(partyUuid)
        post.requireNotCompleted()
        val companionPlan = companionPlanRepository.findForUpdateByPartyUuid(partyUuid)
            ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        return post to companionPlan
    }

    private fun lockAsCurrentHost(partyUuid: UUID): Post {
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val userUuid = currentUserProvider.uuid
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        return post
    }
}

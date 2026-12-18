package com.dogGetDrunk.meetjyou.party.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Takes the locks a party plan write needs, inside the caller's transaction. The party row first, as
 * every party write does (completion takes the same lock, so no write lands on a completed party), then
 * the party plan row: writes queue in the order party → party plan.
 */
@Component
class PartyPlanWriteLock(
    private val partyRepository: PartyRepository,
    private val userPartyRepository: UserPartyRepository,
    private val partyPlanRepository: PartyPlanRepository,
    private val currentUserProvider: CurrentUserProvider,
) {
    // Non-host 403 before completed 409, like the other party writes.
    fun acquire(partyUuid: UUID): Pair<Party, PartyPlan> {
        val party = lockAsCurrentHost(partyUuid)
        party.requireNotCompleted()
        val partyPlan = partyPlanRepository.findForUpdateByPartyUuid(partyUuid)
            ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        return party to partyPlan
    }

    private fun lockAsCurrentHost(partyUuid: UUID): Party {
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        return party
    }
}

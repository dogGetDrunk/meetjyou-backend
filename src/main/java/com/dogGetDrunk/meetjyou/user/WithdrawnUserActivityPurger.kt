package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * Purge step for party and plan data. Withdrawal already left every party and deleted the user's
 * pending applications, so what remains are decided applications and left or banned memberships:
 * all of them go.
 * A plan goes only when no party or post links it; plans of completed parties stay until the team
 * decides on them.
 */
@Component
class WithdrawnUserActivityPurger(
    private val partyApplicationRepository: PartyApplicationRepository,
    private val userPartyRepository: UserPartyRepository,
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
) {
    private val log = LoggerFactory.getLogger(WithdrawnUserActivityPurger::class.java)

    /** Runs inside the purge transaction, so a failure rolls back the whole purge of these users. */
    @Transactional(propagation = Propagation.MANDATORY)
    fun deletePartyRecordsAndUnlinkedPlans(userIds: Collection<Long>) {
        partyApplicationRepository.deleteAllByApplicantIdIn(userIds)
        userPartyRepository.deleteAllByUserIdIn(userIds)
        val planIds = planRepository.findUnlinkedIdsByOwnerIdIn(userIds)
        if (planIds.isEmpty()) return
        markerRepository.deleteAllByPlanIdIn(planIds)
        planRepository.deleteAllByIdIn(planIds)
        log.info("Deleted unlinked plans of purged users. count={}", planIds.size)
    }
}

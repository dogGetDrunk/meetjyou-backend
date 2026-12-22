package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * Purge step for party and plan data. Withdrawal already left every party and deleted the user's
 * pending applications, so what remains are decided applications and left or banned memberships:
 * all of them go, and so do the user's own plans: a party never links one (it keeps its own copy).
 */
@Component
class WithdrawnUserActivityPurger(
    private val companionApplicationRepository: CompanionApplicationRepository,
    private val companionMemberRepository: CompanionMemberRepository,
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
) {
    private val log = LoggerFactory.getLogger(WithdrawnUserActivityPurger::class.java)

    /** Runs inside the purge transaction, so a failure rolls back the whole purge of these users. */
    @Transactional(propagation = Propagation.MANDATORY)
    fun deletePartyRecordsAndPlans(userIds: Collection<Long>) {
        companionApplicationRepository.deleteAllByApplicantIdIn(userIds)
        companionMemberRepository.deleteAllByUserIdIn(userIds)
        val planIds = planRepository.findIdsByOwnerIdIn(userIds)
        if (planIds.isEmpty()) return
        markerRepository.deleteAllByPlanIdIn(planIds)
        planRepository.deleteAllByIdIn(planIds)
        log.info("Deleted plans of purged users. count={}", planIds.size)
    }
}

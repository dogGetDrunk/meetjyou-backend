package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanCopy
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * G5: when a host hands a party over, the party's plan, if it is the leaving host's, is replaced by
 * a copy for the new host cut to the party's days ([PlanCopy]). Party and post then point at the
 * copy (post visibility kept); no shared day → both lose the plan. The original stays with its owner.
 */
@Component
class PartyPlanHandover(
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
) {
    private val log = LoggerFactory.getLogger(PartyPlanHandover::class.java)

    class Handover(val party: Party, val newHost: User, val post: Post?)

    fun handOver(leaver: User, handovers: Collection<Handover>) {
        // party.plan?.id reads the proxy's id without loading the plan.
        val planIds = handovers.mapNotNull { it.party.plan?.id }
        if (planIds.isEmpty()) return
        val ownPlans = planRepository.findAllWithPlaceByIdIn(planIds)
            .filter { it.owner.id == leaver.id }
            .associateBy { it.id }
        if (ownPlans.isEmpty()) return
        val markersByPlan = markerRepository.findAllByPlan_UuidInOrderByDayNumAscIdxAsc(ownPlans.values.map { it.uuid })
            .groupBy { it.plan.id }
        val copies = handovers.mapNotNull { handover ->
            val source = handover.party.plan?.let { ownPlans[it.id] } ?: return@mapNotNull null
            val cut = PlanPartyWindow.cut(
                GetPlanResponse.of(source, markersByPlan[source.id].orEmpty(), null),
                handover.party.itinStart,
                handover.party.itinFinish,
            )
            handover to cut?.let { PlanCopy.forNewHost(source, it, handover.newHost) }
        }
        saveAndLink(copies)
    }

    private fun saveAndLink(copies: List<Pair<Handover, PlanCopy.Result?>>) {
        val results = copies.mapNotNull { it.second }
        planRepository.saveAll(results.map { it.plan })
        markerRepository.saveAll(results.flatMap { it.markers })
        copies.forEach { (handover, copy) -> link(handover, copy?.plan) }
    }

    private fun link(handover: Handover, plan: Plan?) {
        handover.party.plan = plan
        handover.post?.followPartyPlan(plan, null)
        log.info(
            "Party plan handed over. partyUuid={}, newHostUuid={}, planUuid={}",
            handover.party.uuid, handover.newHost.uuid, plan?.uuid,
        )
    }
}

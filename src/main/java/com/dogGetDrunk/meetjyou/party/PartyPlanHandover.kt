package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.place.PlaceRepository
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
 * When a host hands a party over, the party's plan, if it is the leaving host's, is replaced by a copy
 * for the new host of what the party saw ([PlanPartyWindow.cut], [PlanCopy]). Party and post then point
 * at the copy (post visibility kept). A plan sharing no day with the party gives an empty copy over the
 * party's days, the same empty plan members saw. The original stays with its owner.
 */
@Component
class PartyPlanHandover(
    private val planRepository: PlanRepository,
    private val markerRepository: MarkerRepository,
    private val placeRepository: PlaceRepository,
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
            // The cut carries store summaries only. A reference needs no query: the stores were already
            // loaded with the markers, and the persistence context hands back those same entities.
            handover to PlanCopy.forNewHost(source, cut, handover.newHost, placeRepository::getReferenceById)
        }
        saveAndLink(copies)
    }

    private fun saveAndLink(copies: List<Pair<Handover, PlanCopy.Result>>) {
        val results = copies.map { it.second }
        planRepository.saveAll(results.map { it.plan })
        markerRepository.saveAll(results.flatMap { it.markers })
        copies.forEach { (handover, copy) -> link(handover, copy.plan) }
    }

    private fun link(handover: Handover, plan: Plan) {
        handover.party.plan = plan
        handover.post?.followPartyPlan(plan, null)
        log.info(
            "Party plan handed over. partyUuid={}, newHostUuid={}, planUuid={}",
            handover.party.uuid, handover.newHost.uuid, plan.uuid,
        )
    }
}

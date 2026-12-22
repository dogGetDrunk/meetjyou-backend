package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Creates and removes a party's own plan. Callers hold the post row lock and have checked that the
 * source is the caller's own personal plan.
 */
@Component
class CompanionPlanLinker(
    private val markerRepository: MarkerRepository,
    private val placeRepository: PlaceRepository,
    private val companionPlanRepository: CompanionPlanRepository,
    private val companionPlanMarkerRepository: CompanionPlanMarkerRepository,
) {
    private val log = LoggerFactory.getLogger(CompanionPlanLinker::class.java)

    /**
     * Copies [source] into [party] over the party's current itinerary. The source and its markers are read
     * in this transaction's snapshot, so a concurrent marker replace on the source is seen whole or not at
     * all; the source is never written.
     */
    fun copyInto(post: Post, source: Plan): CompanionPlan {
        val markers = markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(source.uuid)
        val cut = PlanPartyWindow.cut(GetPlanResponse.of(source, markers, null), post.itinStart, post.itinFinish)
        // The cut carries store summaries only. A reference needs no query: the stores were already loaded
        // with the markers, and the persistence context hands back those same entities.
        val copy = PlanCopy.toParty(source, cut, post, placeRepository::getReferenceById)
        companionPlanRepository.save(copy.plan)
        companionPlanMarkerRepository.saveAll(copy.markers)
        log.info(
            "Party plan copied. partyUuid={}, sourcePlanUuid={}, companionPlanUuid={}, markers={}",
            post.legacyPartyUuid, source.uuid, copy.plan.uuid, copy.markers.size,
        )
        return copy.plan
    }

    /** Removes a party's plan when the host unlinks it or links another one. */
    fun remove(companionPlan: CompanionPlan) {
        companionPlanMarkerRepository.deleteAllByCompanionPlan(companionPlan)
        companionPlanRepository.delete(companionPlan)
        // Flushed now: a copy saved next for the same party would otherwise hit uk_companion_plan_post first.
        companionPlanRepository.flush()
        log.info(
            "Party plan removed. partyUuid={}, companionPlanUuid={}",
            companionPlan.post.legacyPartyUuid,
            companionPlan.uuid,
        )
    }
}

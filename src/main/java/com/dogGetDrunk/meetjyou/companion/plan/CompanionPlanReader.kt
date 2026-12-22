package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Reads of a party's own plan shared by the party and post services. A party has no link to its plan
 * (the plan points at the party), so lists go through [planUuidsByPostId], one query per page.
 */
@Component
class CompanionPlanReader(
    private val companionPlanRepository: CompanionPlanRepository,
    private val companionPlanMarkerRepository: CompanionPlanMarkerRepository,
    private val regionCatalog: RegionCatalog,
) {
    fun find(partyUuid: UUID): CompanionPlan? = companionPlanRepository.findByPostLegacyPartyUuid(partyUuid)

    fun exists(partyUuid: UUID): Boolean = companionPlanRepository.existsByPostLegacyPartyUuid(partyUuid)

    fun planUuidsByPostId(parties: Collection<Post>): Map<Long, UUID> {
        if (parties.isEmpty()) return emptyMap()
        return companionPlanRepository.findAllByPostIdIn(parties.map { it.id }).associate { it.post.id to it.uuid }
    }

    fun plansByPostId(parties: Collection<Post>): Map<Long, CompanionPlan> {
        if (parties.isEmpty()) return emptyMap()
        return companionPlanRepository.findAllByPostIdIn(parties.map { it.id }).associateBy { it.post.id }
    }

    /** The whole plan with its markers, before any cut to the party's days. */
    fun response(post: Post, companionPlan: CompanionPlan): GetPlanResponse {
        val markers = companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlan.uuid)
        return GetPlanResponse.ofParty(companionPlan, post, markers, regionCatalog.response(companionPlan.regionCode))
    }

    /** List form: no markers (they carry store summaries; the app opens the plan through the party). */
    fun listedResponse(post: Post, companionPlan: CompanionPlan): GetPlanResponse =
        GetPlanResponse.ofParty(companionPlan, post, emptyList(), regionCatalog.response(companionPlan.regionCode))
}

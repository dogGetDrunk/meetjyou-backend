package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Reads of a party's own plan shared by the party and post services. A party has no link to its plan
 * (the plan points at the party), so lists go through [planUuidsByPartyId], one query per page.
 */
@Component
class CompanionPlanReader(
    private val companionPlanRepository: CompanionPlanRepository,
    private val companionPlanMarkerRepository: CompanionPlanMarkerRepository,
    private val regionCatalog: RegionCatalog,
) {
    fun find(partyUuid: UUID): CompanionPlan? = companionPlanRepository.findByPartyUuid(partyUuid)

    fun exists(partyUuid: UUID): Boolean = companionPlanRepository.existsByPartyUuid(partyUuid)

    fun planUuidsByPartyId(parties: Collection<Party>): Map<Long, UUID> {
        if (parties.isEmpty()) return emptyMap()
        return companionPlanRepository.findAllByPartyIdIn(parties.map { it.id }).associate { it.party.id to it.uuid }
    }

    fun plansByPartyId(parties: Collection<Party>): Map<Long, CompanionPlan> {
        if (parties.isEmpty()) return emptyMap()
        return companionPlanRepository.findAllByPartyIdIn(parties.map { it.id }).associateBy { it.party.id }
    }

    /** The whole plan with its markers, before any cut to the party's days. */
    fun response(party: Party, companionPlan: CompanionPlan): GetPlanResponse {
        val markers = companionPlanMarkerRepository.findAllByCompanionPlanUuidOrderByDayNumAscIdxAsc(companionPlan.uuid)
        return GetPlanResponse.ofParty(companionPlan, party, markers, regionCatalog.response(companionPlan.regionCode))
    }

    /** List form: no markers (they carry store summaries; the app opens the plan through the party). */
    fun listedResponse(party: Party, companionPlan: CompanionPlan): GetPlanResponse =
        GetPlanResponse.ofParty(companionPlan, party, emptyList(), regionCatalog.response(companionPlan.regionCode))
}

package com.dogGetDrunk.meetjyou.party.plan

import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Reads of a party's own plan shared by the party and post services. A party has no link to its plan
 * (the plan points at the party), so lists go through [planUuidsByPartyId], one query per page.
 */
@Component
class PartyPlanReader(
    private val partyPlanRepository: PartyPlanRepository,
    private val partyPlanMarkerRepository: PartyPlanMarkerRepository,
    private val regionCatalog: RegionCatalog,
) {
    fun find(partyUuid: UUID): PartyPlan? = partyPlanRepository.findByParty_Uuid(partyUuid)

    fun exists(partyUuid: UUID): Boolean = partyPlanRepository.existsByParty_Uuid(partyUuid)

    fun planUuidsByPartyId(parties: Collection<Party>): Map<Long, UUID> {
        if (parties.isEmpty()) return emptyMap()
        return partyPlanRepository.findAllByParty_IdIn(parties.map { it.id }).associate { it.party.id to it.uuid }
    }

    fun plansByPartyId(parties: Collection<Party>): Map<Long, PartyPlan> {
        if (parties.isEmpty()) return emptyMap()
        return partyPlanRepository.findAllByParty_IdIn(parties.map { it.id }).associateBy { it.party.id }
    }

    /** The whole plan with its markers, before any cut to the party's days. */
    fun response(party: Party, partyPlan: PartyPlan): GetPlanResponse {
        val markers = partyPlanMarkerRepository.findAllByPartyPlan_UuidOrderByDayNumAscIdxAsc(partyPlan.uuid)
        return GetPlanResponse.ofParty(partyPlan, party, markers, regionCatalog.response(partyPlan.regionCode))
    }

    /** List form: no markers (they carry store summaries; the app opens the plan through the party). */
    fun listedResponse(party: Party, partyPlan: PartyPlan): GetPlanResponse =
        GetPlanResponse.ofParty(partyPlan, party, emptyList(), regionCatalog.response(partyPlan.regionCode))
}

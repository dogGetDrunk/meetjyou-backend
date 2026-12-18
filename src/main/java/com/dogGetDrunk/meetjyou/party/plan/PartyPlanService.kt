package com.dogGetDrunk.meetjyou.party.plan

import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.MarkerFactory
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.CreateMarkerRequest
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Writes to a party's own plan. Only the party's current host writes, and never on a completed party
 * ([PartyPlanWriteLock]).
 */
@Service
class PartyPlanService(
    private val writeLock: PartyPlanWriteLock,
    private val partyPlanMarkerRepository: PartyPlanMarkerRepository,
    private val partyPlanReader: PartyPlanReader,
    private val travelDestinationResolver: TravelDestinationResolver,
) {
    private val log = LoggerFactory.getLogger(PartyPlanService::class.java)

    @Transactional
    fun updatePlan(partyUuid: UUID, request: UpdatePartyPlanRequest): GetPlanResponse {
        val (party, partyPlan) = writeLock.acquire(partyUuid)
        val travelDestination = travelDestinationResolver.resolve(
            request.regionCode, request.placeId, request.tourContentId, partyPlan.travelDestination(),
        )
        partyPlan.title = request.title
        partyPlan.destination = request.location
        partyPlan.centerLat = request.centerLat
        partyPlan.centerLng = request.centerLng
        partyPlan.applyTravelDestination(travelDestination)

        log.info("Party plan updated. partyUuid={}, planUuid={}", partyUuid, partyPlan.uuid)
        return PlanPartyWindow.cut(partyPlanReader.response(party, partyPlan), party.itinStart, party.itinFinish)
    }

    /**
     * Stores exactly the requested markers, so markers hidden by a shorter party itinerary are gone after a
     * replace. A `memo` in the request is ignored: a party plan has none.
     */
    @Transactional
    fun replaceMarkers(partyUuid: UUID, requests: List<CreateMarkerRequest>): List<MarkerResponse> {
        val (_, partyPlan) = writeLock.acquire(partyUuid)
        // Built (and validated) before the delete: a rejected list leaves the stored markers as they were.
        val markers = MarkerFactory.build(requests, travelDestinationResolver) { buildMarker(it, partyPlan) }
        partyPlanMarkerRepository.deleteAllByPartyPlan(partyPlan)
        partyPlanMarkerRepository.saveAll(markers)

        log.info("Party plan markers replaced. partyUuid={}, count={}", partyUuid, markers.size)
        return markers.sortedWith(compareBy({ it.dayNum }, { it.idx })).map { MarkerResponse.of(it) }
    }

    private fun buildMarker(request: CreateMarkerRequest, partyPlan: PartyPlan) = PartyPlanMarker(
        lat = request.lat,
        lng = request.lng,
        date = request.date,
        dayNum = request.dayNum,
        idx = request.idx,
        place = request.place,
        partyPlan = partyPlan,
    )
}

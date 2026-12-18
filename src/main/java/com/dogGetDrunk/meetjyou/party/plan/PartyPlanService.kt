package com.dogGetDrunk.meetjyou.party.plan

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.MarkerFactory
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.CreateMarkerRequest
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Writes to a party's own plan. Only the party's current host writes, and never on a completed party.
 * The party row is locked first, as every party write does (completion takes the same lock), then the
 * party plan row, so writes queue in the order party → party plan.
 */
@Service
class PartyPlanService(
    private val partyRepository: PartyRepository,
    private val userPartyRepository: UserPartyRepository,
    private val partyPlanRepository: PartyPlanRepository,
    private val partyPlanMarkerRepository: PartyPlanMarkerRepository,
    private val partyPlanReader: PartyPlanReader,
    private val currentUserProvider: CurrentUserProvider,
    private val travelDestinationResolver: TravelDestinationResolver,
) {
    private val log = LoggerFactory.getLogger(PartyPlanService::class.java)

    @Transactional
    fun updatePlan(partyUuid: UUID, request: UpdatePartyPlanRequest): GetPlanResponse {
        val (party, partyPlan) = lockForWrite(partyUuid)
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
        val (_, partyPlan) = lockForWrite(partyUuid)
        // Built (and validated) before the delete: a rejected list leaves the stored markers as they were.
        val markers = MarkerFactory.build(requests, travelDestinationResolver) { buildMarker(it, partyPlan) }
        partyPlanMarkerRepository.deleteAllByPartyPlan(partyPlan)
        partyPlanMarkerRepository.saveAll(markers)

        log.info("Party plan markers replaced. partyUuid={}, count={}", partyUuid, markers.size)
        return markers.sortedWith(compareBy({ it.dayNum }, { it.idx })).map { MarkerResponse.of(it) }
    }

    // Non-host 403 before completed 409, like the other party writes.
    private fun lockForWrite(partyUuid: UUID): Pair<Party, PartyPlan> {
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership?.isCurrentHost() != true) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        party.requireNotCompleted()
        val partyPlan = partyPlanRepository.findForUpdateByParty_Uuid(partyUuid)
            ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        return party to partyPlan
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

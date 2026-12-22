package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse

/**
 * The party's own plan built from a host's personal plan at the moment it is linked (83rd weekly meeting,
 * item 5). It takes what the party sees of the source ([com.dogGetDrunk.meetjyou.plan.PlanPartyWindow.cut]):
 * only the markers on the party's dates, numbered from the party's first day. No plan or place memo comes
 * along: those are the owner's private notes. Afterwards the two never affect each other.
 */
object PlanCopy {
    class Result(val plan: CompanionPlan, val markers: List<CompanionPlanMarker>)

    fun toParty(source: Plan, cut: GetPlanResponse, party: Party, placeOf: (Long) -> Place): Result {
        val plan = CompanionPlan(
            title = source.title,
            destination = source.destination,
            centerLat = source.centerLat,
            centerLng = source.centerLng,
            party = party,
        )
        plan.applyTravelDestination(source.travelDestination())
        val markers = cut.markers.map {
            val marker = CompanionPlanMarker(
                lat = it.lat,
                lng = it.lng,
                date = it.date,
                dayNum = it.dayNum,
                idx = it.idx,
                place = it.place,
                companionPlan = plan,
            )
            marker.pointAt(it.placeDetail?.let { place -> placeOf(place.id) }, it.tourContentId)
            marker
        }
        return Result(plan, markers)
    }
}

package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.user.User

/**
 * The plan a new host receives when the previous host leaves: built from what the party already saw
 * ([PlanPartyWindow.cut]), owned by the new host, without the plan memo and without the place memos
 * (human decision 2026-12-03). It takes the cut's period (the party's itinerary) and its dayNums, which
 * count from that period's first day, so the copy numbers its days from its own start date and its
 * owner sees the same day numbers as the members. Markers keep the place they point at; [placeOf] turns a
 * store id from the cut back into the row to reference. The source plan stays untouched with its owner.
 */
object PlanCopy {
    class Result(val plan: Plan, val markers: List<Marker>)

    fun forNewHost(source: Plan, cut: GetPlanResponse, newOwner: User, placeOf: (Long) -> Place): Result {
        val plan = Plan(
            title = source.title,
            itinStart = cut.itinStart,
            itinFinish = cut.itinFinish,
            destination = source.destination,
            centerLat = source.centerLat,
            centerLng = source.centerLng,
            memo = null,
            owner = newOwner,
        )
        plan.applyTravelDestination(source.travelDestination())
        val markers = cut.markers.map {
            Marker(
                lat = it.lat,
                lng = it.lng,
                date = it.date,
                dayNum = it.dayNum,
                idx = it.idx,
                place = it.place,
                memo = null,
                plan = plan,
                placeRef = it.placeDetail?.let { place -> placeOf(place.id) },
                tourContentId = it.tourContentId,
            )
        }
        return Result(plan, markers)
    }
}

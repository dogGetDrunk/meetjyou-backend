package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.user.User

/**
 * The plan a new host receives when the previous host leaves (G5): built from what the party
 * already saw ([PlanPartyWindow.cut]), owned by the new host, without the plan memo and without the
 * place memos (human decision 2026-12-03). The source plan stays untouched with its owner.
 */
object PlanCopy {
    class Result(val plan: Plan, val markers: List<Marker>)

    fun forNewHost(source: Plan, cut: GetPlanResponse, newOwner: User): Result {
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
            )
        }
        return Result(plan, markers)
    }
}

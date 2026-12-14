package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.place.PlaceRefInput
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.dto.CreateMarkerRequest

/** Builds a plan's markers from a create or replace request; shared so both paths check places alike. */
object MarkerFactory {
    /** Resolves every place reference first: a rejected list builds nothing. */
    fun build(plan: Plan, requests: List<CreateMarkerRequest>, resolver: TravelDestinationResolver): List<Marker> {
        val refs = resolver.resolveRefs(requests.map { PlaceRefInput(it.placeId, it.tourContentId) })
        return requests.zip(refs) { req, ref ->
            val marker = Marker(
                lat = req.lat,
                lng = req.lng,
                date = req.date,
                dayNum = req.dayNum,
                idx = req.idx,
                place = req.place,
                memo = req.memo,
                plan = plan,
            )
            marker.pointAt(ref.place, ref.tourContentId)
            marker
        }
    }
}

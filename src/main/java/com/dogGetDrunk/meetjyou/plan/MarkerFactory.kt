package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.place.PlaceRefInput
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.plan.dto.CreateMarkerRequest

/**
 * Builds markers from a create or replace request, for a personal plan and for a party's plan alike, so
 * both check places the same way. Only the entity differs; [create] makes it from one request.
 */
object MarkerFactory {
    /** Resolves every place reference first: a rejected list builds nothing. */
    fun <T : MarkerFields> build(
        requests: List<CreateMarkerRequest>,
        resolver: TravelDestinationResolver,
        create: (CreateMarkerRequest) -> T,
    ): List<T> {
        val refs = resolver.resolveRefs(requests.map { PlaceRefInput(it.placeId, it.tourContentId) })
        return requests.zip(refs) { req, ref ->
            val marker = create(req)
            marker.pointAt(ref.place, ref.tourContentId)
            marker
        }
    }

    fun build(plan: Plan, requests: List<CreateMarkerRequest>, resolver: TravelDestinationResolver): List<Marker> =
        build(requests, resolver) {
            Marker(
                lat = it.lat,
                lng = it.lng,
                date = it.date,
                dayNum = it.dayNum,
                idx = it.idx,
                place = it.place,
                memo = it.memo,
                plan = plan,
            )
        }
}

package com.dogGetDrunk.meetjyou.party.plan

import com.dogGetDrunk.meetjyou.plan.MarkerFields
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import java.time.Instant
import java.util.UUID

/** A marker of a [PartyPlan]. No memo: the party shares its notes through the party notice. */
@Entity
@Suppress("LongParameterList") // the marker's own columns, as on Marker
class PartyPlanMarker(
    lat: Double,
    lng: Double,
    date: Instant,
    dayNum: Int,
    idx: Int,
    place: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_plan_id", nullable = false)
    val partyPlan: PartyPlan,
) : MarkerFields(lat, lng, date, dayNum, idx, place) {
    override fun planUuid(): UUID = partyPlan.uuid
}

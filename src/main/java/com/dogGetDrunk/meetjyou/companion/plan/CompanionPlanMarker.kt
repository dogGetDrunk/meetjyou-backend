package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.plan.MarkerFields
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.Check
import java.time.Instant
import java.util.UUID

/** A marker of a [CompanionPlan]. No memo: the party shares its notes through the party notice. */
@Entity
// Same rule as the migration (V60), so the H2 schema built from the entities rejects what MySQL rejects.
@Table(name = "party_plan_marker")
@Check(name = "chk_party_plan_marker_single_place", constraints = "place_id IS NULL OR tour_content_id IS NULL")
@Suppress("LongParameterList") // the marker's own columns, as on Marker
class CompanionPlanMarker(
    lat: Double,
    lng: Double,
    date: Instant,
    dayNum: Int,
    idx: Int,
    place: String,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_plan_id", nullable = false)
    val companionPlan: CompanionPlan,
) : MarkerFields(lat, lng, date, dayNum, idx, place) {
    override fun planUuid(): UUID = companionPlan.uuid
}

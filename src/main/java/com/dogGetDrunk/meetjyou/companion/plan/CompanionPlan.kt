package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.plan.PlanFields
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.Check

/**
 * The party's own travel plan, part of the party aggregate (83rd weekly meeting, item 5): copied from a
 * host's personal plan when it is linked, then independent of it. Every rule about it is the party's
 * (current host edits, completed party is read-only, deleted with the party), so it is not a personal
 * `Plan` row and no personal plan route can reach it. Its period is always the party's itinerary; it has
 * no memo and no favorite.
 */
@Entity
@Table(
    name = "party_plan",
    uniqueConstraints = [UniqueConstraint(name = "uk_party_plan_party", columnNames = ["party_id"])],
)
// Same rule as the migration (V60), so the H2 schema built from the entities rejects what MySQL rejects.
@Check(name = "chk_party_plan_single_place", constraints = "place_id IS NULL OR tour_content_id IS NULL")
class CompanionPlan(
    title: String,
    destination: String,
    centerLat: Double,
    centerLng: Double,

    // Owning side, so the party loads lazily; the party itself has no link back (lists batch-load plans).
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    val party: Party,
) : PlanFields(title, destination, centerLat, centerLng) {
    // The party's notice is part of its plan (83rd weekly meeting, item 10): it lives on this row, so
    // unlinking or replacing the plan (the row is deleted) takes the notice with it and a new copy starts
    // without one. Kept off PlanFields, which personal plans share, and off the plan responses, which
    // viewers of a plan-public post also read: only JOINED members read it.
    @Column(columnDefinition = "TEXT")
    var notice: String? = null

    companion object {
        const val NOTICE_MAX_LENGTH = 1000
    }
}

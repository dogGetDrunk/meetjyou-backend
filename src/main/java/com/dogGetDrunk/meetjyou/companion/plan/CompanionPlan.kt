package com.dogGetDrunk.meetjyou.companion.plan

import com.dogGetDrunk.meetjyou.plan.PlanFields
import com.dogGetDrunk.meetjyou.post.Post
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.Check
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * The party's own travel plan, a child of the post row (83rd weekly meeting, item 5): copied from a
 * host's personal plan when it is linked, then independent of it. Every rule about it is the party's
 * (current host edits, completed party is read-only, deleted with the party), so it is not a personal
 * `Plan` row and no personal plan route can reach it. Its period is always the party's itinerary; it has
 * no memo and no favorite.
 */
@Entity
@Table(
    uniqueConstraints = [UniqueConstraint(name = "uk_companion_plan_post", columnNames = ["post_id"])],
)
// Same rule as the migration (V62), so the H2 schema built from the entities rejects what MySQL rejects.
@Check(name = "chk_companion_plan_single_place", constraints = "place_id IS NULL OR tour_content_id IS NULL")
class CompanionPlan(
    title: String,
    destination: String,
    centerLat: Double,
    centerLng: Double,

    // Owning side, so the post loads lazily; the post itself has no link back (lists batch-load plans).
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "post_id", nullable = false)
    val post: Post,
) : PlanFields(title, destination, centerLat, centerLng) {
    // The party's notice is part of its plan (83rd weekly meeting, item 10): it lives on this row, so
    // unlinking or replacing the plan (the row is deleted) takes the notice with it and a new copy starts
    // without one. Kept off PlanFields, which personal plans share, and off the plan responses, which
    // viewers of a plan-public post also read: only JOINED members read it.
    @Column(columnDefinition = "TEXT")
    var notice: String? = null
        protected set

    // When the notice's text last changed, null without a notice. The app shows a "new notice" dot by
    // comparing it with the time it saw last, so it must not move unless the text does.
    var noticeUpdatedAt: Instant? = null
        protected set

    /**
     * Blank clears the notice and its time; the stored text again changes nothing. The time is cut to what
     * the column keeps, so the save response and a later read show the same value.
     */
    fun changeNotice(content: String?, now: Instant) {
        val newNotice = content?.takeIf { it.isNotBlank() }
        if (newNotice == notice) return
        notice = newNotice
        noticeUpdatedAt = newNotice?.let { now.truncatedTo(ChronoUnit.MICROS) }
    }

    companion object {
        const val NOTICE_MAX_LENGTH = 1000
    }
}

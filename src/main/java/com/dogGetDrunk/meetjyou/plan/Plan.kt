package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import java.time.Instant

/** A user's own travel plan (the travel tab). A party never links one: it gets its own copy. */
@Entity
@Suppress("LongParameterList") // the plan's own columns
class Plan(
    title: String,
    var itinStart: Instant,
    var itinFinish: Instant,
    destination: String,
    centerLat: Double,
    centerLng: Double,
    var favorite: Boolean = false,

    @Column(length = MEMO_MAX_LENGTH)
    var memo: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    var owner: User
) : PlanFields(title, destination, centerLat, centerLng) {
    companion object {
        const val MEMO_MAX_LENGTH = 500
    }
}

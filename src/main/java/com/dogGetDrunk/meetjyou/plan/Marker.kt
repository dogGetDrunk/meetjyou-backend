package com.dogGetDrunk.meetjyou.plan

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import java.time.Instant
import java.util.UUID

/** A marker of a personal plan. Only these carry a memo: it is private to the plan's owner. */
@Entity
@Suppress("LongParameterList") // the marker's own columns
class Marker(
    lat: Double,
    lng: Double,
    date: Instant,
    dayNum: Int,
    idx: Int,
    place: String,

    @Column(length = MEMO_MAX_LENGTH)
    var memo: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id")
    var plan: Plan,
) : MarkerFields(lat, lng, date, dayNum, idx, place) {
    override fun planUuid(): UUID = plan.uuid

    companion object {
        const val MEMO_MAX_LENGTH = 500
    }
}

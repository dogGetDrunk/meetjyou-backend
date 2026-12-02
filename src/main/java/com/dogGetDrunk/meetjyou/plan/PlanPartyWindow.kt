package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The only place that decides what a non-owner sees of a plan through a party: the days the plan
 * and the party's itinerary share, by Korean calendar date, and never the plan memo (owner-private).
 * Owners always get the whole plan.
 */
object PlanPartyWindow {
    val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    private const val FIRST_DAY_NUM = 1

    fun forViewer(
        plan: GetPlanResponse,
        viewerUuid: UUID,
        partyStart: Instant,
        partyFinish: Instant,
    ): GetPlanResponse? =
        if (plan.userUuid == viewerUuid) plan else cut(plan, partyStart, partyFinish)

    /** Returns null when the plan and the party share no day. The memo is always dropped. */
    fun cut(plan: GetPlanResponse, partyStart: Instant, partyFinish: Instant): GetPlanResponse? {
        val start = maxOf(plan.itinStart, partyStart)
        val finish = minOf(plan.itinFinish, partyFinish)
        val startDate = start.toLocalDate()
        val finishDate = finish.toLocalDate()
        if (startDate.isAfter(finishDate)) return null

        val markers = plan.markers
            .mapNotNull { renumber(it, startDate, finishDate) }
            .sortedWith(compareBy({ it.dayNum }, { it.idx }))
        // Same day but the start time is later than the finish time: keep the range non-inverted.
        return plan.copy(itinStart = start, itinFinish = maxOf(start, finish), memo = null, markers = markers)
    }

    private fun renumber(marker: MarkerResponse, startDate: LocalDate, finishDate: LocalDate): MarkerResponse? {
        val date = marker.date.toLocalDate()
        if (date.isBefore(startDate) || date.isAfter(finishDate)) return null
        val dayNum = ChronoUnit.DAYS.between(startDate, date).toInt() + FIRST_DAY_NUM
        return marker.copy(dayNum = dayNum)
    }

    private fun Instant.toLocalDate(): LocalDate = atZone(ZONE).toLocalDate()
}

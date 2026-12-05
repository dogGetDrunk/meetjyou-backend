package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.plan.dto.MarkerResponse
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The only place that decides what a non-owner sees of a plan through a party: the party's itinerary,
 * by Korean calendar date, with the plan's markers on the days both the plan and the party cover, and
 * never the plan memo (owner-private). Day 1 is the party's first day, so the response's start date and
 * every dayNum agree (start date + dayNum - 1 = marker date); days the plan does not cover are days
 * without markers.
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
    ): GetPlanResponse =
        if (plan.userUuid == viewerUuid) plan else cut(plan, partyStart, partyFinish)

    /** Always spans the party's itinerary; a plan sharing no day with it gives an empty marker list. */
    fun cut(plan: GetPlanResponse, partyStart: Instant, partyFinish: Instant): GetPlanResponse {
        val dayOne = partyStart.toLocalDate()
        // Markers are client-written and may lie outside their plan's own period; only shared days count.
        val shownFrom = maxOf(plan.itinStart, partyStart).toLocalDate()
        val shownUntil = minOf(plan.itinFinish, partyFinish).toLocalDate()
        val markers = plan.markers
            .filter { it.date.toLocalDate() in shownFrom..shownUntil }
            .map { renumber(it, dayOne) }
            .sortedWith(compareBy({ it.dayNum }, { it.idx }))
        return plan.copy(itinStart = partyStart, itinFinish = partyFinish, memo = null, markers = markers)
    }

    private fun renumber(marker: MarkerResponse, dayOne: LocalDate): MarkerResponse {
        val dayNum = ChronoUnit.DAYS.between(dayOne, marker.date.toLocalDate()).toInt() + FIRST_DAY_NUM
        return marker.copy(dayNum = dayNum)
    }

    private fun Instant.toLocalDate(): LocalDate = atZone(ZONE).toLocalDate()
}

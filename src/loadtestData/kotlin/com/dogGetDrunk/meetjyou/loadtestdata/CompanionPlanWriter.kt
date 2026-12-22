package com.dogGetDrunk.meetjyou.loadtestdata

import com.dogGetDrunk.meetjyou.loadtestdata.SeedShape.timestamp
import com.dogGetDrunk.meetjyou.loadtestdata.SeedShape.uuid

private const val HOST_MEMBER = 0

/**
 * Seeds each companion's own plan (the app copies a linked plan onto the post), shaped like the host's
 * personal plan: same header, markers on the trip's first day. Needs the posts' ids. Returns rows inserted.
 */
class CompanionPlanWriter(private val context: SeedContext) {
    private val connection = context.connection
    private val sql = context.sql

    fun write(groups: List<Int>): Long {
        val uuids = groups.associateWith { uuid() }
        val rows = groups.map { group ->
            listOf(
                uuids[group], SeedShape.PLAN_TITLE, SeedShape.DESTINATION, SeedShape.CENTER_LAT,
                SeedShape.CENTER_LNG, context.ids.post[group], context.references.region(host(group)),
            )
        }
        connection.batchInsert(sql["insert.companion_plan"], rows)
        val ids = context.idsByUuid("ids.companion_plan", uuids.values.toList())
        uuids.forEach { (group, uuid) -> context.ids.companionPlan[group] = ids.getValue(uuid) }
        return rows.size + insertMarkers(groups)
    }

    private fun host(group: Int): Int = context.userIndex(group, HOST_MEMBER)

    private fun insertMarkers(groups: List<Int>): Long {
        val day = timestamp(context.now.plus(SeedShape.TRIP_OFFSET))
        val rows = groups.flatMap { group ->
            (0 until SeedShape.MARKERS_PER_PLAN).map { idx ->
                val offset = SeedShape.MARKER_STEP * idx
                listOf(
                    uuid(), SeedShape.CENTER_LAT + offset, SeedShape.CENTER_LNG + offset, day, 1, idx,
                    SeedShape.MARKER_PLACE, context.ids.companionPlan[group],
                )
            }
        }
        return connection.batchInsert(sql["insert.companion_plan_marker"], rows).toLong()
    }
}

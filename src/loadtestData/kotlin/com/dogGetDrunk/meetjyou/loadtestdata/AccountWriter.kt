package com.dogGetDrunk.meetjyou.loadtestdata

import com.dogGetDrunk.meetjyou.loadtestdata.SeedShape.timestamp
import com.dogGetDrunk.meetjyou.loadtestdata.SeedShape.uuid

private const val GENDER = "GENDER"
private const val AGE = "AGE"
private const val PERSONALITY = "PERSONALITY"
private const val TRAVEL_STYLE = "TRAVEL_STYLE"

/**
 * Seeds the account side of a chunk of groups: users, their KAKAO "loadtest-seed-" accounts, the
 * preferences sign-up requires (gender, age, personality) plus two travel styles, and one plan with
 * markers per user. Returns the number of rows inserted.
 */
class AccountWriter(private val context: SeedContext) {
    private val connection = context.connection
    private val sql = context.sql

    fun write(groups: List<Int>): Long {
        val users = groups.flatMap { group -> (0 until SeedShape.GROUP_SIZE).map { context.userIndex(group, it) } }
        return insertUsers(groups, users) + insertAccounts(users) + insertPreferences(users) + insertPlans(users)
    }

    private fun insertUsers(groups: List<Int>, users: List<Int>): Long {
        val uuids = users.associateWith { uuid() }
        val rows = groups.flatMap { group ->
            val createdAt = timestamp(context.createdAt(group))
            (0 until SeedShape.GROUP_SIZE).map { member ->
                val index = context.userIndex(group, member)
                val nickname = SeedShape.nickname(context.nicknamePrefix, index)
                listOf(uuids[index], nickname, SeedShape.externalId(index), createdAt, createdAt, createdAt)
            }
        }
        connection.batchInsert(sql["insert.user"], rows)
        val ids = context.idsByUuid("ids.user", uuids.values.toList())
        uuids.forEach { (index, uuid) -> context.ids.user[index] = ids.getValue(uuid) }
        return rows.size.toLong()
    }

    private fun insertAccounts(users: List<Int>): Long {
        val rows = users.map { listOf(context.ids.user[it], SeedShape.externalId(it)) }
        return connection.batchInsert(sql["insert.user_social_account"], rows).toLong()
    }

    private fun insertPreferences(users: List<Int>): Long {
        val references = context.references
        val rows = users.flatMap { index ->
            val preferences = listOf(
                references.preference(GENDER, index),
                references.preference(AGE, index),
                references.preference(PERSONALITY, index),
                references.preference(TRAVEL_STYLE, index),
                references.preference(TRAVEL_STYLE, index + 1),
            )
            preferences.map { listOf(context.ids.user[index], it) }
        }
        return connection.batchInsert(sql["insert.user_preference"], rows).toLong()
    }

    private fun insertPlans(users: List<Int>): Long {
        val uuids = users.associateWith { uuid() }
        val start = context.now.plus(SeedShape.TRIP_OFFSET)
        val rows = users.map { index ->
            listOf(
                uuids[index], SeedShape.PLAN_TITLE, timestamp(start), timestamp(start.plus(SeedShape.TRIP_LENGTH)),
                SeedShape.DESTINATION, SeedShape.CENTER_LAT, SeedShape.CENTER_LNG, context.ids.user[index],
                context.references.region(index),
            )
        }
        connection.batchInsert(sql["insert.plan"], rows)
        val ids = context.idsByUuid("ids.plan", uuids.values.toList())
        uuids.forEach { (index, uuid) -> context.ids.plan[index] = ids.getValue(uuid) }
        return rows.size + insertMarkers(users)
    }

    private fun insertMarkers(users: List<Int>): Long {
        val day = timestamp(context.now.plus(SeedShape.TRIP_OFFSET))
        val rows = users.flatMap { index ->
            (0 until SeedShape.MARKERS_PER_PLAN).map { idx ->
                val offset = SeedShape.MARKER_STEP * idx
                listOf(
                    uuid(), SeedShape.CENTER_LAT + offset, SeedShape.CENTER_LNG + offset, day, 1, idx,
                    SeedShape.MARKER_PLACE, null, context.ids.plan[index],
                )
            }
        }
        return connection.batchInsert(sql["insert.marker"], rows).toLong()
    }
}

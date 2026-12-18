package com.dogGetDrunk.meetjyou.loadtestdata

import com.dogGetDrunk.meetjyou.loadtestdata.SeedShape.timestamp
import com.dogGetDrunk.meetjyou.loadtestdata.SeedShape.uuid
import java.time.Duration

private const val HOST = "HOST"
private const val MEMBER = "MEMBER"
private const val ACCEPTED = "ACCEPTED"
private const val PENDING = "PENDING"
private const val HOST_MEMBER = 0
private const val PREVIOUS_GROUP_APPLICANT = 1
private val COMP_TYPES = listOf("GENDER", "AGE", "TRAVEL_STYLE")

/**
 * Seeds the party side of a chunk of groups (accounts already written by [AccountWriter]): the party
 * and its chat room, the post, memberships with their ACCEPTED applications, one PENDING application
 * from the previous group, the messages, and post views of earlier groups. Returns rows inserted.
 */
class PartyWriter(private val context: SeedContext) {
    private val connection = context.connection
    private val sql = context.sql
    private val members = 0 until SeedShape.GROUP_SIZE

    fun write(groups: List<Int>): Long =
        insertParties(groups) + insertPartyPlans(groups) + insertPosts(groups) + insertMemberships(groups) + insertPendingApplications(groups) +
            insertMessages(groups) + insertViews(groups)

    private fun host(group: Int): Int = context.userIndex(group, HOST_MEMBER)

    private fun insertParties(groups: List<Int>): Long {
        val uuids = groups.associateWith { uuid() }
        val start = context.now.plus(SeedShape.TRIP_OFFSET)
        val rows = groups.map { group ->
            listOf(
                uuids[group], timestamp(start), timestamp(start.plus(SeedShape.TRIP_LENGTH)), SeedShape.DESTINATION,
                SeedShape.GROUP_SIZE, SeedShape.PARTY_CAPACITY, SeedShape.PARTY_NAME,
                timestamp(context.createdAt(group)), context.references.region(group),
            )
        }
        connection.batchInsert(sql["insert.party"], rows)
        val ids = context.idsByUuid("ids.party", uuids.values.toList())
        uuids.forEach { (group, uuid) -> context.ids.party[group] = ids.getValue(uuid) }
        val rooms = groups.map { listOf(context.ids.party[it], uuid()) }
        return rows.size + connection.batchInsert(sql["insert.chat_room"], rooms).toLong()
    }

    // The party's own plan, shaped like the host's personal plan: same header, markers on the first day.
    private fun insertPartyPlans(groups: List<Int>): Long {
        val uuids = groups.associateWith { uuid() }
        val rows = groups.map { group ->
            listOf(
                uuids[group], SeedShape.PLAN_TITLE, SeedShape.DESTINATION, SeedShape.CENTER_LAT,
                SeedShape.CENTER_LNG, context.ids.party[group], context.references.region(host(group)),
            )
        }
        connection.batchInsert(sql["insert.party_plan"], rows)
        val ids = context.idsByUuid("ids.party_plan", uuids.values.toList())
        uuids.forEach { (group, uuid) -> context.ids.partyPlan[group] = ids.getValue(uuid) }
        return rows.size + insertPartyPlanMarkers(groups)
    }

    private fun insertPartyPlanMarkers(groups: List<Int>): Long {
        val day = timestamp(context.now.plus(SeedShape.TRIP_OFFSET))
        val rows = groups.flatMap { group ->
            (0 until SeedShape.MARKERS_PER_PLAN).map { idx ->
                val offset = SeedShape.MARKER_STEP * idx
                listOf(
                    uuid(), SeedShape.CENTER_LAT + offset, SeedShape.CENTER_LNG + offset, day, 1, idx,
                    SeedShape.MARKER_PLACE, context.ids.partyPlan[group],
                )
            }
        }
        return connection.batchInsert(sql["insert.party_plan_marker"], rows).toLong()
    }

    private fun insertPosts(groups: List<Int>): Long {
        val uuids = groups.associateWith { uuid() }
        val rows = groups.map { group ->
            val createdAt = timestamp(context.createdAt(group))
            listOf(
                uuids[group], SeedShape.POST_TITLE, SeedShape.POST_CONTENT, createdAt, createdAt,
                context.ids.user[host(group)], context.ids.party[group],
            )
        }
        connection.batchInsert(sql["insert.post"], rows)
        val ids = context.idsByUuid("ids.post", uuids.values.toList())
        uuids.forEach { (group, uuid) -> context.ids.post[group] = ids.getValue(uuid) }
        return rows.size + insertPostChildren(groups)
    }

    private fun insertPostChildren(groups: List<Int>): Long {
        val references = context.references
        val comps = groups.flatMap { group ->
            COMP_TYPES.map { listOf(context.ids.post[group], references.preference(it, group)) }
        }
        val counts = groups.map { listOf(context.ids.post[it]) }
        return connection.batchInsert(sql["insert.comp_preference"], comps).toLong() +
            connection.batchInsert(sql["insert.post_view_counts"], counts)
    }

    private fun insertMemberships(groups: List<Int>): Long {
        val memberships = mutableListOf<List<Any?>>()
        val participants = mutableListOf<List<Any?>>()
        val applications = mutableListOf<List<Any?>>()
        for (group in groups) {
            val party = context.ids.party[group]
            val joinedAt = context.createdAt(group)
            for (member in members) {
                val user = context.ids.user[context.userIndex(group, member)]
                val role = if (member == HOST_MEMBER) HOST else MEMBER
                memberships += listOf(role, timestamp(joinedAt), party, user, timestamp(joinedAt))
                participants += listOf(user, party)
                if (member != HOST_MEMBER) {
                    val appliedAt = joinedAt.minus(SeedShape.APPLICATION_LEAD)
                    applications += listOf(party, user, ACCEPTED, timestamp(appliedAt), timestamp(joinedAt))
                }
            }
        }
        return connection.batchInsert(sql["insert.user_party"], memberships).toLong() +
            connection.batchInsert(sql["insert.chat_participant"], participants) +
            connection.batchInsert(sql["insert.party_application"], applications)
    }

    // The applicant comes from the previous group, which an earlier statement or transaction committed.
    private fun insertPendingApplications(groups: List<Int>): Long {
        val rows = groups.filter { it > 0 }.map { group ->
            val appliedAt = timestamp(context.createdAt(group))
            val applicant = context.ids.user[context.userIndex(group - 1, PREVIOUS_GROUP_APPLICANT)]
            listOf(context.ids.party[group], applicant, PENDING, appliedAt, appliedAt)
        }
        return connection.batchInsert(sql["insert.party_application"], rows).toLong()
    }

    private fun insertMessages(groups: List<Int>): Long {
        val perParty = context.options.messagesPerParty
        val rows = groups.flatMap { group ->
            val start = context.createdAt(group)
            val step = Duration.between(start, context.now).dividedBy(perParty.toLong().coerceAtLeast(1))
            (0 until perParty).map { message ->
                val sender = context.ids.user[context.userIndex(group, message % SeedShape.GROUP_SIZE)]
                val sentAt = timestamp(start.plus(step.multipliedBy(message.toLong())))
                listOf(uuid(), context.ids.party[group], sender, SeedShape.MESSAGE_BODY, sentAt)
            }
        }
        return connection.batchInsert(sql["insert.chat_message"], rows).toLong()
    }

    private fun insertViews(groups: List<Int>): Long {
        val rows = groups.flatMap { group ->
            val viewedAt = timestamp(context.createdAt(group))
            val viewed = (maxOf(0, group - SeedShape.VIEWED_PREVIOUS_GROUPS) until group).map { context.ids.post[it] }
            members.flatMap { member ->
                val viewer = context.ids.user[context.userIndex(group, member)]
                viewed.map { post -> listOf(viewer, post, viewedAt) }
            }
        }
        if (rows.isEmpty()) return 0
        connection.batchInsert(sql["insert.post_view_logs"], rows)
        val posts = rows.map { it[1] }.distinct()
        connection.update(expandList(sql["refresh-view-counts"], posts.size), posts)
        return rows.size.toLong()
    }
}

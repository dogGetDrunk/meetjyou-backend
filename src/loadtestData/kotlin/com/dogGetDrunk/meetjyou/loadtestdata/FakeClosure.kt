package com.dogGetDrunk.meetjyou.loadtestdata

import java.sql.Connection

/**
 * A table cleanup writes to. [keyColumns] identify a row for the before/after comparison of real
 * rows; [tracksRealOwned] marks tables where a real user can own a row inside the synthetic closure.
 */
data class CleanupTable(val name: String, val keyColumns: List<String>, val tracksRealOwned: Boolean = false) {
    val quotedName: String get() = "`$name`"
}

private val ID = listOf("id")

object CleanupTables {
    val ALL: List<CleanupTable> = listOf(
        CleanupTable("user", ID),
        CleanupTable("user_social_account", ID),
        CleanupTable("user_preference", ID),
        CleanupTable("user_terms", ID),
        CleanupTable("user_notification_preference", ID),
        CleanupTable("refresh_token", ID),
        CleanupTable("push_token", ID),
        CleanupTable("notification", ID),
        CleanupTable("notification_outbox", ID),
        CleanupTable("idempotency_key", ID),
        CleanupTable("plan", ID),
        CleanupTable("marker", ID),
        CleanupTable("party", ID),
        CleanupTable("party_plan", ID),
        CleanupTable("party_plan_marker", ID),
        CleanupTable("chat_room", listOf("room_id")),
        CleanupTable("post", ID, tracksRealOwned = true),
        CleanupTable("comp_preference", ID),
        CleanupTable("post_view_counts", listOf("post_id")),
        CleanupTable("post_view_logs", listOf("user_id", "post_id"), tracksRealOwned = true),
        CleanupTable("chat_message", ID, tracksRealOwned = true),
        CleanupTable("chat_participant", ID, tracksRealOwned = true),
        CleanupTable("user_party", ID, tracksRealOwned = true),
        CleanupTable("party_application", ID, tracksRealOwned = true),
    )

    val NAMES: Set<String> = ALL.map { it.name }.toSet()
}

/**
 * The synthetic id sets of one run, held in session temporary tables (closure.sql). Build it once per
 * connection: the sets stay as they were at [build] while the run deletes the rows behind them.
 */
class FakeClosure(private val connection: Connection, private val sql: SqlCatalog) {
    fun build() {
        BUILD_STEPS.forEach { connection.update(sql[it]) }
    }

    fun partyIds(): List<Long> = connection.queryLongs(sql["fake-party-ids"])

    fun userIds(): List<Long> = connection.queryLongs(sql["fake-user-ids"])

    private companion object {
        val BUILD_STEPS = listOf(
            "drop-closure",
            "create-fake-user", "fill-fake-user",
            "create-fake-party", "fill-fake-party-by-host", "fill-fake-party-by-post",
            "create-fake-post", "fill-fake-post",
            "create-fake-plan", "fill-fake-plan",
        )
    }
}
